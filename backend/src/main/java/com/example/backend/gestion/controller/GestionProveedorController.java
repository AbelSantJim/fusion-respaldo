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

import com.example.backend.gestion.model.GestionProveedor.DatosProveedor;
import com.example.backend.gestion.model.GestionProveedor.ProveedorPropio;
import com.example.backend.gestion.service.GestionProveedorService;

/** Alta, cambio y baja de proveedores propios (módulo de SIGEPA, V103), en Supervisión. */
@RestController
@RequestMapping("/api/supervision/gestion/proveedores")
public class GestionProveedorController {

    private final GestionProveedorService servicio;

    public GestionProveedorController(GestionProveedorService servicio) {
        this.servicio = servicio;
    }

    @GetMapping
    public List<ProveedorPropio> listar(@RequestParam(required = false) String busqueda) {
        return servicio.listar(busqueda);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProveedorPropio crear(@RequestBody DatosProveedor datos, Authentication authentication) {
        return servicio.crear(datos, authentication.getName());
    }

    @PutMapping("/{id}")
    public ProveedorPropio actualizar(@PathVariable int id, @RequestBody DatosProveedor datos,
                                      Authentication authentication) {
        return servicio.actualizar(id, datos, authentication.getName());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void darDeBaja(@PathVariable int id, Authentication authentication) {
        servicio.darDeBaja(id, authentication.getName());
    }
}
