package com.example.backend.notificaciones.service;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.web.util.HtmlUtils;

import com.example.backend.sanciones.model.OrdenSancion;
import com.example.backend.sanciones.model.SancionVigente;
import com.example.backend.seguimiento.model.ExpedienteResumen;
import com.example.backend.sanciones.model.TipoOficio;

/**
 * Arma el correo de sanciones por orden de suministro (proceso de Farmacia, 11/12/2026). El proveedor tiene hasta la
 * fecha requerida + 15 días naturales; la sanción corre hasta los días máximos del contrato (4 si no tiene) y el correo
 * avisa desde ese último día, el de la decisión:
 * <ul>
 *   <li>Atrasadas: hoy es su día de decisión (llegaron tarde o todavía no llegan).</li>
 *   <li>Sin atender: ya pasó su día de decisión y nadie ha decidido ni reportado la sanción.</li>
 *   <li>Sin atender: también las que se decidió esperar y se les venció la prórroga sin llegar completas (28/12/2026).</li>
 *   <li>Listos para oficio («Oficios por emitir»): oficios de pena (uno por orden que llegó completa con atraso o ya se
 *       decidió) y de deductiva (uno por pedido con órdenes canceladas) que todavía no se emiten. Se listan los más
 *       recientes.</li>
 * </ul>
 * El botón y el número de cada pedido llevan a Seguimiento de sanciones: con un solo pedido, la tabla ya buscada por su
 * folio (?pedido=); con varios, filtrada a esos pedidos (?pedidos=). HTML con
 * estilos en línea (Outlook y Gmail ignoran las hojas de estilo). No consulta nada: recibe las listas ya calculadas.
 */
final class CorreoSanciones {

    /** Pedidos que caben en la liga a Seguimiento (?pedidos=); con más, la liga va sin filtro. */
    private static final int MAX_IDS = 500;

    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Locale MEXICO = Locale.of("es", "MX");
    private static final String VINO = "#540b1e";
    private static final String BORDE = "#e6e1d6";
    /** Oficios por emitir que se listan en el correo; los demás se cuentan y se ven en la plataforma. */
    static final int MAXIMO_LISTOS = 30;

    private CorreoSanciones() {}

    static String asunto(LocalDate fecha, int atrasadas, int sinAtender) {
        return asunto(fecha, atrasadas, sinAtender, 0);
    }

    static String asunto(LocalDate fecha, int atrasadas, int sinAtender, int listos) {
        List<String> partes = new ArrayList<>();
        if (atrasadas > 0) {
            partes.add(atrasadas + (atrasadas == 1 ? " orden atrasada" : " órdenes atrasadas"));
        }
        if (sinAtender > 0) {
            partes.add(sinAtender + " sin atender");
        }
        if (listos > 0) {
            partes.add(listos + (listos == 1 ? " oficio por emitir" : " oficios por emitir"));
        }
        String texto = partes.size() <= 1 ? String.join("", partes)
                : String.join(", ", partes.subList(0, partes.size() - 1)) + " y " + partes.getLast();
        return "HRAEO · Sanciones al " + fecha.format(FECHA) + ": " + texto;
    }

    static String html(LocalDate fecha, List<OrdenSancion> atrasadas, List<OrdenSancion> sinAtender, String nombre,
                       String urlPlataforma) {
        return html(fecha, atrasadas, sinAtender, List.of(), nombre, urlPlataforma);
    }

    static String html(LocalDate fecha, List<OrdenSancion> atrasadas, List<OrdenSancion> sinAtender,
                       List<SancionVigente> listos, String nombre, String urlPlataforma) {
        return html(fecha, atrasadas, sinAtender, listos, List.of(), 0, nombre, urlPlataforma);
    }

