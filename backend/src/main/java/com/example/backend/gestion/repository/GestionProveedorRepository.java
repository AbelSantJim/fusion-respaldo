package com.example.backend.gestion.repository;

import static com.example.backend.gestion.repository.GestionSql.AUDITORIA;
import static com.example.backend.gestion.repository.GestionSql.JOIN_AUDITORIA;
import static com.example.backend.gestion.repository.GestionSql.hora;

import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.example.backend.gestion.model.GestionProveedor.DatosProveedor;
import com.example.backend.gestion.model.GestionProveedor.ProveedorPropio;

/** Proveedores propios (proveedor_sistema, V103). Nunca hay DELETE: la baja es baja_en. */
@Repository
public class GestionProveedorRepository {

    private static final String SELECT = """
            SELECT t.id, t.clave, t.nombre, t.rfc, t.contacto, t.correo, t.telefono, t.domicilio, t.notas,
                   (SELECT COUNT(*) FROM contrato_sistema c WHERE c.proveedor = t.clave AND c.baja_en IS NULL) AS contratos,
                   %s
            FROM proveedor_sistema t
            %s
            WHERE t.baja_en IS NULL""".formatted(AUDITORIA, JOIN_AUDITORIA);

    private final JdbcClient db;

    public GestionProveedorRepository(JdbcClient db) {
        this.db = db;
    }

    public List<ProveedorPropio> listar(String busqueda) {
        String sql = SELECT + (busqueda == null ? "" : " AND (t.nombre LIKE :b OR t.clave LIKE :b OR t.rfc LIKE :b)")
                + " ORDER BY t.nombre";
        JdbcClient.StatementSpec spec = db.sql(sql);
        if (busqueda != null) spec = spec.param("b", "%" + busqueda + "%");
        return spec.query(GestionProveedorRepository::fila).list();
    }

    public Optional<ProveedorPropio> buscar(int id) {
        return db.sql(SELECT + " AND t.id = :id").param("id", id).query(GestionProveedorRepository::fila).optional();
    }

    /** Otro proveedor propio vigente con ese RFC. */
    public boolean rfcEnUso(String rfc, int exceptoId) {
        return db.sql("SELECT COUNT(*) FROM proveedor_sistema WHERE rfc = :rfc AND id <> :id AND baja_en IS NULL")
                .param("rfc", rfc).param("id", exceptoId).query(Long.class).single() > 0;
    }

    /** Pedidos propios vigentes del proveedor (los contratos se cuentan en la fila). */
    public long pedidos(String clave) {
        return db.sql("SELECT COUNT(*) FROM pedido_sistema WHERE proveedor = :c AND baja_en IS NULL")
                .param("c", clave).query(Long.class).single();
    }

    public int crear(DatosProveedor d, long usuario) {
        return db.sql("""
                        INSERT INTO proveedor_sistema (nombre, rfc, contacto, correo, telefono, domicilio, notas, creado_por)
                        OUTPUT inserted.id
                        VALUES (:n, :rfc, :c, :co, :t, :d, :no, :u)""")
                .param("n", d.nombre()).param("rfc", d.rfc()).param("c", d.contacto()).param("co", d.correo())
                .param("t", d.telefono()).param("d", d.domicilio()).param("no", d.notas()).param("u", usuario)
                .query(Integer.class).single();
    }

    public int actualizar(int id, DatosProveedor d, long usuario) {
        return db.sql("""
                        UPDATE proveedor_sistema
                        SET nombre = :n, rfc = :rfc, contacto = :c, correo = :co, telefono = :t, domicilio = :d,
                            notas = :no, modificado_en = SYSDATETIME(), modificado_por = :u
                        WHERE id = :id AND baja_en IS NULL""")
                .param("id", id).param("n", d.nombre()).param("rfc", d.rfc()).param("c", d.contacto())
                .param("co", d.correo()).param("t", d.telefono()).param("d", d.domicilio()).param("no", d.notas())
                .param("u", usuario)
                .update();
    }

    public int darDeBaja(int id, long usuario) {
        return db.sql("""
                        UPDATE proveedor_sistema SET baja_en = SYSDATETIME(), baja_por = :u
                        WHERE id = :id AND baja_en IS NULL""")
                .param("id", id).param("u", usuario).update();
    }

    private static ProveedorPropio fila(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new ProveedorPropio(rs.getInt("id"), rs.getString("clave"), rs.getString("nombre"), rs.getString("rfc"),
                rs.getString("contacto"), rs.getString("correo"), rs.getString("telefono"), rs.getString("domicilio"),
                rs.getString("notas"), rs.getInt("contratos"), hora(rs, "creado_en"), rs.getString("creado_por"),
                hora(rs, "modificado_en"), rs.getString("modificado_por"));
    }
}
