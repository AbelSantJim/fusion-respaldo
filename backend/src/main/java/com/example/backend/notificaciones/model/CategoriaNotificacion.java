package com.example.backend.notificaciones.model;

import com.example.backend.sanciones.excepcion.SolicitudInvalidaException;

/** Correos que un usuario puede recibir. Agregar uno exige ampliar CK_ns_categoria con una migración. */
public enum CategoriaNotificacion {

    SANCIONES("Sanciones", "Resumen diario (lunes a viernes hábiles) de órdenes atrasadas o sin atender y de oficios por emitir"),
    CONSUMO_CONTRATOS("Consumo de contratos",
            "Resumen semanal (lunes) de contratos del año con consumo (lo recibido) por debajo del umbral"),
    RESCISION_CONTRATOS("Contratos y sus rescisiones",
            "Resumen semanal (lunes) de contratos con 3 faltas o más con sanción emitida, que ameritan rescisión");

    private final String etiqueta;
    private final String descripcion;

    CategoriaNotificacion(String etiqueta, String descripcion) {
        this.etiqueta = etiqueta;
        this.descripcion = descripcion;
    }

    public String etiqueta() {
        return etiqueta;
    }

    public String descripcion() {
        return descripcion;
    }

    /** "consumo-contratos" o "CONSUMO_CONTRATOS" → CONSUMO_CONTRATOS; un valor desconocido responde 400. */
    public static CategoriaNotificacion desdeParametro(String valor) {
        String codigo = valor == null ? "" : valor.trim().replace('-', '_');
        for (CategoriaNotificacion c : values()) {
            if (c.name().equalsIgnoreCase(codigo)) {
                return c;
            }
        }
        throw new SolicitudInvalidaException("Categoría de notificación desconocida: " + valor);
    }
}
