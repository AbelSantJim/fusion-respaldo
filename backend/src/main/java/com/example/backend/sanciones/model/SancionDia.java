package com.example.backend.sanciones.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Un día de atraso. habil = no es sábado, domingo ni día inhábil. valorNoEntregado: Σ cantidad pendiente × costo al
 * empezar el día. claves: el cálculo de ese día por clave pendiente.
 */
public record SancionDia(int numero, LocalDate fecha, boolean habil, int clavesPendientes, BigDecimal valorNoEntregado,
                         BigDecimal pena, BigDecimal deduccion, BigDecimal penaAcumulada, BigDecimal deduccionAcumulada,
                         List<SancionClaveDia> claves) {}
