package com.example.backend.seguimiento.model;

/**
 * Quién hace la petición: su área y su usuario de SICOMED (el de la sesión). En SIGEPA era un texto ("plataforma")
 * porque no había inicio de sesión.
 *
 * @param area      Farmacia (pantallas de Seguimiento) o Recursos Materiales (sus pantallas, por ahora en Supervisión)
 * @param usuarioId id en la tabla usuario; se guarda en creado_por / registrado_por / modificado_por / baja_por
 * @param nombre    nombre completo del usuario: el nombre que se guarda en el evento si quien lo registra no escribe otro
 */
public record Solicitante(AreaSancion area, long usuarioId, String nombre) {
    public static Solicitante farmacia(long usuarioId, String nombre) {
        return new Solicitante(AreaSancion.FARMACIA, usuarioId, nombre);
    }

    public static Solicitante recursosMateriales(long usuarioId, String nombre) {
        return new Solicitante(AreaSancion.RECURSOS_MATERIALES, usuarioId, nombre);
    }
}
