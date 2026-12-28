package com.example.backend.seguimiento.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Un renglón de la tabla del oficio de sanción: una entrada que llegó después de la fecha límite o, si fechaEntrega es
 * null, lo que de una clave quedó sin entregar al corte.
 *
 * @param diasSancion días entre la fecha límite y la entrega (o el corte); null si la entrada no tiene fecha
 * @param importe     cantidadRecibida × costo del pedido, sin IVA (lo pendiente × costo en un renglón sin entrega)
 * @param movimiento  movimiento del ERP que recibió (p. ej. "Ent. Compra Farmacia 3966"); null sin entrega
 */
public record RenglonOficio(
        String clave,
        String descripcion,
        String ordenSuministro,
        LocalDate fechaLimite,
        LocalDate fechaEntrega,
        BigDecimal cantidadSolicitada,
        BigDecimal cantidadRecibida,
        String factura,
        Integer diasSancion,
        BigDecimal importe,
        String movimiento
) {}
