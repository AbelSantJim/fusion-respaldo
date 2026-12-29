package com.example.backend.seguimiento.model;

/**
 * Área de quien movió un paso del expediente. La da la pantalla usada: Seguimiento de sanciones = Farmacia, pantallas de
 * Recursos Materiales = RM (pasos 3 a 5) y de Recursos Financieros = RF (paso 6, el pago). RM y RF van por ahora en el
 * rol Supervisión; cada paso queda además a nombre del usuario de la sesión.
 */
public enum AreaSancion {

    FARMACIA("Farmacia"),
    RECURSOS_MATERIALES("Recursos Materiales"),
    RECURSOS_FINANCIEROS("Recursos Financieros");

    private final String etiqueta;

    AreaSancion(String etiqueta) {
        this.etiqueta = etiqueta;
    }

    public String etiqueta() {
        return etiqueta;
    }
}
