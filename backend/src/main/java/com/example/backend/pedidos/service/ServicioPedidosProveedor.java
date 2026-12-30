package com.example.backend.pedidos.service;

import com.example.backend.sanciones.model.ResumenSancion;
import com.example.backend.sanciones.service.ServicioSanciones;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Pedidos a proveedor de medicinas (módulo de SIGEPA integrado a SICOMED): listado con semáforo de entrega y filtros,
 * detalle con medicinas y lotes recibidos, calendario de entregas y el resumen de sanciones. Solo lee las copias de
 * Intelisis (v_pedido, v_pedido_partida, intelisis_entrada_pedido y sus lotes, V100). El id de cada
 * pedido es su compra_id de Intelisis.
 */
@Service
public class ServicioPedidosProveedor {

    private static final int TAMANIO_MAXIMO = 100;
    private static final int TODOS_MAXIMO = 5000;
    private static final int DIAS_MAXIMOS = 365;
    private static final int MESES_MAXIMOS = 24;
    private static final int MAX_IDS = 500;
    /** Días que faltan para considerar una entrega "próxima" (amarillo). Igual que en SIGEPA. */
    public static final int DIAS_AVISO = 7;
    public static final List<String> SEMAFOROS = List.of("red", "yellow", "blue", "green", "purple", "gray");

    // Empieza con salto de línea: se concatena después de las columnas.
    private static final String DESDE = """

            FROM v_pedido p
            LEFT JOIN v_proveedor pv ON pv.proveedor = p.proveedor""";

    private static final String COLUMNAS = """
            p.compra_id, p.mov_id, p.proveedor, pv.nombre, p.estatus, p.fecha_requerida, p.fecha_entrega,
            p.fecha_conclusion, p.importe, p.tipo_licitacion, p.no_procedimiento, p.contrato, p.proyecto""";

    /** Solo pedidos de farmacia: al menos un renglón de la partida 25301 (igual que SIGEPA y Proveedores). */
    private static final String SOLO_MEDICINAS = """
            EXISTS (SELECT 1 FROM v_pedido_partida dm WHERE dm.compra_id = p.compra_id AND dm.partida = '25301')""";

    /** Semáforo de cada pedido (mismas reglas que SIGEPA). Necesita dos parámetros: hoy y hoy + DIAS_AVISO. */
    private static final String SEMAFORO = """
            CASE
                WHEN p.estatus = 'CONCLUIDO' THEN
                    CASE WHEN p.fecha_entrega IS NOT NULL AND p.fecha_conclusion IS NOT NULL
                              AND p.fecha_conclusion > p.fecha_entrega
                         THEN 'purple' ELSE 'green' END
                WHEN p.estatus IN ('CANCELADO', 'SINAFECTAR') OR p.fecha_entrega IS NULL THEN 'gray'
                WHEN p.fecha_entrega < ? THEN 'red'
                WHEN p.fecha_entrega <= ? THEN 'yellow'
                ELSE 'blue'
            END""";

    /**
     * Entregado parcialmente: pendiente (no concluido, cancelado ni sin afectar), con algo recibido y con al menos un
     * renglón al que aún le falta (vista v_pedido_partida_recibido, V98).
     */
    private static final String PARCIAL = """
            p.estatus NOT IN ('CONCLUIDO', 'CANCELADO', 'SINAFECTAR')
            AND EXISTS (SELECT 1 FROM v_pedido_partida rr
                        JOIN v_pedido_partida_recibido vr ON vr.compra_id = rr.compra_id AND vr.renglon = rr.renglon
                        WHERE rr.compra_id = p.compra_id AND vr.recibido > 0)
            AND EXISTS (SELECT 1 FROM v_pedido_partida rf
                        JOIN v_pedido_partida_recibido vf ON vf.compra_id = rf.compra_id AND vf.renglon = rf.renglon
                        WHERE rf.compra_id = p.compra_id AND vf.recibido < rf.cantidad - ISNULL(rf.cancelada, 0))""";

