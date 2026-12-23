package com.example.backend.contratos.service;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Partidas de contrato y Contratos (módulo de Contratos de SIGEPA, V90). Solo lee las copias de Intelisis: una bolsa es
 * una fila de intelisis_contrato (Contrato Abierto, Plurianual, Ampliacion Contrato o Contrato) y sus renglones están en
 * intelisis_contrato_partida. El consumo sale de la vista v_consumo_contrato_partida: pedido = renglones de pedidos no
 * cancelados ni sin afectar que apuntan a la bolsa; recibido = solo entradas concluidas (recepción confirmada).
 */
@Service
public class ServicioPartidasContrato {

    /** Bolsas que cuentan: vigentes o concluidas. */
    static final String BOLSA_VALIDA = "b.estatus IN ('PENDIENTE', 'CONCLUIDO')";

    private final JdbcTemplate jdbc;

    public ServicioPartidasContrato(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Una partida (clave) de un contrato en un ejercicio, con su consumo. Mismos nombres que ContratoItem de SIGEPA. */
    public record ContratoItem(String numeroContrato, String clave, String cucop, String descripcion, String anioCompra,
                               String numeroProcedimiento, BigDecimal min, BigDecimal max, String proveedor,
                               String proveedorClave, String empresa, BigDecimal precioUnitario,
                               BigDecimal importeMinimo, BigDecimal importeMaximo, BigDecimal pedido,
                               BigDecimal recibido, BigDecimal porcentajeConsumido) {}

    /**
     * Una bolsa de un número de contrato con sus totales (encabezado del detalle de Contratos). importePedido e
     * importeRecibido incluyen lo de pedidos que no se copian renglón por renglón (otros almacenes o artículos que no
     * son medicina, V91); esa parte va aparte en importePedidoOtros e importeRecibidoOtros.
     */
    public record BolsaContrato(int id, String mov, String folio, Integer ejercicio, String noProcedimiento,
                                String estatus, LocalDate fechaEmision, LocalDate vigenteA, String proveedorClave,
                                String proveedorNombre, String empresa, int medicinas, BigDecimal importeMinimo,
                                BigDecimal importeMaximo, BigDecimal importePedido, BigDecimal importeRecibido,
                                BigDecimal importePedidoOtros, BigDecimal importeRecibidoOtros) {}

    /** Un pedido que consume alguna bolsa del contrato. importe: Σ (cantidad − cancelada) × costo de esos renglones. */
    public record PedidoDeContrato(int id, String folio, String estatus, LocalDate fechaEmision,
                                   LocalDate fechaRequerida, LocalDate fechaEntrega, LocalDate fechaConclusion,
                                   String noProcedimiento, BigDecimal importe, List<MedicinaDePedido> medicinas) {}

    /** Una clave del pedido aplicada a la bolsa, con lo recibido (entradas concluidas). */
    public record MedicinaDePedido(String clave, String descripcion, String ordenSuministro, String bolsa,
                                   BigDecimal cantidad, BigDecimal recibido, LocalDate ultimaRecepcion,
                                   BigDecimal costo) {}

    /**
     * Partidas de contratos de farmacia y almacén: una fila por número de contrato, ejercicio y clave; si hay varias
     * bolsas (p. ej. contrato y ampliación), la más reciente. Solo bolsas vigentes o concluidas con número de contrato.
     * El criterio de "farmacia y almacén" ya lo aplicó la sincronización al copiar los renglones.
     */
    public List<ContratoItem> partidas(Integer ejercicio) {
        List<Object> params = new ArrayList<>();
        String filtro = "";
        if (ejercicio != null) {
            filtro = " AND b.ejercicio = ?";
            params.add(ejercicio);
        }
        return jdbc.query("""
                WITH partidas AS (
                    SELECT b.contrato, cp.clave, cp.cucop, cp.descripcion, b.ejercicio, b.no_procedimiento, cp.minimo,
                           cp.maximo, pv.nombre AS proveedor, b.proveedor AS proveedor_clave, b.empresa, cp.costo,
                           -- Más lo de pedidos que no se copian renglón por renglón (otros almacenes, material; V91).
                           ISNULL(v.pedido, 0) + ISNULL(cp.pedido_no_copiado, 0) AS pedido,
                           ISNULL(v.recibido, 0) + ISNULL(cp.recibido_no_copiado, 0) AS recibido,
                           CASE WHEN ISNULL(cp.maximo, 0) > 0
                                THEN ROUND(CAST(ISNULL(v.recibido, 0) + ISNULL(cp.recibido_no_copiado, 0) AS DECIMAL(18, 4))
                                           * 100.0 / cp.maximo, 1)
                                ELSE 0.0 END AS porcentaje_consumido,
                           ROW_NUMBER() OVER (PARTITION BY b.contrato, b.ejercicio, cp.clave
                                              ORDER BY b.fecha_emision DESC, b.compra_id DESC, cp.renglon) AS fila
                    FROM intelisis_contrato b
                    JOIN intelisis_contrato_partida cp ON cp.compra_id = b.compra_id
                    LEFT JOIN intelisis_proveedor pv ON pv.proveedor = b.proveedor
                    LEFT JOIN v_consumo_contrato_partida v ON v.compra_id = cp.compra_id AND v.renglon = cp.renglon
                    WHERE %s AND b.contrato IS NOT NULL%s
                )
                SELECT contrato, clave, cucop, descripcion, ejercicio, no_procedimiento, minimo, maximo, proveedor,
                       proveedor_clave, empresa, costo, minimo * costo AS importe_minimo, maximo * costo AS importe_maximo,
                       pedido, recibido, porcentaje_consumido
                FROM partidas
                WHERE fila = 1
                ORDER BY ejercicio DESC, clave""".formatted(BOLSA_VALIDA, filtro),
                (rs, n) -> new ContratoItem(rs.getString("contrato"), rs.getString("clave"), rs.getString("cucop"),
                        rs.getString("descripcion"), rs.getString("ejercicio"), rs.getString("no_procedimiento"),
                        rs.getBigDecimal("minimo"), rs.getBigDecimal("maximo"), rs.getString("proveedor"),
                        rs.getString("proveedor_clave"), rs.getString("empresa"), rs.getBigDecimal("costo"),
                        rs.getBigDecimal("importe_minimo"), rs.getBigDecimal("importe_maximo"), rs.getBigDecimal("pedido"),
                        rs.getBigDecimal("recibido"), rs.getBigDecimal("porcentaje_consumido")),
                params.toArray());
    }

    /** Bolsas vigentes o concluidas de un número de contrato, de la más reciente a la más antigua, con sus importes. */
    public List<BolsaContrato> bolsas(String contrato) {
        String numero = obligatorio(contrato);
        return jdbc.query("""
                SELECT b.compra_id, b.mov, b.mov_id, b.ejercicio, b.no_procedimiento, b.estatus, b.fecha_emision,
                       b.vigente_a, b.proveedor, pv.nombre, b.empresa, t.medicinas, t.importe_minimo, t.importe_maximo,
                       t.importe_pedido, t.importe_recibido, t.importe_pedido_otros, t.importe_recibido_otros
                FROM intelisis_contrato b
                LEFT JOIN intelisis_proveedor pv ON pv.proveedor = b.proveedor
                OUTER APPLY (
                    SELECT COUNT(DISTINCT cp.clave) AS medicinas,
                           ISNULL(SUM(cp.minimo * cp.costo), 0) AS importe_minimo,
                           ISNULL(SUM(cp.maximo * cp.costo), 0) AS importe_maximo,
                           ISNULL(SUM((v.pedido + ISNULL(cp.pedido_no_copiado, 0)) * cp.costo), 0) AS importe_pedido,
                           ISNULL(SUM((v.recibido + ISNULL(cp.recibido_no_copiado, 0)) * cp.costo), 0) AS importe_recibido,
                           ISNULL(SUM(cp.pedido_no_copiado * cp.costo), 0) AS importe_pedido_otros,
                           ISNULL(SUM(cp.recibido_no_copiado * cp.costo), 0) AS importe_recibido_otros
                    FROM intelisis_contrato_partida cp
                    JOIN v_consumo_contrato_partida v ON v.compra_id = cp.compra_id AND v.renglon = cp.renglon
                    WHERE cp.compra_id = b.compra_id
                ) t
                WHERE %s AND b.contrato = ?
                ORDER BY b.ejercicio DESC, b.fecha_emision DESC, b.compra_id DESC""".formatted(BOLSA_VALIDA),
                (rs, n) -> new BolsaContrato(rs.getInt(1), rs.getString(2), rs.getString(3), entero(rs, 4), rs.getString(5),
                        rs.getString(6), fecha(rs, 7), fecha(rs, 8), rs.getString(9), rs.getString(10), rs.getString(11),
                        rs.getInt(12), rs.getBigDecimal(13), rs.getBigDecimal(14), rs.getBigDecimal(15), rs.getBigDecimal(16),
                        rs.getBigDecimal(17), rs.getBigDecimal(18)),
                numero);
    }

    /**
     * Pedidos con algún renglón aplicado a una bolsa vigente o concluida del contrato (de un ejercicio, si se indica),
     * del más reciente al más antiguo. Incluye cancelados y sin afectar; el importe solo suma los demás.
     */
    public List<PedidoDeContrato> pedidos(String contrato, Integer ejercicio) {
        String numero = obligatorio(contrato);
        List<Object> params = new ArrayList<>(List.of(numero));
        String filtro = "";
        if (ejercicio != null) {
            filtro = " AND b.ejercicio = ?";
            params.add(ejercicio);
        }
        List<Object[]> renglones = jdbc.query("""
                SELECT p.compra_id, p.mov_id, p.estatus, p.fecha_emision, p.fecha_requerida, p.fecha_entrega,
                       p.fecha_conclusion, p.no_procedimiento, pp.clave, cp.descripcion, pp.orden_suministro,
                       b.mov + ' ' + ISNULL(b.mov_id, '') AS bolsa, pp.cantidad - ISNULL(pp.cancelada, 0) AS cantidad,
                       v.recibido, v.ultima_recepcion, pp.costo
                FROM intelisis_contrato b
                JOIN intelisis_pedido_partida pp ON pp.contrato_compra_id = b.compra_id
                JOIN intelisis_pedido p ON p.compra_id = pp.compra_id
                JOIN v_pedido_partida_recibido v ON v.compra_id = pp.compra_id AND v.renglon = pp.renglon
                OUTER APPLY (SELECT TOP 1 x.descripcion FROM intelisis_contrato_partida x
                             WHERE x.compra_id = b.compra_id AND x.clave = pp.clave) cp
                WHERE %s AND b.contrato = ?%s
                ORDER BY p.fecha_emision DESC, p.compra_id DESC, pp.renglon""".formatted(BOLSA_VALIDA, filtro),
                (rs, n) -> new Object[]{rs.getInt(1), rs.getString(2), rs.getString(3), fecha(rs, 4), fecha(rs, 5),
                        fecha(rs, 6), fecha(rs, 7), rs.getString(8),
                        new MedicinaDePedido(rs.getString(9), rs.getString(10), rs.getString(11), rs.getString(12),
                                cero(rs.getBigDecimal(13)), cero(rs.getBigDecimal(14)), fecha(rs, 15), rs.getBigDecimal(16))},
                params.toArray());

        List<PedidoDeContrato> pedidos = new ArrayList<>();
        Integer actual = null;
        List<MedicinaDePedido> medicinas = null;
        Object[] encabezado = null;
        for (Object[] r : renglones) {
            if (!r[0].equals(actual)) {
                if (encabezado != null) {
                    pedidos.add(pedido(encabezado, medicinas));
                }
                actual = (Integer) r[0];
                encabezado = r;
                medicinas = new ArrayList<>();
            }
            medicinas.add((MedicinaDePedido) r[8]);
        }
        if (encabezado != null) {
            pedidos.add(pedido(encabezado, medicinas));
        }
        return pedidos;
    }

    private static PedidoDeContrato pedido(Object[] e, List<MedicinaDePedido> medicinas) {
        String estatus = (String) e[2];
        boolean cuenta = !"CANCELADO".equals(estatus) && !"SINAFECTAR".equals(estatus);
        BigDecimal importe = BigDecimal.ZERO;
        if (cuenta) {
            for (MedicinaDePedido m : medicinas) {
                importe = importe.add(m.cantidad().multiply(m.costo() == null ? BigDecimal.ZERO : m.costo()));
            }
        }
        return new PedidoDeContrato((Integer) e[0], (String) e[1], estatus, (LocalDate) e[3], (LocalDate) e[4],
                (LocalDate) e[5], (LocalDate) e[6], (String) e[7], importe, medicinas);
    }

    static String obligatorio(String contrato) {
        if (contrato == null || contrato.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Falta el número de contrato.");
        }
        return contrato.trim();
    }

    static LocalDate fecha(ResultSet rs, int columna) throws SQLException {
        Date d = rs.getDate(columna);
        return d == null ? null : d.toLocalDate();
    }

    static Integer entero(ResultSet rs, int columna) throws SQLException {
        int v = rs.getInt(columna);
        return rs.wasNull() ? null : v;
    }

    static BigDecimal cero(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
