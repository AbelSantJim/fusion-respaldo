package com.example.backend.gestion.repository;

import static com.example.backend.gestion.repository.GestionSql.entero;
import static com.example.backend.gestion.repository.GestionSql.fecha;
import static com.example.backend.gestion.repository.GestionSql.hora;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.example.backend.gestion.model.GestionPedido.ContratoOpcion;
import com.example.backend.gestion.model.GestionPedido.Detalle;
import com.example.backend.gestion.model.GestionPedido.EnCurso;
import com.example.backend.gestion.model.GestionPedido.PartidaOpcion;
import com.example.backend.gestion.model.GestionPedido.PedidoCompleto;
import com.example.backend.gestion.model.GestionPedido.Renglon;
import com.example.backend.gestion.model.GestionPedido.RenglonCompleto;
import com.example.backend.gestion.repository.GestionContratoRepository.Llave;

/**
 * Pedidos para la gestión: los lee de v_pedido y v_pedido_partida (Intelisis + propios) y escribe solo en
 * pedido_sistema y pedido_sistema_renglon (V103). Nunca hay DELETE: la baja es baja_en.
 */
@Repository
public class GestionPedidoRepository {

    private final JdbcClient db;

    public GestionPedidoRepository(JdbcClient db) {
        this.db = db;
    }

    // ------------------------------------------------------------------ Consulta

    public Optional<Detalle> detalle(long id) {
        List<Renglon> renglones = db.sql("""
                        SELECT renglon, contrato_compra_id, clave, descripcion, unidad, cantidad, costo, orden_suministro,
                               origen
                        FROM v_pedido_partida WHERE compra_id = :id ORDER BY renglon""")
                .param("id", id)
                .query((rs, n) -> {
                    Object bolsa = rs.getObject("contrato_compra_id");
                    return new Renglon(rs.getLong("renglon"),
                            bolsa == null ? null : ((Number) bolsa).longValue() + "|" + rs.getString("clave"),
                            rs.getString("clave"), rs.getString("descripcion"), rs.getString("unidad"),
                            rs.getBigDecimal("cantidad"), rs.getBigDecimal("costo"), rs.getString("orden_suministro"),
                            rs.getString("origen"));
                })
                .list();
        return db.sql("""
                        SELECT p.compra_id, p.origen, p.mov_id, p.empresa, p.proveedor AS proveedor_clave,
                               LTRIM(RTRIM(p.contrato)) AS contrato,
                               CASE WHEN cs.id IS NULL THEN 'ERP' ELSE 'SISTEMA' END AS contrato_origen,
                               ISNULL(pv.nombre, p.proveedor) AS proveedor, p.no_procedimiento, p.estatus,
                               p.fecha_emision, p.fecha_requerida, p.fecha_entrega, p.fecha_conclusion, p.importe,
                               p.proyecto, p.tipo_licitacion,
                               ps.creado_en, uc.nombre_completo AS creado_por, ps.modificado_en,
                               um.nombre_completo AS modificado_por
                        FROM v_pedido p
                        LEFT JOIN v_proveedor pv ON pv.proveedor = p.proveedor
                        LEFT JOIN contrato_sistema cs ON cs.empresa = p.empresa AND cs.proveedor = p.proveedor
                             AND cs.contrato = LTRIM(RTRIM(p.contrato)) AND cs.baja_en IS NULL
                        LEFT JOIN pedido_sistema ps ON ps.id = p.compra_id AND p.origen = 'SISTEMA'
                        LEFT JOIN usuario uc ON uc.id = ps.creado_por
                        LEFT JOIN usuario um ON um.id = ps.modificado_por
                        WHERE p.compra_id = :id""")
                .param("id", id)
                .query((rs, n) -> {
                    String contrato = rs.getString("contrato");
                    String clave = contrato == null || contrato.isEmpty() ? null
                            : new Llave(rs.getString("empresa"), rs.getString("proveedor_clave"), contrato).clave();
                    return new Detalle(rs.getLong("compra_id"), rs.getString("origen"), rs.getString("mov_id"), clave,
                            contrato, rs.getString("contrato_origen"), rs.getString("proveedor"),
                            rs.getString("proveedor_clave"), rs.getString("no_procedimiento"), rs.getString("estatus"),
                            fecha(rs, "fecha_emision"), fecha(rs, "fecha_requerida"), fecha(rs, "fecha_entrega"),
                            fecha(rs, "fecha_conclusion"), rs.getBigDecimal("importe"), rs.getString("proyecto"),
                            rs.getString("tipo_licitacion"), hora(rs, "creado_en"), rs.getString("creado_por"),
                            hora(rs, "modificado_en"), rs.getString("modificado_por"), renglones);
                })
                .optional();
    }

