package com.example.backend.proveedores.service;

import com.example.backend.sanciones.service.CalculadoraSanciones;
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Proveedores que surten medicinas (partida 25301): sus contratos, sus pedidos y las sanciones por atraso (módulo de
 * SIGEPA integrado a SICOMED). Solo lee las copias de Intelisis (intelisis_*); nunca consulta Intelisis en vivo.
 * <ul>
 *   <li>Contrato: el número visible (NoContratoInterno) de un proveedor; una bolsa sin número es un contrato propio.
 *       Cada bolsa (Contrato Abierto, Plurianual, Ampliación) es un periodo con sus propios máximos.</li>
 *   <li>Recibido = entradas CONCLUIDAS aplicadas al pedido (cualquier movimiento): solo la recepción confirmada cuenta
 *       como consumo.</li>
 * </ul>
 */
@Service
public class ServicioProveedores {

    /** Renglón de medicina: partida 25301 (Art.ObjetoGasto en Intelisis). */
    private static final String MEDICINA = "'25301'";

    /** Bolsa vigente o concluida con al menos un renglón de medicina. */
    private static final String BOLSA_DE_MEDICINAS = """
            b.estatus IN ('PENDIENTE', 'CONCLUIDO')
            AND EXISTS (SELECT 1 FROM v_contrato_partida cp WHERE cp.compra_id = b.compra_id AND cp.partida = %s)"""
            .formatted(MEDICINA);

    /** Pedido con al menos un renglón de medicina. */
    private static final String PEDIDO_DE_MEDICINAS =
            "EXISTS (SELECT 1 FROM v_pedido_partida pm WHERE pm.compra_id = p.compra_id AND pm.partida = " + MEDICINA + ")";

    /** Llave del contrato de una bolsa b: su número o, si no tiene, la propia bolsa. */
    private static final String CONTRATO_DE_BOLSA =
            "ISNULL(b.empresa, '') + '|' + ISNULL(b.contrato, 'BOLSA-' + CAST(b.compra_id AS VARCHAR(12)))";

    /** Recibido (rc.recibido) de la clave del renglón pr: entradas concluidas aplicadas a su pedido. */
    private static final String RECIBIDO_DE_CLAVE = """
            OUTER APPLY (SELECT ISNULL(SUM(ep.cantidad), 0) AS recibido FROM intelisis_entrada_pedido ep
                         WHERE ep.pedido_compra_id = pr.compra_id AND ep.clave = pr.clave) rc""";

    private final JdbcTemplate jdbc;
    private final ServicioSanciones servicioSanciones;

    public ServicioProveedores(JdbcTemplate jdbc, ServicioSanciones servicioSanciones) {
        this.jdbc = jdbc;
        this.servicioSanciones = servicioSanciones;
    }

    public record ProveedorResumen(String clave, String nombre, String rfc, long contratos, long pedidos,
                                   long pedidosConSancion, BigDecimal totalSancion) {}

    /**
     * Importes de una bolsa calculados solo con sus renglones de medicina; null si a algún renglón le falta el dato.
     * contrato: su número (null si la bolsa no lo tiene capturado).
     */
    public record PeriodoContrato(int compraId, String contrato, String tipoPeriodo, Integer ejercicio,
                                  String procedimiento, String estatus, BigDecimal importeMaximo,
                                  BigDecimal importeRecibido) {}

    public record PedidoConSancion(int compraId, String folio, String contrato, LocalDate fechaEntrega,
                                   LocalDate fechaLimite, String estatus, int diasAtraso, boolean enCurso,
                                   BigDecimal pena, BigDecimal deduccion, BigDecimal total) {}

    public record ProveedorDetalle(ProveedorResumen proveedor, List<PeriodoContrato> contratos,
                                   List<PedidoConSancion> sanciones) {}

