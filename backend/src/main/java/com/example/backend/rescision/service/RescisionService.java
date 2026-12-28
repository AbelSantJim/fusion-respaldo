package com.example.backend.rescision.service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import com.example.backend.sanciones.excepcion.ConflictoException;
import com.example.backend.sanciones.excepcion.RecursoNoEncontradoException;
import com.example.backend.sanciones.excepcion.SolicitudInvalidaException;
import com.example.backend.seguimiento.model.Pagina;
import com.example.backend.rescision.model.AreaRescision;
import com.example.backend.rescision.model.AvanceRescision;
import com.example.backend.rescision.model.CancelacionRescision;
import com.example.backend.rescision.model.ContratoFaltas;
import com.example.backend.rescision.model.EstatusRescision;
import com.example.backend.rescision.model.EtapaRescision;
import com.example.backend.rescision.model.EventoRescision;
import com.example.backend.rescision.model.EvidenciaContrato;
import com.example.backend.rescision.model.NuevaRescision;
import com.example.backend.rescision.model.OrdenFalta;
import com.example.backend.rescision.model.PasoRescision;
import com.example.backend.rescision.model.Rescision;
import com.example.backend.rescision.model.RescisionResumen;
import com.example.backend.rescision.repository.RescisionRepository;
import com.example.backend.rescision.repository.RescisionRepository.Contrato;
import com.example.backend.rescision.repository.RescisionRepository.FilaContrato;
import com.example.backend.rescision.repository.RescisionRepository.FilaRescision;
import com.example.backend.rescision.repository.RescisionRepository.Registro;

/**
 * Rescisión de contratos (17/12/2026). La plataforma acumula las faltas de cada contrato (órdenes de suministro que
 * llegaron tarde o sin recepción confirmada) y avisa cuando llegan a rescision.faltas_aviso (3), pero la rescisión la
 * inicia el personal a mano, con el flujo de contrato formalizado (hasta Jurídico IMSS-Bienestar) o no formalizado
 * (hasta Contraloría). Cada área registra solo sus pasos: Farmacia en Rescisión de contratos, Recursos Materiales y
 * Jurídico en sus pantallas.
 */
@Service
public class RescisionService {

    private static final int MAXIMO_PAGINA = 100;
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final RescisionRepository repository;
    private final TransactionTemplate transaccion;

    public RescisionService(RescisionRepository repository, TransactionTemplate transaccion) {
        this.repository = repository;
        this.transaccion = transaccion;
    }

    public int faltasAviso() {
        return repository.faltasAviso();
    }

    // ------------------------------------------------------------------ Contratos y evidencia

    /** Contratos con faltas, sanciones o rescisión; los de más faltas primero. */
    public Pagina<ContratoFaltas> contratos(String contrato, String proveedor, int pagina, int tamanio) {
        validarPagina(pagina, tamanio);
        int aviso = repository.faltasAviso();
        long[] total = {0};
        List<ContratoFaltas> filas = repository.contratos(limpio(contrato), limpio(proveedor), 0, false, pagina * tamanio,
                tamanio, total).stream().map(f -> contratoFaltas(f, aviso)).toList();
        return Pagina.de(filas, pagina, tamanio, filas.isEmpty() ? 0 : total[0]);
    }

    /**
     * Correo «Contratos y sus rescisiones»: contratos con rescision.faltas_aviso faltas o más, contando solo las órdenes
     * cuya sanción ya se emitió (aunque otras la ameriten). Los conteos de cada fila son de esas órdenes.
     */
    public List<ContratoFaltas> queAmeritan() {
        int aviso = repository.faltasAviso();
        return repository.contratos(null, null, aviso, true, 0, 0, new long[1]).stream()
                .map(f -> contratoFaltas(f, aviso)).toList();
    }

    /** clave = empresa|proveedor|número (ContratoFaltas.contratoClave). */
    public EvidenciaContrato evidencia(String clave) {
        Contrato contrato = contratoDe(clave);
        FilaContrato fila = repository.contrato(contrato).orElseThrow(() ->
                new RecursoNoEncontradoException("No existe el contrato " + contrato.numero() + "."));
        return new EvidenciaContrato(contratoFaltas(fila, repository.faltasAviso()), repository.faltas(contrato),
                repository.sanciones(contrato));
    }

