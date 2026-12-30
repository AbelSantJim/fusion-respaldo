package com.example.backend.seguimiento.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.example.backend.sanciones.model.TipoOficio;
import com.example.backend.sanciones.service.ServicioSanciones;

/**
 * Datos del pedido para el oficio de sanción (viene de SIGEPA). Lee las copias de Intelisis (v_pedido,
 * v_pedido_partida, intelisis_entrada_pedido), las decisiones de Farmacia y los textos oficio.* de
 * sancion_parametro (V100).
 * <p>
 * Diferencia con SIGEPA: la copia de las entradas no dice a qué renglón del pedido se aplicó cada una, solo la clave.
 * Cada entrada se pone en el primer renglón del pedido con esa clave, igual que en el cálculo de sanciones.
 */
@Repository
public class OficioRepository {

    public record PedidoOficio(long id, String folio, String proveedor, String contrato, LocalDate fechaEntrega) {}

    /**
     * Renglón del pedido con sus entradas CONCLUIDAS (de una orden cerrada, solo las que llegaron hasta el cierre).
     * cantidad ya descuenta lo cancelado en Intelisis, salvo en las órdenes decididas. decididaEl: día de la primera
     * decisión de su orden (lo que faltaba ese día lleva deductiva); null si nadie la ha decidido.
     */
    public record RenglonPedido(long id, String clave, String descripcion, String ordenSuministro, BigDecimal cantidad,
                                BigDecimal costo, List<EntradaRenglon> entradas, LocalDate decididaEl) {
        public RenglonPedido(long id, String clave, String descripcion, String ordenSuministro, BigDecimal cantidad,
                             BigDecimal costo, List<EntradaRenglon> entradas) {
            this(id, clave, descripcion, ordenSuministro, cantidad, costo, entradas, null);
        }
    }

    /** fecha null si la entrada no la tiene capturada. */
    public record EntradaRenglon(LocalDate fecha, BigDecimal cantidad, String factura, String movimiento) {}

    private final JdbcClient db;

    public OficioRepository(JdbcClient db) {
        this.db = db;
    }

    /** Parámetros de un prefijo (oficio.* u oficio_deductiva.*), con la clave sin el prefijo → valor. */
    public Map<String, String> parametros(String prefijo) {
        Map<String, String> valores = new HashMap<>();
        db.sql("SELECT clave, valor FROM sancion_parametro WHERE clave LIKE :prefijo")
                .param("prefijo", prefijo.replace("_", "[_]") + ".%")
                .query((ResultSet rs) -> {
                    valores.put(rs.getString("clave").substring(prefijo.length() + 1), rs.getString("valor").trim());
                });
        return valores;
    }

    public Optional<PedidoOficio> pedido(long id) {
        return db.sql("""
                        SELECT p.compra_id, p.mov_id, ISNULL(pv.nombre, p.proveedor) AS proveedor,
                               LTRIM(RTRIM(p.contrato)) AS contrato, %s AS fecha_entrega
                        FROM v_pedido p
                        LEFT JOIN v_proveedor pv ON pv.proveedor = p.proveedor
                        WHERE p.compra_id = :id""".formatted(ServicioSanciones.LIMITE))
                .param("id", id)
                .query((rs, n) -> new PedidoOficio(rs.getLong("compra_id"), rs.getString("mov_id"),
                        rs.getString("proveedor"), vacioANulo(rs.getString("contrato")), fecha(rs, "fecha_entrega")))
                .optional();
    }

    public List<RenglonPedido> renglones(long pedidoId, TipoOficio tipo, Long expedienteId) {
        return renglones(pedidoId, tipo, expedienteId, null);
    }

