package com.example.backend.rescision.model;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Detalle de una rescisión: en qué paso va, su historial y las faltas con que se inició (congeladas).
 *
 * @param faltasAlIniciar órdenes tarde + sin recepción el día que se inició
 * @param ordenes         esas órdenes, congeladas
 */
public record Rescision(
        RescisionResumen resumen,
        String motivo,
        LocalDate fechaConclusion,
        LocalDateTime canceladaEn,
        String motivoCancelacion,
        int ordenesTardeAlIniciar,
        int ordenesSinRecepcionAlIniciar,
        int sancionesAlIniciar,
        List<PasoRescision> pasos,
        List<EventoRescision> eventos,
        List<OrdenFalta> ordenes
) {}