    private static ContratoFaltas contratoFaltas(FilaContrato f, int aviso) {
        int faltas = f.ordenesTarde() + f.ordenesSinRecepcion();
        String estado = f.rescisionId() == null ? "SIN_RESCISION" : f.rescisionEstatus();
        String folio = f.rescisionId() == null ? null : RescisionRepository.folio(f.rescisionId(), f.rescisionCreada());
        return new ContratoFaltas(f.contrato().clave(), f.contrato().numero(), f.proveedorNombre(), f.ordenesTarde(), f.ordenesSinRecepcion(), faltas,
                f.sanciones(), f.sancionesPagadas(), faltas >= aviso, estado, f.rescisionId(), folio);
    }

    // ------------------------------------------------------------------ Rescisiones

    /** Farmacia: activas = en proceso; si no, todas (también rescindidas y canceladas). */
    public Pagina<RescisionResumen> rescisiones(boolean activas, String contrato, String proveedor, int pagina,
                                                int tamanio) {
        validarPagina(pagina, tamanio);
        long[] total = {0};
        List<RescisionResumen> filas = repository.rescisiones(
                        activas ? List.of(EstatusRescision.EN_PROCESO) : List.of(), List.of(), false,
                        limpio(contrato), limpio(proveedor), null, pagina * tamanio, tamanio, total)
                .stream().map(RescisionService::resumen).toList();
        return Pagina.de(filas, pagina, tamanio, filas.isEmpty() ? 0 : total[0]);
    }

    /**
     * Recursos Materiales y Jurídico: solo las rescisiones que ya les llegaron (RM desde «Enviado a RM»; Jurídico, las
     * formalizadas desde «Enviado a Jurídico»). concluidas = false: en proceso; true: rescindidas o canceladas. Sin
     * paginar las en proceso (son pocas a la vez).
     */
    public Pagina<RescisionResumen> rescisionesDe(AreaRescision area, boolean concluidas, String busqueda, int pagina,
                                                  int tamanio) {
        validarPagina(pagina, tamanio);
        long[] total = {0};
        List<EstatusRescision> estatus = concluidas
                ? List.of(EstatusRescision.RESCINDIDO, EstatusRescision.CANCELADA)
                : List.of(EstatusRescision.EN_PROCESO);
        List<RescisionResumen> filas = repository.rescisiones(estatus, etapasVisibles(area),
                        area == AreaRescision.JURIDICO, null, null, limpio(busqueda),
                        concluidas ? pagina * tamanio : 0, concluidas ? tamanio : 0, total)
                .stream().map(RescisionService::resumen).toList();
        return concluidas ? Pagina.de(filas, pagina, tamanio, filas.isEmpty() ? 0 : total[0])
                : Pagina.de(filas, 0, Math.max(filas.size(), 1), filas.size());
    }

    public Rescision detalle(long id) {
        FilaRescision fila = fila(id);
        List<EventoRescision> eventos = repository.eventos(id);
        return new Rescision(resumen(fila), fila.motivo(), fila.fechaConclusion(), fila.canceladaEn(),
                fila.motivoCancelacion(), fila.tardeAlIniciar(), fila.sinRecepcionAlIniciar(),
                fila.sancionesAlIniciar(), pasos(fila, eventos), eventos, repository.faltasCongeladas(id));
    }

    /** El detalle, solo si ya le llegó a esa área (RM y Jurídico no ven las demás). */
    public Rescision detalleDe(AreaRescision area, long id) {
        FilaRescision fila = fila(id);
        if (!etapasVisibles(area).contains(fila.etapa())) {
            throw new RecursoNoEncontradoException("La rescisión " + id + " todavía no llega a " + area.etiqueta() + ".");
        }
        return detalle(id);
    }