    /**
     * obligaciones: expedientes en que Recursos Financieros confirmó que el proveedor no ha pagado (los primeros);
     * totalObligaciones: cuántos hay en total. Solo acompañan al correo: por sí solas no hacen que se envíe.
     */
    static String html(LocalDate fecha, List<OrdenSancion> atrasadas, List<OrdenSancion> sinAtender,
                       List<SancionVigente> listos, List<ExpedienteResumen> obligaciones, long totalObligaciones,
                       String nombre, String urlPlataforma) {
        List<OrdenSancion> todas = Stream.concat(atrasadas.stream(), sinAtender.stream()).toList();
        BigDecimal pena = todas.stream().map(OrdenSancion::pena).reduce(BigDecimal.ZERO, BigDecimal::add);
        long porDecidir = todas.stream().filter(OrdenSancion::porDecidir).count();

        StringBuilder h = new StringBuilder(4096 + todas.size() * 1000);
        h.append("<!doctype html><html lang=\"es\"><head><meta charset=\"utf-8\"></head>")
                .append("<body style=\"margin:0;padding:24px;background:#f8f6f1;font-family:Segoe UI,Arial,sans-serif;")
                .append("color:#1b1715;font-size:13px\">")
                .append("<div style=\"max-width:1100px;margin:0 auto;background:#fff;border:1px solid ").append(BORDE)
                .append(";border-radius:8px;padding:24px\">")
                .append("<div style=\"font-size:12px;letter-spacing:1px;color:#8a7f72\">HRAEO · GESTIÓN DE ABASTO</div>")
                .append("<h1 style=\"margin:4px 0 16px;font-size:20px;color:").append(VINO)
                .append("\">Órdenes de suministro con sanción</h1>");

        if (nombre != null && !nombre.isBlank()) {
            h.append("<p style=\"margin:0 0 12px\">Hola, ").append(e(nombre)).append(".</p>");
        }
        h.append("<p style=\"margin:0 0 8px\">Al <b>").append(fecha.format(FECHA)).append("</b>:</p>")
                .append("<ul style=\"margin:0 0 16px;padding-left:20px\">")
                .append("<li><b>").append(atrasadas.size()).append(atrasadas.size() == 1 ? " orden atrasada" : " órdenes atrasadas")
                .append("</b>: hoy es su día de decisión, el siguiente al último día que se cobra (llegaron tarde o todavía no llegan).</li>")
                .append("<li><b>").append(sinAtender.size()).append(" sin atender</b>: ya pasó su día de decisión (o venció ")
                .append("la prórroga) y todavía no se decide.</li>");
        if (porDecidir > 0) {
            h.append("<li><b>").append(porDecidir).append(porDecidir == 1 ? " orden necesita" : " órdenes necesitan")
                    .append("</b> la decisión de Farmacia: cancelarla o esperarla hasta una fecha (no llegó completa).</li>");
        }
        if (!listos.isEmpty()) {
            h.append("<li><b>").append(listos.size()).append(listos.size() == 1 ? " oficio listo" : " oficios listos")
                    .append(" para emitir</b>: de pena (la orden llegó completa con atraso o ya se decidió) o de deductiva ")
                    .append("(el pedido tiene órdenes canceladas), y el oficio todavía no se emite.</li>");
        }
        if (totalObligaciones > 0) {
            h.append("<li><b>").append(totalObligaciones)
                    .append(totalObligaciones == 1 ? " obligación pendiente" : " obligaciones pendientes")
                    .append("</b>: Recursos Financieros confirmó que el proveedor no ha pagado la sanción ya notificada.</li>");
        }
        h.append("</ul><p style=\"margin:0 0 16px;font-size:12px;color:#6b6259\">El proveedor tiene hasta la fecha ")
                .append("requerida + 15 días naturales. La sanción corre desde el día 16 y se cobran como máximo los días ")
                .append("del contrato (4 si no tiene otro valor; el día en que llega cuenta); el día siguiente es el de ")
                .append("decisión y se avisa ese día. Una orden deja de aparecer en cuanto se decide (cancelarla o darle ")
                .append("prórroga); si la prórroga vence sin que llegue completa, vuelve a aparecer.</p>");

        h.append("<table role=\"presentation\" style=\"border-collapse:collapse;margin:0 0 20px\"><tr>");
        if (!todas.isEmpty()) {
            h.append(tarjeta("Pena calculada de estas órdenes", dinero(pena)))
                    .append(tarjeta("Pedidos con órdenes por atender",
                            String.valueOf(todas.stream().map(OrdenSancion::pedidoId).distinct().count())));
        }
        if (!listos.isEmpty()) {
            h.append(tarjeta("Oficios por emitir", String.valueOf(listos.size())));
        }
        h.append("</tr></table>");

        String base = base(urlPlataforma);
        h.append(boton(base, todas));
        seccion(h, "Atrasadas · hoy es su día de decisión", atrasadas, base);
        seccion(h, "Sin atender · ya pasó su día de decisión", sinAtender, base);
        listos(h, listos, base);
        obligaciones(h, obligaciones, totalObligaciones, base);

        h.append("<p style=\"margin:20px 0 0;font-size:12px;color:#6b6259\">Pena convencional: % diario del contrato (2.5% si no tiene otro; días ")
                .append("naturales) sobre lo no entregado, hasta los días máximos del contrato. «Límite ERP» es la fecha capturada en el ERP, ")
                .append("que a veces se recorre al lunes; la que cuenta es la fecha requerida + 15. El número de pedido ")
                .append("abre el pedido en la plataforma. La plataforma solo reporta estos montos; no los aplica.</p>");
        if (!todas.isEmpty()) {
            h.append("<div style=\"margin-top:20px\"></div>").append(boton(base, todas));
        }
        h.append("<p style=\"margin:20px 0 0;font-size:11px;color:#8a7f72\">Correo automático de la plataforma de ")
                .append("abasto del HRAEO. Lo recibes porque tienes asignada la notificación «Sanciones».</p>")
                .append("</div></body></html>");
        return h.toString();
    }

