package com.example.backend.rescision.model;

import java.util.List;

/** Lo que sostiene una rescisión: el contrato con sus faltas, cada orden y cada sanción. */
public record EvidenciaContrato(
        ContratoFaltas contrato,
        List<OrdenFalta> ordenes,
        List<SancionContrato> sanciones
) {}
