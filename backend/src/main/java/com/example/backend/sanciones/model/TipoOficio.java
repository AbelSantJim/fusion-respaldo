package com.example.backend.sanciones.model;

import com.example.backend.sanciones.excepcion.SolicitudInvalidaException;

/**
 * Los dos oficios que Farmacia puede emitir por un pedido (28/12/2026). Cada uno abre su propio expediente.
 * ATRASO: la pena convencional de una orden de suministro (uno por orden); sale cuando la orden llega completa con atraso
 * o el día de decisión, se cancele o se espere. DEDUCTIVA: el 10% de lo que no llegó de las órdenes que Farmacia canceló
 * (uno por pedido, con las canceladas que todavía no salen en un oficio). Al cancelar se emiten los dos.
 */
public enum TipoOficio {

    ATRASO("Pena convencional"),
    DEDUCTIVA("Deductiva");

    private final String etiqueta;

    TipoOficio(String etiqueta) {
        this.etiqueta = etiqueta;
    }

    public String etiqueta() {
        return etiqueta;
    }

    /** null o vacío = ATRASO. CANCELACION (anterior al 28/12/2026, ligas ya enviadas) = DEDUCTIVA. */
    public static TipoOficio desdeParametro(String valor) {
        if (valor == null || valor.isBlank()) {
            return ATRASO;
        }
        if (valor.trim().equalsIgnoreCase("CANCELACION")) {
            return DEDUCTIVA;
        }
        for (TipoOficio t : values()) {
            if (t.name().equalsIgnoreCase(valor.trim())) {
                return t;
            }
        }
        throw new SolicitudInvalidaException("Tipo de oficio desconocido: " + valor + " (ATRASO o DEDUCTIVA).");
    }
}
