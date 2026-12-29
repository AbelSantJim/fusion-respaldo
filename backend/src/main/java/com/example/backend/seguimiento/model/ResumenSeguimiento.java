package com.example.backend.seguimiento.model;

import java.util.List;
import java.util.Map;

/**
 * Contadores para el tablero.
 *
 * @param porReportar oficios (de pena o de deductiva) que ya se pueden emitir y no tienen expediente
 * @param porEtapa    expedientes en cada etapa (todas las etapas aparecen, aunque sea con 0)
 * @param estancados  expedientes abiertos sin avance desde hace al menos diasAlerta días
 * @param pendientes  bandeja "¿Qué sigue?": una línea por etapa abierta (reportada, monto definido, notificada)
 * @param porReportarDiasMax días de atraso del pedido sin reportar más atrasado (0 si no hay)
 * @param enMargen    oficios de atraso de pedidos que todavía no llegan, dentro de los días que se cobran (aún no se
 *                    emiten)
 * @param porDecidir  órdenes de suministro en su día de decisión (o después) que no llegaron completas, sin decisión
 *                    o con la prórroga vencida
 * @param enProrroga  órdenes que se decidió esperar hasta una fecha que todavía no pasa
 */
public record ResumenSeguimiento(int porReportar, Map<EtapaSancion, Integer> porEtapa, int estancados, int diasAlerta,
                                 List<PendienteEtapa> pendientes, int porReportarDiasMax,
                                 int enMargen, int porDecidir, int enProrroga) {}