    /** Columnas por las que se puede ordenar: el parámetro elige de esta lista, nunca el nombre real de la columna. */
    private static final Map<String, String> ORDEN = Map.of(
            "fechaentrega", "p.fecha_entrega",
            "fecharequerida", "p.fecha_requerida",
            "fecharealentrega", "p.fecha_conclusion",
            "importe", "p.importe",
            "proveedor", "pv.nombre");

    /**
     * Un pedido a proveedor. proveedor es la clave y proveedorNombre el nombre. fechaEntrega es la fecha límite de
     * Intelisis; fechaRealEntrega es su fecha de conclusión. sancion: null si el pedido no tiene sanciones.
     */
    public record PedidoResumen(Integer id, String folio, String proveedor, String proveedorNombre, String estatus,
                                LocalDate fechaRequerida, LocalDate fechaEntrega, LocalDate fechaRealEntrega,
                                BigDecimal importe, String tipoLicitacion, String noProcedimiento,
                                String noContratoInterno, String proyecto, ResumenSancion sancion) {
        PedidoResumen conSancion(ResumenSancion valor) {
            return new PedidoResumen(id, folio, proveedor, proveedorNombre, estatus, fechaRequerida, fechaEntrega,
                    fechaRealEntrega, importe, tipoLicitacion, noProcedimiento, noContratoInterno, proyecto, valor);
        }
    }

    /** Un lote recibido de una medicina. entrada es el folio de la entrada (Mov + MovID). */
    public record LoteArticulo(String lote, BigDecimal cantidad, LocalDate fechaCaducidad, LocalDate fechaElaboracion,
                               String entrada, LocalDate fechaRecepcion) {}

    /**
     * Un renglón del pedido. cantidadRecibida: entradas concluidas del pedido y esa clave; fechaRecepcion: la última.
     * importe = cantidad × costo (sin restar lo cancelado, como SIGEPA).
     */
    public record ArticuloPedido(String articulo, String descripcion, String claveCucop, String ordenSuministro,
                                 String unidad, BigDecimal cantidad, BigDecimal costo, BigDecimal importe,
                                 BigDecimal cantidadRecibida, LocalDate fechaRecepcion, List<LoteArticulo> lotes) {}

    /** Pedidos cuya fecha límite cae en un mes. Los meses sin entregas vienen con la lista vacía. */
    public record EntregasMes(int anio, int mes, int totalPedidos, BigDecimal importeTotal, List<PedidoResumen> pedidos) {}

    public record ProveedorOpcion(String clave, String nombre) {}

    public record Pagina<T>(List<T> contenido, int pagina, int tamanio, long totalElementos, int totalPaginas) {
        static <T> Pagina<T> de(List<T> contenido, int pagina, int tamanio, long total) {
            return new Pagina<>(contenido, pagina, tamanio, total, (int) Math.ceil((double) total / tamanio));
        }
    }

