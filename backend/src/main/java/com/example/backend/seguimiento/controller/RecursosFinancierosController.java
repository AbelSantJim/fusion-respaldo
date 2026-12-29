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
 * Pantallas de Recursos Financieros (módulo de SIGEPA, 28/12/2026): solo los expedientes que Recursos Materiales ya
 * notificó al proveedor, y solo el paso 6: los datos del pago y si el proveedor pagó. Todo queda a nombre de RF con el
 * usuario de la sesión. Como Recursos Materiales, va por ahora bajo el rol Supervisión.
 */
@RestController
@RequestMapping("/api/supervision/recursos-financieros")
public class RecursosFinancierosController {

    private final SeguimientoService servicio;

    public RecursosFinancierosController(SeguimientoService servicio) {
        this.servicio = servicio;
    }

    /** concluidas = false: notificados al proveedor, por confirmar el pago; true: pagados o no pagados. */
    @GetMapping("/expedientes")
    public Pagina<ExpedienteResumen> expedientes(@RequestParam(defaultValue = "false") boolean concluidas,
                                                 @RequestParam(required = false) String busqueda,
                                                 @RequestParam(defaultValue = "0") int pagina,
                                                 @RequestParam(defaultValue = "25") int tamanio) {
        return servicio.listarParaRf(concluidas, busqueda, pagina, tamanio);
    }

    @GetMapping("/expedientes/{id}")
    public Expediente expediente(@PathVariable long id) {
        return servicio.detalleParaRf(id);
    }

    /** Confirma el pago (pagada o no pagada) o lo corrige. */
    @PostMapping("/expedientes/{id}/avances")
    public Expediente avanzar(@PathVariable long id, @RequestBody AvanceSancion avance, Authentication authentication) {
        return servicio.avanzar(id, avance,
                servicio.solicitante(authentication.getName(), AreaSancion.RECURSOS_FINANCIEROS));
    }
}
