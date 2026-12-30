package com.example.backend.gestion.repository;

import static com.example.backend.gestion.repository.GestionSql.AUDITORIA;
import static com.example.backend.gestion.repository.GestionSql.JOIN_AUDITORIA;
import static com.example.backend.gestion.repository.GestionSql.entero;
import static com.example.backend.gestion.repository.GestionSql.fecha;
import static com.example.backend.gestion.repository.GestionSql.hora;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.example.backend.gestion.model.GestionContrato.PartidaCompleta;
import com.example.backend.gestion.model.GestionContrato.Detalle;
import com.example.backend.gestion.model.GestionContrato.MedicamentoOpcion;
import com.example.backend.gestion.model.GestionContrato.Partida;
import com.example.backend.gestion.model.GestionContrato.Periodo;
import com.example.backend.gestion.model.GestionContrato.PeriodoCompleto;
import com.example.backend.gestion.model.GestionContrato.ProveedorOpcion;
import com.example.backend.gestion.model.GestionContrato.Resumen;

/**
 * Contratos para la gestión: los lee de las vistas v_contrato y v_contrato_partida (Intelisis + propios) y escribe solo
 * en contrato_sistema, contrato_sistema_periodo y contrato_sistema_partida (V103). Nunca hay DELETE: la baja es baja_en.
 */
@Repository
public class GestionContratoRepository {

    /** Tipo de periodo (como en SIGEPA) ↔ Mov de Intelisis. */
    public static final Map<String, String> MOV_DE_TIPO = Map.of(
            "ABIERTO", "Contrato Abierto", "PLURIANUAL", "Plurianual",
            "AMPLIACION", "Ampliacion Contrato", "CONTRATO", "Contrato");

    /** Un contrato: empresa + proveedor (clave) + número. */
    public record Llave(String empresa, String proveedor, String numero) {
        public String clave() {
            return empresa + "|" + proveedor + "|" + numero;
        }
    }

    private static final String RESUMEN = """
            WITH k AS (
                SELECT empresa, proveedor, LTRIM(RTRIM(contrato)) AS contrato FROM v_contrato
                WHERE LTRIM(RTRIM(ISNULL(contrato, ''))) <> '' AND empresa IS NOT NULL AND proveedor IS NOT NULL
                UNION
                SELECT empresa, proveedor, contrato FROM contrato_sistema WHERE baja_en IS NULL)
            SELECT k.empresa, k.proveedor AS proveedor_clave, k.contrato, cs.id, cs.observaciones,
                   CASE WHEN cs.id IS NULL THEN 'ERP' ELSE 'SISTEMA' END AS origen,
                   ISNULL(pv.nombre, k.proveedor) AS proveedor,
                   ISNULL(t.periodos, 0) AS periodos, t.ejercicio_min, t.ejercicio_max,
                   ISNULL(t.medicinas, 0) AS medicinas, ISNULL(t.importe_maximo, 0) AS importe_maximo
            FROM k
            LEFT JOIN contrato_sistema cs ON cs.empresa = k.empresa AND cs.proveedor = k.proveedor
                 AND cs.contrato = k.contrato AND cs.baja_en IS NULL
            LEFT JOIN v_proveedor pv ON pv.proveedor = k.proveedor
            OUTER APPLY (
                SELECT COUNT(DISTINCT b.compra_id) AS periodos, MIN(b.ejercicio) AS ejercicio_min,
                       MAX(b.ejercicio) AS ejercicio_max, COUNT(DISTINCT cp.clave) AS medicinas,
                       SUM(cp.maximo * cp.costo) AS importe_maximo
                FROM v_contrato b
                LEFT JOIN v_contrato_partida cp ON cp.compra_id = b.compra_id
                WHERE b.empresa = k.empresa AND b.proveedor = k.proveedor AND LTRIM(RTRIM(b.contrato)) = k.contrato
            ) t
            WHERE 1 = 1""";

    private final JdbcClient db;

    public GestionContratoRepository(JdbcClient db) {
        this.db = db;
    }