    private static void seccion(StringBuilder h, String titulo, List<OrdenSancion> ordenes, String base) {
        if (ordenes.isEmpty()) {
            return;
        }
        h.append("<h2 style=\"margin:20px 0 8px;font-size:15px;color:").append(VINO).append("\">").append(titulo)
                .append(" (").append(ordenes.size()).append(")</h2>");
        h.append("<table style=\"border-collapse:collapse;width:100%;font-size:12px\"><thead><tr>");
        // Encabezados en dos renglones para que las columnas sean más angostas
        for (String t : new String[] {"Pedido", "Orden de<br>suministro", "Proveedor", "Límite<br>(req. + 15)",
                "Límite<br>ERP", "Situación", "Días de<br>sanción", "Pena<br>convencional"}) {
            h.append("<th style=\"background:").append(VINO).append(";color:#fff;text-align:left;padding:6px 8px;")
                    .append("border:1px solid ").append(VINO).append(";vertical-align:bottom;line-height:1.25\">")
                    .append(t).append("</th>");
        }
        h.append("</tr></thead><tbody>");
        boolean par = false;
        for (OrdenSancion o : ordenes) {
            h.append("<tr style=\"background:").append(par ? "#fcfbf8" : "#ffffff").append("\">")
                    .append(celda(folio(o, base), true, false))
                    .append(celda(o.ordenSuministro().isEmpty() ? "<span style=\"color:#8a7f72\">Sin orden</span>"
                            : "<span style=\"white-space:nowrap\">" + e(o.ordenSuministro()) + "</span>", false, false))
                    .append(celda(e(o.proveedor()), false, false))
                    .append(celda(fecha(o.limiteNatural()), false, false))
                    .append(celda(limiteErp(o), false, false))
                    .append(celda(situacion(o), false, false))
                    .append(celda(o.diasSancion() + (o.diasSancion() == 1 ? " día" : " días")
                            + "<br><span style=\"font-size:11px;font-weight:400;color:#6b6259\">de "
                            + o.diasMaximos() + "</span>", true, true))
                    .append(celda(dinero(o.pena()), false, true))
                    .append("</tr>");
            par = !par;
        }
        h.append("</tbody></table>");
    }

