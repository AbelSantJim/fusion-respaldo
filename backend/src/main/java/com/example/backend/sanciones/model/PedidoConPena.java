package com.example.backend.sanciones.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Un pedido del contrato que suma a la pena convencional acumulada (ver GarantiaSancion). id = compra_id. */
public record PedidoConPena(long id, String folio, LocalDate fechaEntrega, int diasAtraso, boolean enCurso,
                            BigDecimal pena) {}
