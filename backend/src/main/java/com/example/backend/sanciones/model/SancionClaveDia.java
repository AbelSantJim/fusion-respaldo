package com.example.backend.sanciones.model;

import java.math.BigDecimal;

/** Cálculo de un día para una clave que aún no se entregaba completa (deduccion siempre 0: la deducción no es diaria). */
public record SancionClaveDia(String clave, BigDecimal cantidadPendiente, BigDecimal valorPendiente, BigDecimal pena,
                              BigDecimal deduccion) {}