    /**
     * Oficios listos para emitir: los MAXIMO_LISTOS primeros y, si hay más, cuántos faltan, con una liga a «Oficios por
     * emitir» de Seguimiento de sanciones.
     */
    private static void listos(StringBuilder h, List<SancionVigente> listos, String base) {
        if (listos.isEmpty()) {
            return;
        }
        h.append("<h2 style=\"margin:20px 0 8px;font-size:15px;color:").append(VINO)
                .append("\">Listos para oficio · Oficios por emitir (").append(listos.size()).append(")</h2>")
                .append("<p style=\"margin:0 0 8px;font-size:12px;color:#6b6259\">Ya se puede emitir su oficio en ")
                .append("Seguimiento de sanciones: el de pena, uno por orden de suministro; el de deductiva, uno por ")
                .append("pedido con sus órdenes canceladas.</p>");
        h.append("<table style=\"border-collapse:collapse;width:100%;font-size:12px\"><thead><tr>");
        for (String t : new String[] {"Pedido", "Oficio", "Orden de<br>suministro", "Proveedor", "Contrato",
                "Límite<br>(req. + 15)", "Situación", "Días de<br>atraso"}) {
            h.append("<th style=\"background:").append(VINO).append(";color:#fff;text-align:left;padding:6px 8px;")
                    .append("border:1px solid ").append(VINO).append(";vertical-align:bottom;line-height:1.25\">")
                    .append(t).append("</th>");
        }
        h.append("</tr></thead><tbody>");
        boolean par = false;
        for (SancionVigente v : listos.subList(0, Math.min(listos.size(), MAXIMO_LISTOS))) {
            boolean deductiva = v.tipo() == TipoOficio.DEDUCTIVA;
            String pedido = base == null ? e(v.folio())
                    : "<a href=\"" + e(base + "/contabilidad/seguimiento?pedido=" + v.id()) + "\" style=\"color:" + VINO
                            + ";text-decoration:underline\">" + e(v.folio()) + "</a>";
            String oficio = "<span style=\"display:inline-block;padding:1px 6px;border-radius:8px;font-size:11px;"
                    + "font-weight:700;white-space:nowrap;" + (deductiva ? "background:#efe4f7;color:#5b2a86"
                    : "background:#e3edf9;color:#1f4e8c") + "\">" + (deductiva ? "Deductiva" : "Pena") + "</span>";
            h.append("<tr style=\"background:").append(par ? "#fcfbf8" : "#ffffff").append("\">")
                    .append(celda(pedido, true, false))
                    .append(celda(oficio, false, false))
                    .append(celda(deductiva ? "<span style=\"color:#8a7f72\">Las canceladas</span>"
                            : orden(v), false, false))
                    .append(celda(e(v.proveedor()), false, false))
                    .append(celda(e(v.contrato()), false, false))
                    .append(celda(fecha(v.limiteNatural()), false, false))
                    .append(celda(e(situacionOficio(v)), false, false))
                    .append(celda(deductiva ? "<span style=\"color:#8a7f72\">—</span>" : diasAtraso(v), true, true))
                    .append("</tr>");
            par = !par;
        }
        h.append("</tbody></table>");
        if (listos.size() > MAXIMO_LISTOS) {
            int resto = listos.size() - MAXIMO_LISTOS;
            h.append("<p style=\"margin:6px 0 0;font-size:12px;color:#6b6259\">Y ").append(resto)
                    .append(resto == 1 ? " oficio más" : " oficios más").append(" en la plataforma.</p>");
        }
        if (base != null) {
            h.append("<table role=\"presentation\" style=\"border-collapse:separate;margin:12px 0 0\"><tr>")
                    .append("<td style=\"background:").append(VINO).append(";border-radius:6px;text-align:center\">")
                    .append("<a href=\"").append(e(base + "/contabilidad/seguimiento?paso=POR_EMITIR"))
                    .append("\" style=\"display:inline-block;padding:10px 22px;color:#ffffff;font-size:14px;")
                    .append("font-weight:700;text-decoration:none;border-radius:6px\">Ver los oficios por emitir")
                    .append(" &rarr;</a></td></tr></table>");
        }
    }

    private static void obligaciones(StringBuilder h, List<ExpedienteResumen> lista, long total, String base) {
        if (lista.isEmpty()) {
            return;
        }
        h.append("<h2 style=\"margin:20px 0 8px;font-size:15px;color:").append(VINO)
                .append("\">Obligaciones pendientes · El proveedor no ha pagado (").append(total).append(")</h2>")
                .append("<p style=\"margin:0 0 8px;font-size:12px;color:#6b6259\">La sanción ya se notificó al ")
                .append("proveedor y Recursos Financieros confirmó que no ha pagado. El expediente sigue abierto hasta ")
                .append("que Recursos Financieros registre el pago.</p>");
        h.append("<table style=\"border-collapse:collapse;width:100%;font-size:12px\"><thead><tr>");
        for (String t : new String[] {"Pedido", "Expediente", "Oficio", "Proveedor", "Contrato", "Monto",
                "Desde"}) {
            h.append("<th style=\"background:").append(VINO).append(";color:#fff;text-align:left;padding:6px 8px;")
                    .append("border:1px solid ").append(VINO).append(";vertical-align:bottom;line-height:1.25\">")
                    .append(t).append("</th>");
        }
        h.append("</tr></thead><tbody>");
        boolean par = false;
        for (ExpedienteResumen x : lista) {
            boolean deductiva = x.tipo() == TipoOficio.DEDUCTIVA;
            String pedido = base == null ? e(x.pedidoFolio())
                    : "<a href=\"" + e(base + "/contabilidad/seguimiento?pedido=" + x.pedidoId()) + "\" style=\"color:"
                            + VINO + ";text-decoration:underline\">" + e(x.pedidoFolio()) + "</a>";
            String oficio = "<span style=\"display:inline-block;padding:1px 6px;border-radius:8px;font-size:11px;"
                    + "font-weight:700;white-space:nowrap;" + (deductiva ? "background:#efe4f7;color:#5b2a86"
                    : "background:#e3edf9;color:#1f4e8c") + "\">" + (deductiva ? "Deductiva" : "Pena") + "</span>";
            h.append("<tr style=\"background:").append(par ? "#fcfbf8" : "#ffffff").append("\">")
                    .append(celda(pedido, true, false))
                    .append(celda(e(x.folio()), false, false))
                    .append(celda(oficio, false, false))
                    .append(celda(e(x.proveedor()), false, false))
                    .append(celda(e(x.contrato()), false, false))
                    .append(celda(dinero(x.montoFinal() != null ? x.montoFinal() : x.penaCalculada()), true, true))
                    .append(celda(fecha(x.ultimaFecha()), false, false))
                    .append("</tr>");
            par = !par;
        }
        h.append("</tbody></table>");
        if (total > lista.size()) {
            long resto = total - lista.size();
            h.append("<p style=\"margin:6px 0 0;font-size:12px;color:#6b6259\">Y ").append(resto)
                    .append(resto == 1 ? " obligación más" : " obligaciones más").append(" en la plataforma.</p>");
        }
    }

