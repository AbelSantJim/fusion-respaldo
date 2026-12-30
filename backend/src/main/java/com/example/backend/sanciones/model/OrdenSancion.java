package com.example.backend.sanciones.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Una orden de suministro de un pedido con sanción (flujo de Farmacia, revisado el 30/12/2026): el proveedor tiene hasta
 * la fecha requerida + 15 días naturales; se cobran como máximo los días máximos de su contrato (4 si no tiene). El día
 * siguiente, el de decisión, Farmacia decide por cada orden que no llegó completa (no llegó nada o llegó una parte):
 * <ul>
 *   <li>cancelarla: lo que no llegó ya no se recibe;</li>
 *   <li>esperarla hasta una fecha (prórroga; se sugieren 45 días y Farmacia elige la fecha final).</li>
 * </ul>
 * En los dos casos lo que faltaba ese día va al oficio de deductiva del pedido. La pena convencional se cobra solo de lo
 * que llegó tarde (también de lo que llega en la prórroga) y su oficio sale cuando la orden se cierra: llegó completa, se
 * canceló o se le acabó la prórroga. Si la prórroga termina sin que llegue completa, la orden queda cancelada con la
 * categoría «Excedió la prórroga de tiempo adicional» (EXCEDIO_PRORROGA).
 *
 * @param ordenSuministro '' si los renglones no la tienen capturada
 * @param limiteNatural   fecha requerida + 15 días (la que cuenta)
 * @param limiteErp       fecha límite capturada en el ERP (a veces recorrida al lunes); solo informativa
 * @param dia             días naturales de hoy desde limiteNatural (1 = primer día de sanción); sin tope
 * @param diasSancion     días de atraso que cuentan: hasta que llegó todo, como máximo diasMaximos
 * @param diasMaximos     días de atraso que se cobran como máximo (tope del contrato); el día de decisión es el siguiente
 * @param situacion       con lo recibido hasta hoy (o hasta que se cerró la orden): ENTREGADA_TARDE (llegó completa),
 *                        SIN_ENTREGAR (no ha llegado nada) o ENTREGA_INCOMPLETA (llegó una parte)
 * @param pena            pena convencional calculada de la orden, solo de lo que llegó tarde (sugerencia)
 * @param decision        CANCELAR o SANCIONAR (esperar hasta esperarHasta); null si nadie ha decidido
 * @param esperarHasta    con SANCIONAR, hasta qué fecha se espera la orden (prórroga); en la cancelada por exceder la
 *                        prórroga, el día en que terminó; null en las demás
 * @param tipoCancelacion con CANCELAR: FARMACIA (la canceló Farmacia) o EXCEDIO_PRORROGA (se acabó la prórroga sin que
 *                        llegara completa); null en las demás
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
        LocalDate esperarHasta,
        String tipoCancelacion
) {
    public static final String ENTREGADA_TARDE = "ENTREGADA_TARDE";
    public static final String SIN_ENTREGAR = "SIN_ENTREGAR";
    public static final String ENTREGA_INCOMPLETA = "ENTREGA_INCOMPLETA";
    public static final String CANCELAR = "CANCELAR";
    public static final String SANCIONAR = "SANCIONAR";
    /** La canceló Farmacia. */
    public static final String CANCELADA_POR_FARMACIA = "FARMACIA";
    /** Se acabó su prórroga sin que llegara completa. */
    public static final String EXCEDIO_PRORROGA = "EXCEDIO_PRORROGA";
    /** Nombre de la categoría; también es el motivo que se registra al cancelarla. */
    public static final String TEXTO_EXCEDIO_PRORROGA = "Excedió la prórroga de tiempo adicional";

    /** Orden sin prórroga (para pruebas y cálculos que no la usan). */
    public OrdenSancion(long pedidoId, String folio, String ordenSuministro, String proveedor, String contrato,
                        LocalDate fechaRequerida, LocalDate limiteNatural, LocalDate limiteErp, int dia, int diasSancion,
                        int diasMaximos, String situacion, BigDecimal pena, String decision) {
        this(pedidoId, folio, ordenSuministro, proveedor, contrato, fechaRequerida, limiteNatural, limiteErp, dia,
                diasSancion, diasMaximos, situacion, pena, decision, null,
                CANCELAR.equals(decision) ? CANCELADA_POR_FARMACIA : null);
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

    /** Cancelada: por Farmacia o porque se le acabó la prórroga. */
    public boolean cancelada() {
        return CANCELAR.equals(decision);
    }

    /** Se canceló porque se acabó su prórroga sin que llegara completa. */
    public boolean excedioProrroga() {
        return cancelada() && EXCEDIO_PRORROGA.equals(tipoCancelacion);
    }

    /** Se decidió esperarla hasta esperarHasta. */
    public boolean esperando() {
        return SANCIONAR.equals(decision);
    }

    /** Se está esperando dentro de su prórroga (etapa «Con prórroga»). */
    public boolean enProrroga() {
        return pasoElTope() && esperando() && !completa();
    }

    /** Necesita la decisión de Farmacia: pasó el tope sin llegar completa y nadie ha decidido. */
    public boolean porDecidir() {
        return pasoElTope() && !completa() && decision == null;
    }

    /** Se puede cancelar: pasó el tope, no llegó completa y no se ha cancelado (también desde la prórroga). */
    public boolean cancelable() {
        return pasoElTope() && !completa() && !cancelada();
    }

    /** Ya no se espera nada de ella: llegó completa o se canceló (Farmacia o al acabarse la prórroga). */
    public boolean cerrada() {
        return completa() || cancelada();
    }

    /**
     * Ya se puede emitir su oficio de pena: algo llegó tarde (tiene pena) y la orden ya se cerró. Mientras tenga prórroga
     * se espera, porque lo que llegue en ella también lleva pena (30/12/2026).
     */
    public boolean ameritaOficioDePena() {
        return pena != null && pena.signum() > 0 && cerrada();
    }
}
