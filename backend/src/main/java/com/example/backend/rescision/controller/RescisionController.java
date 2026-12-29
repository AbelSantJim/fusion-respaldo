package com.example.backend.rescision.controller;

import java.nio.charset.StandardCharsets;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.backend.rescision.model.AreaRescision;
import com.example.backend.rescision.model.AvanceRescision;
import com.example.backend.rescision.model.CancelacionRescision;
import com.example.backend.rescision.model.ContratoFaltas;
import com.example.backend.rescision.model.DocumentoRescision;
import com.example.backend.rescision.model.EvidenciaContrato;
import com.example.backend.rescision.model.NuevaRescision;
import com.example.backend.rescision.model.Rescision;
import com.example.backend.rescision.model.RescisionResumen;
import com.example.backend.rescision.model.TipoDocumentoRescision;
import com.example.backend.rescision.service.DocumentosRescisionService;
import com.example.backend.rescision.service.RescisionService;
import com.example.backend.seguimiento.model.Pagina;

/**
 * Rescisión de contratos (módulo de SIGEPA, V101), pantalla de Farmacia en Supervisión: faltas por contrato, su
 * evidencia y el trámite. Los pasos quedan a nombre del usuario de la sesión.
 */
@RestController
@RequestMapping("/api/supervision/rescisiones")
public class RescisionController {

    private static final MediaType WORD =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.wordprocessingml.document");

    private final RescisionService servicio;
    private final DocumentosRescisionService documentos;

    public RescisionController(RescisionService servicio, DocumentosRescisionService documentos) {
        this.servicio = servicio;
        this.documentos = documentos;
    }

    /** Contratos con faltas, sanciones o rescisión, los de más faltas primero. */
    @GetMapping("/contratos")
    public Pagina<ContratoFaltas> contratos(@RequestParam(required = false) String contrato,
                                            @RequestParam(required = false) String proveedor,
                                            @RequestParam(defaultValue = "0") int pagina,
                                            @RequestParam(defaultValue = "25") int tamanio) {
        return servicio.contratos(contrato, proveedor, pagina, tamanio);
    }

    /** Órdenes tarde, órdenes sin recepción y sanciones del contrato. clave = empresa|proveedor|número. */
    @GetMapping("/contratos/evidencia")
    public EvidenciaContrato evidencia(@RequestParam String clave) {
        return servicio.evidencia(clave);
    }

    /** activas = true: en proceso; false: todas (también rescindidas y canceladas). */
    @GetMapping
    public Pagina<RescisionResumen> rescisiones(@RequestParam(defaultValue = "true") boolean activas,
                                                @RequestParam(required = false) String contrato,
                                                @RequestParam(required = false) String proveedor,
                                                @RequestParam(defaultValue = "0") int pagina,
                                                @RequestParam(defaultValue = "25") int tamanio) {
        return servicio.rescisiones(activas, contrato, proveedor, pagina, tamanio);
    }

    @GetMapping("/{id}")
    public Rescision rescision(@PathVariable long id) {
        return servicio.detalle(id);
    }

    @PostMapping
    public Rescision iniciar(@RequestBody NuevaRescision nueva, Authentication authentication) {
        return servicio.iniciar(nueva, authentication.getName());
    }

    @PostMapping("/{id}/avances")
    public Rescision avanzar(@PathVariable long id, @RequestBody AvanceRescision avance,
                             Authentication authentication) {
        return servicio.avanzar(id, avance, AreaRescision.FARMACIA, authentication.getName());
    }

    @PostMapping("/{id}/cancelacion")
    public Rescision cancelar(@PathVariable long id, @RequestBody CancelacionRescision cancelacion,
                              Authentication authentication) {
        return servicio.cancelar(id, cancelacion, authentication.getName());
    }

    /**
     * Datos sugeridos de un documento en Word de la rescisión, para revisarlos antes de descargar. tipo: SOLICITUD
     * (solicitud de rescisión a RM), ACTA (acta circunstanciada de hechos) o ENTREGA (oficio de entrega a RM).
     */
    @GetMapping("/{id}/documentos/{tipo}")
    public DocumentoRescision documento(@PathVariable long id, @PathVariable String tipo) {
        return documentos.datos(id, TipoDocumentoRescision.desdeParametro(tipo));
    }

    /** El documento en Word (sin membrete), con los datos que revisó Farmacia. */
    @PostMapping("/{id}/documentos/{tipo}")
    public ResponseEntity<byte[]> descargarDocumento(@PathVariable long id, @PathVariable String tipo,
                                                     @RequestBody DocumentoRescision documento) {
        TipoDocumentoRescision t = TipoDocumentoRescision.desdeParametro(tipo);
        byte[] word = documentos.generar(id, t, documento);
        ContentDisposition descarga = ContentDisposition.attachment()
                .filename(t.etiqueta() + " rescision " + id + ".docx", StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .contentType(WORD)
                .header(HttpHeaders.CONTENT_DISPOSITION, descarga.toString())
                .body(word);
    }
}
