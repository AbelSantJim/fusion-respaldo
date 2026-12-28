package com.example.backend.gestion.service;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** El usuario de SICOMED de la sesión: lo que se captura queda a su nombre (creado_por, modificado_por, baja_por). */
@Component
public class UsuarioSesion {

    private final JdbcClient db;

    public UsuarioSesion(JdbcClient db) {
        this.db = db;
    }

    /** id del usuario; 403 si no existe. */
    public long id(String nombreUsuario) {
        return db.sql("SELECT id FROM usuario WHERE nombre_usuario = :u")
                .param("u", nombreUsuario == null ? "" : nombreUsuario.trim())
                .query(Long.class).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Usuario no válido"));
    }
}