    /** Proveedores con al menos un contrato o pedido de medicinas, con el resumen de sus sanciones. */
    public List<ProveedorResumen> listar() {
        Map<String, Long> contratos = contratosPorProveedor(null);

        Map<String, List<Integer>> pedidos = new HashMap<>();
        jdbc.query("SELECT p.proveedor, p.compra_id FROM v_pedido p WHERE p.proveedor IS NOT NULL AND " + PEDIDO_DE_MEDICINAS,
                rs -> { pedidos.computeIfAbsent(rs.getString(1), k -> new ArrayList<>()).add(rs.getInt(2)); });

        Map<Integer, CalculadoraSanciones.Calculo> sanciones =
                sanciones(pedidos.values().stream().flatMap(List::stream).toList());

        List<ProveedorResumen> resultado = new ArrayList<>();
        jdbc.query("SELECT proveedor, nombre, rfc FROM v_proveedor ORDER BY nombre, proveedor", rs -> {
            String clave = rs.getString(1);
            if (!contratos.containsKey(clave) && !pedidos.containsKey(clave)) {
                return;
            }
            List<Integer> suyos = pedidos.getOrDefault(clave, List.of());
            resultado.add(resumen(clave, rs.getString(2), rs.getString(3), contratos.getOrDefault(clave, 0L), suyos, sanciones));
        });
        return resultado;
    }

    /** Detalle de un proveedor de medicinas; 404 si no tiene contratos ni pedidos de medicinas. */
    public ProveedorDetalle detalle(String clave) {
        List<Object[]> proveedor = jdbc.query("SELECT nombre, rfc FROM v_proveedor WHERE proveedor = ?",
                (rs, n) -> new Object[]{rs.getString(1), rs.getString(2)}, clave);
        List<PeriodoContrato> periodos = periodos(clave);
        List<PedidoFarmacia> pedidos = pedidos(clave);
        if (proveedor.isEmpty() || (periodos.isEmpty() && pedidos.isEmpty())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No hay un proveedor de medicinas con la clave " + clave);
        }
        List<Integer> ids = pedidos.stream().map(PedidoFarmacia::compraId).toList();
        Map<Integer, CalculadoraSanciones.Calculo> sanciones = sanciones(ids);
        long contratos = contratosPorProveedor(clave).getOrDefault(clave, 0L);

        List<PedidoConSancion> conSancion = new ArrayList<>();
        for (PedidoFarmacia p : pedidos) {
            CalculadoraSanciones.Calculo s = sanciones.get(p.compraId());
            if (s != null) {
                conSancion.add(new PedidoConSancion(p.compraId(), p.folio(), p.contrato(), p.fechaEntrega(), p.fechaLimite(),
                        p.estatus(), s.diasAtraso(), s.enCurso(), s.totalPena(), s.totalDeduccion(),
                        s.totalPena().add(s.totalDeduccion())));
            }
        }
        return new ProveedorDetalle(resumen(clave, (String) proveedor.get(0)[0], (String) proveedor.get(0)[1], contratos, ids,
                sanciones), periodos, conSancion);
    }

    /** Contratos de medicinas de cada proveedor (o solo del indicado). */
    private Map<String, Long> contratosPorProveedor(String proveedor) {
        Map<String, Long> contratos = new HashMap<>();
        String sql = """
                SELECT b.proveedor, COUNT(DISTINCT %s)
                FROM v_contrato b
                WHERE b.proveedor IS NOT NULL AND %s""".formatted(CONTRATO_DE_BOLSA, BOLSA_DE_MEDICINAS)
                + (proveedor == null ? "" : " AND b.proveedor = ?") + " GROUP BY b.proveedor";
        jdbc.query(sql, rs -> { contratos.put(rs.getString(1), rs.getLong(2)); },
                proveedor == null ? new Object[0] : new Object[]{proveedor});
        return contratos;
    }

    private static ProveedorResumen resumen(String clave, String nombre, String rfc, long contratos, List<Integer> pedidos,
                                            Map<Integer, CalculadoraSanciones.Calculo> sanciones) {
        long conSancion = 0;
        BigDecimal total = BigDecimal.ZERO;
        for (Integer id : pedidos) {
            CalculadoraSanciones.Calculo s = sanciones.get(id);
            if (s != null) {
                conSancion++;
                total = total.add(s.totalPena()).add(s.totalDeduccion());
            }
        }
        return new ProveedorResumen(clave, nombre, rfc, contratos, pedidos.size(), conSancion, total);
    }

