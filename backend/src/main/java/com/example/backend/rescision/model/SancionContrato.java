package com.example.backend.rescision.model;

import java.time.LocalDate;

/**
 * Un expediente de sanción del contrato (evidencia). etapa: la de Seguimiento de sanciones; concluida: solo PAGADA
 * (NO_PAGADA es una obligación pendiente: sigue abierta).
 */
public record SancionContrato(
        long expedienteId,
        String folio,
        long pedidoId,
        String pedidoFolio,
        String ordenSuministro,
        String tipo,
        String etapa,
        String etapaEtiqueta,
        boolean concluida,
        String oficioFarmacia,
        LocalDate fechaOficio
) {}