    /**
     * Renglones del pedido en el orden de Intelisis, cada uno con sus entradas en orden de llegada. ATRASO: todos (la
     * pena también se cobra de las órdenes que Farmacia canceló); DEDUCTIVA: solo los de órdenes decididas (canceladas o
     * con prórroga), los del oficio de ese expediente o, sin expediente, los que todavía no salen en un oficio de
     * deductiva. ordenSuministro: en el de pena, solo los renglones de esa orden ('' = sin orden capturada); null =
     * todos. En las órdenes decididas cuenta lo que se pidió, aunque Intelisis cancele después las cantidades; de las
     * cerradas (canceladas o con la prórroga acabada) solo van las entradas que llegaron hasta el cierre.
     */
    public List<RenglonPedido> renglones(long pedidoId, TipoOficio tipo, Long expedienteId, String ordenSuministro) {
        // Entradas por clave; van al primer renglón del pedido con esa clave
        Map<String, List<EntradaRenglon>> entradas = new HashMap<>();
        db.sql("""
                        SELECT ep.clave, ep.fecha_emision, ep.cantidad, ep.no_factura,
                               LTRIM(RTRIM(ep.mov + ' ' + ISNULL(ep.mov_id, ''))) AS movimiento
                        FROM intelisis_entrada_pedido ep
                        WHERE ep.pedido_compra_id = :pedidoId
                        ORDER BY ep.fecha_emision, ep.compra_id, ep.renglon_id""")
                .param("pedidoId", pedidoId)
                .query((ResultSet rs) -> {
                    entradas.computeIfAbsent(rs.getString("clave"), k -> new ArrayList<>())
                            .add(new EntradaRenglon(fecha(rs, "fecha_emision"), cero(rs.getBigDecimal("cantidad")),
                                    rs.getString("no_factura"), rs.getString("movimiento")));
                });

        Map<String, Long> primerRenglon = new HashMap<>();
        db.sql("""
                        SELECT clave, MIN(renglon) AS renglon FROM v_pedido_partida
                        WHERE compra_id = :pedidoId GROUP BY clave""")
                .param("pedidoId", pedidoId)
                .query((ResultSet rs) -> {
                    primerRenglon.put(rs.getString("clave"), rs.getBigDecimal("renglon").longValue());
                });

        String orden = "ISNULL(LTRIM(RTRIM(pr.orden_suministro)), '')";
        // Decisión vigente de la orden del renglón (a lo más una: índice único filtrado)
        String decision = """
                LEFT JOIN decision_orden_suministro dc ON dc.pedido_compra_id = pr.compra_id
                     AND dc.orden_suministro = %s AND dc.baja_en IS NULL""".formatted(orden);
        String deductiva = expedienteId != null ? " AND dc.expediente_id = :expediente"
                : " AND NOT EXISTS (SELECT 1 FROM sancion_expediente sx WHERE sx.id = dc.expediente_id"
                        + " AND sx.baja_en IS NULL)";
        LocalDate hoy = LocalDate.now();
        Map<Long, RenglonPedido> renglones = new LinkedHashMap<>();
        db.sql("""
                        SELECT pr.renglon, pr.clave, pr.descripcion, pr.orden_suministro,
                               CASE WHEN dc.id IS NOT NULL THEN pr.cantidad ELSE pr.cantidad - pr.cancelada END AS cantidad,
                               ISNULL(pr.costo, 0) AS costo, dc.decision, dc.fecha_decision, dc.esperar_hasta,
                               dc.tipo_cancelacion, dc.fecha_primera_decision
                        FROM v_pedido_partida pr
                        %s
                        WHERE pr.compra_id = :pedidoId%s%s
                        ORDER BY pr.renglon""".formatted(decision,
                        tipo == TipoOficio.DEDUCTIVA ? " AND dc.id IS NOT NULL" + deductiva : "",
                        ordenSuministro == null ? "" : " AND " + orden + " = :orden"))
                .param("pedidoId", pedidoId)
                .param("orden", ordenSuministro)
                .param("expediente", expedienteId)
                .query((ResultSet rs) -> {
                    long renglon = rs.getBigDecimal("renglon").longValue();
                    String clave = rs.getString("clave");
                    List<EntradaRenglon> suyas = Long.valueOf(renglon).equals(primerRenglon.get(clave))
                            ? entradas.getOrDefault(clave, List.of()) : List.of();
                    LocalDate cierre = ServicioSanciones.cierre(rs.getString("decision"), fecha(rs, "fecha_decision"),
                            fecha(rs, "esperar_hasta"), rs.getString("tipo_cancelacion"), hoy);
                    if (cierre != null) {
                        suyas = suyas.stream().filter(e -> e.fecha() == null || !e.fecha().isAfter(cierre)).toList();
                    }
                    renglones.put(renglon, new RenglonPedido(renglon, clave, rs.getString("descripcion"),
                            rs.getString("orden_suministro"), cero(rs.getBigDecimal("cantidad")),
                            cero(rs.getBigDecimal("costo")), suyas, fecha(rs, "fecha_primera_decision")));
                });
        return List.copyOf(renglones.values());
    }

    private static LocalDate fecha(ResultSet rs, String columna) throws SQLException {
        Date d = rs.getDate(columna);
        return d == null ? null : d.toLocalDate();
    }

    private static BigDecimal cero(BigDecimal valor) {
        return valor == null ? BigDecimal.ZERO : valor;
    }

    private static String vacioANulo(String texto) {
        return texto == null || texto.isBlank() ? null : texto;
    }
}