    private static String orden(SancionVigente v) {
        return v.ordenSuministro() == null || v.ordenSuministro().isEmpty()
                ? "<span style=\"color:#8a7f72\">Sin orden</span>"
                : "<span style=\"white-space:nowrap\">" + e(v.ordenSuministro()) + "</span>";
    }

    /** Días reales de atraso y, debajo, cuántos se cobran. */
    private static String diasAtraso(SancionVigente v) {
        return v.diasRetraso() + (v.diasRetraso() == 1 ? " día" : " días")
                + "<br><span style=\"font-size:11px;font-weight:400;color:#6b6259\">se cobran " + v.diasAtraso()
                + "</span>";
    }

    /** Situación del pedido en el renglón de su oficio. */
    static String situacionOficio(SancionVigente v) {
        if (v.tipo() == TipoOficio.DEDUCTIVA) {
            return "Órdenes canceladas";
        }
        return switch (v.estado() == null ? "" : v.estado()) {
            case "ENTREGADO_CON_ATRASO" -> "Llegó completa con atraso";
            case "ORDEN_CANCELADA" -> "Se canceló";
            case "EN_PRORROGA" -> "Con prórroga";
            case "PRORROGA_VENCIDA" -> "Prórroga vencida";
            case "CERRADO_INCOMPLETO" -> "El ERP lo cerró incompleto";
            default -> "Sigue atrasada";
        };
    }

    /** Situación con lo recibido hasta hoy y, si falta decidir, la indicación. */
    static String situacion(OrdenSancion o) {
        String texto = switch (o.situacion()) {
            case OrdenSancion.ENTREGADA_TARDE -> "Entregada tarde";
            case "SIN_ENTREGAR" -> "Sin entregar";
            default -> "Entrega incompleta";
        };
        if (o.porDecidir()) {
            return e(texto) + "<br><span style=\"display:inline-block;margin-top:2px;padding:1px 6px;border-radius:8px;"
                    + "background:#fde2e2;color:#a01818;font-size:11px;font-weight:700;white-space:nowrap\">"
                    + (o.prorrogaVencida() ? "Venció la prórroga: ¿cancelar o esperar?" : "Decidir: ¿cancelar o esperar?")
                    + "</span>";
        }
        if (o.enProrroga()) {
            return e(texto) + "<br><span style=\"font-size:11px;color:#6b6259\">Con prórroga hasta "
                    + fecha(o.esperarHasta()) + "</span>";
        }
        return e(texto);
    }

    /** La fecha del ERP y, si no coincide con la natural, cuántos días difiere. */
    private static String limiteErp(OrdenSancion o) {
        if (o.limiteErp() == null) {
            return "<span style=\"color:#8a7f72\">—</span>";
        }
        long dif = java.time.temporal.ChronoUnit.DAYS.between(o.limiteNatural(), o.limiteErp());
        return fecha(o.limiteErp()) + (dif == 0 ? ""
                : "<br><span style=\"font-size:11px;color:#8a5a00\">" + (dif > 0 ? "+" : "") + dif + " días</span>");
    }

