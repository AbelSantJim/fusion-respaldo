package com.example.backend.pedidos.controller;

import com.example.backend.pedidos.service.ServicioPedidosProveedor;
import com.example.backend.pedidos.service.ServicioPedidosProveedor.ArticuloPedido;
import com.example.backend.pedidos.service.ServicioPedidosProveedor.EntregasMes;
import com.example.backend.pedidos.service.ServicioPedidosProveedor.Filtro;
import com.example.backend.pedidos.service.ServicioPedidosProveedor.Pagina;
import com.example.backend.pedidos.service.ServicioPedidosProveedor.PedidoResumen;
import com.example.backend.pedidos.service.ServicioPedidosProveedor.ProveedorOpcion;
import com.example.backend.sanciones.model.SancionPedido;
import com.example.backend.sanciones.service.ServicioSanciones;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Pedidos a proveedor de medicinas (módulo de SIGEPA). Va bajo /api/supervision: solo Supervisión (ver SecurityConfig).
 * Mismos parámetros y respuestas que /api/pedidos de SIGEPA; el id es Compra.ID de Intelisis. Solo lectura.
 */
@RestController
@RequestMapping("/api/supervision/pedidos")
public class PedidosProveedorController {

    private final ServicioPedidosProveedor servicio;
    private final ServicioSanciones sanciones;

    public PedidosProveedorController(ServicioPedidosProveedor servicio, ServicioSanciones sanciones) {
        this.servicio = servicio;
        this.sanciones = sanciones;
    }

    /**
     * Listado paginado. semaforo admite varios valores separados por coma (red,yellow,...); parcial=true deja solo los
     * entregados parcialmente; desde/hasta filtran por la fecha límite; busqueda es texto parcial en folio, proveedor,
     * contrato, procedimiento y orden de suministro; contrato (exacto), ejercicio y clave dejan los pedidos aplicados a
     * ese contrato; ids (separados por coma) deja solo esos pedidos.
     */
    @GetMapping
    public Pagina<PedidoResumen> listar(
            @RequestParam(required = false) String busqueda,
            @RequestParam(required = false) String proveedor,
            @RequestParam(required = false) String proyecto,
            @RequestParam(required = false) String contrato,
            @RequestParam(required = false) Integer ejercicio,
            @RequestParam(required = false) String clave,
            @RequestParam(required = false) String estatus,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate hasta,
            @RequestParam(required = false) List<String> semaforo,
            @RequestParam(defaultValue = "false") boolean parcial,
            @RequestParam(required = false) Set<Integer> ids,
            @RequestParam(defaultValue = "fechaEntrega") String orden,
            @RequestParam(defaultValue = "asc") String direccion,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "20") int tamanio) {
        Filtro filtro = new Filtro(busqueda, proveedor, proyecto, estatus, desde, hasta, semaforos(semaforo), contrato,
                ejercicio, clave, parcial, ids);
        return servicio.listar(filtro, orden, direccion, pagina, tamanio);
    }

    /** Igual que el listado pero sin paginar: la pantalla de SICOMED pagina, oculta columnas y exporta en el navegador. */
    @GetMapping("/todos")
    public List<PedidoResumen> todos(
            @RequestParam(required = false) String busqueda,
            @RequestParam(required = false) String proveedor,
            @RequestParam(required = false) String proyecto,
            @RequestParam(required = false) String contrato,
            @RequestParam(required = false) Integer ejercicio,
            @RequestParam(required = false) String clave,
            @RequestParam(required = false) String estatus,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate hasta,
            @RequestParam(required = false) List<String> semaforo,
            @RequestParam(defaultValue = "false") boolean parcial,
            @RequestParam(required = false) Set<Integer> ids,
            @RequestParam(defaultValue = "fechaEntrega") String orden,
            @RequestParam(defaultValue = "asc") String direccion) {
        Filtro filtro = new Filtro(busqueda, proveedor, proyecto, estatus, desde, hasta, semaforos(semaforo), contrato,
                ejercicio, clave, parcial, ids);
        return servicio.todos(filtro, orden, direccion);
    }

    /**
     * Cuántos pedidos hay en cada semáforo (red, yellow, blue, green, purple, gray) y cuántos están entregados
     * parcialmente (parcial). Solo aplica busqueda, proveedor, proyecto, ids y el filtro de contrato.
     */
    @GetMapping("/semaforos")
    public Map<String, Long> semaforos(
            @RequestParam(required = false) String busqueda,
            @RequestParam(required = false) String proveedor,
            @RequestParam(required = false) String proyecto,
            @RequestParam(required = false) String contrato,
            @RequestParam(required = false) Integer ejercicio,
            @RequestParam(required = false) String clave,
            @RequestParam(required = false) Set<Integer> ids) {
        return servicio.conteoSemaforos(new Filtro(busqueda, proveedor, proyecto, null, null, null, Set.of(), contrato,
                ejercicio, clave, false, ids));
    }

    @GetMapping("/{id}")
    public PedidoResumen obtener(@PathVariable int id) {
        return servicio.obtener(id);
    }

    /** Medicinas del pedido con lo pedido, lo recibido y los lotes de cada entrada. */
    @GetMapping("/{id}/articulos")
    public List<ArticuloPedido> articulos(@PathVariable int id) {
        return servicio.articulos(id);
    }

    /**
     * Pena convencional y deducción del pedido, desglosadas por día y por clave, con la garantía del contrato. Si el
     * pedido no tiene sanciones responde aplica = false y el motivo.
     */
    @GetMapping("/{id}/sanciones")
    public SancionPedido sanciones(@PathVariable int id) {
        servicio.obtener(id);
        return sanciones.detalle(id);
    }

    /** Pedidos que deben entregarse entre hoy y dentro de 'dias' días. */
    @GetMapping("/entregas/proximas")
    public List<PedidoResumen> proximasEntregas(
            @RequestParam(required = false) String busqueda,
            @RequestParam(required = false) String proveedor,
            @RequestParam(required = false) String proyecto,
            @RequestParam(required = false) String contrato,
            @RequestParam(required = false) Integer ejercicio,
            @RequestParam(required = false) String clave,
            @RequestParam(required = false) String estatus,
            @RequestParam(defaultValue = "30") int dias) {
        return servicio.proximasEntregas(new Filtro(busqueda, proveedor, proyecto, estatus, null, null, Set.of(),
                contrato, ejercicio, clave, false, null), dias);
    }

    /** Entregas agrupadas por mes. 'desde' es un mes (aaaa-mm); si se omite, es el mes actual. */
    @GetMapping("/entregas/por-mes")
    public List<EntregasMes> entregasPorMes(
            @RequestParam(required = false) String busqueda,
            @RequestParam(required = false) String proveedor,
            @RequestParam(required = false) String proyecto,
            @RequestParam(required = false) String contrato,
            @RequestParam(required = false) Integer ejercicio,
            @RequestParam(required = false) String clave,
            @RequestParam(required = false) String estatus,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth desde,
            @RequestParam(defaultValue = "3") int meses) {
        YearMonth inicio = desde != null ? desde : YearMonth.now();
        return servicio.entregasPorMes(new Filtro(busqueda, proveedor, proyecto, estatus, null, null, Set.of(),
                contrato, ejercicio, clave, false, null), inicio, meses);
    }

    @GetMapping("/proveedores")
    public List<ProveedorOpcion> proveedores() {
        return servicio.proveedores();
    }

    private static Set<String> semaforos(List<String> valores) {
        return valores == null ? Set.of() : valores.stream().map(String::trim).filter(s -> !s.isEmpty())
                .map(String::toLowerCase).collect(Collectors.toSet());
    }
}
