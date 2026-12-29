package com.example.backend.seguimiento.model;

import java.time.LocalDate;

/**
 * Decisión de Farmacia sobre una orden de suministro que pasó el tope sin llegar completa (28/12/2026): CANCELAR (lo que
 * falta ya no se recibe; pide el motivo y va al oficio de deductiva del pedido) o SANCIONAR (esperarla hasta
 * esperarHasta). En los dos casos se emite su oficio de pena ese día.
 *
 * @param ordenSuministro como viene en la lista de órdenes por decidir ('' si el pedido no la tiene capturada)
 * @param esperarHasta    con SANCIONAR: hasta qué fecha se espera (prórroga); posterior a hoy
 */
public record DecisionOrden(long pedidoId, String ordenSuministro, String decision, String comentario,
                            LocalDate esperarHasta) {}
