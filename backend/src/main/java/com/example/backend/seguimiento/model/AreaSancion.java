package com.example.backend.seguimiento.model;

/**
 * Área de quien movió un paso del expediente. Mientras no haya inicio de sesión la da la pantalla usada (Seguimiento
 * de sanciones = Farmacia, pantallas de Recursos Materiales = RM); con el login de HAERO saldrá del rol del usuario.
 */
public enum AreaSancion {

    FARMACIA("Farmacia"),
    RECURSOS_MATERIALES("Recursos Materiales");

    private final String etiqueta;

    AreaSancion(String etiqueta) {
        this.etiqueta = etiqueta;
    }

    public String etiqueta() {
        return etiqueta;
    }
}