    /**
     * Filtros opcionales; null o vacío = sin filtro. desde/hasta: fecha límite (inclusivas). semaforos: estados de
     * entrega. contrato: número exacto; ejercicio solo junto con contrato. clave: con contrato, el renglón aplicado a la
     * bolsa debe ser de esa clave; sin contrato, basta con un renglón de esa clave. parcial: solo entregados en parte.
     */
    public record Filtro(String busqueda, String proveedor, String proyecto, String estatus, LocalDate desde,
                         LocalDate hasta, Set<String> semaforos, String contrato, Integer ejercicio, String clave,
                         boolean parcial, Set<Integer> ids) {
        public Filtro {
            busqueda = limpiar(busqueda);
            proveedor = limpiar(proveedor);
            proyecto = limpiar(proyecto);
            estatus = limpiar(estatus);
            contrato = limpiar(contrato);
            clave = limpiar(clave);
            semaforos = semaforos == null ? Set.of() : Set.copyOf(semaforos);
            ids = ids == null ? Set.of() : Set.copyOf(ids);
            for (String s : semaforos) {
                if (!SEMAFOROS.contains(s)) {
                    throw invalida("Semáforo no válido: '" + s + "'. Valores permitidos: " + String.join(", ", SEMAFOROS));
                }
            }
            if (ids.size() > MAX_IDS) {
                throw invalida("Se pueden consultar a lo más " + MAX_IDS + " pedidos por id");
            }
            if (ejercicio != null && contrato == null) {
                throw invalida("'ejercicio' solo se puede usar junto con 'contrato'");
            }
        }

        Filtro conRango(LocalDate nuevoDesde, LocalDate nuevoHasta) {
            return new Filtro(busqueda, proveedor, proyecto, estatus, nuevoDesde, nuevoHasta, semaforos, contrato,
                    ejercicio, clave, parcial, ids);
        }

        /** Sin estatus, fechas ni semáforo: el conteo por semáforo los ignora (igual que SIGEPA). */
        Filtro paraConteoSemaforo() {
            return new Filtro(busqueda, proveedor, proyecto, null, null, null, Set.of(), contrato, ejercicio, clave,
                    false, ids);
        }

        Filtro soloParciales() {
            return new Filtro(busqueda, proveedor, proyecto, estatus, desde, hasta, semaforos, contrato, ejercicio,
                    clave, true, ids);
        }

        private static String limpiar(String v) {
            return v == null || v.isBlank() ? null : v.trim();
        }
    }

    private final JdbcTemplate jdbc;
    private final ServicioSanciones sanciones;

    public ServicioPedidosProveedor(JdbcTemplate jdbc, ServicioSanciones sanciones) {
        this.jdbc = jdbc;
        this.sanciones = sanciones;
    }

    public Pagina<PedidoResumen> listar(Filtro filtro, String orden, String direccion, int pagina, int tamanio) {
        if (pagina < 0) {
            throw invalida("La página empieza en 0");
        }
        if (tamanio < 1 || tamanio > TAMANIO_MAXIMO) {
            throw invalida("El tamaño de página debe estar entre 1 y " + TAMANIO_MAXIMO);
        }
        validarRango(filtro);
        String ordenar = ordenarPor(orden, direccion);
        long total = contar(filtro);
        Condiciones w = condiciones(filtro);
        List<Object> params = new ArrayList<>(w.params());
        params.add(pagina * tamanio);
        params.add(tamanio);
        List<PedidoResumen> contenido = jdbc.query("SELECT " + COLUMNAS + DESDE + w.sql() + ordenar
                + " OFFSET ? ROWS FETCH NEXT ? ROWS ONLY", ServicioPedidosProveedor::mapear, params.toArray());
        return Pagina.de(conSanciones(contenido), pagina, tamanio, total);
    }

    /** Todos los pedidos que cumplen el filtro, sin paginar (la pantalla de SICOMED pagina y exporta en el navegador). */
    public List<PedidoResumen> todos(Filtro filtro, String orden, String direccion) {
        validarRango(filtro);
        String ordenar = ordenarPor(orden, direccion);
        if (contar(filtro) > TODOS_MAXIMO) {
            throw invalida("Hay más de " + TODOS_MAXIMO + " pedidos con estos filtros: acota la búsqueda.");
        }
        return conSanciones(buscarTodos(filtro, ordenar));
    }

    /** Pedidos por semáforo, con todos los semáforos (en 0 si no hay) y los entregados en parte ("parcial"). */
    public Map<String, Long> conteoSemaforos(Filtro filtro) {
        Filtro base = filtro.paraConteoSemaforo();
        Condiciones w = condiciones(base);
        List<Object> params = new ArrayList<>(parametrosSemaforo());
        params.addAll(w.params());
        Map<String, Long> conteo = new HashMap<>();
        jdbc.query("SELECT semaforo, COUNT(*) FROM (SELECT " + SEMAFORO + " AS semaforo" + DESDE + w.sql()
                + ") t GROUP BY semaforo", rs -> { conteo.put(rs.getString(1), rs.getLong(2)); }, params.toArray());
        Map<String, Long> resultado = new LinkedHashMap<>();
        for (String s : SEMAFOROS) {
            resultado.put(s, conteo.getOrDefault(s, 0L));
        }
        resultado.put("parcial", contar(base.soloParciales()));
        return resultado;
    }

