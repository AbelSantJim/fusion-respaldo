package com.example.backend.seguimiento.model;

import java.math.BigDecimal;
import java.util.List;

import com.example.backend.sanciones.model.TipoOficio;

/**
 * Lo que la plataforma propone para un oficio de un pedido: el de atraso (lo que llegó tarde) o el de cancelación (las
 * órdenes de suministro canceladas, de las que no llegó nada). Ninguno lleva el monto de la sanción.
 *
 * @param contrato     número del contrato; null si el pedido no tiene
 * @param encabezado   textos sugeridos (si el pedido ya tiene expediente, su número y fecha de oficio)
 * @param totalImporte suma de importes de los renglones
 * @param avisos       datos que conviene revisar antes de enviar el oficio (factura faltante, sin contrato…)
 */
public record DatosOficio(
        long pedidoId,
        String pedido,
        String proveedor,
        String contrato,
        EncabezadoOficio encabezado,
        List<RenglonOficio> renglones,
        BigDecimal totalImporte,
        List<String> avisos,
        TipoOficio tipo
) {}
