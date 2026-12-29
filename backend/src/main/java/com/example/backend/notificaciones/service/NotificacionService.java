package com.example.backend.notificaciones.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.example.backend.contratos.service.ServicioCondicionesSancion;
import com.example.backend.contratos.service.ServicioConsumoContratos;
import com.example.backend.contratos.service.ServicioConsumoContratos.ResumenContrato;
import com.example.backend.notificaciones.model.CategoriaNotificacion;
import com.example.backend.notificaciones.model.Notificaciones.Categoria;
import com.example.backend.notificaciones.model.Notificaciones.Configuracion;
import com.example.backend.notificaciones.model.Notificaciones.Destinatario;
import com.example.backend.notificaciones.model.Notificaciones.EnvioNotificacion;
import com.example.backend.notificaciones.model.Notificaciones.ResultadoEnvio;
import com.example.backend.notificaciones.model.Notificaciones.UsuarioNotificaciones;
import com.example.backend.notificaciones.repository.NotificacionRepository;
import com.example.backend.rescision.model.ContratoFaltas;
import com.example.backend.rescision.service.RescisionService;
import com.example.backend.sanciones.excepcion.ConflictoException;
import com.example.backend.sanciones.excepcion.RecursoNoEncontradoException;
import com.example.backend.sanciones.excepcion.SolicitudInvalidaException;
import com.example.backend.sanciones.model.OrdenSancion;
import com.example.backend.sanciones.model.SancionVigente;
import com.example.backend.sanciones.service.CalculadoraSanciones;
import com.example.backend.sanciones.service.ServicioSanciones;
import com.example.backend.seguimiento.model.EtapaSancion;
import com.example.backend.seguimiento.model.ExpedienteResumen;
import com.example.backend.seguimiento.model.Pagina;
import com.example.backend.seguimiento.service.SeguimientoService;

/**
 * Pantalla Correos (qué correos recibe cada usuario de SICOMED) y el envío de cada correo. Mismo comportamiento que
 * NotificacionService de SIGEPA: Sanciones es un resumen DIARIO con las órdenes atrasadas o sin atender y los oficios
 * por emitir; Consumo de contratos y Contratos y sus rescisiones son SEMANALES. El programado sale una sola vez por
 * usuario y periodo (los que fallan se reintentan en la siguiente corrida); el de PRUEBA se manda a mano y no cuenta.
 * Diferencia con SIGEPA: los destinatarios son los usuarios activos de SICOMED, con el correo de su cuenta.
 */
@Service
public class NotificacionService {

    private static final Logger log = LoggerFactory.getLogger(NotificacionService.class);
    private static final int MAXIMO_BITACORA = 100;

    private final NotificacionRepository repository;
    private final ServicioSanciones sanciones;
    private final SeguimientoService seguimiento;
    private final ServicioConsumoContratos consumo;
    private final RescisionService rescisiones;
    private final CorreoService correo;
    private final TransactionTemplate transaccion;
    private final String urlPlataforma;
    private final int diasRecientes;
    private final int umbralConsumo;
    private final boolean programados;
    private final Map<CategoriaNotificacion, AtomicBoolean> enviando = new EnumMap<>(CategoriaNotificacion.class);

    public NotificacionService(NotificacionRepository repository, ServicioSanciones sanciones,
                               SeguimientoService seguimiento, ServicioConsumoContratos consumo,
                               RescisionService rescisiones, CorreoService correo, TransactionTemplate transaccion,
                               @Value("${notificaciones.url-plataforma:}") String urlPlataforma,
                               @Value("${notificaciones.sanciones.dias:7}") int diasRecientes,
                               @Value("${notificaciones.consumo.porcentaje:40}") int umbralConsumo,
                               @Value("${notificaciones.habilitada:false}") boolean programados) {
        if (diasRecientes < 1) {
            throw new IllegalArgumentException("notificaciones.sanciones.dias debe ser al menos 1");
        }
        if (umbralConsumo < 1 || umbralConsumo > 100) {
            throw new IllegalArgumentException("notificaciones.consumo.porcentaje debe estar entre 1 y 100");
        }
        this.repository = repository;
        this.sanciones = sanciones;
        this.seguimiento = seguimiento;
        this.consumo = consumo;
        this.rescisiones = rescisiones;
        this.correo = correo;
        this.transaccion = transaccion;
        this.urlPlataforma = urlPlataforma;
        this.diasRecientes = diasRecientes;
        this.umbralConsumo = umbralConsumo;
        this.programados = programados;
        for (CategoriaNotificacion c : CategoriaNotificacion.values()) {
            enviando.put(c, new AtomicBoolean(false));
        }
    }

