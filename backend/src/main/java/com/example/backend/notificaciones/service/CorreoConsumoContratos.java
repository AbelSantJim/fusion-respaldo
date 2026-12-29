package com.example.backend.notificaciones.service;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

import org.springframework.web.util.HtmlUtils;

import com.example.backend.contratos.service.ServicioConsumoContratos.ResumenContrato;

/**
 * Arma el correo semanal de consumo de contratos. A propósito NO lista los contratos: da las cifras y un botón a
 * Consumo de contratos (vista por contrato) filtrada al ejercicio y al umbral, donde se ven, se abren y se exportan.
 * Consumo = solo lo recibido (recepción confirmada), como en Contratos y Contratos de Farmacia; lo en tránsito se
 * informa aparte y no cuenta. HTML con estilos en línea, como CorreoSanciones.
 */
final class CorreoConsumoContratos {

    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Locale MEXICO = Locale.of("es", "MX");
    private static final String VINO = "#540b1e";
    private static final String BORDE = "#e6e1d6";

    private CorreoConsumoContratos() {}

    static String asunto(int ejercicio, int umbral, int contratos) {
        return "HRAEO · Consumo de contratos " + ejercicio + ": " + contratos
                + (contratos == 1 ? " contrato" : " contratos") + " con menos del " + umbral + "% consumido";
    }

    /** Pantalla de consumo filtrada igual que el conteo del correo; null si no hay URL de la plataforma. */
    static String liga(String urlPlataforma, int ejercicio, int umbral) {
        String base = CorreoSanciones.base(urlPlataforma);
        return base == null ? null
                : base + "/contabilidad/contratos/consumo?vista=contrato&ejercicio=" + ejercicio + "&consumoHasta=" + umbral;
    }

    static String html(LocalDate fecha, int ejercicio, int umbral, List<ResumenContrato> contratos,
                       String nombre, String urlPlataforma) {
        int n = contratos.size();
        long sinPedidos = contratos.stream().filter(c -> c.importePedido().signum() == 0).count();
        long sinEntregas = contratos.stream().filter(c -> c.importeRecibido().signum() == 0).count();
        long conTransito = contratos.stream().filter(c -> c.importeEnTransito().signum() > 0).count();

        StringBuilder h = new StringBuilder(4096);
        h.append("<!doctype html><html lang=\"es\"><head><meta charset=\"utf-8\"></head>")
                .append("<body style=\"margin:0;padding:24px;background:#f8f6f1;font-family:Segoe UI,Arial,sans-serif;")
                .append("color:#1b1715;font-size:13px\">")
                .append("<div style=\"max-width:760px;margin:0 auto;background:#fff;border:1px solid ").append(BORDE)
                .append(";border-radius:8px;padding:24px\">")
                .append("<div style=\"font-size:12px;letter-spacing:1px;color:#8a7f72\">HRAEO · GESTIÓN DE ABASTO</div>")
                .append("<h1 style=\"margin:4px 0 16px;font-size:20px;color:").append(VINO)
                .append("\">Contratos con consumo por debajo del ").append(umbral).append("%</h1>");

        if (nombre != null && !nombre.isBlank()) {
            h.append("<p style=\"margin:0 0 12px\">Hola, ").append(e(nombre)).append(".</p>");
        }
        h.append("<p style=\"margin:0 0 8px\">Al <b>").append(fecha.format(FECHA)).append("</b>, <b>").append(n)
                .append(n == 1 ? " contrato" : " contratos").append(" con bolsa en ").append(ejercicio)
                .append(n == 1 ? " lleva" : " llevan").append(" consumido menos del ").append(umbral)
                .append("% de su importe máximo</b> (consumo = medicinas con recepción confirmada):</p>")
                .append("<ul style=\"margin:0 0 16px;padding-left:20px\">")
                .append("<li><b>").append(sinPedidos).append("</b> no tienen nada pedido todavía</li>")
                .append("<li><b>").append(sinEntregas).append("</b> todavía no reciben ninguna entrega (0% consumido)</li>")
                .append("<li><b>").append(conTransito)
                .append("</b> tienen piezas en tránsito: pedidas, pero aún no llegan al hospital; no cuentan como ")
                .append("consumo hasta que se confirme su recepción</li>")
                .append("</ul>");

        h.append("<table role=\"presentation\" style=\"border-collapse:collapse;margin:0 0 20px\"><tr>")
                .append(tarjeta("Importe máximo", suma(contratos, ResumenContrato::importeMaximo)))
                .append(tarjeta("Recibido", suma(contratos, ResumenContrato::importeRecibido)))
                .append(tarjeta("En tránsito", suma(contratos, ResumenContrato::importeEnTransito)))
                .append("</tr></table>");

        String liga = liga(urlPlataforma, ejercicio, umbral);
        if (liga != null) {
            String texto = "Ver " + (n == 1 ? "este contrato" : "estos " + n + " contratos")
                    + " en Consumo de contratos &rarr;";
            h.append("<table role=\"presentation\" style=\"border-collapse:separate;margin:0 0 20px\"><tr>")
                    .append("<td style=\"background:").append(VINO).append(";border-radius:6px;text-align:center\">")
                    .append("<a href=\"").append(e(liga)).append("\" style=\"display:inline-block;padding:12px 28px;")
                    .append("color:#ffffff;font-size:15px;font-weight:700;text-decoration:none;border-radius:6px\">")
                    .append(texto).append("</a></td></tr></table>");
        } else {
            h.append("<p style=\"margin:0 0 20px\">Consúltalos en la plataforma: <b>Consumo de contratos</b>, vista ")
                    .append("Por contrato, ejercicio ").append(ejercicio).append(", consumo menor a ").append(umbral)
                    .append("%.</p>");
        }

        h.append("<p style=\"margin:0;font-size:12px;color:#6b6259\">El consumo son las medicinas cuya recepción ya se ")
                .append("confirmó (entradas concluidas). Lo en tránsito se muestra aparte y no cuenta. Cada contrato ")
                .append("suma todas sus bolsas (contrato abierto, plurianual y ampliaciones). Importes sin IVA. En la ")
                .append("pantalla puedes mover el porcentaje, abrir cada contrato con sus medicinas y exportar la lista.</p>")
                .append("<p style=\"margin:20px 0 0;font-size:11px;color:#8a7f72\">Correo automático de la plataforma de ")
                .append("abasto del HRAEO. Lo recibes porque tienes asignada la notificación «Consumo de contratos».</p>")
                .append("</div></body></html>");
        return h.toString();
    }

    private static String suma(List<ResumenContrato> contratos, Function<ResumenContrato, BigDecimal> campo) {
        BigDecimal total = contratos.stream().map(campo).reduce(BigDecimal.ZERO, BigDecimal::add);
        return NumberFormat.getCurrencyInstance(MEXICO).format(total);
    }

    private static String tarjeta(String titulo, String valor) {
        return "<td style=\"padding:10px 16px;border:1px solid " + BORDE + ";background:#fcfbf8\">"
                + "<div style=\"font-size:11px;color:#6b6259\">" + titulo + "</div>"
                + "<div style=\"font-size:16px;font-weight:700;color:" + VINO + "\">" + valor + "</div></td>";
    }

    private static String e(String texto) {
        return texto == null ? "" : HtmlUtils.htmlEscape(texto, "UTF-8");
    }
}