    /** 'SISTEMA' si es un pedido propio vigente, 'ERP' si es de Intelisis; vacío si no existe. */
    public Optional<String> origen(long id) {
        return db.sql("SELECT origen FROM v_pedido WHERE compra_id = :id").param("id", id)
                .query(String.class).optional();
    }

    /** Contratos con periodos PENDIENTE o CONCLUIDO que tienen medicinas. */
    public List<ContratoOpcion> contratos(String busqueda) {
        return db.sql("""
                        SELECT TOP 50 b.empresa, b.proveedor, LTRIM(RTRIM(b.contrato)) AS contrato,
                               ISNULL(pv.nombre, b.proveedor) AS nombre,
                               MAX(CASE WHEN b.origen = 'SISTEMA' THEN 1 ELSE 0 END) AS propio,
                               MIN(b.ejercicio) AS ejercicio_min, MAX(b.ejercicio) AS ejercicio_max
                        FROM v_contrato b
                        LEFT JOIN v_proveedor pv ON pv.proveedor = b.proveedor
                        WHERE b.estatus IN ('PENDIENTE', 'CONCLUIDO') AND LTRIM(RTRIM(ISNULL(b.contrato, ''))) <> ''
                          AND b.empresa IS NOT NULL AND b.proveedor IS NOT NULL
                          AND EXISTS (SELECT 1 FROM v_contrato_partida cp WHERE cp.compra_id = b.compra_id)
                          AND (b.contrato LIKE :b OR pv.nombre LIKE :b OR b.proveedor LIKE :b)
                        GROUP BY b.empresa, b.proveedor, LTRIM(RTRIM(b.contrato)), pv.nombre
                        ORDER BY MAX(b.ejercicio) DESC, LTRIM(RTRIM(b.contrato))""")
                .param("b", "%" + busqueda + "%")
                .query((rs, n) -> new ContratoOpcion(
                        new Llave(rs.getString("empresa"), rs.getString("proveedor"), rs.getString("contrato")).clave(),
                        rs.getString("contrato"), rs.getString("nombre"), rs.getString("proveedor"),
                        rs.getInt("propio") == 1 ? "SISTEMA" : "ERP", entero(rs, "ejercicio_min"),
                        entero(rs, "ejercicio_max")))
                .list();
    }

    /**
     * Medicinas de las bolsas PENDIENTE o CONCLUIDO del contrato y lo ya pedido de cada una sin contar pedidoId. Si una
     * bolsa de Intelisis repite una medicina en dos renglones (pasa en bolsas viejas) se toma el primero.
     */
    public List<PartidaOpcion> partidas(Llave l, long pedidoId) {
        return db.sql("""
                        SELECT x.* FROM (
                            SELECT cp.compra_id, cp.clave, b.mov + ' ' + ISNULL(b.mov_id, '') AS periodo, b.ejercicio,
                                   b.no_procedimiento, cp.descripcion, cp.unidad, cp.minimo, cp.maximo, cp.costo,
                                   cp.partida, cp.origen,
                                   ISNULL((SELECT SUM(pp.cantidad - ISNULL(pp.cancelada, 0))
                                           FROM v_pedido_partida pp
                                           JOIN v_pedido p ON p.compra_id = pp.compra_id
                                                AND p.estatus NOT IN ('CANCELADO', 'SINAFECTAR')
                                           WHERE pp.contrato_compra_id = cp.compra_id AND pp.clave = cp.clave
                                             AND pp.compra_id <> :pedido), 0) AS pedido,
                                   ROW_NUMBER() OVER (PARTITION BY cp.compra_id, cp.clave ORDER BY cp.renglon) AS n
                            FROM v_contrato_partida cp
                            JOIN v_contrato b ON b.compra_id = cp.compra_id
                            WHERE b.empresa = :e AND b.proveedor = :p AND LTRIM(RTRIM(b.contrato)) = :c
                              AND b.estatus IN ('PENDIENTE', 'CONCLUIDO')) x
                        WHERE x.n = 1
                        ORDER BY x.ejercicio DESC, x.compra_id DESC, x.clave""")
                .param("e", l.empresa()).param("p", l.proveedor()).param("c", l.numero()).param("pedido", pedidoId)
                .query((rs, n) -> new PartidaOpcion(rs.getLong("compra_id") + "|" + rs.getString("clave"),
                        rs.getLong("compra_id"), rs.getString("periodo").trim(), entero(rs, "ejercicio"),
                        rs.getString("no_procedimiento"), rs.getString("clave"), rs.getString("descripcion"),
                        rs.getString("unidad"), entero(rs, "minimo"), entero(rs, "maximo"), rs.getBigDecimal("costo"),
                        rs.getBigDecimal("pedido"), rs.getString("partida"), rs.getString("origen")))
                .list();
    }

