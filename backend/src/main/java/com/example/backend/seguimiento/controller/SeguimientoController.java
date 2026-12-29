package com.example.backend.seguimiento.controller;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.security.core.Authentication;
import com.example.backend.seguimiento.model.AreaSancion;

import com.example.backend.seguimiento.model.Pagina;
import com.example.backend.sanciones.model.SancionVigente;
import com.example.backend.sanciones.model.TipoOficio;
import com.example.backend.sanciones.model.SancionPedido;
import com.example.backend.sanciones.service.ServicioSanciones;
import com.example.backend.seguimiento.model.AvanceSancion;
import com.example.backend.seguimiento.model.DatosOficio;
import com.example.backend.seguimiento.model.EncabezadoOficio;
import com.example.backend.seguimiento.model.Expediente;
import com.example.backend.seguimiento.model.ExpedienteResumen;
import com.example.backend.seguimiento.model.ReporteSancion;
import com.example.backend.seguimiento.model.DecisionOrden;
import com.example.backend.seguimiento.model.DecisionRegistrada;
import com.example.backend.sanciones.model.OrdenSancion;
import com.example.backend.seguimiento.model.ResumenSeguimiento;
import com.example.backend.seguimiento.model.Solicitante;
import com.example.backend.seguimiento.service.OficioSancionService;
import com.example.backend.seguimiento.service.SeguimientoService;

/**
 * Seguimiento de sanciones (pantallas de Farmacia): expediente por pedido, del oficio de Farmacia hasta el pago o no
 * pago. Todo lo que se registra aquí queda a nombre de Farmacia, con el usuario de la sesión (rol Supervisión). Las pantallas de Recursos Materiales usan
 * {@link RecursosMaterialesController}.
 */
@RestController
@RequestMapping("/api/supervision/seguimiento")
public class SeguimientoController {

    private static final MediaType WORD =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.wordprocessingml.document");

    private final SeguimientoService servicio;
    private final OficioSancionService oficios;

    private final ServicioSanciones sanciones;

    public SeguimientoController(SeguimientoService servicio, OficioSancionService oficios, ServicioSanciones sanciones) {
        this.servicio = servicio;
        this.oficios = oficios;
        this.sanciones = sanciones;
    }

    /** Contadores del tablero: por reportar, por etapa y estancados. */
    @GetMapping("/resumen")
    public ResumenSeguimiento resumen() {
        return servicio.resumen();
    }

    /** Oficios por emitir: un renglón por pedido y tipo (atraso o cancelación) que todavía no tiene expediente. */
    @GetMapping("/pendientes")
    public List<SancionVigente> pendientes() {
        return servicio.pendientes();
    }

    /**
     * Órdenes de suministro en su día de decisión (o después) que no llegaron completas, sin decisión o con la prórroga
     * vencida: Farmacia decide si las cancela o las espera hasta una fecha.
     */
    @GetMapping("/ordenes-por-decidir")
    public List<OrdenSancion> ordenesPorDecidir() {
        return servicio.ordenesPorDecidir();
    }

    /** Órdenes que se decidió esperar hasta una fecha que todavía no pasa (etapa «Con prórroga»). */
    @GetMapping("/ordenes-en-prorroga")
    public List<OrdenSancion> ordenesEnProrroga() {
        return servicio.ordenesEnProrroga();
    }

    /** Registra la decisión de una orden de suministro: cancelarla o esperarla hasta una fecha (prórroga). */
    @PostMapping("/decisiones")
    @ResponseStatus(HttpStatus.CREATED)
    public OrdenSancion decidir(@RequestBody DecisionOrden decision,
                                Authentication authentication) {
        return servicio.decidir(decision, farmacia(authentication));
    }

    /**
     * pedidos: ids de pedido separados por coma (liga del correo de sanciones); solo sus expedientes. orden: fechaOficio,
     * limiteNatural, limiteErp, ultimoAvance, diasSinAvance, pena o montoFinal; direccion: asc o desc. concluidos: true =
     * solo pagadas o no pagadas, false = solo en curso; sin él, todos.
     */
    @GetMapping("/expedientes")
    public Pagina<ExpedienteResumen> expedientes(@RequestParam(required = false) String etapa,
                                                 @RequestParam(required = false) String busqueda,
                                                 @RequestParam(defaultValue = "false") boolean estancados,
                                                 @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate desde,
                                                 @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate hasta,
                                                 @RequestParam(required = false) List<Long> pedidos,
                                                 @RequestParam(required = false) Boolean concluidos,
                                                 @RequestParam(required = false) String orden,
                                                 @RequestParam(required = false) String direccion,
                                                 @RequestParam(defaultValue = "0") int pagina,
                                                 @RequestParam(defaultValue = "25") int tamanio) {
        return servicio.listar(etapa, busqueda, estancados, desde, hasta, pedidos, concluidos, orden, direccion, pagina,
                tamanio);
    }

