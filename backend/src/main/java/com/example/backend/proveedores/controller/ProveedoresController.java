package com.example.backend.proveedores.controller;

import com.example.backend.proveedores.service.ServicioProveedores;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Proveedores de medicinas con sus contratos y sanciones (módulo de SIGEPA). Va bajo /api/supervision: solo Supervisión
 * (ver SecurityConfig). La clave del proveedor va como parámetro porque en Intelisis puede traer caracteres especiales.
 */
@RestController
@RequestMapping("/api/supervision/proveedores")
public class ProveedoresController {

    private final ServicioProveedores servicio;

    public ProveedoresController(ServicioProveedores servicio) {
        this.servicio = servicio;
    }

    @GetMapping
    public List<ServicioProveedores.ProveedorResumen> listar() {
        return servicio.listar();
    }

    @GetMapping("/detalle")
    public ServicioProveedores.ProveedorDetalle detalle(@RequestParam String clave) {
        return servicio.detalle(clave);
    }
}
