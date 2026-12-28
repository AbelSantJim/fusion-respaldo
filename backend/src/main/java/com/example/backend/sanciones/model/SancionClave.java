package com.example.backend.sanciones.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Resumen por clave (medicina) de un pedido atrasado.
 *
 * @param cantidad              pedida, sin lo cancelado
 * @param costo                 costo unitario del pedido, sin IVA
 * @param pendienteAlCorte      lo que faltaba al terminar fechaCorte
 * @param montoMaximoAdjudicado máximo × costo de la bolsa que consume; null si el renglón no apunta a una bolsa
 * @param deduccionDiaria       siempre null: la deducción no es diaria (se conserva el campo de SIGEPA)
 */
public record SancionClave(String clave, String descripcion, BigDecimal cantidad, BigDecimal costo, BigDecimal recibida,
                           BigDecimal pendienteAlCorte, LocalDate ultimaRecepcion, BigDecimal montoMaximoAdjudicado,
                           BigDecimal deduccionDiaria, int diasConPena, int diasConDeduccion, BigDecimal totalPena,
                           BigDecimal totalDeduccion) {}
