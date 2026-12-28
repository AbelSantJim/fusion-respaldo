package com.example.backend.rescision.model;

/**
 * Área que registra un paso de la rescisión. La da la pantalla usada (Rescisión de contratos = Farmacia, Recursos
 * Materiales = RM, Jurídico = Jurídico), todas por ahora en Supervisión; el usuario es el de la sesión.
 */
public enum AreaRescision {

    FARMACIA("Farmacia"),
    RECURSOS_MATERIALES("Recursos Materiales"),
    JURIDICO("Jurídico");

    private final String etiqueta;

    AreaRescision(String etiqueta) {
        this.etiqueta = etiqueta;
    }

    public String etiqueta() {
        return etiqueta;
    }
}