    public Configuracion configuracion() {
        List<Categoria> categorias = Arrays.stream(CategoriaNotificacion.values())
                .map(c -> new Categoria(c.name(), c.etiqueta(), c.descripcion())).toList();
        return new Configuracion(categorias, correo.configurado(), programados, umbralConsumo, rescisiones.faltasAviso());
    }

    /** true si hoy se manda el de sanciones: no sale en sábado, domingo ni en los días de dia_inhabil. */
    public boolean esDiaHabil(LocalDate dia) {
        return CalculadoraSanciones.esHabil(dia, sanciones.diasInhabiles());
    }

    // ------------------------------------------------------------------ Panel

    /** Usuarios activos de SICOMED con los correos que reciben. */
    public List<UsuarioNotificaciones> usuarios() {
        Map<Long, List<CategoriaNotificacion>> suscripciones = repository.suscripciones();
        return repository.destinatarios().stream()
                .map(u -> fila(u, suscripciones.getOrDefault(u.id(), List.of())))
                .toList();
    }

    /** Deja al usuario con exactamente esas categorías (lista vacía = no recibe nada). */
    public UsuarioNotificaciones asignar(long usuarioId, List<String> codigos, String nombreUsuario) {
        Destinatario usuario = repository.destinatario(usuarioId).orElseThrow(() ->
                new RecursoNoEncontradoException("El usuario " + usuarioId + " no existe o está inactivo."));
        Set<CategoriaNotificacion> nuevas = categorias(codigos);
        long por = quien(nombreUsuario);
        Set<CategoriaNotificacion> actuales = EnumSet.noneOf(CategoriaNotificacion.class);
        actuales.addAll(repository.suscripciones().getOrDefault(usuarioId, List.of()));
        transaccion.executeWithoutResult(estado -> {
            actuales.stream().filter(c -> !nuevas.contains(c)).forEach(c -> repository.quitar(usuarioId, c, por));
            nuevas.stream().filter(c -> !actuales.contains(c)).forEach(c -> repository.agregar(usuarioId, c, por));
        });
        return fila(usuario, List.copyOf(nuevas));
    }

    private static UsuarioNotificaciones fila(Destinatario u, List<CategoriaNotificacion> categorias) {
        return new UsuarioNotificaciones(u.id(), u.nombre(), u.nombreUsuario(), u.correo(), u.rol(), categorias);
    }

    private static Set<CategoriaNotificacion> categorias(List<String> codigos) {
        Set<CategoriaNotificacion> resultado = EnumSet.noneOf(CategoriaNotificacion.class);
        for (String c : codigos == null ? List.<String>of() : codigos) {
            resultado.add(CategoriaNotificacion.desdeParametro(c));
        }
        return resultado;
    }

    /** id del usuario de la sesión. */
    private long quien(String nombreUsuario) {
        return repository.usuarioId(nombreUsuario).orElseThrow(() ->
                new SolicitudInvalidaException("El usuario de la sesión no existe."));
    }

    /** Una página de la bitácora (páginas desde 0). */
    public Pagina<EnvioNotificacion> envios(int pagina, int tamanio) {
        if (pagina < 0) {
            throw new SolicitudInvalidaException("La página debe ser 0 o mayor.");
        }
        if (tamanio < 1 || tamanio > MAXIMO_BITACORA) {
            throw new SolicitudInvalidaException("El tamaño de página debe estar entre 1 y " + MAXIMO_BITACORA + ".");
        }
        return Pagina.de(repository.envios(pagina * tamanio, tamanio), pagina, tamanio, repository.contarEnvios());
    }

    // ------------------------------------------------------------------ Envíos

    /** Lo que lleva el correo de una categoría: cuántos elementos, el asunto, el HTML según el nombre y el mensaje si no hay nada. */
    private record Contenido(int elementos, String asunto, Function<String, String> html, String vacio) {}

