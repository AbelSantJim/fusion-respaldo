package com.example.backend.sanciones.model;

import com.example.backend.sanciones.excepcion.SolicitudInvalidaException;

/**
 * Los dos oficios que Farmacia puede emitir por un pedido (flujo del 15/12/2026). Cada uno abre su propio expediente.
 * ATRASO: lo que llegó tarde (sale cuando llega todo lo que no se canceló). CANCELACION: las órdenes de suministro que
 * Farmacia canceló el día de decisión porque no llegó nada.
 */
public enum TipoOficio {

    ATRASO("Atraso"),
    CANCELACION("Cancelación");

    private final String etiqueta;

    TipoOficio(String etiqueta) {
        this.etiqueta = etiqueta;
    }

    public String etiqueta() {
        return etiqueta;
    }

    /** null o vacío = ATRASO (como antes de que existieran los dos tipos). */
    public static TipoOficio desdeParametro(String valor) {
        if (valor == null || valor.isBlank()) {
            return ATRASO;
        }
        for (TipoOficio t : values()) {
            if (t.name().equalsIgnoreCase(valor.trim())) {
                return t;
            }
        }
        throw new SolicitudInvalidaException("Tipo de oficio desconocido: " + valor + " (ATRASO o CANCELACION).");
    }
}
