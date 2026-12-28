package com.example.backend.seguimiento.model;

import com.example.backend.sanciones.excepcion.SolicitudInvalidaException;

/** Cómo le llegó a Recursos Materiales el oficio de Farmacia. */
public enum MedioReporte {

    CORREO("Correo electrónico"),
    FISICO("Entrega física");

    private final String etiqueta;

    MedioReporte(String etiqueta) {
        this.etiqueta = etiqueta;
    }

    public String etiqueta() {
        return etiqueta;
    }

    public static MedioReporte desdeParametro(String valor) {
        for (MedioReporte m : values()) {
            if (m.name().equalsIgnoreCase(valor == null ? "" : valor.trim())) {
                return m;
            }
        }
        throw new SolicitudInvalidaException("Medio de reporte desconocido: " + valor + " (CORREO o FISICO).");
    }
}
