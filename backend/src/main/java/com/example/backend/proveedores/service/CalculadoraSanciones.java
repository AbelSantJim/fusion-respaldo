package com.example.backend.proveedores.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Cálculo día por día de la pena convencional y la deducción de un pedido (viene de SIGEPA, acordado con el hospital el
 * 13/11/2026; la plataforma solo reporta). No consulta la base: recibe todo hecho.
 * <ul>
 *   <li>Días de atraso: desde el día siguiente a la fecha límite (fecha requerida + 15 días naturales) hasta hoy mientras
 *       falte algo. Si llegó todo, en pedidos CONCLUIDO no pasa de la fecha de conclusión. Se deja de contar al completar
 *       la entrega o al llegar a los días máximos (4 por omisión).</li>
 *   <li>Lo pendiente de un día es lo pedido (sin cancelado) menos lo recibido ANTES de ese día: lo que llega un día de
 *       atraso se sanciona también ese día. Una recepción sin fecha cuenta como recibida a tiempo.</li>
 *   <li>Pena: cada día natural, el % de pena de Σ pendiente × costo unitario.</li>
 *   <li>Deducción: el % de deducción del importe pedido de cada clave de la que no se entregó nada.</li>
 * </ul>
 * Los importes se redondean a centavos por clave y día; los totales son la suma de esos redondeos.
 */
final class CalculadoraSanciones {

    private static final BigDecimal CIEN = BigDecimal.valueOf(100);

    /** Lo recibido de una clave en un día (entradas concluidas); fecha null si la entrada no la tiene capturada. */
    record Recepcion(LocalDate fecha, BigDecimal cantidad) {}

    /** Una clave de una orden de suministro del pedido. importe = Σ cantidad × costo sin lo cancelado. */
    record Clave(String clave, BigDecimal cantidad, BigDecimal importe, List<Recepcion> recepciones) {}

    /** Pedido vencido con sus claves. limite = fecha requerida + 15 días (o la fecha límite de Intelisis). */
    record Pedido(int compraId, String estatus, LocalDate limite, LocalDate fechaConclusion, int diasMaximos,
                  List<Clave> claves) {}

    /** Resultado de un pedido con al menos un día de atraso. */
    record Resultado(int diasAtraso, boolean enCurso, BigDecimal pena, BigDecimal deduccion) {}

    private CalculadoraSanciones() {}

    /** Vacío si el pedido no tiene ningún día de atraso con algo pendiente. */
    static Optional<Resultado> calcular(Pedido pedido, BigDecimal porcentajePena, BigDecimal porcentajeDeduccion,
                                        LocalDate hoy) {
        if (pedido.limite() == null || pedido.claves().isEmpty()) {
            return Optional.empty();
        }
        List<Clave> claves = pedido.claves();
        LocalDate hasta = hoy;
        boolean concluido = "CONCLUIDO".equals(pedido.estatus());
        boolean entregadoCompleto = claves.stream().allMatch(c -> recibido(c, null, true).compareTo(c.cantidad()) >= 0);
        if (concluido && entregadoCompleto && pedido.fechaConclusion() != null && pedido.fechaConclusion().isBefore(hasta)) {
            hasta = pedido.fechaConclusion();
        }

        int n = claves.size();
        BigDecimal[] costo = new BigDecimal[n];
        BigDecimal deduccion = BigDecimal.ZERO;
        for (int i = 0; i < n; i++) {
            Clave c = claves.get(i);
            costo[i] = c.cantidad().signum() > 0 ? c.importe().divide(c.cantidad(), 6, RoundingMode.HALF_UP) : BigDecimal.ZERO;
            // Deducción: solo cuando no entregaron nada de la clave (no se suma a la pena de esa misma clave).
            if (recibido(c, null, true).signum() <= 0) {
                deduccion = deduccion.add(porcentaje(c.importe(), porcentajeDeduccion));
            }
        }

        BigDecimal pena = BigDecimal.ZERO;
        int dias = 0;
        LocalDate corte = null;
        for (LocalDate dia = pedido.limite().plusDays(1); !dia.isAfter(hasta) && dias < pedido.diasMaximos();
             dia = dia.plusDays(1)) {
            boolean algoPendiente = false;
            for (int i = 0; i < n; i++) {
                BigDecimal pendiente = pendiente(claves.get(i), dia, false);
                if (pendiente.signum() <= 0) {
                    continue;
                }
                algoPendiente = true;
                BigDecimal valor = pendiente.multiply(costo[i]).setScale(2, RoundingMode.HALF_UP);
                pena = pena.add(porcentaje(valor, porcentajePena));
            }
            if (!algoPendiente) {
                break;   // ya llegó todo
            }
            dias++;
            corte = dia;
        }
        if (dias == 0) {
            return Optional.empty();
        }
        final LocalDate alCorte = corte;
        boolean faltaAlgo = claves.stream().anyMatch(c -> pendiente(c, alCorte, true).signum() > 0);
        boolean enCurso = !concluido && corte.equals(hoy) && faltaAlgo;
        return Optional.of(new Resultado(dias, enCurso, pena, deduccion));
    }

    /** Lo que falta de la clave al empezar el día (incluyendoElDia = false) o al terminarlo (true); nunca negativo. */
    private static BigDecimal pendiente(Clave c, LocalDate dia, boolean incluyendoElDia) {
        BigDecimal falta = c.cantidad().subtract(recibido(c, dia, incluyendoElDia));
        return falta.signum() > 0 ? falta : BigDecimal.ZERO;
    }

    /** Recibido antes del día (o hasta el día, si incluyendoElDia); con dia null, todo lo recibido. */
    private static BigDecimal recibido(Clave c, LocalDate dia, boolean incluyendoElDia) {
        BigDecimal total = BigDecimal.ZERO;
        for (Recepcion r : c.recepciones()) {
            boolean cuenta = dia == null || r.fecha() == null || r.fecha().isBefore(dia)
                    || (incluyendoElDia && r.fecha().equals(dia));
            if (cuenta && r.cantidad() != null) {
                total = total.add(r.cantidad());
            }
        }
        return total;
    }

    static BigDecimal porcentaje(BigDecimal monto, BigDecimal porcentaje) {
        return monto.multiply(porcentaje).divide(CIEN, 2, RoundingMode.HALF_UP);
    }
}
