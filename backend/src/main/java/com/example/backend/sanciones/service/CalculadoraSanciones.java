package com.example.backend.sanciones.service;

import com.example.backend.sanciones.model.SancionClave;
import com.example.backend.sanciones.model.SancionClaveDia;
import com.example.backend.sanciones.model.SancionDia;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Cálculo día por día de la pena convencional y la deducción de un pedido (viene de SIGEPA, acordado con el hospital el
 * 13/11/2026; la plataforma solo reporta). No consulta la base: recibe todo hecho. Lo usan Proveedores (totales) y
 * Pedidos (desglose por día y por clave).
 * <ul>
 *   <li>Días de atraso: desde el día siguiente a la fecha límite (fecha requerida + 15 días naturales) hasta hoy mientras
 *       falte algo. Si llegó todo, en pedidos CONCLUIDO no pasa de la fecha de conclusión. Se deja de contar al completar
 *       la entrega o al llegar a los días máximos del contrato (4 por omisión).</li>
 *   <li>Lo pendiente de un día es lo pedido (sin cancelado) menos lo recibido ANTES de ese día: lo que llega un día de
 *       atraso se sanciona también ese día. Una recepción sin fecha cuenta como recibida a tiempo.</li>
 *   <li>Pena: cada día natural, el % de pena de Σ pendiente × costo unitario.</li>
 *   <li>Deducción: el % de deducción del importe pedido de cada clave de la que no se entregó nada; en una clave de una
 *       orden cancelada que llegó en parte, el % de lo que ya no se recibirá.</li>
 * </ul>
 * Los importes se redondean a centavos por clave y día; los totales son la suma de esos redondeos.
 */
public final class CalculadoraSanciones {

    private static final BigDecimal CIEN = BigDecimal.valueOf(100);

    /** Lo recibido de una clave en un día (entradas concluidas); fecha null si la entrada no la tiene capturada. */
    public record Recepcion(LocalDate fecha, BigDecimal cantidad) {}

    /**
     * Una clave de una orden de suministro del pedido. importe = Σ cantidad × costo sin lo cancelado. montoMaximo:
     * máximo × costo del renglón de la bolsa que consume (null si no apunta a una bolsa); solo se muestra.
     * ordenSuministro: '' si los renglones no la tienen capturada. cancelada: Farmacia canceló su orden de suministro
     * (Seguimiento de sanciones, V100): va al oficio de cancelación, no al de atraso. enOficio: cancelada que ya salió en
     * un oficio de cancelación.
     */
    public record Clave(String clave, String descripcion, String ordenSuministro, BigDecimal cantidad, BigDecimal importe,
                        BigDecimal montoMaximo, List<Recepcion> recepciones, boolean cancelada, boolean enOficio) {
        public Clave(String clave, String descripcion, BigDecimal cantidad, BigDecimal importe, BigDecimal montoMaximo,
                     List<Recepcion> recepciones) {
            this(clave, descripcion, "", cantidad, importe, montoMaximo, recepciones, false, false);
        }

        public Clave(String clave, BigDecimal cantidad, BigDecimal importe, List<Recepcion> recepciones) {
            this(clave, null, cantidad, importe, null, recepciones);
        }
    }

    /** Pedido vencido con sus claves. limite = fecha requerida + 15 días (o la fecha límite de Intelisis). */
    public record Pedido(int compraId, String estatus, LocalDate limite, LocalDate fechaConclusion, int diasMaximos,
                         List<Clave> claves) {}

    /** Resultado de un pedido con al menos un día de atraso. */
    public record Calculo(LocalDate fechaCorte, boolean enCurso, int diasHabiles, BigDecimal totalPena,
                          BigDecimal totalDeduccion, List<SancionClave> claves, List<SancionDia> dias) {
        public int diasAtraso() {
            return dias.size();
        }
    }

    private CalculadoraSanciones() {}

    /** true si el día no es sábado, domingo ni está en dia_inhabil. */
    public static boolean esHabil(LocalDate dia, Set<LocalDate> inhabiles) {
        DayOfWeek d = dia.getDayOfWeek();
        return d != DayOfWeek.SATURDAY && d != DayOfWeek.SUNDAY && !inhabiles.contains(dia);
    }

