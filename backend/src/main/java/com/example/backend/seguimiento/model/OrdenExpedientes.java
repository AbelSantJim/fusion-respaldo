package com.example.backend.seguimiento.model;

import com.example.backend.sanciones.excepcion.SolicitudInvalidaException;

import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * Columnas por las que se puede ordenar el listado de expedientes. ORDER BY no admite parámetros, así que el frontend
 * elige un nombre de esta lista y nunca la columna real. invertida: la columna crece al revés que el dato que se ve
 * (más días sin avance = último avance más antiguo).
 */
public enum OrdenExpedientes {
    FECHA_OFICIO("fechaOficio", "se.fecha_oficio_farmacia", false),
    LIMITE_NATURAL("limiteNatural", "ISNULL(DATEADD(day, 15, p.fecha_requerida), p.fecha_entrega)", false),
    LIMITE_ERP("limiteErp", "p.fecha_entrega", false),
    ULTIMO_AVANCE("ultimoAvance", "ue.fecha_evento", false),
    DIAS_SIN_AVANCE("diasSinAvance", "ue.fecha_evento", true),
    PENA("pena", "CASE WHEN se.tipo = 'DEDUCTIVA' THEN se.deduccion_calculada ELSE se.pena_calculada END", false),
    MONTO_FINAL("montoFinal", "se.monto_final", false);

    private final String parametro;
    private final String columna;
    private final boolean invertida;

    OrdenExpedientes(String parametro, String columna, boolean invertida) {
        this.parametro = parametro;
        this.columna = columna;
        this.invertida = invertida;
    }

    /** Lo que va en ORDER BY; las filas sin valor quedan siempre al final. */
    public String ordenSql(boolean ascendente) {
        boolean asc = ascendente != invertida;
        return "CASE WHEN " + columna + " IS NULL THEN 1 ELSE 0 END, " + columna + (asc ? " ASC" : " DESC")
                + ", se.id DESC";
    }

    /** null o vacío = fecha del oficio (el orden de siempre: lo más reciente primero). */
    public static OrdenExpedientes desdeParametro(String valor) {
        if (valor == null || valor.isBlank()) {
            return FECHA_OFICIO;
        }
        return Arrays.stream(values())
                .filter(o -> o.parametro.equalsIgnoreCase(valor.trim()))
                .findFirst()
                .orElseThrow(() -> new SolicitudInvalidaException("Orden no válido: '" + valor + "'. Valores permitidos: "
                        + Arrays.stream(values()).map(o -> o.parametro).collect(Collectors.joining(", "))));
    }
}
