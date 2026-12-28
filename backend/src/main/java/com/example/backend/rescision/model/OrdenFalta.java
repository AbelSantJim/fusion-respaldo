package com.example.backend.rescision.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Una orden de suministro que cuenta como falta. tipo: TARDE o SIN_RECEPCION. cancelada: Farmacia la canceló en la
 * plataforma. diasAtraso: del límite (requerida + 15) a la última entrada si llegó todo, o a hoy.
 */
public record OrdenFalta(
        long pedidoId,
        String pedidoFolio,
        String ordenSuministro,
        String tipo,
        LocalDate limiteNatural,
        BigDecimal cantidad,
        BigDecimal recibido,
        LocalDate ultimaRecepcion,
        int diasAtraso,
        boolean cancelada
) {}
