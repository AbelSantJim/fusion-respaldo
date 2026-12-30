package com.example.backend.seguimiento.model;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Una decisión registrada sobre una orden de suministro, vigente o dada de baja. Cuando una orden que se decidió esperar
 * («no cancelar», SANCIONAR) se cancela después, la primera queda con bajaEn y la de CANCELAR es la vigente.
 *
 * @param ordenSuministro '' si los renglones no la tienen capturada
 * @param diasSancion     días que se cobraban al decidir
 * @param bajaEn          cuándo dejó de estar vigente; null = vigente
 * @param expedienteId    oficio de deductiva que incluye lo que faltaba de la orden; null si todavía no se emite
 * @param esperarHasta    con SANCIONAR, hasta qué fecha se esperaba (prórroga); en la cancelada por exceder la
 *                        prórroga, el día en que terminó
 * @param tipoCancelacion con CANCELAR: FARMACIA o EXCEDIO_PRORROGA («Excedió la prórroga de tiempo adicional», la
 *                        registra la plataforma); null con SANCIONAR
 */
public record DecisionRegistrada(
        String ordenSuministro,
        String decision,
        LocalDate fechaDecision,
        int diasSancion,
        String comentario,
        String registradoPor,
        LocalDateTime registradoEn,
        LocalDateTime bajaEn,
        String bajaPor,
        Long expedienteId,
        LocalDate esperarHasta,
        String tipoCancelacion
) {}
