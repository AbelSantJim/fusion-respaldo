package com.example.backend.rescision.repository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.example.backend.rescision.model.RenglonSolicitud;
import com.example.backend.rescision.repository.RescisionRepository.Contrato;

/**
 * Datos para los documentos en Word de la rescisión: los renglones de las órdenes sin recepción (v_pedido_partida y
 * las entradas de intelisis_entrada_pedido), el procedimiento y la vigencia del contrato (v_contrato, v_pedido) y los
 * correos del proveedor (proveedor_contacto, o el de Intelisis en intelisis_compra).
 */
@Repository
public class DocumentosRescisionRepository {

    /** Procedimiento, ejercicio y vigencia del contrato. Sin dato, null. */
    public record DatosContrato(String procedimiento, Integer ejercicio, LocalDate desde, LocalDate hasta) {}

    private final JdbcClient db;

    public DocumentosRescisionRepository(JdbcClient db) {
        this.db = db;
    }

    /**
     * Renglones de una orden de suministro del pedido (orden '' = sin orden capturada), en el orden de Intelisis. Lo
     * recibido cuenta como en las faltas: las entradas de la clave van al primer renglón del pedido con esa clave. En
     * las órdenes que Farmacia ya decidió (canceladas o con prórroga) cuenta lo que se pidió, aunque Intelisis cancele
     * después las cantidades.
     */
    public List<RenglonSolicitud> renglones(long pedidoId, String orden, LocalDate fechaLimite) {
        return db.sql("""
                        SELECT p.mov_id, p.fecha_emision, pr.renglon, pr.clave, pr.descripcion,
                               ISNULL(LTRIM(RTRIM(pr.orden_suministro)), '') AS orden,
                               CASE WHEN EXISTS (SELECT 1 FROM decision_orden_suministro dc
                                                 WHERE dc.pedido_compra_id = pr.compra_id
                                                   AND dc.orden_suministro = ISNULL(LTRIM(RTRIM(pr.orden_suministro)), '')
                                                   AND dc.baja_en IS NULL)
                                    THEN pr.cantidad ELSE pr.cantidad - ISNULL(pr.cancelada, 0) END AS cantidad,
                               ISNULL(pr.costo, 0) AS costo,
                               CASE WHEN pr.renglon = (SELECT MIN(z.renglon) FROM v_pedido_partida z
                                                       WHERE z.compra_id = pr.compra_id AND z.clave = pr.clave)
                                    THEN (SELECT ISNULL(SUM(ep.cantidad), 0) FROM intelisis_entrada_pedido ep
                                          WHERE ep.pedido_compra_id = pr.compra_id AND ep.clave = pr.clave)
                                    ELSE 0 END AS recibido
                        FROM v_pedido_partida pr
                        JOIN v_pedido p ON p.compra_id = pr.compra_id
                        WHERE pr.compra_id = :pedido AND ISNULL(LTRIM(RTRIM(pr.orden_suministro)), '') = :orden
                        ORDER BY pr.renglon""")
                .param("pedido", pedidoId)
                .param("orden", orden == null ? "" : orden.trim())
                .query((rs, n) -> {
                    BigDecimal cantidad = cero(rs.getBigDecimal("cantidad"));
                    Date envio = rs.getDate("fecha_emision");
                    return new RenglonSolicitud(rs.getString("mov_id"), rs.getString("orden"), rs.getString("clave"),
                            rs.getString("descripcion"), cantidad, fechaLimite,
                            cantidad.multiply(cero(rs.getBigDecimal("costo"))).setScale(2, RoundingMode.HALF_UP),
                            cero(rs.getBigDecimal("recibido")), envio == null ? null : envio.toLocalDate());
                })
                .list()
                .stream()
                .filter(r -> r.cantidadSolicitada().signum() > 0)
                .toList();
    }

    /** Procedimiento y vigencia de las bolsas del contrato; el procedimiento, si falta, del último de sus pedidos. */
    public DatosContrato contrato(Contrato c) {
        return db.sql("""
                        SELECT COALESCE(
                                   (SELECT MAX(no_procedimiento) FROM v_contrato
                                    WHERE empresa = :empresa AND proveedor = :proveedor
                                      AND LTRIM(RTRIM(contrato)) = :numero
                                      AND LTRIM(RTRIM(ISNULL(no_procedimiento, ''))) <> ''),
                                   (SELECT TOP 1 no_procedimiento FROM v_pedido
                                    WHERE empresa = :empresa AND proveedor = :proveedor
                                      AND LTRIM(RTRIM(contrato)) = :numero
                                      AND LTRIM(RTRIM(ISNULL(no_procedimiento, ''))) <> ''
                                    ORDER BY fecha_emision DESC)) AS procedimiento,
                               b.ejercicio, b.desde, b.hasta
                        FROM (SELECT MAX(ejercicio) AS ejercicio, MIN(fecha_emision) AS desde, MAX(vigente_a) AS hasta
                              FROM v_contrato
                              WHERE empresa = :empresa AND proveedor = :proveedor
                                AND LTRIM(RTRIM(contrato)) = :numero) b""")
                .param("empresa", c.empresa()).param("proveedor", c.proveedor()).param("numero", c.numero())
                .query((rs, n) -> {
                    Date desde = rs.getDate("desde");
                    Date hasta = rs.getDate("hasta");
                    Number ejercicio = (Number) rs.getObject("ejercicio");
                    return new DatosContrato(vacioANulo(rs.getString("procedimiento")),
                            ejercicio == null ? null : ejercicio.intValue(),
                            desde == null ? null : desde.toLocalDate(), hasta == null ? null : hasta.toLocalDate());
                })
                .single();
    }

    /** Correos del proveedor: los que capturó Transparencia (proveedor_contacto) o, si no, el de Intelisis. */
    public Optional<String> correosProveedor(String proveedor) {
        Optional<String> capturado = db.sql("SELECT correo FROM proveedor_contacto WHERE proveedor = :proveedor")
                .param("proveedor", proveedor)
                .query(String.class).optional()
                .map(String::trim).filter(s -> !s.isEmpty());
        if (capturado.isPresent()) {
            return capturado;
        }
        return db.sql("""
                        SELECT TOP 1 proveedor_correo FROM intelisis_compra
                        WHERE proveedor = :proveedor AND LTRIM(RTRIM(ISNULL(proveedor_correo, ''))) <> ''
                        ORDER BY fecha DESC""")
                .param("proveedor", proveedor)
                .query(String.class).optional()
                .map(String::trim);
    }

    private static BigDecimal cero(BigDecimal valor) {
        return valor == null ? BigDecimal.ZERO : valor;
    }

    private static String vacioANulo(String texto) {
        return texto == null || texto.isBlank() ? null : texto.trim();
    }
}
