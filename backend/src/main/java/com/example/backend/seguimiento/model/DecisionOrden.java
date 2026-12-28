package com.example.backend.seguimiento.model;

/**
 * Decisión del día de decisión (el 5º con el tope de 4) sobre una orden de suministro de la que no llegó nada: CANCELAR
 * (ya no se recibe; va al oficio de cancelación del pedido) o SANCIONAR («no cancelar»: se sigue esperando y va al oficio
 * de atraso cuando llegue). Cancelar pide el motivo.
 *
 * @param ordenSuministro como viene en la lista de órdenes por decidir ('' si el pedido no la tiene capturada)
 */
public record DecisionOrden(long pedidoId, String ordenSuministro, String decision, String comentario) {}
