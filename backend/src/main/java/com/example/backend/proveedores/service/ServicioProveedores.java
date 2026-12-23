package com.example.backend.proveedores.service;

import com.example.backend.contratos.service.ServicioCondicionesSancion;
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
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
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
            AND EXISTS (SELECT 1 FROM intelisis_contrato_partida cp WHERE cp.compra_id = b.compra_id AND cp.partida = %s)"""
            .formatted(MEDICINA);

    /** Pedido con al menos un renglón de medicina. */
    private static final String PEDIDO_DE_MEDICINAS =
            "EXISTS (SELECT 1 FROM intelisis_pedido_partida pm WHERE pm.compra_id = p.compra_id AND pm.partida = " + MEDICINA + ")";

    /** Llave del contrato de una bolsa b: su número o, si no tiene, la propia bolsa. */
    private static final String CONTRATO_DE_BOLSA =
            "ISNULL(b.empresa, '') + '|' + ISNULL(b.contrato, 'BOLSA-' + CAST(b.compra_id AS VARCHAR(12)))";

    /** Recibido (rc.recibido) de la clave del renglón pr: entradas concluidas aplicadas a su pedido. */
    private static final String RECIBIDO_DE_CLAVE = """
            OUTER APPLY (SELECT ISNULL(SUM(ep.cantidad), 0) AS recibido FROM intelisis_entrada_pedido ep
                         WHERE ep.pedido_compra_id = pr.compra_id AND ep.clave = pr.clave) rc""";

    private final JdbcTemplate jdbc;
    private final ServicioCondicionesSancion condiciones;

    public ServicioProveedores(JdbcTemplate jdbc, ServicioCondicionesSancion condiciones) {
        this.jdbc = jdbc;
        this.condiciones = condiciones;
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
        jdbc.query("SELECT p.proveedor, p.compra_id FROM intelisis_pedido p WHERE p.proveedor IS NOT NULL AND " + PEDIDO_DE_MEDICINAS,
                rs -> { pedidos.computeIfAbsent(rs.getString(1), k -> new ArrayList<>()).add(rs.getInt(2)); });

        Map<Integer, CalculadoraSanciones.Resultado> sanciones =
                sanciones(pedidos.values().stream().flatMap(List::stream).toList());

        List<ProveedorResumen> resultado = new ArrayList<>();
        jdbc.query("SELECT proveedor, nombre, rfc FROM intelisis_proveedor ORDER BY nombre, proveedor", rs -> {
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
        List<Object[]> proveedor = jdbc.query("SELECT nombre, rfc FROM intelisis_proveedor WHERE proveedor = ?",
                (rs, n) -> new Object[]{rs.getString(1), rs.getString(2)}, clave);
        List<PeriodoContrato> periodos = periodos(clave);
        List<PedidoFarmacia> pedidos = pedidos(clave);
        if (proveedor.isEmpty() || (periodos.isEmpty() && pedidos.isEmpty())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No hay un proveedor de medicinas con la clave " + clave);
        }
        List<Integer> ids = pedidos.stream().map(PedidoFarmacia::compraId).toList();
        Map<Integer, CalculadoraSanciones.Resultado> sanciones = sanciones(ids);
        long contratos = contratosPorProveedor(clave).getOrDefault(clave, 0L);

        List<PedidoConSancion> conSancion = new ArrayList<>();
        for (PedidoFarmacia p : pedidos) {
            CalculadoraSanciones.Resultado s = sanciones.get(p.compraId());
            if (s != null) {
                conSancion.add(new PedidoConSancion(p.compraId(), p.folio(), p.contrato(), p.fechaEntrega(), p.fechaLimite(),
                        p.estatus(), s.diasAtraso(), s.enCurso(), s.pena(), s.deduccion(), s.pena().add(s.deduccion())));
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
                FROM intelisis_contrato b
                WHERE b.proveedor IS NOT NULL AND %s""".formatted(CONTRATO_DE_BOLSA, BOLSA_DE_MEDICINAS)
                + (proveedor == null ? "" : " AND b.proveedor = ?") + " GROUP BY b.proveedor";
        jdbc.query(sql, rs -> { contratos.put(rs.getString(1), rs.getLong(2)); },
                proveedor == null ? new Object[0] : new Object[]{proveedor});
        return contratos;
    }

    private static ProveedorResumen resumen(String clave, String nombre, String rfc, long contratos, List<Integer> pedidos,
                                            Map<Integer, CalculadoraSanciones.Resultado> sanciones) {
        long conSancion = 0;
        BigDecimal total = BigDecimal.ZERO;
        for (Integer id : pedidos) {
            CalculadoraSanciones.Resultado s = sanciones.get(id);
            if (s != null) {
                conSancion++;
                total = total.add(s.pena()).add(s.deduccion());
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
                FROM intelisis_contrato b
                JOIN intelisis_contrato_partida cp ON cp.compra_id = b.compra_id AND cp.partida = %s
                OUTER APPLY (SELECT SUM(rc.recibido) AS recibido
                             FROM intelisis_pedido_partida pr
                             JOIN intelisis_pedido p ON p.compra_id = pr.compra_id AND p.estatus NOT IN ('CANCELADO', 'SINAFECTAR')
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
                FROM intelisis_pedido p
                WHERE p.proveedor = ? AND %s
                ORDER BY p.fecha_entrega DESC, p.compra_id DESC""".formatted(LIMITE, PEDIDO_DE_MEDICINAS),
                (rs, n) -> new PedidoFarmacia(rs.getInt(1), rs.getString(2), rs.getString(3), fecha(rs, 4), fecha(rs, 5),
                        rs.getString(6)), proveedor);
    }

    // ------------------------------------------------------------------ Sanciones

    /** Días naturales que tiene el proveedor desde la fecha requerida (proceso de Farmacia, 11/12/2026). */
    static final int DIAS_PLAZO = 15;

    /** Fecha límite de la sanción del pedido p: fecha requerida + 15 días naturales; sin fecha requerida, la de Intelisis. */
    private static final String LIMITE = "ISNULL(DATEADD(day, " + DIAS_PLAZO + ", p.fecha_requerida), p.fecha_entrega)";

    private record Parametros(LocalDate desde, BigDecimal pena, BigDecimal deduccion, int diasMaximos) {}

    private Parametros parametros() {
        Map<String, String> v = new HashMap<>();
        jdbc.query("SELECT clave, valor FROM sancion_parametro", rs -> { v.put(rs.getString(1), rs.getString(2).trim()); });
        return new Parametros(LocalDate.parse(v.getOrDefault("sanciones.desde", "2026-01-01")),
                new BigDecimal(v.getOrDefault("sanciones.pena_porcentaje", "2.5")),
                new BigDecimal(v.getOrDefault("sanciones.deduccion_porcentaje", "10")),
                Integer.parseInt(v.getOrDefault("sanciones.dias_maximos", "4")));
    }

    /**
     * Sanción de cada pedido que la tiene: no cancelado ni sin afectar, con fecha límite desde sanciones.desde y ya
     * vencida. Sus claves van por orden de suministro; lo recibido cuenta en la orden del primer renglón de esa clave.
     * Los días máximos y el % de pena son los del contrato del pedido (contrato_condicion_sancion, V90) o, si no tiene,
     * los predeterminados.
     */
    private Map<Integer, CalculadoraSanciones.Resultado> sanciones(List<Integer> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        Parametros par = parametros();
        LocalDate hoy = LocalDate.now();
        Map<Integer, Object[]> encabezados = new LinkedHashMap<>();
        Map<Integer, Map<String, List<CalculadoraSanciones.Clave>>> claves = new HashMap<>();
        Map<String, List<CalculadoraSanciones.Recepcion>> recepciones = new HashMap<>();

        for (List<Integer> lote : lotes(ids)) {
            String en = String.join(",", Collections.nCopies(lote.size(), "?"));
            List<Object> p = new ArrayList<>(lote);
            p.add(Date.valueOf(par.desde()));
            p.add(Date.valueOf(hoy));
            jdbc.query("""
                    SELECT p.compra_id, p.estatus, %1$s AS limite, p.fecha_conclusion, p.empresa, p.proveedor,
                           LTRIM(RTRIM(p.contrato))
                    FROM intelisis_pedido p
                    WHERE p.compra_id IN (%2$s) AND p.estatus NOT IN ('CANCELADO', 'SINAFECTAR')
                      AND %1$s >= ? AND %1$s < ?""".formatted(LIMITE, en),
                    rs -> { encabezados.put(rs.getInt(1), new Object[]{rs.getString(2), fecha(rs, 3), fecha(rs, 4),
                            ServicioCondicionesSancion.llave(rs.getString(5), rs.getString(6), rs.getString(7))}); },
                    p.toArray());
        }
        if (encabezados.isEmpty()) {
            return Map.of();
        }
        List<Integer> vencidos = List.copyOf(encabezados.keySet());
        for (List<Integer> lote : lotes(vencidos)) {
            String en = String.join(",", Collections.nCopies(lote.size(), "?"));
            // Lo recibido por día, en la orden de suministro del primer renglón de la clave en el pedido.
            jdbc.query("""
                    SELECT ep.pedido_compra_id, ISNULL(LTRIM(RTRIM(o.orden_suministro)), '') AS orden, ep.clave,
                           ep.fecha_emision, SUM(ep.cantidad)
                    FROM intelisis_entrada_pedido ep
                    CROSS APPLY (SELECT TOP 1 x.orden_suministro FROM intelisis_pedido_partida x
                                 WHERE x.compra_id = ep.pedido_compra_id AND x.clave = ep.clave ORDER BY x.renglon) o
                    WHERE ep.pedido_compra_id IN (%s)
                    GROUP BY ep.pedido_compra_id, ISNULL(LTRIM(RTRIM(o.orden_suministro)), ''), ep.clave, ep.fecha_emision"""
                            .formatted(en),
                    rs -> {
                        recepciones.computeIfAbsent(llave(rs.getInt(1), rs.getString(2), rs.getString(3)), k -> new ArrayList<>())
                                .add(new CalculadoraSanciones.Recepcion(fecha(rs, 4), rs.getBigDecimal(5)));
                    }, lote.toArray());
            jdbc.query("""
                    SELECT pr.compra_id, ISNULL(LTRIM(RTRIM(pr.orden_suministro)), '') AS orden, pr.clave,
                           SUM(pr.cantidad - pr.cancelada) AS cantidad, SUM((pr.cantidad - pr.cancelada) * ISNULL(pr.costo, 0)) AS importe
                    FROM intelisis_pedido_partida pr
                    WHERE pr.compra_id IN (%s)
                    GROUP BY pr.compra_id, ISNULL(LTRIM(RTRIM(pr.orden_suministro)), ''), pr.clave
                    ORDER BY pr.compra_id, MIN(pr.renglon)""".formatted(en),
                    rs -> {
                        int id = rs.getInt(1);
                        String orden = rs.getString(2);
                        String clave = rs.getString(3);
                        claves.computeIfAbsent(id, k -> new LinkedHashMap<>()).computeIfAbsent(orden, k -> new ArrayList<>())
                                .add(new CalculadoraSanciones.Clave(clave, cero(rs.getBigDecimal(4)), cero(rs.getBigDecimal(5)),
                                        recepciones.getOrDefault(llave(id, orden, clave), List.of())));
                    }, lote.toArray());
        }

        Map<String, ServicioCondicionesSancion.Valores> propias = condiciones.vigentes();
        Map<Integer, CalculadoraSanciones.Resultado> resultado = new HashMap<>();
        encabezados.forEach((id, e) -> {
            ServicioCondicionesSancion.Valores v = propias.get((String) e[3]);
            int dias = v != null && v.diasMaximos() != null ? v.diasMaximos() : par.diasMaximos();
            BigDecimal pena = v != null && v.porcentajePena() != null ? v.porcentajePena() : par.pena();
            List<CalculadoraSanciones.Clave> todas = claves.getOrDefault(id, Map.of()).values().stream()
                    .flatMap(List::stream).toList();
            CalculadoraSanciones.calcular(new CalculadoraSanciones.Pedido(id, (String) e[0], (LocalDate) e[1],
                            (LocalDate) e[2], dias, todas), pena, par.deduccion(), hoy)
                    .ifPresent(r -> resultado.put(id, r));
        });
        return resultado;
    }

    /** SQL Server admite hasta 2100 parámetros por consulta: se consulta de 1000 en 1000. */
    private static List<List<Integer>> lotes(List<Integer> ids) {
        List<List<Integer>> lotes = new ArrayList<>();
        for (int i = 0; i < ids.size(); i += 1000) {
            lotes.add(ids.subList(i, Math.min(i + 1000, ids.size())));
        }
        return lotes;
    }

    private static String llave(int pedido, String orden, String clave) {
        return pedido + "|" + orden + "|" + clave;
    }

    private static LocalDate fecha(ResultSet rs, int columna) throws SQLException {
        Date d = rs.getDate(columna);
        return d == null ? null : d.toLocalDate();
    }

    private static Integer entero(ResultSet rs, String columna) throws SQLException {
        int v = rs.getInt(columna);
        return rs.wasNull() ? null : v;
    }

    private static BigDecimal cero(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
