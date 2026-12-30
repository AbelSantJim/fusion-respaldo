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

import com.example.backend.gestion.model.GestionPedido.ContratoOpcion;
import com.example.backend.gestion.model.GestionPedido.Detalle;
import com.example.backend.gestion.model.GestionPedido.EnCurso;
import com.example.backend.gestion.model.GestionPedido.PartidaOpcion;
import com.example.backend.gestion.model.GestionPedido.PedidoCompleto;
import com.example.backend.gestion.service.GestionPedidoService;

/** Gestión de pedidos propios (módulo de SIGEPA, V103), en Supervisión. Los de Intelisis solo se consultan. */
@RestController
@RequestMapping("/api/supervision/gestion/pedidos")
public class GestionPedidoController {

    private final GestionPedidoService servicio;

    public GestionPedidoController(GestionPedidoService servicio) {
        this.servicio = servicio;
    }

    @GetMapping("/{id}")
    public Detalle detalle(@PathVariable long id) {
        return servicio.detalle(id);
    }

    @GetMapping("/opciones/contratos")
    public List<ContratoOpcion> contratos(@RequestParam(defaultValue = "") String busqueda) {
        return servicio.contratos(busqueda);
    }

    /** contrato = empresa|proveedor|número. pedido = el que se edita (0 si es nuevo). */
    @GetMapping("/opciones/partidas")
    public List<PartidaOpcion> partidas(@RequestParam String contrato, @RequestParam(defaultValue = "0") long pedido) {
        return servicio.partidas(contrato, pedido);
    }

    @GetMapping("/opciones/en-curso")
    public List<EnCurso> enCurso(@RequestParam String contrato, @RequestParam(defaultValue = "0") long pedido) {
        return servicio.enCurso(contrato, pedido);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Detalle crear(@RequestBody PedidoCompleto datos, Authentication authentication) {
        return servicio.crear(datos, authentication.getName());
    }

    @PutMapping("/{id}")
    public Detalle actualizar(@PathVariable long id, @RequestBody PedidoCompleto datos, Authentication authentication) {
        return servicio.actualizar(id, datos, authentication.getName());
    }

    @PostMapping("/{id}/cancelar")
    public Detalle cancelar(@PathVariable long id, Authentication authentication) {
        return servicio.cancelar(id, authentication.getName());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void darDeBaja(@PathVariable long id, Authentication authentication) {
        servicio.darDeBaja(id, authentication.getName());
    }
}
