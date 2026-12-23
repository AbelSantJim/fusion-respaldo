package com.example.backend.intelisis.service;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Pedidos y contratos se copian desde el 1 de enero del ejercicio anterior (Proveedores). */
class DesdeContratosTest {

    @Test
    void empiezaElPrimeroDeEneroDelEjercicioAnterior() {
        assertEquals(LocalDate.of(2024, 1, 1), ServicioSincronizacionIntelisis.desdeContratos(LocalDate.of(2025, 11, 18)));
    }
}