    private Contenido contenido(CategoriaNotificacion categoria, LocalDate hoy) {
        return switch (categoria) {
            case SANCIONES -> {
                List<OrdenSancion> ordenes = porAtender(hoy);
                List<OrdenSancion> atrasadas = ordenes.stream().filter(o -> o.dia() == o.diaDecision()).toList();
                List<OrdenSancion> sinAtender = ordenes.stream().filter(o -> o.dia() > o.diaDecision()).toList();
                List<SancionVigente> listos = listosParaOficio();
                // Las obligaciones pendientes acompañan al correo, pero por sí solas no lo mandan: no se repite a
                // diario mientras el proveedor no pague
                Pagina<ExpedienteResumen> obligaciones = seguimiento.listar(List.of(EtapaSancion.NO_PAGADA), null,
                        false, null, null, null, 0, CorreoSanciones.MAXIMO_LISTOS);
                yield new Contenido(ordenes.size() + listos.size(),
                        CorreoSanciones.asunto(hoy, atrasadas.size(), sinAtender.size(), listos.size()),
                        nombre -> CorreoSanciones.html(hoy, atrasadas, sinAtender, listos, obligaciones.contenido(),
                                obligaciones.totalElementos(), nombre, urlPlataforma),
                        "No hay órdenes atrasadas ni sin atender ni oficios por emitir: no se envió nada.");
            }
            case CONSUMO_CONTRATOS -> {
                int ejercicio = hoy.getYear();
                List<ResumenContrato> lista = bajoConsumo(ejercicio);
                yield new Contenido(lista.size(), CorreoConsumoContratos.asunto(ejercicio, umbralConsumo, lista.size()),
                        nombre -> CorreoConsumoContratos.html(hoy, ejercicio, umbralConsumo, lista, nombre, urlPlataforma),
                        "Ningún contrato de " + ejercicio + " está por debajo del " + umbralConsumo
                                + "% recibido: no se envió nada.");
            }
            case RESCISION_CONTRATOS -> {
                int aviso = rescisiones.faltasAviso();
                List<ContratoFaltas> lista = rescisiones.queAmeritan();
                yield new Contenido(lista.size(), CorreoRescisionContratos.asunto(lista.size(), aviso),
                        nombre -> CorreoRescisionContratos.html(hoy, aviso, lista, nombre, urlPlataforma),
                        "Ningún contrato tiene " + aviso + " faltas o más: no se envió nada.");
            }
        };
    }

    /** El correo de la categoría tal como saldría hoy (para verlo en el navegador sin enviarlo). */
    public String vistaPrevia(CategoriaNotificacion categoria) {
        return contenido(categoria, LocalDate.now()).html().apply(null);
    }

    /** Manda ahora el correo de la categoría a un usuario. Se registra como PRUEBA. */
    public ResultadoEnvio enviarPrueba(CategoriaNotificacion categoria, long usuarioId, String nombreUsuario) {
        Destinatario usuario = repository.destinatario(usuarioId).orElseThrow(() ->
                new RecursoNoEncontradoException("El usuario " + usuarioId + " no existe o está inactivo."));
        if (usuario.correo() == null || usuario.correo().isBlank()) {
            throw new ConflictoException("El usuario " + usuario.nombreUsuario() + " no tiene correo.");
        }
        if (!correo.configurado()) {
            throw new ConflictoException(CorreoService.SIN_SERVIDOR);
        }
        long por = quien(nombreUsuario);
        LocalDate hoy = LocalDate.now();
        Contenido contenido = contenido(categoria, hoy);
        String error = enviar(categoria, usuario, contenido);
        repository.registrar(categoria, "PRUEBA", usuario.id(), usuario.correo(), hoy, contenido.elementos(), error, por);
        return error == null
                ? new ResultadoEnvio(contenido.elementos(), 1, 0, 0, null)
                : new ResultadoEnvio(contenido.elementos(), 0, 1, 0, error);
    }

    /**
     * El envío programado de la categoría (o corrido a mano desde la pantalla): a los suscritos que aún no lo reciben en
     * ese día (sanciones) o semana (consumo y rescisiones). Si no hay nada que avisar no se manda.
     *
     * @param nombreUsuario null si lo corre el programador
     */
    public ResultadoEnvio enviarProgramado(CategoriaNotificacion categoria, String nombreUsuario) {
        Long por = nombreUsuario == null ? null : quien(nombreUsuario);
        return conCandado(categoria, () -> resumen(categoria, tipoProgramado(categoria), por));
    }

    /** A demanda: manda ahora el correo a todos los suscritos, aunque ya lo hayan recibido. Queda como PRUEBA. */
    public ResultadoEnvio enviarATodosAhora(CategoriaNotificacion categoria, String nombreUsuario) {
        long por = quien(nombreUsuario);
        return conCandado(categoria, () -> resumen(categoria, "PRUEBA", por));
    }

    private static String tipoProgramado(CategoriaNotificacion categoria) {
        return categoria == CategoriaNotificacion.SANCIONES ? "DIARIO" : "SEMANAL";
    }

