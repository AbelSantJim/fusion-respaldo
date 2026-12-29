package com.example.backend.seguimiento.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import com.example.backend.sanciones.model.TipoOficio;

/**
 * Fila del listado de expedientes.
 *
 * @param fechaOficio fecha del oficio de Farmacia (paso 1)
 * @param penaCalculada monto que calculó Farmacia: la pena en el oficio de pena, la deducción en el de deductiva
 * @param ultimaFecha fecha del último evento (cuándo ocurrió el último avance)
 * @param ultimoRegistro fecha y hora en que se registró el último avance
 * @param diasEnEtapa días naturales desde ultimaFecha hasta hoy
 * @param limiteNatural fecha requerida + 15 días naturales (desde ahí cuenta la sanción)
 * @param limiteErp fecha límite capturada en el ERP (informativa)
 */
public record ExpedienteResumen(
        long id,
        String folio,
        long pedidoId,
        String pedidoFolio,
        String proveedor,
        String contrato,
        EtapaSancion etapa,
        BigDecimal penaCalculada,
        BigDecimal montoFinal,
        String oficioFarmacia,
        LocalDate fechaOficio,
        LocalDate ultimaFecha,
        LocalDateTime ultimoRegistro,
        long diasEnEtapa,
        TipoOficio tipo,
        LocalDate limiteNatural,
        LocalDate limiteErp,
        String ordenSuministro
) {}