    // ------------------------------------------------------------------ Consulta

    public List<Resumen> listar(String busqueda, String origen) {
        StringBuilder sql = new StringBuilder(RESUMEN);
        if (busqueda != null) {
            sql.append(" AND (k.contrato LIKE :b OR pv.nombre LIKE :b OR k.proveedor LIKE :b OR cs.observaciones LIKE :b)");
        }
        if (origen != null) {
            sql.append(" AND CASE WHEN cs.id IS NULL THEN 'ERP' ELSE 'SISTEMA' END = :origen");
        }
        sql.append(" ORDER BY CASE WHEN cs.id IS NULL THEN 1 ELSE 0 END, cs.id DESC, t.ejercicio_max DESC, k.contrato");
        JdbcClient.StatementSpec spec = db.sql(sql.toString());
        if (busqueda != null) spec = spec.param("b", "%" + busqueda + "%");
        if (origen != null) spec = spec.param("origen", origen);
        return spec.query(GestionContratoRepository::resumen).list();
    }

    public Optional<Resumen> resumen(Llave l) {
        return db.sql(RESUMEN + " AND k.empresa = :e AND k.proveedor = :p AND k.contrato = :n")
                .param("e", l.empresa()).param("p", l.proveedor()).param("n", l.numero())
                .query(GestionContratoRepository::resumen).optional();
    }

    /** El contrato propio vigente con ese id. */
    public Optional<Llave> propio(int id) {
        return db.sql("SELECT empresa, proveedor, contrato FROM contrato_sistema WHERE id = :id AND baja_en IS NULL")
                .param("id", id)
                .query((rs, n) -> new Llave(rs.getString(1), rs.getString(2), rs.getString(3))).optional();
    }

    public Detalle detalle(Resumen r) {
        Llave l = new Llave(r.empresa(), r.proveedorClave(), r.numero());
        Map<Long, List<Partida>> partidas = new LinkedHashMap<>();
        db.sql("""
                        SELECT cp.compra_id, cp.renglon, cp.clave, cp.descripcion, cp.unidad, cp.minimo, cp.maximo,
                               cp.costo, cp.origen
                        FROM v_contrato_partida cp
                        JOIN v_contrato b ON b.compra_id = cp.compra_id
                        WHERE b.empresa = :e AND b.proveedor = :p AND LTRIM(RTRIM(b.contrato)) = :n
                        ORDER BY cp.clave, cp.renglon""")
                .param("e", l.empresa()).param("p", l.proveedor()).param("n", l.numero())
                .query((rs, n) -> {
                    boolean propia = "SISTEMA".equals(rs.getString("origen"));
                    partidas.computeIfAbsent(rs.getLong("compra_id"), k -> new ArrayList<>()).add(new Partida(
                            propia ? rs.getLong("renglon") : null, rs.getString("clave"), rs.getString("descripcion"),
                            rs.getString("unidad"), entero(rs, "minimo"), entero(rs, "maximo"),
                            rs.getBigDecimal("costo"), rs.getString("origen")));
                    return 0;
                }).list();
        List<Periodo> periodos = db.sql("""
                        SELECT compra_id, mov, ejercicio, no_procedimiento, estatus, fecha_emision, vigente_a, origen, mov_id
                        FROM v_contrato
                        WHERE empresa = :e AND proveedor = :p AND LTRIM(RTRIM(contrato)) = :n
                        ORDER BY ejercicio DESC, fecha_emision DESC, compra_id DESC""")
                .param("e", l.empresa()).param("p", l.proveedor()).param("n", l.numero())
                .query((rs, n) -> new Periodo(rs.getLong("compra_id"), tipoDeMov(rs.getString("mov")),
                        rs.getString("mov"), entero(rs, "ejercicio"), rs.getString("no_procedimiento"),
                        rs.getString("estatus"), fecha(rs, "fecha_emision"), fecha(rs, "vigente_a"),
                        rs.getString("origen"), rs.getString("mov_id"),
                        partidas.getOrDefault(rs.getLong("compra_id"), List.of())))
                .list();
        if (r.id() == null) {
            return new Detalle(r, null, null, null, null, periodos);
        }
        Object[] a = db.sql("SELECT " + AUDITORIA + " FROM contrato_sistema t " + JOIN_AUDITORIA + " WHERE t.id = :id")
                .param("id", r.id())
                .query((rs, n) -> new Object[] {hora(rs, "creado_en"), rs.getString("creado_por"),
                        hora(rs, "modificado_en"), rs.getString("modificado_por")})
                .single();
        return new Detalle(r, (LocalDateTime) a[0], (String) a[1], (LocalDateTime) a[2], (String) a[3], periodos);
    }

