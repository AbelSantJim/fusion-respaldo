package com.example.backend.seguimiento.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import com.example.backend.sanciones.model.TipoOficio;
import com.example.backend.seguimiento.model.DatosOficio;
import com.example.backend.seguimiento.model.EncabezadoOficio;
import com.example.backend.seguimiento.model.RenglonOficio;

/**
 * Arma el .docx de los oficios de Farmacia (atraso y cancelación) sobre plantillas/oficio-sancion.docx, que trae el
 * membrete, el pie, los estilos y los márgenes del oficio que usa Farmacia. De la plantilla se reemplaza solo
 * word/document.xml; para cambiar el membrete basta con editar la plantilla en Word (sin tocar el cuerpo). Cada tipo
 * tiene su tabla, como en los oficios que usa Farmacia.
 */
@Component
public class GeneradorOficioWord {

    private static final String PLANTILLA = "plantillas/oficio-sancion.docx";
    private static final String DOCUMENTO = "word/document.xml";
    private static final Locale ES_MX = Locale.of("es", "MX");
    private static final DateTimeFormatter FECHA_LARGA = DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", ES_MX);
    private static final DateTimeFormatter FECHA_CORTA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /** Formato de párrafo y letra del oficio original (Arial, en español). */
    private static final String ARIAL = "<w:rFonts w:ascii=\"Arial\" w:eastAsia=\"MS Mincho\" w:hAnsi=\"Arial\" w:cs=\"Arial\"/>";
    private static final String IDIOMA = "<w:lang w:val=\"es-ES_tradnl\" w:eastAsia=\"es-ES\"/>";
    private static final String COPIAS = "<w:rFonts w:ascii=\"Arial\" w:hAnsi=\"Arial\" w:cs=\"Arial\"/>"
            + "<w:color w:val=\"000000\"/><w:sz w:val=\"16\"/><w:szCs w:val=\"16\"/>";

    /** Ancho útil de la hoja carta con los márgenes del oficio: la tabla no lo rebasa. */
    private static final int ANCHO_TEXTO = 12240 - 2 * 1701;
    /** Columnas de la tabla: título y ancho en twips (suman ANCHO_TEXTO). */
    private static final Map<String, Integer> COLUMNAS = columnas();
    private static final Map<String, Integer> COLUMNAS_CANCELACION = columnasCancelacion();

    /** Letra de la tabla y de sus títulos, en medios puntos. */
    private static final int LETRA_TABLA = 11;
    private static final int LETRA_TITULOS = 9;

    private final Map<String, byte[]> plantilla;

    public GeneradorOficioWord() {
        this.plantilla = leerPlantilla();
    }

