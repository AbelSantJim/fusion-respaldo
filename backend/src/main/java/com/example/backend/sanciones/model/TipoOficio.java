package com.example.backend.sanciones.model;

import com.example.backend.sanciones.excepcion.SolicitudInvalidaException;

/**
 * Los dos oficios que Farmacia puede emitir por un pedido (28/12/2026, revisado el 30/12/2026). Cada uno abre su propio
 * expediente. ATRASO: la pena convencional de una orden de suministro, solo de lo que llegó tarde (uno por orden); sale
 * cuando la orden se cierra: llegó completa, se canceló o se acabó la prórroga. DEDUCTIVA: el 10% de lo que faltaba de
 * las órdenes que Farmacia decidió (canceladas o con prórroga) el día de la decisión (uno por pedido, con las decididas
 * que todavía no salen en un oficio). Si llegó tarde y en parte se emiten los dos; si no llegó nada, solo la deductiva.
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