    /** Farmacia inicia la rescisión de un contrato (botón «Rescindir contrato»). Congela las faltas de ese día. */
    public Rescision iniciar(NuevaRescision nueva, String usuario) {
        if (nueva == null || nueva.contratoClave() == null || nueva.contratoClave().isBlank()) {
            throw new SolicitudInvalidaException("Elige el contrato que se va a rescindir.");
        }
        if (nueva.formalizado() == null) {
            throw new SolicitudInvalidaException("Indica si el contrato está formalizado (firmado) o no.");
        }
        Contrato contratoId = contratoDe(nueva.contratoClave());
        if (repository.contrato(contratoId).isEmpty()) {
            throw new RecursoNoEncontradoException("No existe el contrato " + contratoId.numero() + ".");
        }
        Optional<Long> vigente = repository.vigenteDelContrato(contratoId);
        if (vigente.isPresent()) {
            throw new ConflictoException("Este contrato ya tiene la rescisión " + folioDe(vigente.get())
                    + " en curso o concluida. Cancélala antes de iniciar otra.");
        }
        LocalDate fecha = nueva.fecha() == null ? LocalDate.now() : fechaPasada(nueva.fecha());
        String nombre = texto(nueva.nombre(), 150, "tu nombre");
        String oficina = Optional.ofNullable(opcional(nueva.oficina(), 150)).orElse(AreaRescision.FARMACIA.etiqueta());
        String motivo = opcional(nueva.motivo(), 1000);
        boolean formalizado = nueva.formalizado();
        long quien = usuario(usuario);

        List<OrdenFalta> faltas = repository.faltas(contratoId);
        int tarde = (int) faltas.stream().filter(o -> "TARDE".equals(o.tipo())).count();
        int sinRecepcion = faltas.size() - tarde;
        int sanciones = repository.sanciones(contratoId).size();
        String detalle = "Farmacia inició la rescisión (contrato " + (formalizado ? "formalizado" : "no formalizado")
                + ") con " + faltas.size() + (faltas.size() == 1 ? " falta" : " faltas") + ": " + tarde
                + " tarde, " + sinRecepcion + " sin recepción; " + sanciones
                + (sanciones == 1 ? " sanción" : " sanciones");
        long id;
        try {
            id = transaccion.execute(estado -> {
                long nuevo = repository.crear(contratoId, formalizado, fecha, motivo, tarde, sinRecepcion, sanciones,
                        quien);
                repository.congelarFaltas(nuevo, faltas);
                repository.registrarEvento(nuevo, EtapaRescision.INICIADA, fecha, detalle, null, null, motivo, false,
                        new Registro(AreaRescision.FARMACIA, nombre, oficina, true, quien));
                return nuevo;
            });
        } catch (DuplicateKeyException ex) {
            throw new ConflictoException("Alguien más acaba de iniciar la rescisión de este contrato.");
        }
        return detalle(id);
    }

    /**
     * Registra el siguiente paso (o corrige el actual). Cada área solo registra sus pasos; RM y Jurídico confirman con la
     * casilla. Al registrar el último paso del flujo el contrato queda rescindido.
     */
    public Rescision avanzar(long id, AvanceRescision avance, AreaRescision area, String usuario) {
        if (avance == null) {
            throw new SolicitudInvalidaException("Faltan los datos del paso.");
        }
        FilaRescision fila = fila(id);
        if (area != AreaRescision.FARMACIA && !etapasVisibles(area).contains(fila.etapa())) {
            throw new RecursoNoEncontradoException("La rescisión " + id + " todavía no llega a " + area.etiqueta() + ".");
        }
        if (fila.estatus() == EstatusRescision.CANCELADA) {
            throw new ConflictoException("Esta rescisión se canceló: ya no se registran pasos.");
        }
        EtapaRescision etapa = EtapaRescision.desdeParametro(avance.etapa());
        List<EtapaRescision> flujo = EtapaRescision.flujo(fila.formalizado());
        int indice = flujo.indexOf(etapa);
        int actual = flujo.indexOf(fila.etapa());
        if (indice <= 0) {
            throw new SolicitudInvalidaException("\"" + etapa.etiqueta() + "\" no es un paso del flujo de este contrato ("
                    + (fila.formalizado() ? "formalizado" : "no formalizado") + ").");
        }
        if (etapa.area() != area) {
            throw new ConflictoException("El paso \"" + etapa.etiqueta() + "\" lo registra " + etapa.area().etiqueta()
                    + ".");
        }
        boolean correccion = indice == actual;
        if (!correccion && indice != actual + 1) {
            throw new ConflictoException("La rescisión va en \"" + fila.etapa().etiqueta() + "\": el siguiente paso es "
                    + (actual + 1 < flujo.size() ? "\"" + flujo.get(actual + 1).etiqueta() + "\"" : "ninguno") + ".");
        }
        if (fila.estatus() == EstatusRescision.RESCINDIDO && !correccion) {
            throw new ConflictoException("La rescisión ya concluyó: solo se puede corregir el último paso.");
        }
        LocalDate fecha = fechaPasada(avance.fecha());
        if (fecha.isBefore(fila.fechaInicio())) {
            throw new SolicitudInvalidaException("La fecha no puede ser anterior al inicio de la rescisión ("
                    + fila.fechaInicio().format(FECHA) + ").");
        }
        boolean confirmado = Boolean.TRUE.equals(avance.confirmado());
        if (area != AreaRescision.FARMACIA && !confirmado) {
            throw new SolicitudInvalidaException("Marca la casilla para confirmar que la información es correcta.");
        }
        String nombre = texto(avance.nombre(), 150, "tu nombre");
        String oficina = area == AreaRescision.FARMACIA
                ? Optional.ofNullable(opcional(avance.oficina(), 150)).orElse(area.etiqueta())
                : texto(avance.oficina(), 150, "tu oficina o departamento");
        String documento = etapa.pideDocumento() ? texto(avance.documento(), 100, "el número del documento") : null;
        String destinatario = etapa.pideDestinatario()
                ? texto(avance.destinatario(), 150, "a quién se le hizo llegar") : null;
        String comentario = opcional(avance.comentario(), 1000);
        String detalle = etapa.descripcion() + (documento == null ? "" : " (núm. " + documento + ")")
                + (destinatario == null ? "" : ": se entregó a " + destinatario);
        boolean concluye = indice == flujo.size() - 1;
        long quien = usuario(usuario);

        transaccion.executeWithoutResult(estado -> {
            if (!repository.avanzar(id, fila.etapa(), etapa, concluye, fecha, quien)) {
                throw new ConflictoException("Alguien más actualizó esta rescisión. Vuelve a abrirla e intenta de nuevo.");
            }
            repository.registrarEvento(id, etapa, fecha, detalle, documento, destinatario, comentario, correccion,
                    new Registro(area, nombre, oficina, confirmado, quien));
        });
        return detalle(id);
    }

