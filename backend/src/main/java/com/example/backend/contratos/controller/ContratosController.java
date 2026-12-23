package com.example.backend.contratos.controller;

import com.example.backend.contratos.service.ServicioCondicionesSancion;
import com.example.backend.contratos.service.ServicioConsumoContratos;
import com.example.backend.contratos.service.ServicioPartidasContrato;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Contratos (módulo de SIGEPA integrado a SICOMED): Partidas de contrato, Contratos y Consumo de contratos. Por ahora
 * solo para Supervisión (SecurityConfig: /api/supervision/**). Los textos que pueden traer caracteres especiales
 * (número de contrato, clave del proveedor) van como parámetros, no en la ruta.
 */
@RestController
@RequestMapping("/api/supervision/contratos")
public class ContratosController {

    private final ServicioPartidasContrato partidas;
    private final ServicioConsumoContratos consumo;
    private final ServicioCondicionesSancion condiciones;

    public ContratosController(ServicioPartidasContrato partidas, ServicioConsumoContratos consumo,
                               ServicioCondicionesSancion condiciones) {
        this.partidas = partidas;
        this.consumo = consumo;
        this.condiciones = condiciones;
    }

    // ------------------------------------------------------------------ Partidas de contrato y Contratos

    @GetMapping("/partidas")
    public List<ServicioPartidasContrato.ContratoItem> partidas(@RequestParam(required = false) Integer ejercicio) {
        return partidas.partidas(ejercicio);
    }

    @GetMapping("/bolsas")
    public List<ServicioPartidasContrato.BolsaContrato> bolsas(@RequestParam String contrato) {
        return partidas.bolsas(contrato);
    }

    @GetMapping("/pedidos")
    public List<ServicioPartidasContrato.PedidoDeContrato> pedidos(@RequestParam String contrato,
                                                                   @RequestParam(required = false) Integer ejercicio) {
        return partidas.pedidos(contrato, ejercicio);
    }

    // ------------------------------------------------------------------ Condiciones de sanción

    @GetMapping("/condiciones-sancion")
    public List<ServicioCondicionesSancion.CondicionSancion> condiciones(@RequestParam String contrato) {
        return condiciones.delNumero(contrato);
    }

    @GetMapping("/condiciones-sancion/edicion")
    public ServicioCondicionesSancion.Edicion edicion(Authentication authentication) {
        return condiciones.edicion(authentication.getName());
    }

    @GetMapping("/condiciones-sancion/historial")
    public List<ServicioCondicionesSancion.CondicionSancion> historial(@RequestParam(required = false) String empresa,
                                                                       @RequestParam String proveedor,
                                                                       @RequestParam String contrato) {
        return condiciones.historial(empresa == null ? "" : empresa, proveedor, contrato);
    }

    @PutMapping("/condiciones-sancion")
    public ServicioCondicionesSancion.CondicionSancion cambiar(@RequestBody ServicioCondicionesSancion.Cambio cambio,
                                                               Authentication authentication) {
        return condiciones.cambiar(cambio, authentication.getName());
    }

    // ------------------------------------------------------------------ Consumo de contratos

    @GetMapping("/consumo/periodos")
    public List<ServicioConsumoContratos.ResumenPeriodo> periodos(
            @RequestParam(required = false) String busqueda, @RequestParam(required = false) String proveedor,
            @RequestParam(required = false) Integer ejercicio, @RequestParam(required = false) String tipo,
            @RequestParam(required = false) Integer consumoDesde, @RequestParam(required = false) Integer consumoHasta) {
        return consumo.periodos(new ServicioConsumoContratos.Filtro(busqueda, proveedor, ejercicio, tipo, consumoDesde, consumoHasta));
    }

    @GetMapping("/consumo/periodos/{id}/articulos")
    public List<ServicioConsumoContratos.Articulo> articulos(@PathVariable int id) {
        return consumo.articulos(id);
    }

    @GetMapping("/consumo/contratos")
    public List<ServicioConsumoContratos.ResumenContrato> contratos(
            @RequestParam(required = false) String busqueda, @RequestParam(required = false) String proveedor,
            @RequestParam(required = false) Integer ejercicio, @RequestParam(required = false) Integer consumoDesde,
            @RequestParam(required = false) Integer consumoHasta) {
        return consumo.contratos(new ServicioConsumoContratos.Filtro(busqueda, proveedor, ejercicio, null, consumoDesde, consumoHasta));
    }

    @GetMapping("/consumo/contratos/articulos")
    public List<ServicioConsumoContratos.ArticuloGlobal> articulosContrato(@RequestParam String contrato,
                                                                           @RequestParam(required = false) String proveedor) {
        return consumo.articulosContrato(contrato, proveedor);
    }

    @GetMapping("/consumo/articulos/pedidos")
    public List<ServicioConsumoContratos.PedidoArticulo> pedidosDeArticulo(@RequestParam List<Integer> periodos,
                                                                           @RequestParam String articulo) {
        return consumo.pedidosDeArticulo(periodos, articulo);
    }

    @GetMapping("/consumo/proveedores")
    public List<ServicioConsumoContratos.ProveedorOpcion> proveedores() {
        return consumo.proveedores();
    }

    @GetMapping("/consumo/ejercicios")
    public List<Integer> ejercicios() {
        return consumo.ejercicios();
    }
}
