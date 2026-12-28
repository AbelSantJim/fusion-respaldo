package com.example.backend.seguimiento.model;

import java.math.BigDecimal;

/**
 * Cálculo de la plataforma para una clave del pedido, congelado al emitir el oficio (lo que ve Recursos Materiales).
 *
 * @param cantidad  pedida, sin lo cancelado
 * @param costo     unitario, sin IVA
 * @param pendiente lo que faltaba al corte
 * @param diasPena  días con pena
 */
public record ClaveExpediente(
        String clave,
        String descripcion,
        BigDecimal cantidad,
        BigDecimal costo,
        BigDecimal recibida,
        BigDecimal pendiente,
        int diasPena,
        BigDecimal pena,
        BigDecimal deduccion
) {}
