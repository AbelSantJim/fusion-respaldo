package com.example.backend.notificaciones.service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.springframework.web.util.HtmlUtils;

import com.example.backend.rescision.model.ContratoFaltas;

/**
 * Correo «Contratos y sus rescisiones»: una tabla con los contratos que ya tienen rescision.faltas_aviso faltas o más
 * y su número de faltas. Solo cuentan las faltas con sanción emitida (decidido el 17/12/2026): una orden que llegó
 * tarde o sin recepción no cuenta, aunque amerite sanción, mientras no se emita su oficio. La rescisión la inicia el
 * personal: el correo solo avisa. HTML con estilos en línea, como CorreoSanciones.
 */
final class CorreoRescisionContratos {

    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final String VINO = "#540b1e";
    private static final String BORDE = "#e6e1d6";
    private static final String CELDA = "padding:6px 8px;border-bottom:1px solid " + BORDE + ";";

    private CorreoRescisionContratos() {}

    static String asunto(int contratos, int aviso) {
        return "HRAEO · Contratos y sus rescisiones: " + contratos + (contratos == 1 ? " contrato" : " contratos")
                + " con " + aviso + " faltas sancionadas o más";
    }

    /** Rescisión de contratos; con un contrato, filtrada a su número. null si no hay URL de la plataforma. */
    static String liga(String urlPlataforma, String contrato) {
        String base = CorreoSanciones.base(urlPlataforma);
        if (base == null) {
            return null;
        }
        return base + "/contabilidad/rescisiones" + (contrato == null ? ""
                : "?contrato=" + URLEncoder.encode(contrato, StandardCharsets.UTF_8));
    }

    static String html(LocalDate fecha, int aviso, List<ContratoFaltas> contratos, String nombre, String urlPlataforma) {
        int n = contratos.size();
        long sinRescision = contratos.stream().filter(c -> "SIN_RESCISION".equals(c.estado())).count();

        StringBuilder h = new StringBuilder(4096);
        h.append("<!doctype html><html lang=\"es\"><head><meta charset=\"utf-8\"></head>")
                .append("<body style=\"margin:0;padding:24px;background:#f8f6f1;font-family:Segoe UI,Arial,sans-serif;")
                .append("color:#1b1715;font-size:13px\">")
                .append("<div style=\"max-width:760px;margin:0 auto;background:#fff;border:1px solid ").append(BORDE)
                .append(";border-radius:8px;padding:24px\">")
                .append("<div style=\"font-size:12px;letter-spacing:1px;color:#8a7f72\">HRAEO · GESTIÓN DE ABASTO</div>")
                .append("<h1 style=\"margin:4px 0 16px;font-size:20px;color:").append(VINO)
                .append("\">Contratos y sus rescisiones</h1>");
        if (nombre != null && !nombre.isBlank()) {
            h.append("<p style=\"margin:0 0 12px\">Hola, ").append(e(nombre)).append(".</p>");
        }
        h.append("<p style=\"margin:0 0 16px\">Al <b>").append(fecha.format(FECHA)).append("</b>, <b>").append(n)
                .append(n == 1 ? " contrato tiene " : " contratos tienen ").append(aviso)
                .append(" faltas con sanción emitida o más</b> y ameritan rescisión")
                .append(sinRescision == n ? "" : " (" + sinRescision + " todavía sin trámite)")
                .append(". Aquí solo cuenta como falta una orden de suministro que llegó tarde o que pasó su fecha ")
                .append("límite sin ninguna entrada confirmada <b>y cuya sanción ya se emitió</b> (tiene oficio y ")
                .append("expediente). Las que la ameritan pero aún no tienen oficio no se cuentan.</p>");

        h.append("<table style=\"border-collapse:collapse;width:100%;margin:0 0 20px;font-size:12px\">")
                .append("<thead><tr style=\"background:#f3efe6;text-align:left\">")
                .append(th("Contrato")).append(th("Proveedor")).append(th("Tarde", true))
                .append(th("Sin recepción", true)).append(th("Faltas sancionadas", true)).append(th("Sanciones", true))
                .append(th("Rescisión")).append("</tr></thead><tbody>");
        for (ContratoFaltas c : contratos) {
            String liga = liga(urlPlataforma, c.contrato());
            String contrato = c.contrato() == null ? "Sin número" : c.contrato();
            h.append("<tr>")
                    .append("<td style=\"").append(CELDA).append("\">")
                    .append(liga == null || c.contrato() == null ? e(contrato)
                            : "<a href=\"" + e(liga) + "\" style=\"color:" + VINO + "\">" + e(contrato) + "</a>")
                    .append("</td>")
                    .append(td(e(c.proveedor()), false))
                    .append(td(String.valueOf(c.ordenesTarde()), true))
                    .append(td(String.valueOf(c.ordenesSinRecepcion()), true))
                    .append(td("<b>" + c.faltas() + "</b>", true))
                    .append(td(String.valueOf(c.sanciones()), true))
                    .append(td(estado(c), false))
                    .append("</tr>");
        }
        h.append("</tbody></table>");

        String liga = liga(urlPlataforma, null);
        if (liga != null) {
            h.append("<table role=\"presentation\" style=\"border-collapse:separate;margin:0 0 20px\"><tr>")
                    .append("<td style=\"background:").append(VINO).append(";border-radius:6px;text-align:center\">")
                    .append("<a href=\"").append(e(liga)).append("\" style=\"display:inline-block;padding:12px 28px;")
                    .append("color:#ffffff;font-size:15px;font-weight:700;text-decoration:none;border-radius:6px\">")
                    .append("Abrir Rescisión de contratos &rarr;</a></td></tr></table>");
        } else {
            h.append("<p style=\"margin:0 0 20px\">Consúltalos en la plataforma: <b>Rescisión de contratos</b>.</p>");
        }
        h.append("<p style=\"margin:0;font-size:12px;color:#6b6259\">Las columnas Tarde, Sin recepción y Faltas ")
                .append("cuentan solo órdenes con sanción emitida; Sanciones son todos los expedientes del contrato. En ")
                .append("la plataforma se ven todas las faltas, emitidas o no. La rescisión no es automática: se inicia ")
                .append("a mano con el botón «Rescindir contrato».</p>")
                .append("<p style=\"margin:20px 0 0;font-size:11px;color:#8a7f72\">Correo automático de la plataforma de ")
                .append("abasto del HRAEO. Lo recibes porque tienes asignada la notificación «Contratos y sus ")
                .append("rescisiones».</p></div></body></html>");
        return h.toString();
    }

    private static String estado(ContratoFaltas c) {
        return switch (c.estado()) {
            case "EN_PROCESO" -> "En rescisión (" + e(c.rescisionFolio()) + ")";
            case "RESCINDIDO" -> "Rescindido (" + e(c.rescisionFolio()) + ")";
            default -> "<span style=\"color:#a0281e;font-weight:700\">Sin iniciar</span>";
        };
    }

    private static String th(String texto) {
        return th(texto, false);
    }

    private static String th(String texto, boolean numero) {
        return "<th style=\"" + CELDA + (numero ? "text-align:right;" : "") + "font-weight:600\">" + texto + "</th>";
    }

    private static String td(String html, boolean numero) {
        return "<td style=\"" + CELDA + (numero ? "text-align:right;" : "") + "\">" + html + "</td>";
    }

    private static String e(String texto) {
        return texto == null ? "" : HtmlUtils.htmlEscape(texto, "UTF-8");
    }
}