    public PedidoResumen obtener(int id) {
        return conSanciones(List.of(buscarPorId(id))).getFirst();
    }

    /** Medicinas (renglones) del pedido con lo recibido y sus lotes. 404 si el pedido no existe. */
    public List<ArticuloPedido> articulos(int id) {
        buscarPorId(id);
        Map<String, List<LoteArticulo>> lotes = new HashMap<>();
        jdbc.query("""
                SELECT ep.clave, l.serie_lote, l.cantidad, l.fecha_caducidad, l.fecha_elaboracion, ep.mov, ep.mov_id,
                       ep.fecha_emision
                FROM intelisis_entrada_pedido_lote l
                JOIN intelisis_entrada_pedido ep ON ep.compra_id = l.compra_id AND ep.renglon_id = l.renglon_id
                WHERE ep.pedido_compra_id = ?
                ORDER BY ep.fecha_emision, l.fecha_caducidad, l.serie_lote""", rs -> {
            String entrada = ((rs.getString(6) == null ? "" : rs.getString(6)) + " "
                    + (rs.getString(7) == null ? "" : rs.getString(7))).trim();
            lotes.computeIfAbsent(rs.getString(1), k -> new ArrayList<>()).add(new LoteArticulo(rs.getString(2),
                    rs.getBigDecimal(3), fecha(rs, 4), fecha(rs, 5), entrada, fecha(rs, 8)));
        }, id);
        return jdbc.query("""
                SELECT pr.clave, pr.descripcion, pr.cucop, pr.orden_suministro, pr.unidad, pr.cantidad, pr.costo,
                       pr.cantidad * pr.costo AS importe, v.recibido, v.ultima_recepcion
                FROM v_pedido_partida pr
                JOIN v_pedido_partida_recibido v ON v.compra_id = pr.compra_id AND v.renglon = pr.renglon
                WHERE pr.compra_id = ?
                ORDER BY pr.renglon""",
                (rs, n) -> new ArticuloPedido(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getString(5), rs.getBigDecimal(6), rs.getBigDecimal(7), rs.getBigDecimal(8),
                        rs.getBigDecimal(9), fecha(rs, 10), lotes.getOrDefault(rs.getString(1), List.of())), id);
    }

    /** Pedidos con fecha límite entre hoy y dentro de 'dias' días, del más próximo al más lejano. */
    public List<PedidoResumen> proximasEntregas(Filtro filtro, int dias) {
        if (dias < 1 || dias > DIAS_MAXIMOS) {
            throw invalida("'dias' debe estar entre 1 y " + DIAS_MAXIMOS);
        }
        LocalDate hoy = LocalDate.now();
        return buscarTodos(filtro.conRango(hoy, hoy.plusDays(dias)), ordenarPor("fechaEntrega", "asc"));
    }

    /** Entregas agrupadas por mes de la fecha límite, desde 'inicio' y durante 'meses' meses (incluye meses vacíos). */
    public List<EntregasMes> entregasPorMes(Filtro filtro, YearMonth inicio, int meses) {
        if (meses < 1 || meses > MESES_MAXIMOS) {
            throw invalida("'meses' debe estar entre 1 y " + MESES_MAXIMOS);
        }
        YearMonth fin = inicio.plusMonths(meses - 1);
        List<PedidoResumen> pedidos = buscarTodos(filtro.conRango(inicio.atDay(1), fin.atEndOfMonth()),
                ordenarPor("fechaEntrega", "asc"));
        Map<YearMonth, List<PedidoResumen>> porMes = new LinkedHashMap<>();
        for (int i = 0; i < meses; i++) {
            porMes.put(inicio.plusMonths(i), new ArrayList<>());
        }
        for (PedidoResumen p : pedidos) {
            porMes.get(YearMonth.from(p.fechaEntrega())).add(p);
        }
        return porMes.entrySet().stream()
                .map(e -> new EntregasMes(e.getKey().getYear(), e.getKey().getMonthValue(), e.getValue().size(),
                        e.getValue().stream().map(PedidoResumen::importe).filter(Objects::nonNull)
                                .reduce(BigDecimal.ZERO, BigDecimal::add), e.getValue()))
                .toList();
    }