    @GetMapping("/expedientes/{id}")
    public Expediente expediente(@PathVariable long id) {
        return servicio.detalle(id);
    }

    /**
     * Un expediente del pedido; respuesta vacía si todavía no se emite su oficio. Sin tipo: el de atraso o, si no tiene, el
     * de cancelación.
     */
    @GetMapping("/pedidos/{pedidoId}")
    public Expediente delPedido(@PathVariable long pedidoId, @RequestParam(required = false) String tipo) {
        return (tipo == null || tipo.isBlank() ? servicio.delPedido(pedidoId)
                : servicio.delPedido(pedidoId, TipoOficio.desdeParametro(tipo))).orElse(null);
    }

    /**
     * Sanción del oficio por emitir: tipo ATRASO (la pena de la orden indicada, aunque se haya cancelado; '' = renglones
     * sin orden) o DEDUCTIVA (la deducción de las canceladas que todavía no salen en un oficio). Es el cálculo que se
     * congela al emitirlo.
     */
    @GetMapping("/pedidos/{pedidoId}/sancion")
    public SancionPedido sancion(@PathVariable int pedidoId, @RequestParam(required = false) String tipo,
                                 @RequestParam(required = false) String orden) {
        TipoOficio t = TipoOficio.desdeParametro(tipo);
        return sanciones.detalle(pedidoId, t, t == TipoOficio.ATRASO ? (orden == null ? "" : orden.trim()) : null);
    }

    /** Historial de decisiones de las órdenes de suministro del pedido, vigentes y dadas de baja. */
    @GetMapping("/pedidos/{pedidoId}/decisiones")
    public List<DecisionRegistrada> decisiones(@PathVariable long pedidoId) {
        return servicio.decisiones(pedidoId);
    }

    /** Paso 1: Farmacia emite el oficio de sanción de un pedido; crea el expediente. */
    @PostMapping("/expedientes")
    @ResponseStatus(HttpStatus.CREATED)
    public Expediente reportar(@RequestBody ReporteSancion reporte,
                               Authentication authentication) {
        return servicio.reportar(reporte, farmacia(authentication));
    }

    /** Registra la siguiente etapa (o corrige la actual) a nombre de Farmacia, aunque sea un paso de RM. */
    @PostMapping("/expedientes/{id}/avances")
    public Expediente avanzar(@PathVariable long id, @RequestBody AvanceSancion avance,
                              Authentication authentication) {
        return servicio.avanzar(id, avance, farmacia(authentication));
    }

    /**
     * Datos sugeridos para el oficio del pedido (encabezado y tabla), para revisarlos antes de descargar. tipo: ATRASO
     * (por omisión) o DEDUCTIVA.
     */
    @GetMapping("/pedidos/{pedidoId}/oficio")
    public DatosOficio datosOficio(@PathVariable long pedidoId, @RequestParam(required = false) String tipo,
                                   @RequestParam(required = false) Long expediente,
                                   @RequestParam(required = false) String orden) {
        return oficios.datos(pedidoId, TipoOficio.desdeParametro(tipo), expediente, orden);
    }

    /** El oficio en Word, llenado con los datos del pedido y el encabezado capturado. */
    @PostMapping("/pedidos/{pedidoId}/oficio")
    public ResponseEntity<byte[]> oficio(@PathVariable long pedidoId, @RequestParam(required = false) String tipo,
                                         @RequestParam(required = false) Long expediente,
                                         @RequestParam(required = false) String orden,
                                         @RequestBody EncabezadoOficio encabezado) {
        TipoOficio t = TipoOficio.desdeParametro(tipo);
        byte[] documento = oficios.generar(pedidoId, t, expediente, orden, encabezado);
        String nombre = (t == TipoOficio.DEDUCTIVA ? "Oficio deductiva pedido " : "Oficio sancion pedido ")
                + pedidoId + ".docx";
        ContentDisposition descarga = ContentDisposition.attachment()
                .filename(nombre, StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .contentType(WORD)
                .header(HttpHeaders.CONTENT_DISPOSITION, descarga.toString())
                .body(documento);
    }

    private Solicitante farmacia(Authentication authentication) {
        return servicio.solicitante(authentication.getName(), AreaSancion.FARMACIA);
    }
}