    private static String tarjeta(String titulo, String valor) {
        return "<td style=\"padding:10px 16px;border:1px solid " + BORDE + ";background:#fcfbf8\">"
                + "<div style=\"font-size:11px;color:#6b6259\">" + titulo + "</div>"
                + "<div style=\"font-size:16px;font-weight:700;color:" + VINO + "\">" + valor + "</div></td>";
    }

    private static String celda(String valor, boolean negrita, boolean numero) {
        return "<td style=\"padding:6px 8px;border:1px solid " + BORDE + ";vertical-align:top;"
                + (numero ? "text-align:right;white-space:nowrap;" : "") + (negrita ? "font-weight:700;" : "") + "\">"
                + (valor == null ? "" : valor) + "</td>";
    }

    /** El folio del pedido; con URL de la plataforma abre Seguimiento de sanciones ya buscado por ese pedido. */
    private static String folio(OrdenSancion o, String base) {
        if (base == null) {
            return e(o.folio());
        }
        return "<a href=\"" + e(base + "/contabilidad/seguimiento?pedido=" + o.pedidoId()) + "\""
                + " title=\"Ver la sanción de este pedido en Seguimiento de sanciones\""
                + " style=\"color:" + VINO + ";text-decoration:underline\">" + e(o.folio()) + "</a>";
    }

    /**
     * Seguimiento de sanciones con los pedidos del correo: uno solo, ya buscado por su folio (?pedido=); varios,
     * filtrado a esos pedidos (?pedidos=); si fueran demasiados, sin filtro.
     */
    private static String ligaSeguimiento(String base, List<OrdenSancion> ordenes) {
        List<String> ids = ordenes.stream().map(o -> String.valueOf(o.pedidoId())).distinct().toList();
        if (ids.size() == 1) {
            return base + "/contabilidad/seguimiento?pedido=" + ids.get(0);
        }
        if (ids.size() > MAX_IDS) {
            return base + "/contabilidad/seguimiento";
        }
        return base + "/contabilidad/seguimiento?pedidos=" + ids.stream().collect(Collectors.joining(","));
    }

    /**
     * URL base de la plataforma sin "/" ni una pantalla (/contabilidad/seguimiento, /contabilidad/rescisiones…) al final;
     * null si no está configurada. También la usa CorreoConsumoContratos.
     */
    static String base(String urlPlataforma) {
        if (urlPlataforma == null || urlPlataforma.isBlank()) {
            return null;
        }
        String u = urlPlataforma.trim().replaceAll("/+$", "");
        // Las pantallas pasaron a Contabilidad (28/12/2026); se aceptan también las rutas anteriores.
        for (String pantalla : new String[] {"/contabilidad/pedidos", "/contabilidad/seguimiento", "/contabilidad/contratos/consumo",
                "/contabilidad/rescisiones", "/contabilidad", "/supervision/pedidos", "/supervision/seguimiento",
                "/supervision/contratos/consumo", "/supervision/rescisiones", "/supervision"}) {
            if (u.endsWith(pantalla)) {
                return u.substring(0, u.length() - pantalla.length());
            }
        }
        return u;
    }

    /**
     * Botón grande a Seguimiento de sanciones filtrado a los pedidos del correo. Es una tabla con fondo de color (no un
     * botón CSS) para que Outlook también lo muestre como botón. Sin URL de la plataforma no se muestra.
     */
    private static String boton(String base, List<OrdenSancion> ordenes) {
        if (base == null || ordenes.isEmpty()) {
            return "";
        }
        long pedidos = ordenes.stream().map(OrdenSancion::pedidoId).distinct().count();
        String texto = "Ver " + (pedidos == 1 ? "este pedido" : "estos " + pedidos + " pedidos")
                + " en Seguimiento de sanciones &rarr;";
        return "<table role=\"presentation\" style=\"border-collapse:separate;margin:0 0 20px\"><tr>"
                + "<td style=\"background:" + VINO + ";border-radius:6px;text-align:center\">"
                + "<a href=\"" + e(ligaSeguimiento(base, ordenes)) + "\" style=\"display:inline-block;padding:12px 28px;"
                + "color:#ffffff;font-size:15px;font-weight:700;text-decoration:none;border-radius:6px\">" + texto
                + "</a></td></tr></table>";
    }

    private static String fecha(LocalDate f) {
        return f == null ? "" : f.format(FECHA);
    }

    private static String dinero(BigDecimal monto) {
        return monto == null ? "" : NumberFormat.getCurrencyInstance(MEXICO).format(monto);
    }

    private static String e(String texto) {
        return texto == null ? "" : HtmlUtils.htmlEscape(texto, "UTF-8");
    }
}