    /** Farmacia cancela una rescisión en proceso. Se conserva todo su historial y el contrato queda libre. */
    public Rescision cancelar(long id, CancelacionRescision cancelacion, String usuario) {
        if (cancelacion == null) {
            throw new SolicitudInvalidaException("Faltan los datos de la cancelación.");
        }
        FilaRescision fila = fila(id);
        if (fila.estatus() != EstatusRescision.EN_PROCESO) {
            throw new ConflictoException("Solo se puede cancelar una rescisión en proceso.");
        }
        String nombre = texto(cancelacion.nombre(), 150, "tu nombre");
        String oficina = Optional.ofNullable(opcional(cancelacion.oficina(), 150))
                .orElse(AreaRescision.FARMACIA.etiqueta());
        String motivo = texto(cancelacion.motivo(), 1000, "el motivo de la cancelación");
        long quien = usuario(usuario);
        transaccion.executeWithoutResult(estado -> {
            if (!repository.cancelar(id, motivo, quien)) {
                throw new ConflictoException("Alguien más actualizó esta rescisión. Vuelve a abrirla e intenta de nuevo.");
            }
            repository.registrarEvento(id, EtapaRescision.CANCELADA, LocalDate.now(),
                    "Farmacia canceló la rescisión en el paso \"" + fila.etapa().etiqueta() + "\"", null, null, motivo,
                    false, new Registro(AreaRescision.FARMACIA, nombre, oficina, true, quien));
        });
        return detalle(id);
    }

    // ------------------------------------------------------------------ Armado

    private FilaRescision fila(long id) {
        return repository.rescision(id).orElseThrow(() ->
                new RecursoNoEncontradoException("No existe la rescisión " + id + "."));
    }

    private String folioDe(long id) {
        return repository.rescision(id).map(f -> RescisionRepository.folio(f.id(), f.creadoEn())).orElse("#" + id);
    }

    private static RescisionResumen resumen(FilaRescision f) {
        List<EtapaRescision> flujo = EtapaRescision.flujo(f.formalizado());
        int actual = flujo.indexOf(f.etapa());
        EtapaRescision siguiente = f.estatus() == EstatusRescision.EN_PROCESO && actual + 1 < flujo.size()
                ? flujo.get(actual + 1) : null;
        return new RescisionResumen(f.id(), RescisionRepository.folio(f.id(), f.creadoEn()), f.contrato().clave(),
                f.contrato().numero(), f.proveedorNombre(), f.formalizado(), f.estatus(), f.etapa(), f.etapa().etiqueta(), siguiente,
                siguiente == null ? null : siguiente.etiqueta(), siguiente == null ? null : siguiente.area(),
                actual + 1, flujo.size(), f.fechaInicio(), f.ultimoRegistro(), f.ordenesTarde(),
                f.ordenesSinRecepcion(), f.ordenesTarde() + f.ordenesSinRecepcion(), f.sanciones(),
                f.sancionesPagadas());
    }

