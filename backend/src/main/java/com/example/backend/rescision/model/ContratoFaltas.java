package com.example.backend.rescision.model;

/**
 * Un contrato con sus faltas (pestaña de búsqueda de Rescisión de contratos).
 *
 * @param contratoClave  el contrato: empresa|proveedor|número (NoContratoInterno). En SIGEPA era contrato.id; en
 *                       SICOMED el contrato no tiene un id propio (ver V101)
 * @param ordenesTarde        órdenes de suministro que llegaron tarde (o llegó una parte y ya pasó el límite)
 * @param ordenesSinRecepcion órdenes que pasaron su límite sin ninguna entrada confirmada
 * @param faltas              ordenesTarde + ordenesSinRecepcion (las sanciones cuelgan de ellas: no suman)
 * @param sanciones           expedientes de sanción del contrato (en cualquier etapa)
 * @param sancionesPagadas    de esos, los pagados (trámite concluido)
 * @param amerita             faltas ≥ rescision.faltas_aviso (3)
 * @param estado              SIN_RESCISION, EN_PROCESO o RESCINDIDO
 * @param rescisionId         la rescisión vigente, si hay
 */
public record ContratoFaltas(
        String contratoClave,
        String contrato,
        String proveedor,
        int ordenesTarde,
        int ordenesSinRecepcion,
        int faltas,
        int sanciones,
        int sancionesPagadas,
        boolean amerita,
        String estado,
        Long rescisionId,
        String rescisionFolio
) {}