    public byte[] generar(EncabezadoOficio encabezado, DatosOficio datos) {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(salida)) {
            for (Map.Entry<String, byte[]> parte : plantilla.entrySet()) {
                zip.putNextEntry(new ZipEntry(parte.getKey()));
                zip.write(DOCUMENTO.equals(parte.getKey())
                        ? documento(encabezado, datos).getBytes(StandardCharsets.UTF_8)
                        : parte.getValue());
                zip.closeEntry();
            }
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo armar el oficio en Word.", e);
        }
        return salida.toByteArray();
    }

    // ------------------------------------------------------------------ Cuerpo

    String documento(EncabezadoOficio e, DatosOficio d) {
        StringBuilder x = new StringBuilder(16_000);
        x.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
                .append("<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\" ")
                .append("xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><w:body>");

        x.append(parrafo("<w:jc w:val=\"right\"/>", corrida("Oficio núm. " + e.numero(), false)));
        x.append(parrafo("<w:jc w:val=\"right\"/>",
                corrida(e.lugar() + ", a " + e.fecha().format(FECHA_LARGA), false)));
        x.append(parrafo("<w:jc w:val=\"right\"/>", corrida("ASUNTO: " + e.asunto(), false)));
        x.append(vacio());

        String sinEspacio = "<w:spacing w:after=\"0\" w:line=\"240\" w:lineRule=\"auto\"/>";
        x.append(parrafo(sinEspacio, corrida(e.destinatarioNombre(), true)));
        for (String renglon : renglones(e.destinatarioCargo())) {
            x.append(parrafo(sinEspacio, corrida(renglon, true)));
        }
        x.append(parrafo(sinEspacio, corrida("PRESENTE", true)));
        x.append(vacio());

        String contrato = d.contrato() == null ? "S/N" : d.contrato();
        String solicitud = nulo(e.solicitud()).isBlank() ? "pena convencional" : e.solicitud().strip();
        boolean cancelacion = d.tipo() == TipoOficio.CANCELACION;
        x.append(parrafo("<w:jc w:val=\"both\"/>",
                corrida("Por medio del presente y en base al contrato Num. ", false)
                        + corrida(contrato, true)
                        + corrida(", celebrado entre este el Hospital Regional de Alta Especialidad de Oaxaca y el proveedor ", false)
                        + corrida(nulo(d.proveedor()).toUpperCase(ES_MX) + ",", true)
                        + corrida(cancelacion ? " del " : " ", false)
                        + corrida(cancelacion ? "pedido " + nulo(d.pedido()) : "pedido " + nulo(d.pedido()) + ",", true)
                        + corrida(" solicito la ", false)
                        + corrida(solicitud, cancelacion)
                        + corrida((cancelacion ? "," : "")
                                + " por incumplimiento en la entrega de los bienes, de acuerdo a la siguiente información:", false)));

        // como en el oficio original, sin renglón en blanco después de la tabla
        x.append(cancelacion ? tablaCancelacion(d) : tabla(d));
        if (!nulo(e.parrafo()).isBlank()) {
            x.append(parrafo("<w:spacing w:before=\"160\" w:line=\"276\" w:lineRule=\"auto\"/><w:jc w:val=\"both\"/>",
                    corrida(e.parrafo().strip(), false)));
        }

        x.append(parrafo("<w:spacing w:before=\"160\" w:line=\"276\" w:lineRule=\"auto\"/><w:jc w:val=\"both\"/>",
                corrida("Sin más por el momento y agradeciendo su atención, quedo a su disposición para cualquier aclaración.", false)));
        x.append(vacio());
        // keepNext: la antefirma no se separa del nombre de quien firma si el oficio pasa a otra hoja.
        String firma = "<w:keepNext/><w:spacing w:after=\"0\"/>";
        x.append(parrafo("<w:keepNext/>", corrida("A T E N T A M E N T E", true)));
        x.append(parrafo(firma, ""));
        x.append(parrafo(firma, ""));
        x.append(parrafo(firma, corrida(e.firmanteNombre(), true)));
        for (String renglon : renglones(e.firmanteCargo())) {
            x.append(parrafo("<w:spacing w:after=\"0\"/>", corrida(renglon, true)));
        }
        x.append(vacio());

        String copias = "<w:spacing w:before=\"100\" w:after=\"0\" w:line=\"360\" w:lineRule=\"auto\"/><w:jc w:val=\"both\"/>";
        List<String> ccp = renglones(e.ccp());
        for (int i = 0; i < ccp.size(); i++) {
            String etiqueta = i == 0 ? "C.c.p. " : "";
            x.append(parrafo(copias, corridaCopia(etiqueta, true) + corridaCopia(ccp.get(i), false)));
        }
        if (!e.elaboro().isEmpty()) {
            x.append(parrafo(copias, corridaCopia("Elaboró: " + e.elaboro(), false)));
        }

        x.append("<w:sectPr><w:headerReference w:type=\"default\" r:id=\"rIdEncabezado\"/>")
                .append("<w:footerReference w:type=\"default\" r:id=\"rIdPie\"/>")
                // Margen inferior mayor que el del oficio original: el pie de la plantilla (imagen) sube más allá de
                // 1417 y el texto se le encimaba; así Word pasa a otra hoja antes de llegar a él.
                .append("<w:pgSz w:w=\"12240\" w:h=\"15840\"/>")
                .append("<w:pgMar w:top=\"2552\" w:right=\"1701\" w:bottom=\"1850\" w:left=\"1701\" w:header=\"708\" w:footer=\"708\" w:gutter=\"0\"/>")
                .append("<w:cols w:space=\"708\"/><w:docGrid w:linePitch=\"360\"/></w:sectPr>")
                .append("</w:body></w:document>");
        return x.toString();
    }

    private static String tabla(DatosOficio d) {
        StringBuilder t = new StringBuilder();
        t.append("<w:tbl><w:tblPr><w:tblW w:w=\"").append(ANCHO_TEXTO).append("\" w:type=\"dxa\"/>")
                .append("<w:tblBorders>")
                .append(borde("top")).append(borde("left")).append(borde("bottom")).append(borde("right"))
                .append(borde("insideH")).append(borde("insideV"))
                .append("</w:tblBorders><w:tblLayout w:type=\"fixed\"/>")
                .append("<w:tblCellMar><w:left w:w=\"25\" w:type=\"dxa\"/><w:right w:w=\"25\" w:type=\"dxa\"/></w:tblCellMar>")
                .append("</w:tblPr><w:tblGrid>");
        COLUMNAS.values().forEach(ancho -> t.append("<w:gridCol w:w=\"").append(ancho).append("\"/>"));
        t.append("</w:tblGrid>");

        t.append("<w:tr><w:trPr><w:tblHeader/></w:trPr>");
        COLUMNAS.forEach((titulo, columna) -> t.append(celda(titulo, columna, "center", true, "D9D9D9", LETRA_TITULOS)));
        t.append("</w:tr>");

        for (RenglonOficio r : d.renglones()) {
            Integer[] anchos = COLUMNAS.values().toArray(Integer[]::new);
            t.append("<w:tr><w:trPr><w:cantSplit/></w:trPr>")
                    .append(celda(r.clave(), anchos[0], "left", false, null))
                    .append(celda(r.descripcion(), anchos[1], "left", false, null))
                    .append(celda(d.proveedor(), anchos[2], "left", false, null))
                    .append(celda(d.pedido(), anchos[3], "right", false, null))
                    .append(celda(r.ordenSuministro(), anchos[4], "left", false, null))
                    .append(celda(fecha(r.fechaLimite()), anchos[5], "center", false, null))
                    .append(celda(r.movimiento() == null ? "SIN ENTREGA" : fecha(r.fechaEntrega()), anchos[6], "center", false, null))
                    .append(celda(cantidad(r.cantidadSolicitada()), anchos[7], "right", false, null))
                    .append(celda(cantidad(r.cantidadRecibida()), anchos[8], "right", false, null))
                    .append(celda(r.factura(), anchos[9], "left", false, null))
                    .append(celda(r.diasSancion() == null ? "" : r.diasSancion().toString(), anchos[10], "right", false, null))
                    .append(celda(dinero(r.importe()), anchos[11], "right", false, null))
                    .append(celda(r.movimiento(), anchos[12], "left", false, null))
                    .append("</w:tr>");
        }
        return t.append("</w:tbl>").toString();
    }

    /** Tabla del oficio de cancelación: lo que se pidió de las órdenes canceladas y lo que llegó (nada). */
    private static String tablaCancelacion(DatosOficio d) {
        StringBuilder t = encabezadoTabla(COLUMNAS_CANCELACION);
        Integer[] anchos = COLUMNAS_CANCELACION.values().toArray(Integer[]::new);
        for (RenglonOficio r : d.renglones()) {
            t.append("<w:tr><w:trPr><w:cantSplit/></w:trPr>")
                    .append(celda(r.clave(), anchos[0], "left", false, null))
                    .append(celda(r.descripcion(), anchos[1], "left", false, null))
                    .append(celda(cantidad(r.cantidadSolicitada()), anchos[2], "right", false, null))
                    .append(celda(fecha(r.fechaLimite()), anchos[3], "center", false, null))
                    .append(celda(dinero(r.importe()), anchos[4], "right", false, null))
                    .append(celda(r.ordenSuministro(), anchos[5], "left", false, null))
                    .append(celda(cantidad(r.cantidadRecibida()), anchos[6], "right", false, null))
                    .append("</w:tr>");
        }
        return t.append("</w:tbl>").toString();
    }

    /** Propiedades, cuadrícula y renglón de títulos (se repite en cada hoja) de una tabla del oficio. */
    private static StringBuilder encabezadoTabla(Map<String, Integer> columnas) {
        StringBuilder t = new StringBuilder();
        t.append("<w:tbl><w:tblPr><w:tblW w:w=\"").append(ANCHO_TEXTO).append("\" w:type=\"dxa\"/>")
                .append("<w:tblBorders>")
                .append(borde("top")).append(borde("left")).append(borde("bottom")).append(borde("right"))
                .append(borde("insideH")).append(borde("insideV"))
                .append("</w:tblBorders><w:tblLayout w:type=\"fixed\"/>")
                .append("<w:tblCellMar><w:left w:w=\"25\" w:type=\"dxa\"/><w:right w:w=\"25\" w:type=\"dxa\"/></w:tblCellMar>")
                .append("</w:tblPr><w:tblGrid>");
        columnas.values().forEach(ancho -> t.append("<w:gridCol w:w=\"").append(ancho).append("\"/>"));
        t.append("</w:tblGrid>");
        t.append("<w:tr><w:trPr><w:tblHeader/></w:trPr>");
        columnas.forEach((titulo, columna) -> t.append(celda(titulo, columna, "center", true, "D9D9D9", LETRA_TITULOS)));
        return t.append("</w:tr>");
    }

    private static Map<String, Integer> columnasCancelacion() {
        Map<String, Integer> c = new LinkedHashMap<>();
        c.put("CLAVE", 1300);
        c.put("DESCRIPCIÓN", 2400);
        c.put("CANTIDAD SOLICITADA", 900);
        c.put("FECHA LÍMITE DE ENTREGA", 1000);
        c.put("IMPORTE", 1150);
        c.put("ORDEN DE SUMINISTRO", 1288);
        c.put("CANTIDAD RECIBIDA", 800);
        if (c.values().stream().mapToInt(Integer::intValue).sum() != ANCHO_TEXTO) {
            throw new IllegalStateException("Las columnas del oficio de cancelación deben sumar el ancho del texto.");
        }
        return c;
    }

    private static Map<String, Integer> columnas() {
        Map<String, Integer> c = new LinkedHashMap<>();
        c.put("CLAVE", 900);
        c.put("DESCRIPCION", 800);
        c.put("PROVEEDOR", 700);
        c.put("PEDIDO", 460);
        c.put("ORD. SUMINISTRO", 760);
        c.put("FECHA LIMITE ENTREGA", 620);
        c.put("FECHA ENTREGA", 620);
        c.put("CANTIDAD SOLICITADA", 660);
        c.put("CANTIDAD RECIBIDA", 660);
        c.put("FACTURA", 600);
        c.put("DIAS SANCION", 500);
        c.put("IMPORTE", 780);
        c.put("MOVIMIENTO INTELISIS", 778);
        if (c.values().stream().mapToInt(Integer::intValue).sum() != ANCHO_TEXTO) {
            throw new IllegalStateException("Las columnas del oficio deben sumar el ancho del texto.");
        }
        return c;
    }

    private static String borde(String lado) {
        return "<w:" + lado + " w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"000000\"/>";
    }

    private static String celda(String texto, int ancho, String alineacion, boolean negrita, String relleno) {
        return celda(texto, ancho, alineacion, negrita, relleno, LETRA_TABLA);
    }

    private static String celda(String texto, int ancho, String alineacion, boolean negrita, String relleno, int letraTamano) {
        String fondo = relleno == null ? "" : "<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"" + relleno + "\"/>";
        String letra = "<w:rPr>" + ARIAL + (negrita ? "<w:b/>" : "") + "<w:sz w:val=\"" + letraTamano + "\"/><w:szCs w:val=\""
                + letraTamano + "\"/>" + IDIOMA + "</w:rPr>";
        return "<w:tc><w:tcPr><w:tcW w:w=\"" + ancho + "\" w:type=\"dxa\"/>" + fondo + "<w:vAlign w:val=\"center\"/></w:tcPr>"
                + "<w:p><w:pPr><w:spacing w:after=\"0\" w:line=\"240\" w:lineRule=\"auto\"/><w:jc w:val=\"" + alineacion + "\"/></w:pPr>"
                + "<w:r>" + letra + "<w:t xml:space=\"preserve\">" + xml(nulo(texto)) + "</w:t></w:r></w:p></w:tc>";
    }

    // ------------------------------------------------------------------ Piezas

    private static String parrafo(String propiedades, String corridas) {
        return "<w:p><w:pPr>" + propiedades + "<w:rPr>" + ARIAL + IDIOMA + "</w:rPr></w:pPr>" + corridas + "</w:p>";
    }

    private static String vacio() {
        return parrafo("", "");
    }

    private static String corrida(String texto, boolean negrita) {
        return "<w:r><w:rPr>" + ARIAL + (negrita ? "<w:b/>" : "") + IDIOMA + "</w:rPr>"
                + "<w:t xml:space=\"preserve\">" + xml(texto) + "</w:t></w:r>";
    }

    private static String corridaCopia(String texto, boolean negrita) {
        if (texto.isEmpty()) {
            return "";
        }
        return "<w:r><w:rPr>" + COPIAS + (negrita ? "<w:b/>" : "") + "</w:rPr>"
                + "<w:t xml:space=\"preserve\">" + xml(texto) + "</w:t></w:r>";
    }

    private static List<String> renglones(String texto) {
        return texto.lines().map(String::strip).filter(s -> !s.isEmpty()).toList();
    }

    private static String fecha(LocalDate fecha) {
        return fecha == null ? "" : fecha.format(FECHA_CORTA);
    }

    private static String cantidad(BigDecimal valor) {
        DecimalFormat f = new DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(ES_MX));
        return valor == null ? "" : f.format(valor);
    }

    private static String dinero(BigDecimal valor) {
        DecimalFormat f = new DecimalFormat("$ #,##0.00", DecimalFormatSymbols.getInstance(ES_MX));
        return valor == null ? "" : f.format(valor);
    }

    private static String nulo(String texto) {
        return texto == null ? "" : texto;
    }

    /** Escapa el texto para XML y quita caracteres de control que Word no acepta. */
    static String xml(String texto) {
        StringBuilder s = new StringBuilder(texto.length());
        for (char c : texto.toCharArray()) {
            switch (c) {
                case '&' -> s.append("&amp;");
                case '<' -> s.append("&lt;");
                case '>' -> s.append("&gt;");
                case '"' -> s.append("&quot;");
                default -> {
                    if (c >= 0x20 || c == '\t') {
                        s.append(c);
                    }
                }
            }
        }
        return s.toString();
    }

    private static Map<String, byte[]> leerPlantilla() {
        Map<String, byte[]> partes = new LinkedHashMap<>();
        try (InputStream in = new ClassPathResource(PLANTILLA).getInputStream();
             ZipInputStream zip = new ZipInputStream(in)) {
            for (ZipEntry parte = zip.getNextEntry(); parte != null; parte = zip.getNextEntry()) {
                partes.put(parte.getName(), zip.readAllBytes());
            }
        } catch (IOException e) {
            throw new UncheckedIOException("No se encontró la plantilla del oficio (" + PLANTILLA + ").", e);
        }
        if (!partes.containsKey(DOCUMENTO)) {
            throw new IllegalStateException("La plantilla del oficio no trae " + DOCUMENTO + ".");
        }
        return partes;
    }
}
