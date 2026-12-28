package com.example.backend.seguimiento.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.example.backend.sanciones.model.TipoOficio;

/**
 * Expediente completo: datos de cada paso, el cálculo por clave y la línea de tiempo (del evento más antiguo al más
 * reciente).
 *
 * @param desgloseCongelado true si claves es el cálculo guardado al emitir el oficio; false en expedientes anteriores
 *                          al 11/12/2026, cuyo desglose se calcula al momento
 */
public record Expediente(
        long id,
        String folio,
        long pedidoId,
        String pedidoFolio,
        String proveedor,
        String contrato,
        LocalDate fechaEntrega,
        EtapaSancion etapa,
        LocalDate fechaCorte,
        int diasAtraso,
        BigDecimal penaCalculada,
        BigDecimal deduccionCalculada,
        // 1. Oficio de Farmacia
        String oficioFarmacia,
        LocalDate fechaOficioFarmacia,
        // 2. Envío a RM
        LocalDate fechaReporte,
        String reportadoA,
        MedioReporte medioReporte,
        String correoReporte,
        // 3. Recepción en RM
        LocalDate fechaRecepcionRm,
        // 4. Oficio de RM
        String oficioRm,
        LocalDate fechaOficioRm,
        BigDecimal montoFinal,
        // 5. Notificación al proveedor
        LocalDate fechaNotificacion,
        Boolean datosDepositoEnviados,
        // 6. Resolución
        LocalDate fechaResolucion,
        FormaPago formaPago,
        BigDecimal montoPagado,
        String referenciaPago,
        String cuentaDeposito,
        String bancoReceptor,
        String facturaDescuento,
        String motivoNoPago,
        List<ClaveExpediente> claves,
        boolean desgloseCongelado,
        List<EventoSancion> eventos,
        TipoOficio tipo,
        String ordenSuministro
) {}
