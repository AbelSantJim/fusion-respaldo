package com.example.backend.sanciones.model;

import java.math.BigDecimal;

/** Lo que muestra la columna Sanciones del listado de pedidos. diasMaximos: tope de días del contrato. */
public record ResumenSancion(int diasAtraso, boolean enCurso, BigDecimal totalPena, BigDecimal totalDeduccion,
                            int diasMaximos) {}
