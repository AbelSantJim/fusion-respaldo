package com.example.backend.sanciones.model;

import java.math.BigDecimal;
import java.util.List;

/**
 * Garantía de cumplimiento del contrato (tabla Contrato de Intelisis, V100). La pena convencional acumulada de todos los
 * pedidos del contrato no debe exceder la garantía (sin IVA). La plataforma no recorta montos: solo muestra si se excede.
 *
 * @param montoContrato     Σ máximo × costo de todas las bolsas del contrato, sin IVA
 * @param montoGarantia     el que tiene capturado Intelisis; es contra el que se compara la pena
 * @param garantiaCalculada porcentajeGarantia % de montoContrato
 * @param cumpleRegla       montoGarantia = garantiaCalculada (±1 peso); si no, hay que revisar el monto capturado
 * @param penaContrato      pena convencional acumulada a hoy de todos los pedidos del contrato con sanción
 * @param porcentajeUsado   penaContrato / montoGarantia × 100; null sin garantía
 * @param pedidos           los pedidos que suman penaContrato, de mayor a menor pena
 */
public record GarantiaSancion(String folio, String tipo, BigDecimal montoContrato, BigDecimal montoGarantia,
                              BigDecimal porcentajeGarantia, BigDecimal garantiaCalculada, boolean cumpleRegla,
                              BigDecimal penaContrato, int pedidosConPena, BigDecimal porcentajeUsado,
                              boolean excedeGarantia, List<PedidoConPena> pedidos) {}
