package com.example.backend.seguimiento.controller;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.backend.seguimiento.model.AreaSancion;
import com.example.backend.seguimiento.model.AvanceSancion;
import com.example.backend.seguimiento.model.Expediente;
import com.example.backend.seguimiento.model.ExpedienteResumen;
import com.example.backend.seguimiento.model.Pagina;
import com.example.backend.seguimiento.service.SeguimientoService;

/**
 * Pantallas de Recursos Materiales (módulo de SIGEPA): solo los expedientes que Farmacia ya le envió, y solo los pasos 3
 * a 5 (el pago lo confirma Recursos Financieros desde el 28/12/2026). Todo queda a nombre de RM con el usuario de la
 * sesión. Por ahora va bajo el rol Supervisión (decisión del
 * 23/12/2026); cuando SICOMED tenga el rol de Recursos Materiales, esta ruta será la que se le abra.
 */
@RestController
@RequestMapping("/api/supervision/recursos-materiales")
public class RecursosMaterialesController {

    private final SeguimientoService servicio;

    public RecursosMaterialesController(SeguimientoService servicio) {
        this.servicio = servicio;
    }

    /** concluidas = false: por confirmar (enviados, recibidos o con su oficio); true: ya notificados o cerrados. */
    @GetMapping("/expedientes")
    public Pagina<ExpedienteResumen> expedientes(@RequestParam(defaultValue = "false") boolean concluidas,
                                                 @RequestParam(required = false) String busqueda,
                                                 @RequestParam(defaultValue = "0") int pagina,
                                                 @RequestParam(defaultValue = "25") int tamanio) {
        return servicio.listarParaRm(concluidas, busqueda, pagina, tamanio);
    }

    @GetMapping("/expedientes/{id}")
    public Expediente expediente(@PathVariable long id) {
        return servicio.detalleParaRm(id);
    }

    /** Confirma el siguiente paso (o corrige el actual). */
    @PostMapping("/expedientes/{id}/avances")
    public Expediente avanzar(@PathVariable long id, @RequestBody AvanceSancion avance, Authentication authentication) {
        return servicio.avanzar(id, avance,
                servicio.solicitante(authentication.getName(), AreaSancion.RECURSOS_MATERIALES));
    }
}