    /** Un envío masivo a la vez por categoría. */
    private ResultadoEnvio conCandado(CategoriaNotificacion categoria, Supplier<ResultadoEnvio> envio) {
        AtomicBoolean candado = enviando.get(categoria);
        if (!candado.compareAndSet(false, true)) {
            throw new ConflictoException("Ya se está enviando el correo de " + categoria.etiqueta() + ".");
        }
        try {
            return envio.get();
        } finally {
            candado.set(false);
        }
    }

    private ResultadoEnvio resumen(CategoriaNotificacion categoria, String tipo, Long por) {
        if (!correo.configurado()) {
            return new ResultadoEnvio(0, 0, 0, 0, "No hay servidor de correo configurado.");
        }
        List<Long> suscritos = repository.suscritos(categoria);
        if (suscritos.isEmpty()) {
            return new ResultadoEnvio(0, 0, 0, 0, "Nadie tiene asignado el correo «" + categoria.etiqueta() + "».");
        }
        LocalDate hoy = LocalDate.now();
        Contenido contenido = contenido(categoria, hoy);
        if (contenido.elementos() == 0) {
            return new ResultadoEnvio(0, 0, 0, 0, contenido.vacio());
        }
        // El semanal se registra con el lunes de la semana, para que salga una sola vez por semana
        LocalDate fecha = "SEMANAL".equals(tipo) ? hoy.with(DayOfWeek.MONDAY) : hoy;
        Map<Long, Destinatario> usuarios = new LinkedHashMap<>();
        repository.destinatarios().forEach(u -> usuarios.put(u.id(), u));
        Set<Long> yaEnviados = "PRUEBA".equals(tipo) ? Set.of() : repository.conResumenEnviado(categoria, tipo, fecha);
        int enviados = 0;
        int errores = 0;
        int omitidos = 0;
        for (long id : suscritos) {
            Destinatario u = usuarios.get(id);
            if (u == null || u.correo() == null || u.correo().isBlank() || yaEnviados.contains(id)) {
                omitidos++;
                continue;
            }
            String error = enviar(categoria, u, contenido);
            repository.registrar(categoria, tipo, u.id(), u.correo(), fecha, contenido.elementos(), error, por);
            if (error == null) {
                enviados++;
            } else {
                errores++;
            }
        }
        log.info("Correo de {} ({}): {} elementos, {} enviados, {} con error, {} omitidos", categoria.etiqueta(), tipo,
                contenido.elementos(), enviados, errores, omitidos);
        return new ResultadoEnvio(contenido.elementos(), enviados, errores, omitidos, null);
    }

    /** null si salió bien; si no, el motivo (queda en la bitácora). */
    private String enviar(CategoriaNotificacion categoria, Destinatario u, Contenido contenido) {
        try {
            correo.enviar(u.correo(), contenido.asunto(), contenido.html().apply(u.nombre()));
            return null;
        } catch (RuntimeException ex) {
            log.warn("No se pudo enviar el correo de {} al usuario {}: {}", categoria.etiqueta(), u.id(), ex.getMessage());
            return ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
        }
    }

    /**
     * Órdenes que ya llegaron a su día de decisión y siguen sin atender. Las de ese día van como «atrasadas»; las que ya
     * lo pasaron, como «sin atender» durante notificaciones.sanciones.dias días más.
     */
    private List<OrdenSancion> porAtender(LocalDate hoy) {
        // El día de decisión depende del contrato: se traen las del tope más alto permitido y se filtra por orden
        LocalDate limiteDesde = hoy.minusDays(ServicioCondicionesSancion.DIAS_LIMITE + (long) diasRecientes);
        return seguimiento.sinAtender(sanciones.ordenes(hoy, limiteDesde)).stream()
                .filter(o -> o.dia() >= o.diaDecision() && o.dia() <= o.diaDecision() + diasRecientes)
                .toList();
    }

    /** Oficios listos para emitir; los que se volvieron emitibles más recientemente, primero. */
    private List<SancionVigente> listosParaOficio() {
        return seguimiento.pendientes().stream().filter(SancionVigente::listo)
                .sorted(Comparator.comparing(SancionVigente::fechaCorte, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(SancionVigente::folio, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

    /** Los mismos contratos que Consumo de contratos (por contrato, ese ejercicio, de 0% a menos del umbral). */
    private List<ResumenContrato> bajoConsumo(int ejercicio) {
        return consumo.contratos(new ServicioConsumoContratos.Filtro(null, null, ejercicio, null, null, umbralConsumo));
    }
}