    /** Vacío si el pedido no tiene ningún día de atraso con algo pendiente. */
    public static Optional<Calculo> calcular(Pedido pedido, BigDecimal porcentajePena, BigDecimal porcentajeDeduccion,
                                             Set<LocalDate> inhabiles, LocalDate hoy) {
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
        BigDecimal[] totalPena = new BigDecimal[n];
        BigDecimal[] totalDeduccion = new BigDecimal[n];
        int[] diasPena = new int[n];
        BigDecimal deduccion = BigDecimal.ZERO;
        for (int i = 0; i < n; i++) {
            Clave c = claves.get(i);
            costo[i] = c.cantidad().signum() > 0 ? c.importe().divide(c.cantidad(), 6, RoundingMode.HALF_UP) : BigDecimal.ZERO;
            totalPena[i] = BigDecimal.ZERO;
            // Deducción: cuando no entregaron nada de la clave, sobre todo su importe. En una orden que Farmacia canceló
            // después de recibir una parte (28/12/2026), sobre lo que ya no se recibirá.
            BigDecimal recibidoTotal = recibido(c, null, true);
            if (recibidoTotal.signum() <= 0) {
                totalDeduccion[i] = porcentaje(c.importe(), porcentajeDeduccion);
            } else if (c.cancelada() && recibidoTotal.compareTo(c.cantidad()) < 0) {
                BigDecimal falta = c.cantidad().subtract(recibidoTotal).multiply(costo[i]).setScale(2, RoundingMode.HALF_UP);
                totalDeduccion[i] = porcentaje(falta, porcentajeDeduccion);
            } else {
                totalDeduccion[i] = BigDecimal.ZERO;
            }
            deduccion = deduccion.add(totalDeduccion[i]);
        }

        List<SancionDia> dias = new ArrayList<>();
        BigDecimal penaAcumulada = BigDecimal.ZERO;
        int diasHabiles = 0;
        for (LocalDate dia = pedido.limite().plusDays(1); !dia.isAfter(hasta) && dias.size() < pedido.diasMaximos();
             dia = dia.plusDays(1)) {
            boolean habil = esHabil(dia, inhabiles);
            List<SancionClaveDia> delDia = new ArrayList<>();
            BigDecimal valorDia = BigDecimal.ZERO;
            BigDecimal penaDia = BigDecimal.ZERO;
            for (int i = 0; i < n; i++) {
                Clave c = claves.get(i);
                BigDecimal pendiente = pendiente(c, dia, false);
                if (pendiente.signum() <= 0) {
                    continue;
                }
                BigDecimal valor = pendiente.multiply(costo[i]).setScale(2, RoundingMode.HALF_UP);
                BigDecimal penaClave = porcentaje(valor, porcentajePena);
                delDia.add(new SancionClaveDia(c.clave(), pendiente, valor, penaClave, BigDecimal.ZERO));
                valorDia = valorDia.add(valor);
                penaDia = penaDia.add(penaClave);
                totalPena[i] = totalPena[i].add(penaClave);
                diasPena[i]++;
            }
            if (delDia.isEmpty()) {
                break;   // ya llegó todo
            }
            if (habil) {
                diasHabiles++;
            }
            penaAcumulada = penaAcumulada.add(penaDia);
            dias.add(new SancionDia(dias.size() + 1, dia, habil, delDia.size(), valorDia, penaDia, BigDecimal.ZERO,
                    penaAcumulada, BigDecimal.ZERO, List.copyOf(delDia)));
        }
        if (dias.isEmpty()) {
            return Optional.empty();
        }

        LocalDate corte = dias.getLast().fecha();
        boolean faltaAlgo = false;
        List<SancionClave> resumen = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Clave c = claves.get(i);
            BigDecimal pendienteAlCorte = pendiente(c, corte, true);
            faltaAlgo |= pendienteAlCorte.signum() > 0;
            resumen.add(new SancionClave(c.clave(), c.descripcion(), c.cantidad(), costo[i], recibido(c, null, true),
                    pendienteAlCorte, ultimaRecepcion(c), c.montoMaximo(), null, diasPena[i], 0, totalPena[i],
                    totalDeduccion[i]));
        }
        boolean enCurso = !concluido && corte.equals(hoy) && faltaAlgo;
        return Optional.of(new Calculo(corte, enCurso, diasHabiles, penaAcumulada, deduccion, List.copyOf(resumen),
                List.copyOf(dias)));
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

    private static LocalDate ultimaRecepcion(Clave c) {
        return c.recepciones().stream().map(Recepcion::fecha).filter(f -> f != null).max(LocalDate::compareTo).orElse(null);
    }

    public static BigDecimal porcentaje(BigDecimal monto, BigDecimal porcentaje) {
        return monto.multiply(porcentaje).divide(CIEN, 2, RoundingMode.HALF_UP);
    }
}
