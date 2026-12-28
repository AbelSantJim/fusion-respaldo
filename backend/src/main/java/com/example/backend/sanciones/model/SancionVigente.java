package com.example.backend.sanciones.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Un oficio por emitir: el de pena de una orden de suministro (uno por orden) o el de cancelación del pedido (uno por
 * pedido, con todas sus órdenes canceladas). Los montos son solo de las claves de ese oficio.
 *
 * @param estado            SIGUE_ATRASADO: no concluido y le falta algo (la sanción sigue creciendo);
 *                          ENTREGADO_CON_ATRASO: llegó todo, pero después de la fecha límite;
 *                          CERRADO_INCOMPLETO: el ERP lo concluyó sin que llegara todo;
 *                          ENTREGA_INCOMPLETA: la orden llegó en parte y ya pasó los días que se cobran (se sanciona
 *                          lo que falta);
 *                          ORDENES_CANCELADAS: el renglón del oficio de cancelación
 * @param fechaCorte        último día con sanción: hoy si sigue atrasado; si no, el día en que llegó lo último o se cerró
 * @param ordenesSuministro órdenes de suministro distintas de sus renglones, separadas por coma; null si no tiene
 * @param diasAtraso        días que se cobran (con el tope del contrato)
 * @param pena              pena convencional acumulada del pedido
 * @param deduccion         deducción acumulada del pedido
 * @param garantiaFolio     folio del contrato (tabla Contrato del ERP) que tiene la garantía; null si no tiene
 * @param montoGarantia     garantía de cumplimiento capturada en el ERP
 * @param penaContrato      pena convencional acumulada de todos los pedidos de esa garantía (incluye los ya concluidos)
 * @param excedeGarantia    penaContrato es mayor que montoGarantia
 * @param fechaEntrega      fecha límite del ERP (informativa)
 * @param limiteNatural     fecha requerida + 15 días naturales: desde aquí cuenta la sanción
 * @param ordenesPorDecidir órdenes por decidir: en el de pena, 1 si su orden lo está; en el de cancelación, las del pedido
 * @param diasMaximos       días de atraso que se cobran como máximo (4 si el contrato no tiene); el día de decisión es
 *                          el siguiente
 * @param tipo              oficio al que corresponde el renglón
 * @param listo             ya se puede emitir el oficio. Pena: su orden llegó completa o llegó en parte y ya pasó los
 *                          días que se cobran. Cancelación: el pedido no tiene órdenes por decidir
 * @param ordenesSinAvance  órdenes que pasaron el tope sin llegar completas y no se cancelaron
 * @param ordenesCanceladas órdenes del pedido que Farmacia canceló
 * @param ordenSuministro   la orden del oficio de pena ('' si no está capturada); null en el de cancelación
 * @param diasRetraso       días reales de atraso, sin tope: hasta que llegó todo o, si falta algo, hasta hoy. Es lo que
 *                          se reporta en el oficio; la pena se cobra solo por diasAtraso
 */
public record SancionVigente(
        long id,
        String folio,
        String estado,
        LocalDate fechaCorte,
        String ordenesSuministro,
        String proveedor,
        String contrato,
        LocalDate fechaEntrega,
        int diasAtraso,
        BigDecimal pena,
        BigDecimal deduccion,
        String garantiaFolio,
        BigDecimal montoGarantia,
        BigDecimal penaContrato,
        boolean excedeGarantia,
        LocalDate limiteNatural,
        int ordenesPorDecidir,
        int diasMaximos,
        TipoOficio tipo,
        boolean listo,
        int ordenesSinAvance,
        int ordenesCanceladas,
        String ordenSuministro,
        int diasRetraso
) {}
