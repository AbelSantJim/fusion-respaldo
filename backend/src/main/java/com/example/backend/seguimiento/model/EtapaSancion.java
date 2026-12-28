package com.example.backend.seguimiento.model;

import com.example.backend.sanciones.excepcion.SolicitudInvalidaException;

/**
 * Etapas de una sanción, en orden (6 pasos, decidido el 11/12/2026). Farmacia registra los pasos 1 y 2; del 3 al 6 los
 * confirma Recursos Materiales en sus pantallas (Farmacia también puede capturarlos, y queda registrado que fue ella).
 * PAGADA y NO_PAGADA son la resolución: comparten el último paso y cierran el expediente.
 */
public enum EtapaSancion {

    OFICIO_EMITIDO(1, "Oficio emitido", "Farmacia emitió el oficio de sanción"),
    ENVIADO_RM(2, "Enviado a RM", "Farmacia envió el oficio a Recursos Materiales"),
    RECIBIDO_RM(3, "Recibido por RM", "Recursos Materiales confirmó que recibió el oficio"),
    OFICIO_RM(4, "Oficio de RM elaborado", "Recursos Materiales elaboró su oficio para el proveedor"),
    NOTIFICADA(5, "Notificada al proveedor", "Recursos Materiales hizo llegar su oficio al proveedor"),
    PAGADA(6, "Pagada", "El proveedor pagó la sanción"),
    NO_PAGADA(6, "No pagada", "El proveedor no pagó la sanción");

    /** Primer paso que confirma Recursos Materiales. */
    public static final int PRIMER_PASO_RM = 3;
    public static final int ULTIMO_PASO = 6;

    private final int paso;
    private final String etiqueta;
    private final String descripcion;

    EtapaSancion(int paso, String etiqueta, String descripcion) {
        this.paso = paso;
        this.etiqueta = etiqueta;
        this.descripcion = descripcion;
    }

    public int paso() {
        return paso;
    }

    public String etiqueta() {
        return etiqueta;
    }

    public String descripcion() {
        return descripcion;
    }

    public boolean esFinal() {
        return paso == ULTIMO_PASO;
    }

    /** Paso que le toca confirmar a Recursos Materiales (del 3 al 6). */
    public boolean deRecursosMateriales() {
        return paso >= PRIMER_PASO_RM;
    }

    public static EtapaSancion desdeParametro(String valor) {
        for (EtapaSancion e : values()) {
            if (e.name().equalsIgnoreCase(valor == null ? "" : valor.trim())) {
                return e;
            }
        }
        throw new SolicitudInvalidaException("Etapa de sanción desconocida: " + valor);
    }
}