    public List<ProveedorOpcion> proveedores(String busqueda) {
        return db.sql("""
                        SELECT TOP 50 proveedor, nombre, origen FROM v_proveedor
                        WHERE nombre LIKE :b OR proveedor LIKE :b
                        ORDER BY CASE origen WHEN 'SISTEMA' THEN 0 ELSE 1 END, nombre""")
                .param("b", "%" + busqueda + "%")
                .query((rs, n) -> new ProveedorOpcion(rs.getString("proveedor"), rs.getString("nombre"),
                        rs.getString("origen"))).list();
    }

    public boolean proveedorVigente(String clave) {
        return db.sql("SELECT COUNT(*) FROM v_proveedor WHERE proveedor = :c").param("c", clave)
                .query(Long.class).single() > 0;
    }

    public List<MedicamentoOpcion> medicamentos(String busqueda) {
        return db.sql("""
                        SELECT TOP 50 clave, nombre_generico + ' ' + presentacion AS descripcion, unidad_compra
                        FROM intelisis_medicamento
                        WHERE clave LIKE :b OR nombre_generico LIKE :b
                        ORDER BY clave""")
                .param("b", "%" + busqueda + "%")
                .query((rs, n) -> new MedicamentoOpcion(rs.getString("clave"), rs.getString("descripcion"),
                        rs.getString("unidad_compra"))).list();
    }

    public boolean medicamentoExiste(String clave) {
        return db.sql("SELECT COUNT(*) FROM intelisis_medicamento WHERE clave = :c").param("c", clave)
                .query(Long.class).single() > 0;
    }

    /**
     * Hay otro contrato con ese número, de Intelisis (bolsas o pedidos) o propio (aunque esté dado de baja), sin importar
     * el proveedor: no se permiten contratos duplicados.
     */
    public boolean numeroEnUso(String numero, int exceptoId) {
        return db.sql("""
                        SELECT CASE WHEN EXISTS (SELECT 1 FROM contrato_sistema WHERE contrato = :n AND id <> :id)
                                      OR EXISTS (SELECT 1 FROM intelisis_contrato WHERE LTRIM(RTRIM(contrato)) = :n)
                                      OR EXISTS (SELECT 1 FROM intelisis_pedido WHERE LTRIM(RTRIM(contrato)) = :n)
                                    THEN 1 ELSE 0 END""")
                .param("n", numero).param("id", exceptoId).query(Integer.class).single() == 1;
    }

    /** Empresa con que se dan de alta los contratos propios: la de la mayoría de las bolsas de Intelisis. */
    public String empresa() {
        return db.sql("""
                        SELECT TOP 1 empresa FROM intelisis_contrato WHERE empresa IS NOT NULL
                        GROUP BY empresa ORDER BY COUNT(*) DESC""")
                .query(String.class).optional().orElse("HRAEO");
    }

    public Set<Long> periodosPropios(int contratoId) {
        return new HashSet<>(db.sql("""
                        SELECT CAST(id AS BIGINT) FROM contrato_sistema_periodo
                        WHERE contrato_id = :id AND baja_en IS NULL""")
                .param("id", contratoId).query(Long.class).list());
    }

