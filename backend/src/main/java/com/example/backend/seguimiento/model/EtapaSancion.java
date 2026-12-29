package com.example.backend.seguimiento.model;

import com.example.backend.sanciones.excepcion.SolicitudInvalidaException;

/**
 * Etapas de una sanción, en orden (6 pasos, decidido el 11/12/2026). Farmacia registra los pasos 1 y 2; del 3 al 5 los
 * confirma Recursos Materiales en sus pantallas y el 6 (los datos del pago y si pagó) Recursos Financieros (28/12/2026).
 * Farmacia también puede capturarlos, y queda registrado que fue ella. PAGADA y NO_PAGADA comparten el último paso.
 * <p>
 * Solo PAGADA cierra el expediente (29/12/2026). NO_PAGADA es una <b>obligación pendiente</b>: el expediente sigue
 * abierto, en la bandeja de Recursos Financieros, hasta que el proveedor pague (pasa a PAGADA).
 */
public enum EtapaSancion {

    OFICIO_EMITIDO(1, "Oficio emitido", "Farmacia emitió el oficio de sanción"),
    ENVIADO_RM(2, "Enviado a RM", "Farmacia envió el oficio a Recursos Materiales"),
    RECIBIDO_RM(3, "Recibido por RM", "Recursos Materiales confirmó que recibió el oficio"),
    OFICIO_RM(4, "Oficio de RM elaborado", "Recursos Materiales elaboró su oficio para el proveedor"),
    NOTIFICADA(5, "Notificada al proveedor", "Recursos Materiales hizo llegar su oficio al proveedor"),
    PAGADA(6, "Pagada", "Recursos Financieros confirmó el pago del proveedor"),
    NO_PAGADA(6, "Obligación pendiente", "Recursos Financieros confirmó que el proveedor no ha pagado: queda como "
            + "obligación pendiente");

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

    /** Último paso (pagada u obligación pendiente). Ver {@link #cierra()}. */
    public boolean esFinal() {
        return paso == ULTIMO_PASO;
    }

    /** Cierra el expediente: solo PAGADA. La obligación pendiente (NO_PAGADA) sigue abierta hasta que pague. */
    public boolean cierra() {
        return this == PAGADA;
    }

    /** Paso que le toca confirmar a Recursos Materiales (del 3 al 5). */
    public boolean deRecursosMateriales() {
        return paso >= PRIMER_PASO_RM && paso < ULTIMO_PASO;
    }

    /** Paso que le toca confirmar a Recursos Financieros: el 6, con los datos del pago. */
    public boolean deRecursosFinancieros() {
        return paso == ULTIMO_PASO;
    }

    /** Lo confirma un área distinta de Farmacia (RM o RF): pide la casilla de confirmación. */
    public boolean pideConfirmacion() {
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