    /**
     * Pedidos propios en curso (PENDIENTE) del contrato, sin contar exceptoId. Los de Intelisis no cuentan: es normal
     * que tenga varios a la vez y desde aquí no se pueden cancelar.
     */
    public List<EnCurso> enCurso(Llave l, long exceptoId) {
        return db.sql("""
                        SELECT id, folio, estatus, fecha_emision FROM pedido_sistema
                        WHERE empresa = :e AND proveedor = :p AND contrato = :c AND id <> :id AND estatus = 'PENDIENTE'
                          AND baja_en IS NULL
                        ORDER BY fecha_emision, id""")
                .param("e", l.empresa()).param("p", l.proveedor()).param("c", l.numero()).param("id", exceptoId)
                .query((rs, n) -> new EnCurso(rs.getLong("id"), rs.getString("folio"), rs.getString("estatus"),
                        fecha(rs, "fecha_emision")))
                .list();
    }

    /** Contrato plurianual: tiene una bolsa Plurianual vigente o bolsas vigentes de más de un ejercicio. */
    public boolean esPlurianual(Llave l) {
        return db.sql("""
                        SELECT CASE WHEN SUM(CASE WHEN mov = 'Plurianual' THEN 1 ELSE 0 END) > 0
                                      OR COUNT(DISTINCT ejercicio) > 1 THEN 1 ELSE 0 END
                        FROM v_contrato
                        WHERE empresa = :e AND proveedor = :p AND LTRIM(RTRIM(contrato)) = :c
                          AND estatus IN ('PENDIENTE', 'CONCLUIDO')""")
                .param("e", l.empresa()).param("p", l.proveedor()).param("c", l.numero())
                .query(Integer.class).optional().orElse(0) == 1;
    }

    /** Hay otro pedido con ese folio: de Intelisis o propio (aunque esté dado de baja). */
    public boolean folioEnUso(String folio, long exceptoId) {
        return db.sql("""
                        SELECT CASE WHEN EXISTS (SELECT 1 FROM pedido_sistema WHERE folio = :f AND id <> :id)
                                      OR EXISTS (SELECT 1 FROM intelisis_pedido WHERE LTRIM(RTRIM(mov_id)) = :f)
                                    THEN 1 ELSE 0 END""")
                .param("f", folio).param("id", exceptoId).query(Integer.class).single() == 1;
    }

    public Set<Long> renglonesPropios(long pedidoId) {
        return new HashSet<>(db.sql("""
                        SELECT CAST(id AS BIGINT) FROM pedido_sistema_renglon WHERE pedido_id = :id AND baja_en IS NULL""")
                .param("id", pedidoId).query(Long.class).list());
    }

    /** Entradas de Intelisis que surten el pedido (uno propio nunca las tiene; se revisa por si acaso). */
    public long entradas(long pedidoId) {
        return db.sql("SELECT COUNT(*) FROM intelisis_entrada_pedido WHERE pedido_compra_id = :id")
                .param("id", pedidoId).query(Long.class).single();
    }

    // ------------------------------------------------------------------ Escritura

    public long crear(Llave l, PedidoCompleto d, BigDecimal importe, long usuario) {
        return db.sql("""
                        INSERT INTO pedido_sistema (folio, estatus, empresa, proveedor, contrato, no_procedimiento,
                                                    fecha_emision, fecha_requerida, fecha_entrega, fecha_conclusion,
                                                    fecha_cancelacion, importe, proyecto, tipo_licitacion, creado_por)
                        OUTPUT inserted.id
                        VALUES (:f, :s, :e, :p, :c, :np, :fe, :fr, :fen, :fc,
                                CASE WHEN :s = 'CANCELADO' THEN SYSDATETIME() END, :imp, :pr, :tl, :u)""")
                .param("f", d.folio()).param("s", d.estatus()).param("e", l.empresa()).param("p", l.proveedor())
                .param("c", l.numero()).param("np", d.noProcedimiento()).param("fe", d.fechaEmision())
                .param("fr", d.fechaRequerida()).param("fen", d.fechaEntrega()).param("fc", d.fechaConclusion())
                .param("imp", importe).param("pr", d.proyecto()).param("tl", d.tipoLicitacion()).param("u", usuario)
                .query(Long.class).single();
    }