    /** Partidas vigentes del periodo: id → clave. */
    public Map<Long, String> partidasPropias(long periodoId) {
        Map<Long, String> m = new LinkedHashMap<>();
        db.sql("SELECT id, clave FROM contrato_sistema_partida WHERE periodo_id = :id AND baja_en IS NULL")
                .param("id", periodoId)
                .query((rs, n) -> m.put(rs.getLong(1), rs.getString(2))).list();
        return m;
    }

    /** Pedidos propios vigentes del contrato (de Intelisis no puede haber: el contrato es propio). */
    public long pedidosDelContrato(Llave l) {
        return db.sql("""
                        SELECT COUNT(*) FROM pedido_sistema
                        WHERE empresa = :e AND proveedor = :p AND contrato = :n AND baja_en IS NULL""")
                .param("e", l.empresa()).param("p", l.proveedor()).param("n", l.numero()).query(Long.class).single();
    }

    public long pedidosDePeriodo(long periodoId) {
        return db.sql("""
                        SELECT COUNT(*) FROM pedido_sistema_renglon r
                        JOIN pedido_sistema p ON p.id = r.pedido_id AND p.baja_en IS NULL
                        WHERE r.contrato_compra_id = :id AND r.baja_en IS NULL""")
                .param("id", periodoId).query(Long.class).single();
    }

    public long pedidosDePartida(long periodoId, String clave) {
        return db.sql("""
                        SELECT COUNT(*) FROM pedido_sistema_renglon r
                        JOIN pedido_sistema p ON p.id = r.pedido_id AND p.baja_en IS NULL
                        WHERE r.contrato_compra_id = :id AND r.clave = :c AND r.baja_en IS NULL""")
                .param("id", periodoId).param("c", clave).query(Long.class).single();
    }

    // ------------------------------------------------------------------ Contrato

    public int crear(Llave l, String observaciones, long usuario) {
        return db.sql("""
                        INSERT INTO contrato_sistema (empresa, proveedor, contrato, observaciones, creado_por)
                        OUTPUT inserted.id
                        VALUES (:e, :p, :n, :o, :u)""")
                .param("e", l.empresa()).param("p", l.proveedor()).param("n", l.numero()).param("o", observaciones)
                .param("u", usuario).query(Integer.class).single();
    }

    public int actualizar(int id, String proveedor, String numero, String observaciones, long usuario) {
        return db.sql("""
                        UPDATE contrato_sistema SET proveedor = :p, contrato = :n, observaciones = :o,
                               modificado_en = SYSDATETIME(), modificado_por = :u
                        WHERE id = :id AND baja_en IS NULL""")
                .param("id", id).param("p", proveedor).param("n", numero).param("o", observaciones)
                .param("u", usuario).update();
    }

    /** Baja del contrato con sus periodos y partidas. */
    public int darDeBaja(int id, long usuario) {
        db.sql("""
                        UPDATE pa SET baja_en = SYSDATETIME(), baja_por = :u
                        FROM contrato_sistema_partida pa
                        JOIN contrato_sistema_periodo p ON p.id = pa.periodo_id
                        WHERE p.contrato_id = :id AND pa.baja_en IS NULL""")
                .param("id", id).param("u", usuario).update();
        db.sql("""
                        UPDATE contrato_sistema_periodo SET baja_en = SYSDATETIME(), baja_por = :u
                        WHERE contrato_id = :id AND baja_en IS NULL""")
                .param("id", id).param("u", usuario).update();
        return db.sql("""
                        UPDATE contrato_sistema SET baja_en = SYSDATETIME(), baja_por = :u
                        WHERE id = :id AND baja_en IS NULL""")
                .param("id", id).param("u", usuario).update();
    }

    // ------------------------------------------------------------------ Periodo

    public long crearPeriodo(int contratoId, PeriodoCompleto p, long usuario) {
        return db.sql("""
                        INSERT INTO contrato_sistema_periodo (contrato_id, mov, ejercicio, no_procedimiento, estatus,
                                                              fecha_emision, vigente_a, creado_por)
                        OUTPUT inserted.id
                        VALUES (:c, :m, :e, :np, :s, :fe, :v, :u)""")
                .param("c", contratoId).param("m", MOV_DE_TIPO.get(p.tipo())).param("e", p.ejercicio())
                .param("np", p.noProcedimiento()).param("s", p.estatus()).param("fe", p.fechaEmision())
                .param("v", p.vigenteA()).param("u", usuario)
                .query(Long.class).single();
    }

