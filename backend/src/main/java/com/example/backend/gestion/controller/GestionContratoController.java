package com.example.backend.gestion.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.example.backend.gestion.model.GestionContrato.ContratoCompleto;
import com.example.backend.gestion.model.GestionContrato.Detalle;
import com.example.backend.gestion.model.GestionContrato.MedicamentoOpcion;
import com.example.backend.gestion.model.GestionContrato.ProveedorOpcion;
import com.example.backend.gestion.model.GestionContrato.Resumen;
import com.example.backend.gestion.service.GestionContratoService;

/**
 * Gestión de contratos (módulo de SIGEPA, V103), en Supervisión. Lista los de Intelisis (solo lectura) y los propios; el
 * contrato se consulta por clave = empresa|proveedor|número y los propios se cambian por su id.
 */
@RestController
@RequestMapping("/api/supervision/gestion/contratos")
public class GestionContratoController {

    private final GestionContratoService servicio;

    public GestionContratoController(GestionContratoService servicio) {
        this.servicio = servicio;
    }

    /** origen: ERP o SISTEMA (vacío = los dos). */
    @GetMapping
    public List<Resumen> listar(@RequestParam(required = false) String busqueda,
                                @RequestParam(required = false) String origen) {
        return servicio.listar(busqueda, origen);
    }

    @GetMapping("/detalle")
    public Detalle detalle(@RequestParam String clave) {
        return servicio.detalle(clave);
    }

    @GetMapping("/opciones/proveedores")
    public List<ProveedorOpcion> proveedores(@RequestParam(defaultValue = "") String busqueda) {
        return servicio.proveedores(busqueda);
    }

    @GetMapping("/opciones/medicamentos")
    public List<MedicamentoOpcion> medicamentos(@RequestParam(defaultValue = "") String busqueda) {
        return servicio.medicamentos(busqueda);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Detalle crear(@RequestBody ContratoCompleto datos, Authentication authentication) {
        return servicio.crear(datos, authentication.getName());
    }

    @PutMapping("/{id}")
    public Detalle actualizar(@PathVariable int id, @RequestBody ContratoCompleto datos,
                              Authentication authentication) {
        return servicio.actualizar(id, datos, authentication.getName());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void darDeBaja(@PathVariable int id, Authentication authentication) {
        servicio.darDeBaja(id, authentication.getName());
    }
}