    /** Los pasos del flujo con su estado: HECHO, ACTUAL (el que sigue) o PENDIENTE; fecha = la última registrada. */
    private static List<PasoRescision> pasos(FilaRescision f, List<EventoRescision> eventos) {
        List<EtapaRescision> flujo = EtapaRescision.flujo(f.formalizado());
        int actual = flujo.indexOf(f.etapa());
        List<PasoRescision> pasos = new ArrayList<>();
        for (int i = 0; i < flujo.size(); i++) {
            EtapaRescision e = flujo.get(i);
            String estado = i <= actual ? "HECHO"
                    : (i == actual + 1 && f.estatus() == EstatusRescision.EN_PROCESO ? "ACTUAL" : "PENDIENTE");
            LocalDate fecha = null;
            for (EventoRescision ev : eventos) {
                if (ev.etapa() == e) {
                    fecha = ev.fecha();
                }
            }
            pasos.add(new PasoRescision(i + 1, e, e.etiqueta(), e.descripcion(), e.area(), e.area().etiqueta(),
                    e.pideDocumento(), e.pideDestinatario(), estado, fecha));
        }
        return pasos;
    }

    /**
     * Etapas en que la rescisión ya le llegó al área: RM, desde «Enviado a RM» (ambos flujos); Jurídico, desde «Enviado
     * a Jurídico»; Farmacia, todas.
     */
    private static List<EtapaRescision> etapasVisibles(AreaRescision area) {
        EtapaRescision desde = switch (area) {
            case FARMACIA -> EtapaRescision.INICIADA;
            case RECURSOS_MATERIALES -> EtapaRescision.ENVIADO_RM;
            case JURIDICO -> EtapaRescision.ENVIADO_JURIDICO;
        };
        List<EtapaRescision> visibles = new ArrayList<>();
        for (boolean formalizado : new boolean[] {false, true}) {
            List<EtapaRescision> flujo = EtapaRescision.flujo(formalizado);
            int inicio = flujo.indexOf(desde);
            if (inicio >= 0) {
                flujo.subList(inicio, flujo.size()).stream().filter(e -> !visibles.contains(e)).forEach(visibles::add);
            }
        }
        return visibles;
    }

    // ------------------------------------------------------------------ Validación

    private static void validarPagina(int pagina, int tamanio) {
        if (pagina < 0) {
            throw new SolicitudInvalidaException("La página debe ser 0 o mayor.");
        }
        if (tamanio < 1 || tamanio > MAXIMO_PAGINA) {
            throw new SolicitudInvalidaException("El tamaño de página debe estar entre 1 y " + MAXIMO_PAGINA + ".");
        }
    }

    private static String limpio(String texto) {
        return texto == null || texto.isBlank() ? null : texto.trim();
    }

    /** id del usuario de SICOMED de la sesión; 403 si no existe. */
    private long usuario(String nombreUsuario) {
        return repository.usuario(nombreUsuario == null ? "" : nombreUsuario.trim())
                .map(u -> (Long) u[0])
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Usuario no válido"));
    }

    /** empresa|proveedor|número → contrato. El número puede traer «|»: se parte solo en los dos primeros. */
    private static Contrato contratoDe(String clave) {
        String[] partes = clave == null ? new String[0] : clave.split("\\|", 3);
        if (partes.length != 3 || partes[0].isBlank() || partes[1].isBlank() || partes[2].isBlank()) {
            throw new SolicitudInvalidaException("La clave del contrato no es válida.");
        }
        return new Contrato(partes[0].trim(), partes[1].trim(), partes[2].trim());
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

    private static LocalDate fechaPasada(LocalDate fecha) {
        if (fecha == null) {
            throw new SolicitudInvalidaException("Indica la fecha.");
        }
        if (fecha.isAfter(LocalDate.now())) {
            throw new SolicitudInvalidaException("La fecha no puede ser futura.");
        }
        return fecha;
    }
}