    public int actualizar(long id, Llave l, PedidoCompleto d, BigDecimal importe, long usuario) {
        return db.sql("""
                        UPDATE pedido_sistema
                        SET folio = :f, estatus = :s, empresa = :e, proveedor = :p, contrato = :c,
                            no_procedimiento = :np, fecha_emision = :fe, fecha_requerida = :fr, fecha_entrega = :fen,
                            fecha_conclusion = :fc,
                            fecha_cancelacion = CASE WHEN :s = 'CANCELADO' THEN ISNULL(fecha_cancelacion, SYSDATETIME()) END,
                            importe = :imp, proyecto = :pr, tipo_licitacion = :tl,
                            modificado_en = SYSDATETIME(), modificado_por = :u
                        WHERE id = :id AND baja_en IS NULL""")
                .param("id", id).param("f", d.folio()).param("s", d.estatus()).param("e", l.empresa())
                .param("p", l.proveedor()).param("c", l.numero()).param("np", d.noProcedimiento())
                .param("fe", d.fechaEmision()).param("fr", d.fechaRequerida()).param("fen", d.fechaEntrega())
                .param("fc", d.fechaConclusion()).param("imp", importe).param("pr", d.proyecto())
                .param("tl", d.tipoLicitacion()).param("u", usuario)
                .update();
    }

    /** Cancela un pedido propio vigente (cambio de estatus, no baja). */
    public int cancelar(long id, long usuario) {
        return db.sql("""
                        UPDATE pedido_sistema SET estatus = 'CANCELADO', fecha_cancelacion = SYSDATETIME(),
                               modificado_en = SYSDATETIME(), modificado_por = :u
                        WHERE id = :id AND baja_en IS NULL AND estatus <> 'CANCELADO'""")
                .param("id", id).param("u", usuario).update();
    }

    /** Baja del pedido con sus renglones. */
    public int darDeBaja(long id, long usuario) {
        db.sql("""
                        UPDATE pedido_sistema_renglon SET baja_en = SYSDATETIME(), baja_por = :u
                        WHERE pedido_id = :id AND baja_en IS NULL""")
                .param("id", id).param("u", usuario).update();
        return db.sql("""
                        UPDATE pedido_sistema SET baja_en = SYSDATETIME(), baja_por = :u
                        WHERE id = :id AND baja_en IS NULL""")
                .param("id", id).param("u", usuario).update();
    }

    public void crearRenglon(long pedidoId, PartidaOpcion pa, RenglonCompleto r, long usuario) {
        db.sql("""
                        INSERT INTO pedido_sistema_renglon (pedido_id, contrato_compra_id, clave, unidad, cantidad, costo,
                                                            orden_suministro, creado_por)
                        VALUES (:p, :b, :c, :un, :ca, :co, :os, :u)""")
                .param("p", pedidoId).param("b", pa.periodoId()).param("c", pa.clave()).param("un", pa.unidad())
                .param("ca", r.cantidad()).param("co", pa.costo()).param("os", r.ordenSuministro())
                .param("u", usuario)
                .update();
    }

    public int actualizarRenglon(long id, PartidaOpcion pa, RenglonCompleto r, long usuario) {
        return db.sql("""
                        UPDATE pedido_sistema_renglon
                        SET contrato_compra_id = :b, clave = :c, unidad = :un, cantidad = :ca, costo = :co,
                            orden_suministro = :os, modificado_en = SYSDATETIME(), modificado_por = :u
                        WHERE id = :id AND baja_en IS NULL""")
                .param("id", id).param("b", pa.periodoId()).param("c", pa.clave()).param("un", pa.unidad())
                .param("ca", r.cantidad()).param("co", pa.costo()).param("os", r.ordenSuministro())
                .param("u", usuario)
                .update();
    }

    public int darDeBajaRenglon(long id, long usuario) {
        return db.sql("""
                        UPDATE pedido_sistema_renglon SET baja_en = SYSDATETIME(), baja_por = :u
                        WHERE id = :id AND baja_en IS NULL""")
                .param("id", id).param("u", usuario).update();
    }
}