    /**
     * Una fila por bolsa con sus importes de medicinas: máximo = Σ máximo × costo; recibido = Σ recibido × costo, donde
     * recibido es lo que entró de los pedidos (no cancelados ni sin afectar) que se aplican a esa bolsa y clave.
     */
    private List<PeriodoContrato> periodos(String proveedor) {
        return jdbc.query("""
                SELECT b.compra_id, b.contrato, b.mov, b.ejercicio, b.no_procedimiento, b.estatus,
                       CASE WHEN COUNT(*) = COUNT(CASE WHEN cp.maximo IS NOT NULL AND cp.costo IS NOT NULL THEN 1 END)
                            THEN SUM(CAST(cp.maximo * cp.costo AS DECIMAL(19, 4))) END AS importe_maximo,
                       CASE WHEN COUNT(*) = COUNT(cp.costo)
                            THEN SUM(CAST(ISNULL(r.recibido, 0) * cp.costo AS DECIMAL(19, 4))) END AS importe_recibido
                FROM v_contrato b
                JOIN v_contrato_partida cp ON cp.compra_id = b.compra_id AND cp.partida = %s
                OUTER APPLY (SELECT SUM(rc.recibido) AS recibido
                             FROM v_pedido_partida pr
                             JOIN v_pedido p ON p.compra_id = pr.compra_id AND p.estatus NOT IN ('CANCELADO', 'SINAFECTAR')
                             %s
                             WHERE pr.contrato_compra_id = b.compra_id AND pr.clave = cp.clave) r
                WHERE b.proveedor = ? AND b.estatus IN ('PENDIENTE', 'CONCLUIDO')
                GROUP BY b.compra_id, b.empresa, b.contrato, b.mov, b.ejercicio, b.no_procedimiento, b.estatus, b.fecha_emision
                ORDER BY b.ejercicio DESC, b.fecha_emision DESC, b.contrato
                """.formatted(MEDICINA, RECIBIDO_DE_CLAVE),
                (rs, n) -> new PeriodoContrato(rs.getInt("compra_id"), rs.getString("contrato"), rs.getString("mov"), entero(rs, "ejercicio"), rs.getString("no_procedimiento"), rs.getString("estatus"),
                        rs.getBigDecimal("importe_maximo"), rs.getBigDecimal("importe_recibido")), proveedor);
    }

    private record PedidoFarmacia(int compraId, String folio, String contrato, LocalDate fechaEntrega,
                                  LocalDate fechaLimite, String estatus) {}

    private List<PedidoFarmacia> pedidos(String proveedor) {
        return jdbc.query("""
                SELECT p.compra_id, p.mov_id, p.contrato, p.fecha_entrega, %s AS limite, p.estatus
                FROM v_pedido p
                WHERE p.proveedor = ? AND %s
                ORDER BY p.fecha_entrega DESC, p.compra_id DESC""".formatted(ServicioSanciones.LIMITE, PEDIDO_DE_MEDICINAS),
                (rs, n) -> new PedidoFarmacia(rs.getInt(1), rs.getString(2), rs.getString(3), fecha(rs, 4), fecha(rs, 5),
                        rs.getString(6)), proveedor);
    }

    // ------------------------------------------------------------------ Sanciones

    /**
     * Sanción de cada pedido que la tiene (ver {@link ServicioSanciones}: el mismo cálculo que el desglose de Pedidos).
     */
    private Map<Integer, CalculadoraSanciones.Calculo> sanciones(List<Integer> ids) {
        Map<Integer, CalculadoraSanciones.Calculo> resultado = new HashMap<>();
        servicioSanciones.calcular(ids).forEach((id, r) -> resultado.put(id, r.calculo()));
        return resultado;
    }

    private static LocalDate fecha(ResultSet rs, int columna) throws SQLException {
        Date d = rs.getDate(columna);
        return d == null ? null : d.toLocalDate();
    }

    private static Integer entero(ResultSet rs, String columna) throws SQLException {
        int v = rs.getInt(columna);
        return rs.wasNull() ? null : v;
    }
}