    public int actualizarPeriodo(long id, PeriodoCompleto p, long usuario) {
        return db.sql("""
                        UPDATE contrato_sistema_periodo
                        SET mov = :m, ejercicio = :e, no_procedimiento = :np, estatus = :s, fecha_emision = :fe,
                            vigente_a = :v, modificado_en = SYSDATETIME(), modificado_por = :u
                        WHERE id = :id AND baja_en IS NULL""")
                .param("id", id).param("m", MOV_DE_TIPO.get(p.tipo())).param("e", p.ejercicio())
                .param("np", p.noProcedimiento()).param("s", p.estatus()).param("fe", p.fechaEmision())
                .param("v", p.vigenteA()).param("u", usuario)
                .update();
    }

    public int darDeBajaPeriodo(long id, long usuario) {
        db.sql("""
                        UPDATE contrato_sistema_partida SET baja_en = SYSDATETIME(), baja_por = :u
                        WHERE periodo_id = :id AND baja_en IS NULL""")
                .param("id", id).param("u", usuario).update();
        return db.sql("""
                        UPDATE contrato_sistema_periodo SET baja_en = SYSDATETIME(), baja_por = :u
                        WHERE id = :id AND baja_en IS NULL""")
                .param("id", id).param("u", usuario).update();
    }

    // ------------------------------------------------------------------ Partida

    public void crearPartida(long periodoId, PartidaCompleta d, long usuario) {
        db.sql("""
                        INSERT INTO contrato_sistema_partida (periodo_id, clave, unidad, minimo, maximo, costo, creado_por)
                        VALUES (:p, :c, :un, :mi, :ma, :co, :u)""")
                .param("p", periodoId).param("c", d.clave()).param("un", d.unidad()).param("mi", d.minimo())
                .param("ma", d.maximo()).param("co", d.costo()).param("u", usuario)
                .update();
    }

    public int actualizarPartida(long id, PartidaCompleta d, long usuario) {
        return db.sql("""
                        UPDATE contrato_sistema_partida
                        SET clave = :c, unidad = :un, minimo = :mi, maximo = :ma, costo = :co,
                            modificado_en = SYSDATETIME(), modificado_por = :u
                        WHERE id = :id AND baja_en IS NULL""")
                .param("id", id).param("c", d.clave()).param("un", d.unidad()).param("mi", d.minimo())
                .param("ma", d.maximo()).param("co", d.costo()).param("u", usuario)
                .update();
    }

    public int darDeBajaPartida(long id, long usuario) {
        return db.sql("""
                        UPDATE contrato_sistema_partida SET baja_en = SYSDATETIME(), baja_por = :u
                        WHERE id = :id AND baja_en IS NULL""")
                .param("id", id).param("u", usuario).update();
    }

    // ------------------------------------------------------------------ Utilidades

    static String tipoDeMov(String mov) {
        for (Map.Entry<String, String> e : MOV_DE_TIPO.entrySet()) {
            if (e.getValue().equalsIgnoreCase(mov == null ? "" : mov.trim())) {
                return e.getKey();
            }
        }
        return "CONTRATO";
    }

    private static Resumen resumen(ResultSet rs, int n) throws SQLException {
        Llave l = new Llave(rs.getString("empresa"), rs.getString("proveedor_clave"), rs.getString("contrato"));
        return new Resumen(l.clave(), entero(rs, "id"), l.numero(), l.proveedor(), rs.getString("proveedor"),
                l.empresa(), rs.getString("origen"), rs.getString("observaciones"), rs.getInt("periodos"),
                entero(rs, "ejercicio_min"), entero(rs, "ejercicio_max"), rs.getInt("medicinas"),
                rs.getBigDecimal("importe_maximo"));
    }
}