    /** Proveedores con al menos un pedido de farmacia, para el filtro. */
    public List<ProveedorOpcion> proveedores() {
        return jdbc.query("""
                SELECT pv.proveedor, pv.nombre
                FROM v_proveedor pv
                WHERE EXISTS (SELECT 1 FROM v_pedido p WHERE p.proveedor = pv.proveedor AND %s)
                ORDER BY ISNULL(pv.nombre, pv.proveedor)""".formatted(SOLO_MEDICINAS),
                (rs, n) -> new ProveedorOpcion(rs.getString(1), rs.getString(2)));
    }

    // ------------------------------------------------------------------ consultas

    private PedidoResumen buscarPorId(int id) {
        return jdbc.query("SELECT " + COLUMNAS + DESDE + " WHERE p.compra_id = ? AND " + SOLO_MEDICINAS,
                        ServicioPedidosProveedor::mapear, id).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No existe un pedido a proveedor con id " + id));
    }

    private List<PedidoResumen> buscarTodos(Filtro filtro, String ordenar) {
        Condiciones w = condiciones(filtro);
        return jdbc.query("SELECT " + COLUMNAS + DESDE + w.sql() + ordenar, ServicioPedidosProveedor::mapear, w.params().toArray());
    }

    private long contar(Filtro filtro) {
        Condiciones w = condiciones(filtro);
        Long total = jdbc.queryForObject("SELECT COUNT(*)" + DESDE + w.sql(), Long.class, w.params().toArray());
        return total == null ? 0 : total;
    }

    private List<PedidoResumen> conSanciones(List<PedidoResumen> pedidos) {
        Map<Integer, ResumenSancion> resumen = sanciones.resumenes(pedidos.stream().map(PedidoResumen::id).toList());
        return pedidos.stream().map(p -> resumen.containsKey(p.id()) ? p.conSancion(resumen.get(p.id())) : p).toList();
    }

    private record Condiciones(String sql, List<Object> params) {}

