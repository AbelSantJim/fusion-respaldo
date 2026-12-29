package com.example.backend.seguimiento.model;

import java.time.LocalDate;

/**
 * Paso 1: Farmacia emite el oficio de sanción de un pedido (crea el expediente y congela el cálculo).
 *
 * @param tipo    ATRASO (pena) o DEDUCTIVA; vacío = ATRASO
 * @param ordenSuministro orden del oficio de pena ('' si no está capturada); se ignora en el de cancelación
 * @param fecha   fecha del oficio
 * @param nombre  quien lo registra
 * @param oficina su oficina (Farmacia si viene vacía)
 */
public record ReporteSancion(
        long pedidoId,
        String oficio,
        LocalDate fecha,
        String nombre,
        String oficina,
        String comentario,
        String tipo,
        String ordenSuministro
) {}
