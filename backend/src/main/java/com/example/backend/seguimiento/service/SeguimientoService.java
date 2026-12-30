package com.example.backend.seguimiento.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.example.backend.sanciones.excepcion.ConflictoException;
import com.example.backend.sanciones.excepcion.RecursoNoEncontradoException;
import com.example.backend.sanciones.excepcion.SolicitudInvalidaException;
import com.example.backend.seguimiento.model.Pagina;
import com.example.backend.sanciones.model.OrdenSancion;
import com.example.backend.sanciones.model.SancionClave;
import com.example.backend.sanciones.model.SancionPedido;
import com.example.backend.sanciones.model.SancionVigente;
import com.example.backend.sanciones.model.TipoOficio;
import com.example.backend.sanciones.service.ServicioSanciones;
import com.example.backend.seguimiento.model.AreaSancion;
import com.example.backend.seguimiento.model.AvanceSancion;
import com.example.backend.seguimiento.model.ClaveExpediente;
import com.example.backend.seguimiento.model.DecisionOrden;
import com.example.backend.seguimiento.model.DecisionRegistrada;
import com.example.backend.seguimiento.model.EtapaSancion;
import com.example.backend.seguimiento.model.Expediente;
import com.example.backend.seguimiento.model.ExpedienteResumen;
import com.example.backend.seguimiento.model.FormaPago;
import com.example.backend.seguimiento.model.MedioReporte;
import com.example.backend.seguimiento.model.OrdenExpedientes;
import com.example.backend.seguimiento.model.ReporteSancion;
import com.example.backend.seguimiento.model.ResumenSeguimiento;
import com.example.backend.seguimiento.model.Solicitante;
import com.example.backend.seguimiento.repository.SeguimientoRepository;
import com.example.backend.seguimiento.repository.SeguimientoRepository.Calculo;
import com.example.backend.seguimiento.repository.SeguimientoRepository.Filtro;
import com.example.backend.seguimiento.repository.SeguimientoRepository.Pago;
import com.example.backend.seguimiento.repository.SeguimientoRepository.Registro;

/**
 * Seguimiento de sanciones en 6 pasos, como la guía de un paquete: Farmacia emite el oficio (se crea el expediente con
 * el cálculo por clave congelado como sugerencia) y lo envía a Recursos Materiales; RM confirma en sus pantallas que lo
 * recibió, que elaboró su oficio y que lo hizo llegar al proveedor; Recursos Financieros confirma los datos del pago y
 * si el proveedor pagó (28/12/2026).
 * Reglas: solo se avanza a la etapa siguiente; registrar la misma etapa en que va el expediente es una corrección.
 * Farmacia puede registrar cualquier paso; RM, del 3 al 5; RF, el 6. Cada evento guarda el área, el nombre y la oficina
 * de quien lo movió, y su usuario de SICOMED. Viene de SIGEPA; en SICOMED las tres áreas usan por ahora el rol
 * Supervisión.
 */
@Service
public class SeguimientoService {

    /** Un expediente abierto sin avance en tantos días se marca como estancado. */
    public static final int DIAS_ALERTA = 15;
    private static final int MAXIMO_PAGINA = 100;
    /** Pedidos que caben en el filtro de la liga del correo (el mismo límite que Pedidos). */
    private static final int MAXIMO_PEDIDOS = 500;
    private static final Pattern FORMATO_CORREO = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final SeguimientoRepository repository;
    private final ServicioSanciones sanciones;
    private final TransactionTemplate transaccion;

    public SeguimientoService(SeguimientoRepository repository, ServicioSanciones sanciones,
                              TransactionTemplate transaccion) {
        this.repository = repository;
        this.sanciones = sanciones;
        this.transaccion = transaccion;
    }

    // ------------------------------------------------------------------ Consultas

