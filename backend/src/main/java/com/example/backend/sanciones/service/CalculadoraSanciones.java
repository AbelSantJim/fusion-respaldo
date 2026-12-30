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
 * Cálculo día por día de la pena convencional y la deducción de un pedido (viene de SIGEPA; reglas del hospital del
 * 13/11/2026, revisadas el 30/12/2026; la plataforma solo reporta). No consulta la base: recibe todo hecho. Lo usan
 * Proveedores (totales) y Pedidos (desglose por día y por clave).
 * <ul>
 *   <li>Días de atraso: desde el día siguiente a la fecha límite (fecha requerida + 15 días naturales) hasta hoy mientras
 *       falte algo. Si llegó todo, en pedidos CONCLUIDO no pasa de la fecha de conclusión. Se deja de contar al completar
 *       la entrega o al llegar a los días máximos del contrato (4 por omisión).</li>
 *   <li>Pena convencional (por atraso): solo sobre lo que llegó tarde. Cada día de atraso cuenta lo que faltaba al
 *       empezar el día (lo pedido sin cancelado menos lo recibido ANTES de ese día) y llegó ese día o después: lo que
 *       llega un día de atraso se sanciona también ese día, y lo que llega después del tope (en la prórroga) se cobra por
 *       todos los días. Lo que nunca llega no lleva pena: lleva deductiva. Una recepción sin fecha cuenta como a tiempo.</li>
 *   <li>Deducción (deductiva): el % de deducción de lo que faltaba de cada clave el día en que Farmacia decidió su orden
 *       (cancelarla o darle prórroga); sin decisión, de lo que falta hoy (estimado). Si no llegó nada, es lo único que se
 *       cobra.</li>
 * </ul>
 * Las recepciones posteriores al cierre de la orden (cancelación o fin de la prórroga) ya vienen quitadas.
 * Los importes se redondean a centavos por clave y día; los totales son la suma de esos redondeos.
 */
public final class CalculadoraSanciones {

    private static final BigDecimal CIEN = BigDecimal.valueOf(100);

    /** Lo recibido de una clave en un día (entradas concluidas); fecha null si la entrada no la tiene capturada. */
    public record Recepcion(LocalDate fecha, BigDecimal cantidad) {}

    /**
     * Una clave de una orden de suministro del pedido. importe = Σ cantidad × costo sin lo cancelado. montoMaximo:
     * máximo × costo del renglón de la bolsa que consume (null si no apunta a una bolsa); solo se muestra.
     * ordenSuministro: '' si los renglones no la tienen capturada. decididaEl: día en que Farmacia decidió la orden por primera vez (cancelarla o
     * esperarla); null si nadie la ha decidido. Lo que faltaba ese día va al oficio de deductiva. enOficio: ya salió en
     * un oficio de deductiva.
     */
    public record Clave(String clave, String descripcion, String ordenSuministro, BigDecimal cantidad, BigDecimal importe,
                        BigDecimal montoMaximo, List<Recepcion> recepciones, boolean enOficio, LocalDate decididaEl) {
        public Clave(String clave, String descripcion, BigDecimal cantidad, BigDecimal importe, BigDecimal montoMaximo,
                     List<Recepcion> recepciones) {
            this(clave, descripcion, "", cantidad, importe, montoMaximo, recepciones, false, null);
        }

        public Clave(String clave, BigDecimal cantidad, BigDecimal importe, List<Recepcion> recepciones) {
            this(clave, null, cantidad, importe, null, recepciones);
        }

        /** Farmacia ya decidió la orden (cancelarla o esperarla): lo que faltaba ese día lleva deductiva. */
        public boolean decidida() {
            return decididaEl != null;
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
            // Deducción: lo que faltaba el día en que se decidió la orden (sin decisión, lo que falta hoy)
            BigDecimal alDecidir = recibido(c, c.decididaEl() != null ? c.decididaEl() : hoy, true);
            BigDecimal falta = c.cantidad().subtract(alDecidir);
            totalDeduccion[i] = falta.signum() > 0
                    ? porcentaje(falta.multiply(costo[i]).setScale(2, RoundingMode.HALF_UP), porcentajeDeduccion)
                    : BigDecimal.ZERO;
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
            boolean faltaba = false;
            for (int i = 0; i < n; i++) {
                Clave c = claves.get(i);
                BigDecimal pendiente = pendiente(c, dia, false);
                if (pendiente.signum() <= 0) {
                    continue;
                }
                faltaba = true;
                // Solo lo que llegó tarde: de lo que faltaba al empezar el día, lo que llegó ese día o después
                BigDecimal tarde = pendiente.min(recibidoDesde(c, dia));
                if (tarde.signum() <= 0) {
                    continue;
                }
                BigDecimal valor = tarde.multiply(costo[i]).setScale(2, RoundingMode.HALF_UP);
                BigDecimal penaClave = porcentaje(valor, porcentajePena);
                delDia.add(new SancionClaveDia(c.clave(), tarde, valor, penaClave, BigDecimal.ZERO));
                valorDia = valorDia.add(valor);
                penaDia = penaDia.add(penaClave);
                totalPena[i] = totalPena[i].add(penaClave);
                diasPena[i]++;
            }
            if (!faltaba) {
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

    /** Lo recibido con fecha desde ese día (inclusive): lo que llegó con atraso respecto de ese día. */
    private static BigDecimal recibidoDesde(Clave c, LocalDate dia) {
        BigDecimal total = BigDecimal.ZERO;
        for (Recepcion r : c.recepciones()) {
            if (r.fecha() != null && !r.fecha().isBefore(dia) && r.cantidad() != null) {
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
