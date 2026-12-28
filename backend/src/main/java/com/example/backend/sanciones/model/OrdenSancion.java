package com.example.backend.sanciones.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Una orden de suministro de un pedido con sanción (flujo de Farmacia, 15/12/2026): el proveedor tiene hasta la fecha
 * requerida + 15 días naturales; se cobran como máximo los días máximos de su contrato (4 si no tiene) y el día
 * siguiente, el de decisión, Farmacia decide si cancela la orden cuando no llegó nada de ninguna orden de su pedido
 * (16/12/2026). Si llegó algo del pedido, lo que falta no se cancela: amerita su oficio de pena.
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
 * @param decision        CANCELAR o SANCIONAR («no cancelar»: se espera la entrega); null si nadie ha decidido
 * @param pedidoSinEntregas no ha llegado nada de ninguna orden del pedido: solo así se puede cancelar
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
        boolean pedidoSinEntregas
) {
    public static final String ENTREGADA_TARDE = "ENTREGADA_TARDE";
    public static final String SIN_ENTREGAR = "SIN_ENTREGAR";
    public static final String ENTREGA_INCOMPLETA = "ENTREGA_INCOMPLETA";
    public static final String CANCELAR = "CANCELAR";
    public static final String SANCIONAR = "SANCIONAR";

    /** Orden de un pedido del que no ha llegado nada (para pruebas y cálculos que no lo distinguen). */
    public OrdenSancion(long pedidoId, String folio, String ordenSuministro, String proveedor, String contrato,
                        LocalDate fechaRequerida, LocalDate limiteNatural, LocalDate limiteErp, int dia, int diasSancion,
                        int diasMaximos, String situacion, BigDecimal pena, String decision) {
        this(pedidoId, folio, ordenSuministro, proveedor, contrato, fechaRequerida, limiteNatural, limiteErp, dia,
                diasSancion, diasMaximos, situacion, pena, decision, true);
    }

    /** Día de decisión: el siguiente al último día que se cobra (el 5º con el tope de 4). */
    public int diaDecision() {
        return diasMaximos + 1;
    }

    /** Ya pasó el último día que se cobra. */
    public boolean pasoElTope() {
        return dia > diasMaximos;
    }

    /**
     * Se puede cancelar: no ha llegado nada de ninguna orden del pedido (16/12/2026). Si llegó algo, solo queda esperar lo
     * que falta y emitir su oficio de pena.
     */
    public boolean cancelable() {
        return SIN_ENTREGAR.equals(situacion) && pedidoSinEntregas;
    }

    /**
     * Falta algo y el pedido ya recibió una parte (de esta orden o de otra): no se cancela; pasado el tope amerita su
     * oficio de pena por lo que falta.
     */
    public boolean faltante() {
        return ENTREGA_INCOMPLETA.equals(situacion) || (SIN_ENTREGAR.equals(situacion) && !pedidoSinEntregas);
    }

    /** Ya se puede emitir su oficio de pena: llegó completa, o llegó una parte del pedido y ya pasó el tope. */
    public boolean ameritaOficioDePena() {
        return !cancelada() && (ENTREGADA_TARDE.equals(situacion) || (faltante() && pasoElTope()));
    }

    public boolean cancelada() {
        return CANCELAR.equals(decision);
    }

    /**
     * Se decidió esperarla («no cancelar») y sigue sin llegar nada: Farmacia todavía puede cancelarla. La decisión anterior
     * se da de baja y queda en el historial.
     */
    public boolean cancelableDespues() {
        return SANCIONAR.equals(decision) && cancelable() && pasoElTope();
    }

    /** Necesita la decisión de Farmacia: llegó al día de decisión sin que llegara nada y nadie ha decidido. */
    public boolean porDecidir() {
        return pasoElTope() && cancelable() && decision == null;
    }

    /**
     * Sin avances: pasó el tope sin llegar completa y no se canceló (se decidió esperarla, o llegó una parte). El oficio de
     * atraso de su pedido no sale hasta que llegue.
     */
    public boolean sinAvance() {
        return pasoElTope() && !ENTREGADA_TARDE.equals(situacion) && !cancelada() && !porDecidir();
    }
}