    /** El usuario de la sesión como Farmacia, Recursos Materiales o Recursos Financieros; 403 si no existe. */
    public Solicitante solicitante(String nombreUsuario, AreaSancion area) {
        return repository.solicitante(nombreUsuario, area)
                .orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.FORBIDDEN, "Usuario no válido"));
    }

    public ResumenSeguimiento resumen() {
        LocalDate hoy = LocalDate.now();
        List<SancionVigente> sinExpediente = pendientes();
        // Oficios por emitir: los oficios que ya se pueden emitir. Acumulando pena: los de pena de órdenes que todavía
        // no llegan, dentro de los días que se cobran
        List<SancionVigente> porReportar = sinExpediente.stream().filter(SancionVigente::listo).toList();
        int enMargen = (int) sinExpediente.stream()
                .filter(p -> p.tipo() == TipoOficio.ATRASO && !p.listo()
                        && ServicioSanciones.diaSancion(p.limiteNatural(), hoy) <= p.diasMaximos())
                .count();
        int diasMax = porReportar.stream().mapToInt(SancionVigente::diasAtraso).max().orElse(0);
        List<OrdenSancion> ordenes = sanciones.ordenesDesdeInicio(hoy);
        int porDecidir = (int) ordenes.stream().filter(OrdenSancion::porDecidir).count();
        int enProrroga = (int) ordenes.stream().filter(OrdenSancion::enProrroga).count();
        return new ResumenSeguimiento(porReportar.size(), repository.conteoPorEtapa(),
                repository.estancados(hoy, DIAS_ALERTA), DIAS_ALERTA, repository.pendientesPorEtapa(hoy), diasMax,
                enMargen, porDecidir, enProrroga);
    }

    /**
     * Oficios por emitir (desde sanciones.desde): un renglón por pedido y tipo de oficio que todavía no tiene expediente,
     * se pueda emitir ya (listo) o no.
     */
    public List<SancionVigente> pendientes() {
        return sinReportar(sanciones.vigentesDesdeInicio(LocalDate.now()));
    }

    /**
     * Órdenes con prórroga (etapa «Con prórroga»): se decidió esperarlas hasta una fecha que todavía no pasa y no han
     * llegado completas. Su oficio de pena ya se pudo emitir el día de la decisión. Primero las que vencen antes.
     */
    public List<OrdenSancion> ordenesEnProrroga() {
        return sanciones.ordenesDesdeInicio(LocalDate.now()).stream()
                .filter(OrdenSancion::enProrroga)
                .sorted(Comparator.comparing(OrdenSancion::esperarHasta)
                        .thenComparing(OrdenSancion::folio, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(OrdenSancion::ordenSuministro))
                .toList();
    }

    /**
     * Órdenes de suministro que llegaron a su día de decisión sin llegar completas (no llegó nada o llegó una parte) y sin
     * decisión, o a las que se les venció la prórroga: Farmacia decide si las cancela o las espera hasta una fecha.
     */
    public List<OrdenSancion> ordenesPorDecidir() {
        // Las más recientes primero (fecha límite más nueva arriba)
        return sanciones.ordenesDesdeInicio(LocalDate.now()).stream()
                .filter(OrdenSancion::porDecidir)
                .sorted(Comparator.comparing(OrdenSancion::limiteNatural).reversed()
                        .thenComparing(OrdenSancion::folio, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(OrdenSancion::ordenSuministro))
                .toList();
    }

    /** Órdenes sin atender (para el correo de sanciones): por decidir, sin decisión o con la prórroga vencida. */
    public List<OrdenSancion> sinAtender(List<OrdenSancion> ordenes) {
        return ordenes.stream().filter(OrdenSancion::porDecidir).toList();
    }

    /**
     * De esos oficios por emitir, los que todavía no tienen expediente: el de pena es uno por orden; el renglón de
     * deductiva ya trae solo las órdenes canceladas que no han salido en un oficio (puede haber varios por pedido).
     */
    public List<SancionVigente> sinReportar(List<SancionVigente> pendientes) {
        Set<String> conOficio = repository.ordenesConOficioDePena();
        return pendientes.stream()
                .filter(v -> v.tipo() == TipoOficio.DEDUCTIVA
                        || !SeguimientoRepository.tieneOficioDePena(conOficio, v.id(), v.ordenSuministro()))
                .toList();
    }

    /** Historial de decisiones de las órdenes del pedido (vigentes y dadas de baja). */
    public List<DecisionRegistrada> decisiones(long pedidoId) {
        return repository.decisiones(pedidoId);
    }

    /**
     * estancados = solo los abiertos sin avance desde hace DIAS_ALERTA días o más. desde / hasta: fecha del oficio de
     * Farmacia, inclusivas; null = sin límite. pedidos: solo los expedientes de esos pedidos (liga del correo); vacío o null =
     * todos.
     */
    public Pagina<ExpedienteResumen> listar(String etapa, String busqueda, boolean estancados, LocalDate desde,
                                            LocalDate hasta, List<Long> pedidos, int pagina, int tamanio) {
        return listar(etapa, busqueda, estancados, desde, hasta, pedidos, null, null, null, pagina, tamanio);
    }

    /**
     * concluidos: true = solo pagadas (cerradas), false = en curso (incluye las obligaciones pendientes), null = todos (si se da etapa, manda la etapa).
     * orden: columna de OrdenExpedientes (null = fecha del oficio); direccion: asc o desc (null = desc).
     */
    public Pagina<ExpedienteResumen> listar(String etapa, String busqueda, boolean estancados, LocalDate desde,
                                            LocalDate hasta, List<Long> pedidos, Boolean concluidos, String orden,
                                            String direccion, int pagina, int tamanio) {
        List<EtapaSancion> etapas = etapa != null && !etapa.isBlank() ? List.of(EtapaSancion.desdeParametro(etapa))
                : concluidos == null ? List.of() : concluidos ? CONCLUIDAS : EN_CURSO;
        return listar(etapas, busqueda, estancados, desde, hasta, pedidos, OrdenExpedientes.desdeParametro(orden),
                esAscendente(direccion), pagina, tamanio);
    }

    private static boolean esAscendente(String direccion) {
        if (direccion == null || direccion.isBlank()) {
            return false;
        }
        return switch (direccion.trim().toLowerCase()) {
            case "asc" -> true;
            case "desc" -> false;
            default -> throw new SolicitudInvalidaException("'direccion' debe ser asc o desc");
        };
    }

    /** Con varias etapas (vacío = todas), en el orden de siempre. */
    public Pagina<ExpedienteResumen> listar(List<EtapaSancion> etapas, String busqueda, boolean estancados,
                                            LocalDate desde, LocalDate hasta, List<Long> pedidos, int pagina,
                                            int tamanio) {
        return listar(etapas, busqueda, estancados, desde, hasta, pedidos, OrdenExpedientes.FECHA_OFICIO, false,
                pagina, tamanio);
    }

    private Pagina<ExpedienteResumen> listar(List<EtapaSancion> etapas, String busqueda, boolean estancados,
                                             LocalDate desde, LocalDate hasta, List<Long> pedidos,
                                             OrdenExpedientes orden, boolean ascendente, int pagina, int tamanio) {
        if (pagina < 0) {
            throw new SolicitudInvalidaException("La página debe ser 0 o mayor.");
        }
        if (tamanio < 1 || tamanio > MAXIMO_PAGINA) {
            throw new SolicitudInvalidaException("El tamaño de página debe estar entre 1 y " + MAXIMO_PAGINA + ".");
        }
        if (desde != null && hasta != null && desde.isAfter(hasta)) {
            throw new SolicitudInvalidaException("La fecha 'Desde' no puede ser posterior a 'Hasta'.");
        }
        List<Long> soloPedidos = pedidos == null ? List.of() : pedidos.stream().distinct().toList();
        if (soloPedidos.size() > MAXIMO_PEDIDOS) {
            throw new SolicitudInvalidaException("Se pueden consultar a lo más " + MAXIMO_PEDIDOS + " pedidos.");
        }
        Filtro filtro = new Filtro(etapas,
                busqueda == null || busqueda.isBlank() ? null : busqueda.trim(),
                estancados ? LocalDate.now().minusDays(DIAS_ALERTA) : null, desde, hasta, soloPedidos);
        return Pagina.de(repository.listar(filtro, orden, ascendente, pagina * tamanio, tamanio, LocalDate.now()),
                pagina, tamanio,
                repository.contar(filtro));
    }

    public Expediente detalle(long id) {
        return repository.buscar(id).map(this::conDesglose)
                .orElseThrow(() -> new RecursoNoEncontradoException("No existe el expediente de sanción " + id + "."));
    }

    /** Un expediente del pedido, si ya se reportó: el de pena o, si no tiene, el de deductiva. */
    public Optional<Expediente> delPedido(long pedidoId) {
        return repository.expedientesDelPedido(pedidoId).stream().findFirst()
                .flatMap(repository::buscar).map(this::conDesglose);
    }

    /** El expediente del pedido de ese tipo, si ya se emitió su oficio. */
    public Optional<Expediente> delPedido(long pedidoId, TipoOficio tipo) {
        return repository.expedienteDelPedido(pedidoId, tipo).flatMap(repository::buscar).map(this::conDesglose);
    }

    /** Expedientes anteriores al 11/12/2026 no guardaron el desglose por clave: se calcula al momento. */
    private Expediente conDesglose(Expediente e) {
        if (e.desgloseCongelado()) {
            return e;
        }
        SancionPedido sancion = sanciones.detalle((int) e.pedidoId(), e.tipo(), e.ordenSuministro());
        List<ClaveExpediente> claves = sancion.aplica() ? desglose(sancion) : List.of();
        return new Expediente(e.id(), e.folio(), e.pedidoId(), e.pedidoFolio(), e.proveedor(), e.contrato(),
                e.fechaEntrega(), e.etapa(), e.fechaCorte(), e.diasAtraso(), e.penaCalculada(), e.deduccionCalculada(),
                e.oficioFarmacia(), e.fechaOficioFarmacia(), e.fechaReporte(), e.reportadoA(), e.medioReporte(),
                e.correoReporte(), e.fechaRecepcionRm(), e.oficioRm(), e.fechaOficioRm(), e.montoFinal(),
                e.fechaNotificacion(), e.datosDepositoEnviados(), e.fechaResolucion(), e.formaPago(), e.montoPagado(),
                e.referenciaPago(), e.cuentaDeposito(), e.bancoReceptor(), e.facturaDescuento(), e.motivoNoPago(),
                claves, false, e.eventos(), e.tipo(), e.ordenSuministro());
    }

    /** Las claves con pena o deducción, con montos redondeados a centavos. */
    static List<ClaveExpediente> desglose(SancionPedido sancion) {
        return sancion.claves().stream()
                .filter(c -> signo(c.totalPena()) > 0 || signo(c.totalDeduccion()) > 0)
                .map(SeguimientoService::clave)
                .toList();
    }

    private static ClaveExpediente clave(SancionClave c) {
        return new ClaveExpediente(c.clave(), c.descripcion(), cero(c.cantidad()), cero(c.costo()), cero(c.recibida()),
                cero(c.pendienteAlCorte()), c.diasConPena(), redondear(c.totalPena()), redondear(c.totalDeduccion()));
    }

    private static int signo(BigDecimal valor) {
        return valor == null ? 0 : valor.signum();
    }

    private static BigDecimal cero(BigDecimal valor) {
        return valor == null ? BigDecimal.ZERO : valor;
    }

    // ------------------------------------------------------------------ Recursos Materiales y Recursos Financieros

    /** Etapas en que Recursos Materiales tiene algo por confirmar (los pasos 3 a 5). */
    public static final List<EtapaSancion> PENDIENTES_RM = List.of(EtapaSancion.ENVIADO_RM, EtapaSancion.RECIBIDO_RM,
            EtapaSancion.OFICIO_RM);
    /** Expedientes en los que Recursos Materiales ya terminó: notificados al proveedor o cerrados. */
    public static final List<EtapaSancion> ATENDIDAS_RM = List.of(EtapaSancion.NOTIFICADA, EtapaSancion.PAGADA,
            EtapaSancion.NO_PAGADA);
    /**
     * Etapas en que Recursos Financieros tiene algo por confirmar: el pago de las notificadas y de las obligaciones
     * pendientes (las que no pagaron: se confirma cuando paguen).
     */
    public static final List<EtapaSancion> PENDIENTES_RF = List.of(EtapaSancion.NOTIFICADA, EtapaSancion.NO_PAGADA);
    /** Expedientes cerrados: solo los pagados (la obligación pendiente sigue abierta, 29/12/2026). */
    public static final List<EtapaSancion> CONCLUIDAS = List.of(EtapaSancion.PAGADA);
    /** Todas las etapas abiertas: del paso 1 al 5 y la obligación pendiente. */
    public static final List<EtapaSancion> EN_CURSO = java.util.Arrays.stream(EtapaSancion.values())
            .filter(e -> !e.cierra()).toList();

    /** Bandeja de Recursos Materiales: los expedientes que ya le envió Farmacia, por confirmar o ya atendidos. */
    public Pagina<ExpedienteResumen> listarParaRm(boolean concluidas, String busqueda, int pagina, int tamanio) {
        return listar(concluidas ? ATENDIDAS_RM : PENDIENTES_RM, busqueda, false, null, null, null, pagina, tamanio);
    }

    /** Bandeja de Recursos Financieros: los expedientes ya notificados al proveedor, por confirmar el pago o cerrados. */
    public Pagina<ExpedienteResumen> listarParaRf(boolean concluidas, String busqueda, int pagina, int tamanio) {
        return listar(concluidas ? CONCLUIDAS : PENDIENTES_RF, busqueda, false, null, null, null, pagina, tamanio);
    }

    /** Recursos Financieros solo ve los expedientes que Recursos Materiales ya notificó al proveedor. */
    public Expediente detalleParaRf(long id) {
        Expediente e = detalle(id);
        if (e.etapa().paso() < EtapaSancion.NOTIFICADA.paso()) {
            throw new RecursoNoEncontradoException("No existe el expediente de sanción " + id + ".");
        }
        return e;
    }

    /** Recursos Materiales solo ve los expedientes que Farmacia ya le envió. */
    public Expediente detalleParaRm(long id) {
        Expediente e = detalle(id);
        if (e.etapa().paso() < EtapaSancion.ENVIADO_RM.paso()) {
            throw new RecursoNoEncontradoException("No existe el expediente de sanción " + id + ".");
        }
        return e;
    }

    // ------------------------------------------------------------------ Paso 1: emitir el oficio (crea el expediente)

    public Expediente reportar(ReporteSancion reporte, Solicitante solicitante) {
        if (reporte == null) {
            throw new SolicitudInvalidaException("Faltan los datos del oficio.");
        }
        if (solicitante.area() != AreaSancion.FARMACIA) {
            throw new ConflictoException("Solo Farmacia emite el oficio de sanción.");
        }
        String oficio = texto(reporte.oficio(), 60, "el número de oficio");
        LocalDate fecha = fechaPasada(reporte.fecha(), "la fecha del oficio");
        Registro registro = registro(solicitante, reporte.nombre(), reporte.oficina(), false);
        String comentario = opcional(reporte.comentario(), 1000);
        TipoOficio tipo = TipoOficio.desdeParametro(reporte.tipo());

        String orden = tipo == TipoOficio.ATRASO
                ? (reporte.ordenSuministro() == null ? "" : reporte.ordenSuministro().trim()) : null;
        if (orden != null && SeguimientoRepository.tieneOficioDePena(repository.ordenesConOficioDePena(),
                reporte.pedidoId(), orden)) {
            throw new ConflictoException("El oficio de pena de esta orden de suministro ya se emitió.");
        }
        List<OrdenSancion> ordenes = sanciones.ordenesDelPedido((int) reporte.pedidoId(), LocalDate.now());
        long sinDecidir = ordenes.stream().filter(OrdenSancion::porDecidir).count();
        if (tipo == TipoOficio.DEDUCTIVA && sinDecidir > 0) {
            throw new ConflictoException("Antes de emitir el oficio de deductiva, decide " + (sinDecidir == 1
                    ? "la orden de suministro que no llegó completa"
                    : "las " + sinDecidir + " órdenes de suministro que no llegaron completas")
                    + " (etapa «¿Cancelar o esperar?»).");
        }
        if (tipo == TipoOficio.DEDUCTIVA && ordenes.stream().noneMatch(o -> o.decision() != null)) {
            throw new ConflictoException("El pedido no tiene órdenes de suministro decididas (canceladas o con prórroga).");
        }
        SancionPedido sancion = sanciones.detalle((int) reporte.pedidoId(), tipo, orden);
        if (tipo == TipoOficio.DEDUCTIVA && !sancion.aplica()) {
            throw new ConflictoException("Lo que faltaba de las órdenes decididas de este pedido ya salió en su oficio de "
                    + "deductiva.");
        }
        if (!sancion.aplica()) {
            throw new ConflictoException("El pedido no tiene sanciones: " + sancion.motivo());
        }
        if (tipo == TipoOficio.DEDUCTIVA && signo(sancion.totalDeduccion()) <= 0) {
            throw new ConflictoException("Las órdenes decididas ya habían llegado completas: no hay deductiva que cobrar.");
        }
        if (orden != null) {
            OrdenSancion o = ordenes.stream().filter(x -> x.ordenSuministro().equals(orden)).findFirst()
                    .orElseThrow(() -> new ConflictoException("La orden de suministro no tiene sanción."));
            if (!o.ameritaOficioDePena()) {
                throw new ConflictoException(o.porDecidir()
                        ? "Antes de emitir el oficio, decide si se cancela la orden o se espera (etapa «¿Cancelar o esperar?»)."
                        : signo(o.pena()) <= 0 && o.cerrada()
                        ? "No llegó nada con atraso: no hay pena convencional que cobrar (solo la deductiva)."
                        : o.enProrroga()
                        ? "La orden tiene prórroga hasta el " + o.esperarHasta().format(FECHA) + ": su oficio de pena sale "
                                + "cuando llegue completa, se cancele o se acabe la prórroga (lo que llegue en ella "
                                + "también lleva pena)."
                        : "La orden todavía está dentro de los días que se cobran: espera a que llegue completa o a que pasen.");
            }
        }
        Calculo calculo = new Calculo(sancion.fechaCorte(), sancion.diasAtraso(), redondear(sancion.totalPena()),
                redondear(sancion.totalDeduccion()));
        List<ClaveExpediente> claves = desglose(sancion);
        long id = transaccion.execute(estado -> {
            long nuevo = repository.insertar(reporte.pedidoId(), tipo, orden, calculo, oficio, fecha,
                    solicitante.usuarioId());
            repository.insertarClaves(nuevo, claves);
            if (tipo == TipoOficio.DEDUCTIVA) {
                repository.ligarDeductivas(reporte.pedidoId(), nuevo);
            }
            repository.registrarEvento(nuevo, EtapaSancion.OFICIO_EMITIDO, fecha,
                    "Farmacia emitió el oficio " + oficio + " (" + (orden == null ? "deductiva de lo que no llegó"
                            : "pena · orden " + (orden.isEmpty() ? "sin capturar" : orden))
                            + "); cálculo de la plataforma: "
                            + dinero(tipo == TipoOficio.DEDUCTIVA ? calculo.deduccion() : calculo.pena()),
                    comentario, false, registro);
            return nuevo;
        });
        return detalle(id);
    }

    // ------------------------------------------------------------------ Decisión del día de decisión

    /** Lo más que se puede extender la recepción de una orden (prórroga). */
    public static final int DIAS_MAXIMOS_PRORROGA = 365;

    /**
     * Farmacia decide una orden de suministro que no llegó completa a su día de decisión (el siguiente a los días que se
     * cobran; 28/12/2026, revisado el 30/12/2026): CANCELAR (lo que falta ya no se recibe) o SANCIONAR (esperarla hasta
     * esperarHasta: prórroga; la pantalla sugiere 45 días). En los dos casos lo que faltaba ese día va al oficio de
     * deductiva del pedido; su oficio de pena sale cuando la orden se cierre. Guarda congelados los plazos y el cálculo.
     * Devuelve la orden como quedó.
     * Una orden con prórroga se puede cancelar o esperar hasta otra fecha: la decisión anterior se da de baja (queda en
     * el historial) y la nueva conserva el día de la primera decisión y el oficio de deductiva. Si la prórroga se acaba
     * sin que llegue completa, la orden se cancela sola (CancelacionProrrogas); una cancelada ya no vuelve a esperarse.
     */
    public OrdenSancion decidir(DecisionOrden decision, Solicitante solicitante) {
        if (decision == null || decision.decision() == null) {
            throw new SolicitudInvalidaException("Falta la decisión: CANCELAR o SANCIONAR (esperar).");
        }
        String tipo = decision.decision().trim().toUpperCase(Locale.ROOT);
        if (!tipo.equals(OrdenSancion.SANCIONAR) && !tipo.equals(OrdenSancion.CANCELAR)) {
            throw new SolicitudInvalidaException("La decisión debe ser CANCELAR o SANCIONAR (esperar).");
        }
        String orden = decision.ordenSuministro() == null ? "" : decision.ordenSuministro().trim();
        String comentario = opcional(decision.comentario(), 1000);
        if (tipo.equals(OrdenSancion.CANCELAR) && comentario == null) {
            throw new SolicitudInvalidaException("Escribe el motivo de la cancelación (queda en el aviso de la orden).");
        }
        LocalDate hoy = LocalDate.now();
        LocalDate esperarHasta = null;
        if (tipo.equals(OrdenSancion.SANCIONAR)) {
            esperarHasta = decision.esperarHasta();
            if (esperarHasta == null) {
                throw new SolicitudInvalidaException("Indica hasta qué fecha se esperará la orden.");
            }
            if (!esperarHasta.isAfter(hoy)) {
                throw new SolicitudInvalidaException("La fecha hasta la que se espera debe ser posterior a hoy.");
            }
            if (esperarHasta.isAfter(hoy.plusDays(DIAS_MAXIMOS_PRORROGA))) {
                throw new SolicitudInvalidaException("La prórroga no puede pasar de " + DIAS_MAXIMOS_PRORROGA + " días.");
            }
        }
        OrdenSancion o = sanciones.ordenesDelPedido((int) decision.pedidoId(), hoy).stream()
                .filter(x -> x.ordenSuministro().equals(orden)).findFirst()
                .orElseThrow(() -> new ConflictoException("La orden de suministro no tiene sanción."));
        if (!o.porDecidir() && !o.enProrroga()) {
            throw new ConflictoException(o.excedioProrroga()
                    ? "Esta orden quedó cancelada: se acabó su prórroga sin que llegara completa («"
                            + OrdenSancion.TEXTO_EXCEDIO_PRORROGA + "»)."
                    : o.cancelada() ? "Esta orden ya se canceló."
                    : o.completa() ? "La orden llegó completa: ya no hay nada que decidir."
                    : "La orden todavía no llega a su día de decisión (día " + o.diaDecision() + ").");
        }
        BigDecimal pena = redondear(o.pena());
        long quien = solicitante.usuarioId();
        LocalDate hasta = esperarHasta;
        String tipoCancelacion = tipo.equals(OrdenSancion.CANCELAR) ? OrdenSancion.CANCELADA_POR_FARMACIA : null;
        transaccion.executeWithoutResult(estado -> reemplazarDecision(o, tipo, hoy, hasta, tipoCancelacion, pena,
                comentario, quien));
        return new OrdenSancion(o.pedidoId(), o.folio(), o.ordenSuministro(), o.proveedor(), o.contrato(),
                o.fechaRequerida(), o.limiteNatural(), o.limiteErp(), o.dia(), o.diasSancion(), o.diasMaximos(),
                o.situacion(), pena, tipo, hasta, tipoCancelacion);
    }

    /**
     * Registra la decisión de una orden. Si se estaba esperando (prórroga vigente o acabada), da de baja esa decisión y la
     * nueva conserva el día de la primera decisión (de ahí sale la deductiva) y el oficio de deductiva en que ya salió.
     * quien: null = la plataforma. Sin transacción propia.
     */
    private void reemplazarDecision(OrdenSancion o, String decision, LocalDate fecha, LocalDate esperarHasta,
                                    String tipoCancelacion, BigDecimal pena, String comentario, Long quien) {
        boolean seEsperaba = o.esperando() || o.excedioProrroga();
        Optional<SeguimientoRepository.DecisionVigente> anterior = seEsperaba
                ? repository.decisionVigente(o.pedidoId(), o.ordenSuministro()) : Optional.empty();
        if (seEsperaba && (anterior.isEmpty()
                || !OrdenSancion.SANCIONAR.equals(anterior.get().decision())
                || !repository.darDeBajaEspera(o.pedidoId(), o.ordenSuministro(), quien))) {
            throw new ConflictoException("Alguien más cambió la decisión de esta orden. Vuelve a consultar.");
        }
        repository.insertarDecision(o, decision, fecha, esperarHasta, tipoCancelacion, pena, comentario, quien,
                anterior.map(SeguimientoRepository.DecisionVigente::primeraDecision).orElse(fecha),
                anterior.map(SeguimientoRepository.DecisionVigente::expedienteId).orElse(null));
    }

    /**
     * Registra como canceladas (EXCEDIO_PRORROGA, «Excedió la prórroga de tiempo adicional») las órdenes cuya prórroga
     * terminó antes de hoy sin que llegaran completas; lo que llegue después ya no cuenta. La cancelación lleva la fecha
     * del día siguiente al fin de la prórroga y la registra la plataforma (sin usuario). Devuelve cuántas registró.
     */
    public int cancelarProrrogasExcedidas(LocalDate hoy) {
        int registradas = 0;
        for (OrdenSancion o : sanciones.prorrogasExcedidasSinRegistrar(hoy)) {
            String motivo = OrdenSancion.TEXTO_EXCEDIO_PRORROGA + " (se esperaba hasta el "
                    + o.esperarHasta().format(FECHA) + ")";
            try {
                transaccion.executeWithoutResult(estado -> reemplazarDecision(o, OrdenSancion.CANCELAR,
                        o.esperarHasta().plusDays(1), o.esperarHasta(), OrdenSancion.EXCEDIO_PRORROGA,
                        redondear(o.pena()), motivo, null));
                registradas++;
            } catch (ConflictoException e) {
                // Farmacia la decidió al mismo tiempo: se queda su decisión
            }
        }
        return registradas;
    }

    // ------------------------------------------------------------------ Avances

    public Expediente avanzar(long id, AvanceSancion avance, Solicitante solicitante) {
        if (avance == null) {
            throw new SolicitudInvalidaException("Faltan los datos del avance.");
        }
        Expediente actual = detalle(id);
        EtapaSancion etapa = EtapaSancion.desdeParametro(avance.etapa());
        EtapaSancion anterior = actual.etapa();
        boolean rm = solicitante.area() == AreaSancion.RECURSOS_MATERIALES;
        boolean rf = solicitante.area() == AreaSancion.RECURSOS_FINANCIEROS;
        if (rm && !etapa.deRecursosMateriales()) {
            throw new ConflictoException("Recursos Materiales registra los pasos " + EtapaSancion.PRIMER_PASO_RM
                    + " a 5; los pasos 1 y 2 los registra Farmacia y el pago, Recursos Financieros.");
        }
        if (rm && anterior.paso() < EtapaSancion.ENVIADO_RM.paso()) {
            throw new ConflictoException("Farmacia todavía no envía este oficio a Recursos Materiales.");
        }
        if (rf && !etapa.deRecursosFinancieros()) {
            throw new ConflictoException("Recursos Financieros solo registra el pago (paso " + EtapaSancion.ULTIMO_PASO
                    + "): si el proveedor pagó o no.");
        }
        if (rf && anterior.paso() < EtapaSancion.NOTIFICADA.paso()) {
            throw new ConflictoException("Recursos Materiales todavía no notifica al proveedor.");
        }
        // De obligación pendiente a pagada es un paso nuevo (el proveedor pagó después), no una corrección
        boolean pagoPosterior = anterior == EtapaSancion.NO_PAGADA && etapa == EtapaSancion.PAGADA;
        boolean correccion = etapa.paso() == anterior.paso() && !pagoPosterior;
        if (!correccion && !pagoPosterior && etapa.paso() != anterior.paso() + 1) {
            throw new ConflictoException("El expediente va en \"" + anterior.etiqueta() + "\": la siguiente etapa es "
                    + siguientes(anterior) + ".");
        }
        LocalDate fecha = fechaPasada(avance.fecha(), "la fecha");
        boolean confirmado = Boolean.TRUE.equals(avance.confirmado());
        if (etapa.pideConfirmacion() && !confirmado) {
            throw new SolicitudInvalidaException("Marca la casilla para confirmar que la información es correcta.");
        }
        Registro registro = registro(solicitante, avance.nombre(), avance.oficina(), confirmado);
        String comentario = opcional(avance.comentario(), 1000);
        long quien = solicitante.usuarioId();

        String detalle;
        Runnable actualizar;
        switch (etapa) {
            case OFICIO_EMITIDO -> {
                String oficio = texto(avance.oficio(), 60, "el número de oficio");
                detalle = "Farmacia emitió el oficio " + oficio;
                actualizar = () -> exigir(repository.actualizarEmision(id, anterior, oficio, fecha, quien));
            }
            case ENVIADO_RM -> {
                noAntesDe(fecha, actual.fechaOficioFarmacia(), "del oficio de Farmacia");
                String reportadoA = texto(avance.reportadoA(), 150, "a quién se envió");
                MedioReporte medio = MedioReporte.desdeParametro(avance.medio());
                String correo = correoDelMedio(medio, avance.correo());
                detalle = detalleEnvio(actual.oficioFarmacia(), reportadoA, medio, correo);
                actualizar = () -> exigir(repository.actualizarEnvio(id, anterior, fecha, reportadoA, medio, correo,
                        quien));
            }
            case RECIBIDO_RM -> {
                noAntesDe(fecha, actual.fechaReporte(), "del envío a Recursos Materiales");
                detalle = "Recursos Materiales recibió el oficio " + actual.oficioFarmacia()
                        + " y confirmó que la información es correcta";
                actualizar = () -> exigir(repository.actualizarRecepcion(id, anterior, fecha, quien));
            }
            case OFICIO_RM -> {
                noAntesDe(fecha, actual.fechaRecepcionRm(), "de la recepción en Recursos Materiales");
                String oficio = texto(avance.oficio(), 60, "el número de oficio de Recursos Materiales");
                BigDecimal monto = monto(avance.montoFinal(), "el monto final de la sanción");
                detalle = "Recursos Materiales elaboró su oficio " + oficio + " por " + dinero(monto);
                actualizar = () -> exigir(repository.actualizarOficioRm(id, anterior, oficio, fecha, monto, quien));
            }
            case NOTIFICADA -> {
                noAntesDe(fecha, actual.fechaOficioRm(), "del oficio de Recursos Materiales");
                boolean deposito = Boolean.TRUE.equals(avance.datosDeposito());
                detalle = "Recursos Materiales hizo llegar su oficio " + (actual.oficioRm() == null ? ""
                        : actual.oficioRm() + " ") + "al proveedor"
                        + (deposito ? " con los datos para el depósito" : " (sin confirmar el envío de datos de depósito)");
                actualizar = () -> exigir(repository.actualizarNotificacion(id, anterior, fecha, deposito, quien));
            }
            case PAGADA -> {
                noAntesDe(fecha, actual.fechaNotificacion(), "de la notificación al proveedor");
                Pago pago = pago(avance);
                detalle = "El proveedor pagó " + dinero(pago.monto()) + " · " + (pago.forma() == FormaPago.DEPOSITO
                        ? "depósito a la cuenta " + pago.cuenta() + " (" + pago.banco() + ")"
                        : "descontado de la factura " + pago.factura()) + " · referencia " + pago.referencia();
                actualizar = () -> exigir(repository.actualizarResolucion(id, anterior, etapa, fecha, pago, null,
                        quien));
            }
            case NO_PAGADA -> {
                noAntesDe(fecha, actual.fechaNotificacion(), "de la notificación al proveedor");
                String motivo = texto(avance.motivo(), 500, "el motivo por el que no ha pagado");
                detalle = "El proveedor no ha pagado: queda como obligación pendiente. " + motivo;
                actualizar = () -> exigir(repository.actualizarResolucion(id, anterior, etapa, fecha, null, motivo,
                        quien));
            }
            default -> throw new IllegalStateException("Etapa sin manejar: " + etapa);
        }
        String textoDetalle = detalle;
        transaccion.executeWithoutResult(estado -> {
            actualizar.run();
            repository.registrarEvento(id, etapa, fecha, textoDetalle, comentario, correccion, registro);
        });
        return detalle(id);
    }

    private static Pago pago(AvanceSancion avance) {
        FormaPago forma = FormaPago.desdeParametro(avance.formaPago());
        BigDecimal monto = monto(avance.montoPagado(), "el monto que pagó el proveedor");
        String referencia = texto(avance.referencia(), 100, "la referencia del pago");
        if (forma == FormaPago.DEPOSITO) {
            return new Pago(forma, monto, referencia, texto(avance.cuenta(), 50, "la cuenta de depósito"),
                    texto(avance.banco(), 100, "el banco receptor"), null);
        }
        return new Pago(forma, monto, referencia, null, null,
                texto(avance.factura(), 50, "el número de la factura de la que se descontó"));
    }

    /**
     * Nombre: el que escribió o, si viene vacío, el del usuario de la sesión. Oficina obligatoria para Recursos Materiales
     * y Recursos Financieros (en Farmacia, "Farmacia" si viene vacía).
     */
    private static Registro registro(Solicitante solicitante, String nombre, String oficina, boolean confirmado) {
        String quien = texto(nombre == null || nombre.isBlank() ? solicitante.nombre() : nombre, 150, "tu nombre");
        String area = solicitante.area() != AreaSancion.FARMACIA
                ? texto(oficina, 150, "tu oficina o departamento")
                : Optional.ofNullable(opcional(oficina, 150)).orElse(AreaSancion.FARMACIA.etiqueta());
        return new Registro(solicitante, quien, area, confirmado);
    }

    // ------------------------------------------------------------------ Validación y textos

    private static String siguientes(EtapaSancion actual) {
        return switch (actual) {
            case OFICIO_EMITIDO -> "\"Enviado a RM\"";
            case ENVIADO_RM -> "\"Recibido por RM\"";
            case RECIBIDO_RM -> "\"Oficio de RM elaborado\"";
            case OFICIO_RM -> "\"Notificada al proveedor\"";
            case NOTIFICADA -> "\"Pagada\" u \"Obligación pendiente\"";
            case NO_PAGADA -> "\"Pagada\", cuando el proveedor pague";
            case PAGADA -> "ninguna: el expediente ya está cerrado (solo se puede corregir el pago)";
        };
    }

    private static void exigir(boolean actualizado) {
        if (!actualizado) {
            throw new ConflictoException("Alguien más actualizó este expediente. Vuelve a abrirlo e intenta de nuevo.");
        }
    }

    private static String detalleEnvio(String oficio, String reportadoA, MedioReporte medio, String correo) {
        return "Oficio " + oficio + " enviado a " + reportadoA
                + (medio == MedioReporte.CORREO ? " por correo (" + correo + ")" : " en físico");
    }

    private static String correoDelMedio(MedioReporte medio, String correo) {
        if (medio != MedioReporte.CORREO) {
            return null;
        }
        String limpio = correo == null ? "" : correo.trim().toLowerCase(Locale.ROOT);
        if (limpio.length() > 254 || !FORMATO_CORREO.matcher(limpio).matches()) {
            throw new SolicitudInvalidaException("Escribe el correo al que se envió el oficio.");
        }
        return limpio;
    }

    private static String texto(String valor, int maximo, String campo) {
        String limpio = valor == null ? "" : valor.trim().replaceAll("\\s+", " ");
        if (limpio.isEmpty()) {
            throw new SolicitudInvalidaException("Escribe " + campo + ".");
        }
        if (limpio.length() > maximo) {
            throw new SolicitudInvalidaException("El campo \"" + campo + "\" no puede pasar de " + maximo + " caracteres.");
        }
        return limpio;
    }

    private static String opcional(String valor, int maximo) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        String limpio = valor.trim();
        if (limpio.length() > maximo) {
            throw new SolicitudInvalidaException("El texto no puede pasar de " + maximo + " caracteres.");
        }
        return limpio;
    }

    private static LocalDate fechaPasada(LocalDate fecha, String campo) {
        if (fecha == null) {
            throw new SolicitudInvalidaException("Indica " + campo + ".");
        }
        if (fecha.isAfter(LocalDate.now())) {
            throw new SolicitudInvalidaException("La fecha no puede ser futura.");
        }
        return fecha;
    }

    private static void noAntesDe(LocalDate fecha, LocalDate anterior, String etapa) {
        if (anterior != null && fecha.isBefore(anterior)) {
            throw new SolicitudInvalidaException("La fecha no puede ser anterior a la " + etapa + " ("
                    + anterior.format(FECHA) + ").");
        }
    }

    private static BigDecimal monto(BigDecimal valor, String campo) {
        if (valor == null || valor.signum() < 0) {
            throw new SolicitudInvalidaException("Indica " + campo + " (0 o más).");
        }
        return redondear(valor);
    }

    private static BigDecimal redondear(BigDecimal valor) {
        return (valor == null ? BigDecimal.ZERO : valor).setScale(2, RoundingMode.HALF_UP);
    }

    private static String dinero(BigDecimal valor) {
        DecimalFormat formato = new DecimalFormat("$#,##0.00", DecimalFormatSymbols.getInstance(Locale.US));
        return formato.format(valor == null ? BigDecimal.ZERO : valor);
    }

}
