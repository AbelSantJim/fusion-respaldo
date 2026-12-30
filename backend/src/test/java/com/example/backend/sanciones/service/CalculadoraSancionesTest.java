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

    /** La misma clave, decidida por Farmacia (cancelada o con prórroga) el día indicado de noviembre. */
    private static CalculadoraSanciones.Clave decidida(int dia, CalculadoraSanciones.Recepcion... recepciones) {
        return new CalculadoraSanciones.Clave("010.000.0001", null, "OS-1", new BigDecimal("100"),
                new BigDecimal("1000"), null, List.of(recepciones), false, LocalDate.of(2026, 11, dia));
    }

    @Test
    void siNoLlegaNadaSoloHayDeductiva() {
        // 30/12/2026: la pena es por atraso de lo que llegó; lo que nunca llega solo lleva deductiva
        var r = calcular(pedido("PENDIENTE", null, 4, decidida(9)));
        assertEquals(4, r.diasAtraso());               // 05/11 a 08/11 siguen contando como días de atraso
        igual("0", r.totalPena());
        igual("100", r.totalDeduccion());              // 10% de lo que faltaba al decidir: todo
        assertFalse(r.enCurso());
    }

    @Test
    void tardeYParcialPenaDeLoQueLlegoYDeductivaDeLoQueNo() {
        // Llegan 50 el 07 (tercer día); se decide el 09. Pena: 3 días × 2.5% de $500. Deductiva: 10% de las 50 que faltan.
        var r = calcular(pedido("PENDIENTE", null, 4, decidida(9, llego(7, "50"))));
        igual("37.50", r.totalPena());
        igual("50", r.totalDeduccion());
    }

    @Test
    void loQueLlegaEnLaProrrogaLlevaPenaPorTodosLosDias() {
        // Se decidió esperar el 09; el 10 llegan 30 (en la prórroga): pena de los 4 días sobre $300. La deductiva no
        // cambia: es de lo que faltaba al decidir.
        var r = calcular(pedido("PENDIENTE", null, 4, decidida(9, llego(10, "30"))));
        igual("30", r.totalPena());                    // 4 × 2.5% de $300
        igual("100", r.totalDeduccion());
    }

    @Test
    void sinDecisionLaDeduccionEsDeLoQueFaltaHoy() {
        // Llegan 50 el 07; todavía nadie decide: se estima con lo que falta hoy
        var r = calcular(pedido("PENDIENTE", null, 5, clave(llego(7, "50"))));
        igual("37.50", r.totalPena());                 // 05, 06 y 07: 2.5% de las 50 que llegaron tarde
        igual("50", r.totalDeduccion());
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
        igual("25", r.totalPena());                    // 05 y 06: las 50 que llegaron el 06
        igual("50", r.totalDeduccion());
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
    void deduccionDeLoQueFaltaDeCadaClave() {
        var nada = new CalculadoraSanciones.Clave("010.000.0001", new BigDecimal("100"), new BigDecimal("1000"), List.of());
        var parte = new CalculadoraSanciones.Clave("010.000.0002", new BigDecimal("100"), new BigDecimal("2000"), List.of(llego(7, "50")));
        var r = calcular(new CalculadoraSanciones.Pedido(1, "PENDIENTE", LIMITE, null, 5, List.of(nada, parte)));
        igual("200", r.totalDeduccion());              // $100 de la primera + 10% de 50 × $20
    }

    @Test
    void desglosePorDiaYPorClave() {
        // Jueves 05 y viernes 06 hábiles; sábado 07 y domingo 08 no. Lo que llega el 07 todavía cuenta ese día.
        var r = calcular(pedido("PENDIENTE", null, 4, clave(llego(7, "50"))));
        assertEquals(4, r.dias().size());
        assertEquals(2, r.diasHabiles());
        igual("12.50", r.dias().get(2).pena());       // 07: las 50 que llegaron ese día
        igual("0", r.dias().get(3).pena());           // 08: faltan 50, pero no han llegado
        igual("37.50", r.dias().get(3).penaAcumulada());
        var c = r.claves().get(0);
        igual("50", c.recibida());
        igual("50", c.pendienteAlCorte());
        assertEquals(3, c.diasConPena());
        igual("37.50", c.totalPena());
    }

    @Test
    void unDiaInhabilNoCuentaComoHabil() {
        var r = CalculadoraSanciones.calcular(pedido("PENDIENTE", null, 2, clave()), PENA, DEDUCCION,
                Set.of(LocalDate.of(2026, 11, 5)), HOY).orElseThrow();
        assertFalse(r.dias().get(0).habil());
        assertEquals(1, r.diasHabiles());
    }
}
