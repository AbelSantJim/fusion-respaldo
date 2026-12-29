package com.example.backend.sanciones.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Una orden de suministro de un pedido con sanción (flujo de Farmacia, revisado el 28/12/2026): el proveedor tiene hasta
 * la fecha requerida + 15 días naturales; se cobran como máximo los días máximos de su contrato (4 si no tiene). El día
 * siguiente, el de decisión, Farmacia decide por cada orden que no llegó completa (no llegó nada o llegó una parte):
 * <ul>
 *   <li>cancelarla: lo que no llegó ya no se recibe. Se emiten su oficio de pena y el de deductiva del pedido;</li>
 *   <li>esperarla hasta una fecha (prórroga): se emite su oficio de pena. Si no llega completa para esa fecha, vuelve a
 *       decidirse.</li>
 * </ul>
 *
 * @param ordenSuministro '' si los renglones no la tienen capturada
 * @param limiteNatural   fecha requerida + 15 días (la que cuenta)
 * @param limiteErp       fecha límite capturada en el ERP (a veces recorrida al lunes); solo informativa
 * @param dia             días naturales de hoy desde limiteNatural (1 = primer día de sanción); sin tope
 * @param diasSancion     días que se cobran: hasta que llegó todo, como máximo diasMaximos
 * @param diasMaximos     días de atraso que se cobran como máximo (tope del contrato); el día de decisión es el siguiente
 * @param situacion       con lo recibido hasta hoy: ENTREGADA_TARDE (llegó completa), SIN_ENTREGAR (no ha llegado nada)
 *                        o ENTREGA_INCOMPLETA (llegó una parte)
 * @param pena            pena convencional calculada de la orden (sugerencia; solo la consulta Recursos Materiales)
 * @param decision        CANCELAR o SANCIONAR (esperar hasta esperarHasta); null si nadie ha decidido
 * @param esperarHasta    con SANCIONAR, hasta qué fecha se espera la orden (prórroga); null en las demás
 */
public record OrdenSancion(
        long pedidoId,
        String folio,
        String ordenSuministro,
        String proveedor,
        String contrato,
        LocalDate fechaRequerida,
        LocalDate limiteNatural,
        LocalDate limiteErp,
        int dia,
        int diasSancion,
        int diasMaximos,
        String situacion,
        BigDecimal pena,
        String decision,
        LocalDate esperarHasta
) {
    public static final String ENTREGADA_TARDE = "ENTREGADA_TARDE";
    public static final String SIN_ENTREGAR = "SIN_ENTREGAR";
    public static final String ENTREGA_INCOMPLETA = "ENTREGA_INCOMPLETA";
    public static final String CANCELAR = "CANCELAR";
    public static final String SANCIONAR = "SANCIONAR";

    /** Orden sin prórroga (para pruebas y cálculos que no la usan). */
    public OrdenSancion(long pedidoId, String folio, String ordenSuministro, String proveedor, String contrato,
                        LocalDate fechaRequerida, LocalDate limiteNatural, LocalDate limiteErp, int dia, int diasSancion,
                        int diasMaximos, String situacion, BigDecimal pena, String decision) {
        this(pedidoId, folio, ordenSuministro, proveedor, contrato, fechaRequerida, limiteNatural, limiteErp, dia,
                diasSancion, diasMaximos, situacion, pena, decision, null);
    }

    /** La fecha con la que se calculó (limiteNatural + dia). */
    public LocalDate hoy() {
        return limiteNatural.plusDays(dia);
    }

    /** Día de decisión: el siguiente al último día que se cobra (el 5º con el tope de 4). */
    public int diaDecision() {
        return diasMaximos + 1;
    }

    /** Ya pasó el último día que se cobra. */
    public boolean pasoElTope() {
        return dia > diasMaximos;
    }

    /** Ya llegó todo lo que se pidió (aunque haya sido tarde). */
    public boolean completa() {
        return ENTREGADA_TARDE.equals(situacion);
    }

    /** Llegó una parte y falta el resto. */
    public boolean incompleta() {
        return ENTREGA_INCOMPLETA.equals(situacion);
    }

    public boolean cancelada() {
        return CANCELAR.equals(decision);
    }

    /** Se decidió esperarla hasta esperarHasta. */
    public boolean esperando() {
        return SANCIONAR.equals(decision);
    }

    /** Se esperaba y ya pasó la fecha de la prórroga sin que llegara completa: vuelve a decidirse. */
    public boolean prorrogaVencida() {
        return esperando() && !completa() && esperarHasta != null && hoy().isAfter(esperarHasta);
    }

    /** Se está esperando dentro de su prórroga (etapa «Con prórroga»). */
    public boolean enProrroga() {
        return pasoElTope() && esperando() && !completa() && !prorrogaVencida();
    }

    /**
     * Necesita la decisión de Farmacia: pasó el tope sin llegar completa y nadie ha decidido, o se le venció la prórroga.
     */
    public boolean porDecidir() {
        return pasoElTope() && !completa() && (decision == null || prorrogaVencida());
    }

    /** Se puede cancelar: pasó el tope, no llegó completa y no se ha cancelado (también desde la prórroga). */
    public boolean cancelable() {
        return pasoElTope() && !completa() && !cancelada();
    }

    /**
     * Ya se puede emitir su oficio de pena: llegó completa con atraso, o pasó el tope y ya se decidió (cancelar o esperar):
     * el oficio sale el día de la decisión (28/12/2026).
     */
    public boolean ameritaOficioDePena() {
        return completa() || (pasoElTope() && decision != null);
    }
}
