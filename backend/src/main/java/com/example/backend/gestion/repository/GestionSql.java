package com.example.backend.gestion.repository;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** Lectura de columnas comunes a los repositorios de gestión. */
final class GestionSql {

    private GestionSql() {}

    /** Quién capturó o modificó: nombre completo del usuario de SICOMED. */
    static final String AUDITORIA = """
            t.creado_en, uc.nombre_completo AS creado_por, t.modificado_en, um.nombre_completo AS modificado_por""";

    static final String JOIN_AUDITORIA = """
            JOIN usuario uc ON uc.id = t.creado_por
            LEFT JOIN usuario um ON um.id = t.modificado_por""";

    /** Número como Integer (int, smallint o decimal). */
    static Integer entero(ResultSet rs, String columna) throws SQLException {
        Object v = rs.getObject(columna);
        return v == null ? null : ((Number) v).intValue();
    }

    static LocalDate fecha(ResultSet rs, String columna) throws SQLException {
        Date v = rs.getDate(columna);
        return v == null ? null : v.toLocalDate();
    }

    static LocalDateTime hora(ResultSet rs, String columna) throws SQLException {
        Timestamp v = rs.getTimestamp(columna);
        return v == null ? null : v.toLocalDateTime();
    }
}
