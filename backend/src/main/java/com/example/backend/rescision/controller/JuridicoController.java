package com.example.backend.rescision.controller;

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
import com.example.backend.rescision.model.Rescision;
import com.example.backend.rescision.model.RescisionResumen;
import com.example.backend.rescision.service.RescisionService;
import com.example.backend.seguimiento.model.Pagina;

/**
 * Pantallas de Jurídico: las rescisiones de contratos formalizados que Recursos Materiales ya le envió y solo sus pasos (recibió y envió a Jurídico IMSS-Bienestar). Por ahora en Supervisión; cada paso queda a nombre del usuario de la sesión.
 */
@RestController
@RequestMapping("/api/supervision/juridico/rescisiones")
public class JuridicoController {

    private final RescisionService servicio;

    public JuridicoController(RescisionService servicio) {
        this.servicio = servicio;
    }

    /** concluidas = false: en proceso (sin paginar); true: rescindidas o canceladas. */
    @GetMapping
    public Pagina<RescisionResumen> rescisiones(@RequestParam(defaultValue = "false") boolean concluidas,
                                                @RequestParam(required = false) String busqueda,
                                                @RequestParam(defaultValue = "0") int pagina,
                                                @RequestParam(defaultValue = "25") int tamanio) {
        return servicio.rescisionesDe(AreaRescision.JURIDICO, concluidas, busqueda, pagina, tamanio);
    }

    @GetMapping("/{id}")
    public Rescision rescision(@PathVariable long id) {
        return servicio.detalleDe(AreaRescision.JURIDICO, id);
    }

    @PostMapping("/{id}/avances")
    public Rescision avanzar(@PathVariable long id, @RequestBody AvanceRescision avance,
                             Authentication authentication) {
        return servicio.avanzar(id, avance, AreaRescision.JURIDICO, authentication.getName());
    }
}
