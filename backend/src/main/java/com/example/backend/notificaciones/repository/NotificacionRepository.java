package com.example.backend.notificaciones.repository;

import java.sql.Date;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.example.backend.notificaciones.model.CategoriaNotificacion;
import com.example.backend.notificaciones.model.Notificaciones.Destinatario;
import com.example.backend.notificaciones.model.Notificaciones.EnvioNotificacion;

/** Usuarios de SICOMED como destinatarios, sus suscripciones (notificacion_suscripcion) y la bitácora de envíos. */
@Repository
public class NotificacionRepository {

    private static final String DESTINATARIO = """
            SELECT u.id, u.nombre_completo, u.nombre_usuario, u.correo, r.nombre AS rol
            FROM usuario u JOIN rol r ON r.id = u.rol_id
            """;

    private final JdbcClient db;

    public NotificacionRepository(JdbcClient db) {
        this.db = db;
    }

    /** Usuarios activos, por nombre. */
    public List<Destinatario> destinatarios() {
        return db.sql(DESTINATARIO + " WHERE u.activo = 1 ORDER BY u.nombre_completo, u.id")
                .query((rs, n) -> destinatario(rs)).list();
    }

    /** El usuario activo con ese id. */
    public Optional<Destinatario> destinatario(long id) {
        return db.sql(DESTINATARIO + " WHERE u.activo = 1 AND u.id = :id").param("id", id)
                .query((rs, n) -> destinatario(rs)).optional();
    }

    /** id del usuario por su nombre de usuario (el de la sesión). */
    public Optional<Long> usuarioId(String nombreUsuario) {
        return db.sql("SELECT id FROM usuario WHERE nombre_usuario = :u").param("u", nombreUsuario)
                .query(Long.class).optional();
    }

    private static Destinatario destinatario(ResultSet rs) throws java.sql.SQLException {
        return new Destinatario(rs.getLong("id"), rs.getString("nombre_completo"), rs.getString("nombre_usuario"),
                rs.getString("correo"), rs.getString("rol"));
    }

    /** usuario_id → categorías vigentes. */
    public Map<Long, List<CategoriaNotificacion>> suscripciones() {
        Map<Long, List<CategoriaNotificacion>> resultado = new HashMap<>();
        db.sql("SELECT usuario_id, categoria FROM notificacion_suscripcion WHERE baja_en IS NULL ORDER BY usuario_id, categoria")
                .query((ResultSet rs) -> {
                    resultado.computeIfAbsent(rs.getLong("usuario_id"), k -> new ArrayList<>())
                            .add(CategoriaNotificacion.valueOf(rs.getString("categoria")));
                });
        return resultado;
    }

    /** Ids de los usuarios que reciben la categoría. */
    public List<Long> suscritos(CategoriaNotificacion categoria) {
        return db.sql("SELECT usuario_id FROM notificacion_suscripcion WHERE categoria = :c AND baja_en IS NULL ORDER BY usuario_id")
                .param("c", categoria.name()).query(Long.class).list();
    }

    public void agregar(long usuarioId, CategoriaNotificacion categoria, long por) {
        db.sql("INSERT INTO notificacion_suscripcion (usuario_id, categoria, creado_por) VALUES (:u, :c, :por)")
                .param("u", usuarioId).param("c", categoria.name()).param("por", por).update();
    }

    public void quitar(long usuarioId, CategoriaNotificacion categoria, long por) {
        db.sql("""
                        UPDATE notificacion_suscripcion SET baja_en = SYSDATETIME(), baja_por = :por
                        WHERE usuario_id = :u AND categoria = :c AND baja_en IS NULL""")
                .param("u", usuarioId).param("c", categoria.name()).param("por", por).update();
    }

    /** Usuarios que ya recibieron el resumen programado de ese periodo. Los que fallaron se reintentan. */
    public Set<Long> conResumenEnviado(CategoriaNotificacion categoria, String tipo, LocalDate fecha) {
        return Set.copyOf(db.sql("""
                        SELECT DISTINCT usuario_id FROM notificacion_envio
                        WHERE categoria = :c AND tipo = :tipo AND estado = 'ENVIADO' AND fecha_resumen = :fecha""")
                .param("c", categoria.name()).param("tipo", tipo).param("fecha", Date.valueOf(fecha))
                .query(Long.class).list());
    }

    /** @param por null si lo mandó el envío programado */
    public void registrar(CategoriaNotificacion categoria, String tipo, long usuarioId, String correo, LocalDate fecha,
                          int elementos, String error, Long por) {
        db.sql("""
                        INSERT INTO notificacion_envio (categoria, tipo, usuario_id, correo, fecha_resumen, elementos,
                                                        estado, error, solicitado_por)
                        VALUES (:c, :tipo, :u, :correo, :fecha, :elementos, :estado, :error, :por)""")
                .param("c", categoria.name()).param("tipo", tipo).param("u", usuarioId)
                .param("correo", recortar(correo, 254)).param("fecha", Date.valueOf(fecha))
                .param("elementos", elementos).param("estado", error == null ? "ENVIADO" : "ERROR")
                .param("error", error == null ? null : recortar(error, 500)).param("por", por)
                .update();
    }

    public long contarEnvios() {
        return db.sql("SELECT COUNT(*) FROM notificacion_envio").query(Long.class).single();
    }

    /** Una página de la bitácora, del envío más reciente al más antiguo. */
    public List<EnvioNotificacion> envios(int offset, int limite) {
        return db.sql("""
                        SELECT e.id, e.categoria, e.tipo, e.usuario_id, u.nombre_completo AS usuario, e.correo,
                               e.fecha_resumen, e.elementos, e.estado, e.error, s.nombre_completo AS solicitado_por,
                               e.enviado_en
                        FROM notificacion_envio e
                        JOIN usuario u ON u.id = e.usuario_id
                        LEFT JOIN usuario s ON s.id = e.solicitado_por
                        ORDER BY e.enviado_en DESC, e.id DESC
                        OFFSET :offset ROWS FETCH NEXT :limite ROWS ONLY""")
                .param("offset", offset).param("limite", limite)
                .query((rs, n) -> new EnvioNotificacion(rs.getLong("id"), rs.getString("categoria"),
                        rs.getString("tipo"), rs.getLong("usuario_id"), rs.getString("usuario"),
                        rs.getString("correo"), rs.getDate("fecha_resumen").toLocalDate(), rs.getInt("elementos"),
                        rs.getString("estado"), rs.getString("error"), rs.getString("solicitado_por"),
                        rs.getTimestamp("enviado_en").toLocalDateTime()))
                .list();
    }

    private static String recortar(String texto, int maximo) {
        return texto == null || texto.length() <= maximo ? texto : texto.substring(0, maximo);
    }
}
