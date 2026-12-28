package com.example.backend.sanciones.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Sanciones de un pedido atrasado, tal como las reporta el hospital (no las aplica la plataforma). Mismos campos que en
 * SIGEPA.
 *
 * @param aplica         false si el pedido no tiene sanciones; motivo dice por qué y los demás datos van vacíos o en cero
 * @param fechaEntrega   fecha límite natural (fecha requerida + 15 días), desde la que cuenta la sanción
 * @param fechaCorte     último día contado
 * @param porcentajePena % diario de pena que aplica: el del contrato o, si no tiene, el general
 * @param garantia       null si el pedido no está ligado a una garantía de Intelisis
 * @param limiteErp      fecha límite capturada en Intelisis (solo informativa)
 * @param diasMaximos    tope de días de sanción del contrato del pedido
 */
public record SancionPedido(long pedidoId, String folio, boolean aplica, String motivo, LocalDate fechaEntrega,
                            LocalDate fechaCorte, boolean enCurso, int diasAtraso, int diasHabiles,
                            BigDecimal porcentajePena, BigDecimal porcentajeDeduccion, BigDecimal totalPena,
                            BigDecimal totalDeduccion, BigDecimal total, GarantiaSancion garantia,
                            List<SancionClave> claves, List<SancionDia> dias, LocalDate limiteErp, int diasMaximos) {}
