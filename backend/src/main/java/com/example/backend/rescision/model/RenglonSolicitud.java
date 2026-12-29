package com.example.backend.rescision.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Renglón de la tabla de la solicitud de rescisión: un renglón del pedido de una orden de suministro sin recepción.
 *
 * @param cantidadSolicitada lo pedido (en las órdenes que Farmacia canceló, sin descontar la cancelación)
 * @param importe            cantidad solicitada × costo
 * @param fechaEnvio         fecha del pedido en el ERP: cuando Recursos Materiales envió la orden al proveedor
 */
public record RenglonSolicitud(
        String pedido,
        String ordenSuministro,
        String clave,
        String descripcion,
        BigDecimal cantidadSolicitada,
        LocalDate fechaLimite,
        BigDecimal importe,
        BigDecimal cantidadRecibida,
        LocalDate fechaEnvio
) {}
