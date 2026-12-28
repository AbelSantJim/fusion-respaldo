package com.example.backend.seguimiento.model;

import com.example.backend.sanciones.excepcion.SolicitudInvalidaException;

/** Cómo pagó el proveedor la sanción. */
public enum FormaPago {

    DEPOSITO("Depósito"),
    DESCUENTO_FACTURA("Descontado de factura");

    private final String etiqueta;

    FormaPago(String etiqueta) {
        this.etiqueta = etiqueta;
    }

    public String etiqueta() {
        return etiqueta;
    }

    public static FormaPago desdeParametro(String valor) {
        for (FormaPago f : values()) {
            if (f.name().equalsIgnoreCase(valor == null ? "" : valor.trim())) {
                return f;
            }
        }
        throw new SolicitudInvalidaException("Indica cómo pagó el proveedor: por depósito o descontado de factura.");
    }
}