    /** Arma el WHERE solo con los filtros presentes. Los valores siempre viajan como parámetros. */
    private static Condiciones condiciones(Filtro f) {
        StringBuilder sql = new StringBuilder(" WHERE " + SOLO_MEDICINAS);
        List<Object> params = new ArrayList<>();
        if (f.busqueda() != null) {
            sql.append(" AND (p.mov_id LIKE ? OR p.proveedor LIKE ? OR pv.nombre LIKE ? OR p.contrato LIKE ?"
                    + " OR p.no_procedimiento LIKE ?"
                    + " OR EXISTS (SELECT 1 FROM v_pedido_partida d WHERE d.compra_id = p.compra_id"
                    + "            AND d.orden_suministro LIKE ?))");
            String patron = "%" + f.busqueda() + "%";
            Collections.addAll(params, patron, patron, patron, patron, patron, patron);
        }
        if (f.proveedor() != null) {
            sql.append(" AND p.proveedor = ?");
            params.add(f.proveedor());
        }
        if (f.proyecto() != null) {
            sql.append(" AND p.proyecto = ?");
            params.add(f.proyecto());
        }
        if (f.estatus() != null) {
            sql.append(" AND p.estatus = ?");
            params.add(f.estatus());
        }
        if (f.desde() != null) {
            sql.append(" AND p.fecha_entrega >= ?");
            params.add(Date.valueOf(f.desde()));
        }
        if (f.hasta() != null) {
            sql.append(" AND p.fecha_entrega <= ?");
            params.add(Date.valueOf(f.hasta()));
        }
        if (!f.semaforos().isEmpty()) {
            sql.append(" AND (").append(SEMAFORO).append(") IN (").append(marcadores(f.semaforos().size())).append(")");
            params.addAll(parametrosSemaforo());
            params.addAll(f.semaforos());
        }
        if (f.parcial()) {
            sql.append(" AND ").append(PARCIAL);
        }
        if (!f.ids().isEmpty()) {
            sql.append(" AND p.compra_id IN (").append(marcadores(f.ids().size())).append(")");
            params.addAll(f.ids());
        }
        if (f.contrato() != null) {
            // Renglones del pedido que consumen una bolsa (vigente o terminada) de ese contrato
            sql.append(" AND EXISTS (SELECT 1 FROM v_pedido_partida pc"
                    + " JOIN v_contrato b ON b.compra_id = pc.contrato_compra_id"
                    + " WHERE pc.compra_id = p.compra_id AND b.estatus IN ('PENDIENTE', 'CONCLUIDO') AND b.contrato = ?");
            params.add(f.contrato());
            if (f.ejercicio() != null) {
                sql.append(" AND b.ejercicio = ?");
                params.add(f.ejercicio());
            }
            if (f.clave() != null) {
                sql.append(" AND pc.clave = ?");
                params.add(f.clave());
            }
            sql.append(")");
        } else if (f.clave() != null) {
            sql.append(" AND EXISTS (SELECT 1 FROM v_pedido_partida dc WHERE dc.compra_id = p.compra_id AND dc.clave = ?)");
            params.add(f.clave());
        }
        return new Condiciones(sql.toString(), params);
    }

    /** "Hoy" es la fecha del servidor; el frontend usa la del navegador (misma zona horaria en el hospital). */
    private static List<Object> parametrosSemaforo() {
        LocalDate hoy = LocalDate.now();
        return List.of(Date.valueOf(hoy), Date.valueOf(hoy.plusDays(DIAS_AVISO)));
    }

    /** El nombre de columna sale de la lista blanca, nunca del texto que manda el usuario; compra_id desempata. */
    private static String ordenarPor(String orden, String direccion) {
        String columna = ORDEN.get(orden == null ? "" : orden.toLowerCase());
        if (columna == null) {
            throw invalida("Orden no válido: '" + orden + "'. Valores permitidos: fechaEntrega, fechaRequerida, "
                    + "fechaRealEntrega, importe, proveedor");
        }
        String d = switch (direccion == null ? "" : direccion.toLowerCase()) {
            case "asc" -> "ASC";
            case "desc" -> "DESC";
            default -> throw invalida("'direccion' debe ser asc o desc");
        };
        return " ORDER BY " + columna + " " + d + ", p.compra_id " + d;
    }

    private static void validarRango(Filtro f) {
        if (f.desde() != null && f.hasta() != null && f.desde().isAfter(f.hasta())) {
            throw invalida("'desde' no puede ser posterior a 'hasta'");
        }
    }

    private static PedidoResumen mapear(ResultSet rs, int fila) throws SQLException {
        return new PedidoResumen(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                fecha(rs, 6), fecha(rs, 7), fecha(rs, 8), rs.getBigDecimal(9), rs.getString(10), rs.getString(11),
                rs.getString(12), rs.getString(13), null);
    }

    private static String marcadores(int n) {
        return String.join(",", Collections.nCopies(n, "?"));
    }

    private static LocalDate fecha(ResultSet rs, int columna) throws SQLException {
        Date d = rs.getDate(columna);
        return d == null ? null : d.toLocalDate();
    }

    private static ResponseStatusException invalida(String mensaje) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, mensaje);
    }
}
