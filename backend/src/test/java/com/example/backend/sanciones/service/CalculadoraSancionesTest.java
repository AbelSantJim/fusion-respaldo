package com.example.backend.sanciones.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Cálculo de sanciones sin base de datos (mismos casos que en SIGEPA). */
class CalculadoraSancionesTest {

    private static final BigDecimal PENA = new BigDecimal("2.5");
    private static final BigDecimal DEDUCCION = new BigDecimal("10");
    /** Viernes. */
    private static final LocalDate HOY = LocalDate.of(2026, 11, 13);
    /** Fecha requerida 20/10 + 15 días: el primer día de atraso es el jueves 05/11. */
    private static final LocalDate LIMITE = LocalDate.of(2026, 11, 4);

    /** 100 piezas a $10 (importe $1,000). */
    private static CalculadoraSanciones.Clave clave(CalculadoraSanciones.Recepcion... recepciones) {
        return new CalculadoraSanciones.Clave("010.000.0001", new BigDecimal("100"), new BigDecimal("1000"), List.of(recepciones));
    }

    private static CalculadoraSanciones.Pedido pedido(String estatus, LocalDate conclusion, int diasMaximos,
                                                      CalculadoraSanciones.Clave... claves) {
        return new CalculadoraSanciones.Pedido(1, estatus, LIMITE, conclusion, diasMaximos, List.of(claves));
    }

    private static CalculadoraSanciones.Calculo calcular(CalculadoraSanciones.Pedido p) {
        return CalculadoraSanciones.calcular(p, PENA, DEDUCCION, Set.of(), HOY).orElseThrow();
    }

    private static CalculadoraSanciones.Recepcion llego(int dia, String cantidad) {
        return new CalculadoraSanciones.Recepcion(LocalDate.of(2026, 11, dia), new BigDecimal(cantidad));
    }

    private static void igual(String esperado, BigDecimal real) {
        assertEquals(0, new BigDecimal(esperado).compareTo(real), () -> "esperado " + esperado + ", fue " + real);
    }

    @Test
    void sinRecibirNadaSeCongelaEnLosDiasMaximos() {
        var r = calcular(pedido("PENDIENTE", null, 4, clave()));
        assertEquals(4, r.diasAtraso());          // 05/11 a 08/11
        igual("100", r.totalPena());                   // 4 × 2.5% de $1,000
        igual("100", r.totalDeduccion());              // 10% de lo pedido: no se entregó nada
        assertFalse(r.enCurso());                 // ya no crece
    }

    @Test
    void entregaParcialBajaElValorNoEntregado() {
        // 05, 06 y 07 con 100 piezas (lo que llega el 07 todavía cuenta ese día); 08 y 09 con 50 (tope 5 días).
        var r = calcular(pedido("PENDIENTE", null, 5, clave(llego(7, "50"))));
        igual("100", r.totalPena());                   // 3 × 25 + 2 × 12.50
        igual("0", r.totalDeduccion());                // sí se entregó algo
    }

    @Test
    void ordenCanceladaQueLlegoEnParteDeduceLoQueYaNoSeRecibe() {
        // Farmacia canceló la orden: llegaron 30 de 100; la deductiva es el 10% de las 70 que faltan × $10 (28/12/2026)
        var cancelada = new CalculadoraSanciones.Clave("010.000.0001", null, "OS-1", new BigDecimal("100"),
                new BigDecimal("1000"), null, List.of(llego(10, "30")), true, false);
        var r = calcular(pedido("PENDIENTE", null, 4, cancelada));
        igual("70", r.totalDeduccion());
        igual("100", r.totalPena());                   // los 4 días se cobran completos: llegó después del tope
    }

    @Test
    void concluidoConRetrasoTerminaElDiaQueLlegoTodo() {
        var r = calcular(pedido("CONCLUIDO", LocalDate.of(2026, 11, 6), 5, clave(llego(6, "100"))));
        assertEquals(2, r.diasAtraso());
        igual("50", r.totalPena());
        igual("0", r.totalDeduccion());
    }

    @Test
    void concluidoConEntregaParcialSigueHastaElTope() {
        var r = calcular(pedido("CONCLUIDO", LocalDate.of(2026, 11, 6), 5, clave(llego(6, "50"))));
        assertEquals(5, r.diasAtraso());
        igual("87.50", r.totalPena());
    }

    @Test
    void entregadoATiempoNoTieneSancion() {
        var p = pedido("CONCLUIDO", LIMITE, 4, clave(new CalculadoraSanciones.Recepcion(LIMITE, new BigDecimal("100"))));
        assertTrue(CalculadoraSanciones.calcular(p, PENA, DEDUCCION, Set.of(), HOY).isEmpty());
    }

    @Test
    void pendienteQueSigueCorriendoEstaEnCurso() {
        var p = new CalculadoraSanciones.Pedido(1, "PENDIENTE", HOY.minusDays(2), null, 4, List.of(clave()));
        var r = calcular(p);
        assertEquals(2, r.diasAtraso());
        assertTrue(r.enCurso());
    }

    @Test
    void deduccionSoloDeLaClaveDeLaQueNoLlegoNada() {
        var nada = new CalculadoraSanciones.Clave("010.000.0001", new BigDecimal("100"), new BigDecimal("1000"), List.of());
        var parte = new CalculadoraSanciones.Clave("010.000.0002", new BigDecimal("100"), new BigDecimal("2000"), List.of(llego(7, "50")));
        var r = calcular(new CalculadoraSanciones.Pedido(1, "PENDIENTE", LIMITE, null, 5, List.of(nada, parte)));
        igual("100", r.totalDeduccion());
    }

    @Test
    void desglosePorDiaYPorClave() {
        // Jueves 05 y viernes 06 hábiles; sábado 07 y domingo 08 no. Lo que llega el 07 todavía cuenta ese día.
        var r = calcular(pedido("PENDIENTE", null, 4, clave(llego(7, "50"))));
        assertEquals(4, r.dias().size());
        assertEquals(2, r.diasHabiles());
        igual("25", r.dias().get(2).pena());          // 07: 100 pendientes al empezar el día
        igual("12.50", r.dias().get(3).pena());       // 08: 50 pendientes
        igual("87.50", r.dias().get(3).penaAcumulada());
        var c = r.claves().get(0);
        igual("50", c.recibida());
        igual("50", c.pendienteAlCorte());
        assertEquals(4, c.diasConPena());
        igual("87.50", c.totalPena());
    }

    @Test
    void unDiaInhabilNoCuentaComoHabil() {
        var r = CalculadoraSanciones.calcular(pedido("PENDIENTE", null, 2, clave()), PENA, DEDUCCION,
                Set.of(LocalDate.of(2026, 11, 5)), HOY).orElseThrow();
        assertFalse(r.dias().get(0).habil());
        assertEquals(1, r.diasHabiles());
    }
}
