package com.example.backend.rescision.service;

import static com.example.backend.seguimiento.service.GeneradorOficioWord.xml;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.example.backend.rescision.model.DocumentoRescision;
import com.example.backend.rescision.model.FirmaDocumento;
import com.example.backend.rescision.model.RenglonSolicitud;
import com.example.backend.seguimiento.service.GeneradorOficioWord;

/**
 * Arma los Word de la rescisión con los formatos que usa Farmacia (29/12/2026): la solicitud de rescisión a Recursos
 * Materiales, el acta circunstanciada de hechos y el oficio de entrega a Recursos Materiales. Usa la plantilla de los
 * oficios de sanción (estilos, sin membrete) y la misma hoja: Farmacia pega en Word el membrete del año.
 * <p>
 * Los textos legales son los de los formatos de Farmacia; lo variable (contrato, proveedor, órdenes, firmas) sale de los
 * datos que Farmacia revisó en pantalla.
 */
@Component
public class GeneradorDocumentosRescision {

    private static final Locale ES_MX = Locale.of("es", "MX");
    private static final DateTimeFormatter FECHA_LARGA = DateTimeFormatter.ofPattern("dd 'de' MMMM 'de' yyyy", ES_MX);
    private static final DateTimeFormatter FECHA_ACTA = DateTimeFormatter.ofPattern("dd 'de' MMMM 'del' yyyy", ES_MX);
    private static final DateTimeFormatter FECHA_CORTA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private static final String ARIAL = "<w:rFonts w:ascii=\"Arial\" w:eastAsia=\"MS Mincho\" w:hAnsi=\"Arial\" w:cs=\"Arial\"/>";
    private static final String IDIOMA = "<w:lang w:val=\"es-ES_tradnl\" w:eastAsia=\"es-ES\"/>";
    private static final String JUSTIFICADO = "<w:spacing w:after=\"160\" w:line=\"276\" w:lineRule=\"auto\"/><w:jc w:val=\"both\"/>";
    private static final String DERECHA = "<w:spacing w:after=\"0\"/><w:jc w:val=\"right\"/>";
    private static final String CENTRADO = "<w:jc w:val=\"center\"/>";
    private static final String SIN_ESPACIO = "<w:spacing w:after=\"0\" w:line=\"240\" w:lineRule=\"auto\"/>";

    /** Ancho útil de la hoja carta con los márgenes del oficio (1701 a cada lado). */
    private static final int ANCHO_TEXTO = 12240 - 2 * 1701;
    private static final int LETRA_TABLA = 16;
    private static final int LETRA_TITULOS = 14;
    private static final int LETRA_COPIAS = 16;
    /** Nombre y cargo de las firmas a dos columnas: 10 pt, para que quepan en un renglón. */
    private static final int LETRA_FIRMAS = 20;

    private static final Map<String, Integer> COLUMNAS_SOLICITUD = columnas(new String[] {"CLAVE", "DESCRIPCIÓN",
            "CANTIDAD SOLICITADA", "FECHA LÍMITE DE ENTREGA", "IMPORTE", "ORDEN DE SUMINISTRO", "CANTIDAD RECIBIDA"},
            new int[] {1400, 2150, 950, 1000, 1050, 1338, 950});
    private static final Map<String, Integer> COLUMNAS_ENTREGA = columnas(new String[] {"NÚMERO DE OFICIO", "CONTRATO",
            "PROVEEDOR"}, new int[] {3400, 2700, 2738});

    // Textos legales de la solicitud de rescisión (formato de Farmacia)
    private static final String ENTREGA_QUINCE_DIAS = "Conforme al contrato se señaló que para la entrega de los bienes el "
            + "proveedor debería de realizarla dentro de los quince días naturales siguientes a la fecha del envío del "
            + "pedido, sin embargo, dicho proveedor no hace la entrega de los bienes solicitados hasta este momento, y a "
            + "pesar de estar en contacto con el proveedor, dicho proveedor ha incumplido la entrega de los bienes al que "
            + "estaba obligado, por atraso en la entrega de los bienes.";
    private static final String PENAS = "Ahora bien, dichas penas convencionales se aplicarán por vía línea de captura de "
            + "cumplimiento del contrato en el supuesto del incumplimiento en la entrega de los bienes, imputable al "
            + "proveedor con fundamento en el artículo 75 de la Ley de Adquisiciones, Arrendamientos y Servicios del Sector "
            + "Público, 141 Y 142 de su reglamento, además de la no entrega y del incumplimiento, así también se podrá "
            + "aplicar la pena deductiva en el siguiente supuesto; con fundamento en lo dispuesto en el artículo 76 de la "
            + "ley de adquisiciones, arrendamiento y servicios del sector público, las deductivas se aplicarán con motivo "
            + "del incumplimiento parcial o deficiente en que pudiera incurrir \"el proveedor\" respecto a las partidas o "
            + "conceptos que integran el contrato, el cual será de un 10% del valor total de los bienes pendientes de canje "
            + "o recolección, del valor por los bienes cancelados y del valor de la partida cancelada por el incumplimiento "
            + "en la entrega de bienes solicitados.";
    private static final String CLAUSULA = "Circunstancia para la rescisión de contrato que se adecua a los supuestos de "
            + "rescisión administrativa, misma que se encuentra contemplada en la cláusula de - RESCISIÓN DEL CONTRATO. - "
            + "con fundamento en el artículo 77 La Ley de Adquisiciones, Arrendamientos y Servicios del Sector Público, "
            + "\"LA ENTIDAD\" podrá en cualquier momento rescindir administrativamente contrato, cuando \"el proveedor\" "
            + "incurra en incumplimiento de sus obligaciones. El incumplimiento de cualquiera de las obligaciones que asuma "
            + "\"el proveedor\" por virtud del presente contrato, faculta a \"la entidad\" a dar inicio al procedimiento de "
            + "rescisión administrativa del contrato sin ninguna responsabilidad a su cargo, dicha acción operará de pleno "
            + "derecho y sin necesidad de declaración judicial, bastando para ello que \"la entidad\" comunique a \"el "
            + "proveedor\" por escrito y en forma fehaciente tal determinación.";

    // Textos del acta circunstanciada (formato de Farmacia)
    private static final String ACTA_OBJETO = "con el objeto de hacer constar de manera formal la falta de entrega y "
            + "recepción de medicamento prescrito.";
    private static final String ACTA_PRIMERO = "Una vez analizando las entradas de medicamentos de los diversos "
            + "proveedores en el Sistema INTELISIS, la revisión de correos electrónicos para la corroboración de solicitud "
            + "de cita para la entrega de medicamentos en el Servicio de Farmacia del Hospital Regional de Alta "
            + "Especialidad de Oaxaca, se hace constar que el proveedor ";
    private static final String ACTA_SEGUNDO = "Se deja constancia de que hasta el momento del cierre de la presente acta, "
            + "el proveedor tampoco ha presentado notificación oficial de la causa o justificación del porque no ha "
            + "entregado el medicamento solicitado, ni ha realizado entrega parcial de las claves requeridas.";
    private static final String ACTA_TERCERO = "La falta de recepción de dichos medicamentos afecta directamente la "
            + "operatividad y la prestación de los servicios de atención médica de esta unidad hospitalaria, por lo que se "
            + "levanta la presente acta como evidencia documental para los efectos administrativos, legales y "
            + "contractuales a que haya lugar, incluyendo la aplicación de penas convencionales, deductivas o el inicio del "
            + "procedimiento de rescisión de contrato.";

    private final GeneradorOficioWord plantilla;

    public GeneradorDocumentosRescision(GeneradorOficioWord plantilla) {
        this.plantilla = plantilla;
    }

    public byte[] generar(DocumentoRescision d) {
        String cuerpo = switch (d.tipo()) {
            case SOLICITUD -> solicitud(d);
            case ACTA -> acta(d);
            case ENTREGA -> entrega(d);
        };
        return plantilla.empaquetar(documento(cuerpo));
    }

    // ------------------------------------------------------------------ Solicitud de rescisión

    String solicitud(DocumentoRescision d) {
        StringBuilder x = new StringBuilder(24_000);
        x.append(parrafo(DERECHA, corrida("Oficio núm. " + d.numero(), true)));
        x.append(parrafo(DERECHA, corrida("ASUNTO: " + d.asunto(), true)));
        x.append(parrafo(DERECHA, corrida(d.lugar() + ", a " + d.fecha().format(FECHA_LARGA), false)));
        x.append(vacio());
        destinatario(x, d);

        String proveedor = d.proveedor();
        x.append(parrafo(JUSTIFICADO, corrida("En relación al " + d.descripcionContrato() + ", del procedimiento ", false)
                + corrida(nulo(d.procedimiento()), true) + corrida(", número ", false)
                + corrida(d.contrato(), true) + corrida(", celebrado con el proveedor ", false)
                + corrida(proveedor, true)
                + corrida(" con vigencia " + d.vigencia()
                        + ", hago de su conocimiento de lo siguiente para los efectos a que haya lugar:", false)));

        List<RenglonSolicitud> renglones = d.renglones() == null ? List.of() : d.renglones();
        List<String> ordenes = distintos(renglones.stream().map(RenglonSolicitud::ordenSuministro).toList());
        List<String> fechas = distintos(renglones.stream()
                .map(r -> r.fechaEnvio() == null ? null : r.fechaEnvio().format(FECHA_LARGA)).toList());
        boolean variasOrdenes = ordenes.size() > 1;
        String conFecha = fechas.isEmpty() ? "Con fecha ____" : (fechas.size() > 1 ? "Con fechas " : "Con fecha ")
                + lista(fechas);
        x.append(parrafo(JUSTIFICADO, corrida(conFecha + ", personal de la Subdirección de Recursos Materiales a través "
                        + "del correo electrónico enviado desde la dirección electrónica ", false)
                + corrida(d.correoRm(), true)
                + corrida(", remite a la dirección electrónica del proveedor " + proveedor + ", señalada para recibir "
                        + "notificaciones y todo lo relacionado al contrato de adquisición ", false)
                + corrida(nulo(d.correosProveedor()).isBlank() ? "____" : d.correosProveedor(), true)
                + corrida(variasOrdenes ? ", las órdenes de suministro números " : ", la orden de suministro número ", false)
                + corrida(ordenes.isEmpty() ? "____" : lista(ordenes), true)
                + corrida(variasOrdenes ? ", en las cuales se solicita la entrega de:" : ", en la cual se solicita la "
                        + "entrega de:", false)));

        x.append(tablaSolicitud(renglones));
        x.append(parrafo("<w:spacing w:before=\"160\" w:after=\"160\" w:line=\"276\" w:lineRule=\"auto\"/><w:jc w:val=\"both\"/>",
                corrida(ENTREGA_QUINCE_DIAS, false)));
        x.append(parrafo(JUSTIFICADO, corrida(PENAS, false)));
        x.append(parrafo(JUSTIFICADO, corrida(CLAUSULA, false)));
        x.append(parrafo(JUSTIFICADO, corrida("Por lo anterior solicito a usted se proceda y se le dé continuidad a la "
                        + "rescisión de contrato del procedimiento ", false)
                + corrida(nulo(d.procedimiento()), true) + corrida(", número ", false) + corrida(d.contrato(), true)
                + corrida(", celebrado con el proveedor ", false)
                + corrida(proveedor.endsWith(".") ? proveedor : proveedor + ".", true)));
        x.append(parrafo(JUSTIFICADO, corrida("Sin más por el momento envío un cordial saludo.", false)));
        x.append(vacio());
        x.append(parrafo("<w:keepNext/>" + CENTRADO, corrida("A T E N T A M E N T E", true)));
        x.append(firmasEnDosColumnas(d.firmas(), false));
        return x.toString();
    }

    private static String tablaSolicitud(List<RenglonSolicitud> renglones) {
        StringBuilder t = encabezadoTabla(COLUMNAS_SOLICITUD);
        Integer[] anchos = COLUMNAS_SOLICITUD.values().toArray(Integer[]::new);
        for (RenglonSolicitud r : renglones) {
            t.append("<w:tr><w:trPr><w:cantSplit/></w:trPr>")
                    .append(celda(r.clave(), anchos[0], "center", false, null, LETRA_TABLA))
                    .append(celda(r.descripcion(), anchos[1], "left", false, null, LETRA_TABLA))
                    .append(celda(cantidad(r.cantidadSolicitada()), anchos[2], "center", false, null, LETRA_TABLA))
                    .append(celda(r.fechaLimite() == null ? "" : r.fechaLimite().format(FECHA_CORTA), anchos[3], "center",
                            false, null, LETRA_TABLA))
                    .append(celda(dinero(r.importe()), anchos[4], "right", false, null, LETRA_TABLA))
                    .append(celda(r.ordenSuministro(), anchos[5], "center", false, null, LETRA_TABLA))
                    .append(celda(cantidad(r.cantidadRecibida()), anchos[6], "center", false, null, LETRA_TABLA))
                    .append("</w:tr>");
        }
        return t.append("</w:tbl>").toString();
    }

    // ------------------------------------------------------------------ Acta circunstanciada

    String acta(DocumentoRescision d) {
        StringBuilder x = new StringBuilder(16_000);
        x.append(parrafo(CENTRADO, corrida("ACTA CIRCUNSTANCIADA DE HECHOS", true)));
        x.append(vacio());

        List<FirmaDocumento> firmas = d.firmas() == null ? List.of() : d.firmas();
        List<String> suscritos = new ArrayList<>();
        for (FirmaDocumento f : firmas) {
            suscritos.add(f.nombre() + ", " + String.join(" ", renglones(nulo(f.cargo()))));
        }
        x.append(parrafo(JUSTIFICADO, corrida("En la ciudad de " + d.ciudad() + ", siendo "
                        + horaEnPalabras(hora(d.horaInicio())) + " del día " + d.fecha().format(FECHA_ACTA)
                        + ", reunidos en las instalaciones que ocupa ", false)
                + corrida(d.instalaciones(), true)
                + corrida(", ubicada en " + d.domicilio() + ", los suscritos: " + String.join(", ", suscritos) + " "
                        + ACTA_OBJETO, false)));
        x.append(vacio());
        x.append(parrafo(CENTRADO, corrida("H E C H O S", true)));
        x.append(vacio());

        List<String> claves = d.claves() == null ? List.of() : d.claves();
        x.append(parrafo(JUSTIFICADO, corrida("PRIMERO.- ", true) + corrida(ACTA_PRIMERO, false)
                + corrida(nulo(d.proveedor()).toUpperCase(ES_MX), true)
                + corrida(" con Número de Contrato ", false)
                + corrida(d.contrato() + ", no realizó la entrega", true)
                + corrida(" de los medicamentos con clave" + (claves.size() > 1 ? "s " : " "), false)
                + corrida(claves.isEmpty() ? "____" : lista(claves), true) + corrida(".", false)));
        x.append(parrafo(JUSTIFICADO, corrida("SEGUNDO.- ", true) + corrida(ACTA_SEGUNDO, false)));
        x.append(parrafo(JUSTIFICADO, corrida("TERCERO.- ", true) + corrida(ACTA_TERCERO, false)));
        x.append(parrafo("<w:keepNext/>" + JUSTIFICADO, corrida("No habiendo otro asunto que hacer constar, se cierra la presente acta "
                + "circunstanciada siendo " + horaEnPalabras(hora(d.horaFin())) + " del mismo día de su inicio, firmando "
                + "al margen los que en ella intervinieron para su debida constancia legal.", false)));
        x.append(parrafo("<w:keepNext/>" + SIN_ESPACIO, ""));

        // Como en el acta de Farmacia: los demás en dos columnas y el primero (quien preside) al centro, abajo
        if (firmas.size() > 1) {
            x.append(firmasEnDosColumnas(firmas.subList(1, firmas.size()), true));
            x.append(parrafo("<w:keepNext/>" + SIN_ESPACIO, ""));
        }
        if (!firmas.isEmpty()) {
            x.append(firmaCentrada(firmas.get(0)));
        }
        return x.toString();
    }

    // ------------------------------------------------------------------ Oficio de entrega a RM

    String entrega(DocumentoRescision d) {
        StringBuilder x = new StringBuilder(10_000);
        x.append(parrafo(DERECHA, corrida(d.lugar() + ", a " + d.fecha().format(FECHA_ACTA), false)));
        x.append(parrafo(DERECHA, corrida("Oficio No. " + d.numero() + ".", false)));
        x.append(parrafo(DERECHA, corrida("ASUNTO: " + d.asunto(), true)));
        x.append(vacio());
        destinatario(x, d);

        String saludo = nulo(d.saludo()).isBlank() ? "Por medio de la presente le" : d.saludo().strip()
                + ", por medio de la presente le";
        x.append(parrafo(JUSTIFICADO, corrida(saludo + " hago entrega del oficio de rescisión de contrato junto con el "
                + "acta circunstanciada donde el almacén de medicamentos informa no haber recibido ningún medicamento:",
                false)));

        StringBuilder t = encabezadoTabla(COLUMNAS_ENTREGA);
        Integer[] anchos = COLUMNAS_ENTREGA.values().toArray(Integer[]::new);
        t.append("<w:tr><w:trPr><w:cantSplit/></w:trPr>")
                .append(celda(d.oficioSolicitud(), anchos[0], "center", false, null, LETRA_TABLA + 2))
                .append(celda(d.contrato(), anchos[1], "center", false, null, LETRA_TABLA + 2))
                .append(celda(d.proveedor(), anchos[2], "center", false, null, LETRA_TABLA + 2))
                .append("</w:tr></w:tbl>");
        x.append(t);

        x.append(parrafo("<w:spacing w:before=\"240\" w:after=\"160\"/><w:jc w:val=\"both\"/>",
                corrida("Sin otro particular y agradeciendo la atención, reciba un cordial saludo.", false)));
        x.append(vacio());
        String firma = "<w:keepNext/><w:spacing w:after=\"0\"/>";
        x.append(parrafo("<w:keepNext/>", corrida("A T E N T A M E N T E", true)));
        x.append(parrafo(firma, ""));
        x.append(parrafo(firma, ""));
        List<FirmaDocumento> firmas = d.firmas() == null ? List.of() : d.firmas();
        if (!firmas.isEmpty()) {
            x.append(parrafo(firma, corrida(firmas.get(0).nombre(), true)));
            for (String renglon : renglones(nulo(firmas.get(0).cargo()))) {
                x.append(parrafo("<w:spacing w:after=\"0\"/>", corrida(renglon, true)));
            }
        }
        x.append(vacio());

        String copias = "<w:spacing w:after=\"0\" w:line=\"240\" w:lineRule=\"auto\"/><w:jc w:val=\"both\"/>";
        List<String> ccp = renglones(nulo(d.ccp()));
        for (int i = 0; i < ccp.size(); i++) {
            x.append(parrafo(copias, (i == 0 ? corridaChica("C.c.p ", true) : "") + corridaChica(ccp.get(i), false)));
        }
        return x.toString();
    }

    // ------------------------------------------------------------------ Piezas comunes

    private static String documento(String cuerpo) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\" "
                + "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><w:body>"
                + cuerpo + GeneradorOficioWord.SECCION_SIN_MEMBRETE + "</w:body></w:document>";
    }

    private static void destinatario(StringBuilder x, DocumentoRescision d) {
        x.append(parrafo(SIN_ESPACIO, corrida(d.destinatarioNombre(), true)));
        for (String renglon : renglones(nulo(d.destinatarioCargo()))) {
            x.append(parrafo(SIN_ESPACIO, corrida(renglon, true)));
        }
        x.append(parrafo(SIN_ESPACIO, corrida("PRESENTE", true)));
        x.append(vacio());
    }

    /**
     * Firmas en una tabla sin bordes de dos columnas: espacio para firmar, raya (en la solicitud) y nombre y cargo en
     * negritas, centrados. Si quedan en número impar, la última va sola al centro.
     */
    private static String firmasEnDosColumnas(List<FirmaDocumento> firmas, boolean sinRaya) {
        if (firmas == null || firmas.isEmpty()) {
            return "";
        }
        int mitad = ANCHO_TEXTO / 2;
        StringBuilder t = new StringBuilder();
        t.append("<w:tbl><w:tblPr><w:tblW w:w=\"").append(ANCHO_TEXTO).append("\" w:type=\"dxa\"/>")
                .append("<w:jc w:val=\"center\"/><w:tblLayout w:type=\"fixed\"/>")
                .append("<w:tblCellMar><w:left w:w=\"113\" w:type=\"dxa\"/><w:right w:w=\"113\" w:type=\"dxa\"/></w:tblCellMar>")
                .append("</w:tblPr><w:tblGrid><w:gridCol w:w=\"").append(mitad).append("\"/><w:gridCol w:w=\"")
                .append(ANCHO_TEXTO - mitad).append("\"/></w:tblGrid>");
        for (int i = 0; i < firmas.size(); i += 2) {
            t.append("<w:tr><w:trPr><w:cantSplit/></w:trPr>");
            if (i + 1 < firmas.size()) {
                t.append(celdaFirma(firmas.get(i), mitad, sinRaya, 1))
                        .append(celdaFirma(firmas.get(i + 1), ANCHO_TEXTO - mitad, sinRaya, 1));
            } else {
                t.append(celdaFirma(firmas.get(i), ANCHO_TEXTO, sinRaya, 2));
            }
            t.append("</w:tr>");
        }
        return t.append("</w:tbl>").toString();
    }

    private static String celdaFirma(FirmaDocumento f, int ancho, boolean sinRaya, int columnas) {
        String raya = sinRaya ? "" : "<w:pBdr><w:top w:val=\"single\" w:sz=\"6\" w:space=\"1\" w:color=\"000000\"/></w:pBdr>";
        // Sola en su renglón, la raya no abarca toda la hoja. keepNext: la tabla no se separa del texto anterior
        String sangria = columnas == 1 ? "" : "<w:ind w:left=\"2200\" w:right=\"2200\"/>";
        String junto = "<w:keepNext/>";
        StringBuilder c = new StringBuilder();
        c.append("<w:tc><w:tcPr><w:tcW w:w=\"").append(ancho).append("\" w:type=\"dxa\"/>")
                .append(columnas > 1 ? "<w:gridSpan w:val=\"" + columnas + "\"/>" : "")
                .append("<w:vAlign w:val=\"top\"/></w:tcPr>");
        for (int i = 0; i < 4; i++) {
            c.append(parrafo(junto + SIN_ESPACIO, ""));
        }
        c.append(parrafo(junto + raya + SIN_ESPACIO + sangria + CENTRADO, corridaFirma(nulo(f.nombre()))));
        for (String renglon : renglones(nulo(f.cargo()))) {
            c.append(parrafo(junto + SIN_ESPACIO + sangria + CENTRADO, corridaFirma(renglon)));
        }
        c.append(parrafo(junto + SIN_ESPACIO, ""));
        return c.append("</w:tc>").toString();
    }

    private static String firmaCentrada(FirmaDocumento f) {
        StringBuilder x = new StringBuilder();
        x.append(parrafo("<w:keepNext/>" + SIN_ESPACIO, ""));
        x.append(parrafo("<w:keepNext/>" + SIN_ESPACIO, ""));
        x.append(parrafo("<w:keepNext/>" + SIN_ESPACIO + CENTRADO, corridaFirma(nulo(f.nombre()))));
        for (String renglon : renglones(nulo(f.cargo()))) {
            x.append(parrafo(SIN_ESPACIO + CENTRADO, corridaFirma(renglon)));
        }
        return x.toString();
    }

    private static StringBuilder encabezadoTabla(Map<String, Integer> columnas) {
        StringBuilder t = new StringBuilder();
        t.append("<w:tbl><w:tblPr><w:tblW w:w=\"").append(ANCHO_TEXTO).append("\" w:type=\"dxa\"/>")
                .append("<w:tblBorders>")
                .append(borde("top")).append(borde("left")).append(borde("bottom")).append(borde("right"))
                .append(borde("insideH")).append(borde("insideV"))
                .append("</w:tblBorders><w:tblLayout w:type=\"fixed\"/>")
                .append("<w:tblCellMar><w:left w:w=\"40\" w:type=\"dxa\"/><w:right w:w=\"40\" w:type=\"dxa\"/></w:tblCellMar>")
                .append("</w:tblPr><w:tblGrid>");
        columnas.values().forEach(ancho -> t.append("<w:gridCol w:w=\"").append(ancho).append("\"/>"));
        t.append("</w:tblGrid><w:tr><w:trPr><w:tblHeader/></w:trPr>");
        columnas.forEach((titulo, ancho) -> t.append(celda(titulo, ancho, "center", true, "D9D9D9", LETRA_TITULOS)));
        return t.append("</w:tr>");
    }

    private static Map<String, Integer> columnas(String[] titulos, int[] anchos) {
        Map<String, Integer> c = new LinkedHashMap<>();
        int suma = 0;
        for (int i = 0; i < titulos.length; i++) {
            c.put(titulos[i], anchos[i]);
            suma += anchos[i];
        }
        if (suma != ANCHO_TEXTO) {
            throw new IllegalStateException("Las columnas deben sumar el ancho del texto (" + ANCHO_TEXTO + ").");
        }
        return c;
    }

    private static String borde(String lado) {
        return "<w:" + lado + " w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"000000\"/>";
    }

    private static String celda(String texto, int ancho, String alineacion, boolean negrita, String relleno, int letra) {
        String fondo = relleno == null ? "" : "<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"" + relleno + "\"/>";
        String formato = "<w:rPr>" + ARIAL + (negrita ? "<w:b/>" : "") + "<w:sz w:val=\"" + letra + "\"/><w:szCs w:val=\""
                + letra + "\"/>" + IDIOMA + "</w:rPr>";
        return "<w:tc><w:tcPr><w:tcW w:w=\"" + ancho + "\" w:type=\"dxa\"/>" + fondo + "<w:vAlign w:val=\"center\"/></w:tcPr>"
                + "<w:p><w:pPr>" + SIN_ESPACIO + "<w:jc w:val=\"" + alineacion + "\"/></w:pPr>"
                + "<w:r>" + formato + "<w:t xml:space=\"preserve\">" + xml(nulo(texto)) + "</w:t></w:r></w:p></w:tc>";
    }

    private static String parrafo(String propiedades, String corridas) {
        return "<w:p><w:pPr>" + propiedades + "<w:rPr>" + ARIAL + IDIOMA + "</w:rPr></w:pPr>" + corridas + "</w:p>";
    }

    private static String vacio() {
        return parrafo(SIN_ESPACIO, "");
    }

    private static String corrida(String texto, boolean negrita) {
        return "<w:r><w:rPr>" + ARIAL + (negrita ? "<w:b/>" : "") + IDIOMA + "</w:rPr>"
                + "<w:t xml:space=\"preserve\">" + xml(nulo(texto)) + "</w:t></w:r>";
    }

    private static String corridaFirma(String texto) {
        return "<w:r><w:rPr>" + ARIAL + "<w:b/><w:sz w:val=\"" + LETRA_FIRMAS + "\"/><w:szCs w:val=\"" + LETRA_FIRMAS
                + "\"/>" + IDIOMA + "</w:rPr><w:t xml:space=\"preserve\">" + xml(nulo(texto)) + "</w:t></w:r>";
    }

    private static String corridaChica(String texto, boolean negrita) {
        return "<w:r><w:rPr>" + ARIAL + (negrita ? "<w:b/>" : "") + "<w:sz w:val=\"" + LETRA_COPIAS
                + "\"/><w:szCs w:val=\"" + LETRA_COPIAS + "\"/>" + IDIOMA + "</w:rPr>"
                + "<w:t xml:space=\"preserve\">" + xml(nulo(texto)) + "</w:t></w:r>";
    }

    // ------------------------------------------------------------------ Textos

    /** «A, B y C», sin repetidos ni vacíos, en el orden en que llegan. */
    static String lista(List<String> elementos) {
        List<String> l = distintos(elementos);
        if (l.size() <= 1) {
            return l.isEmpty() ? "" : l.get(0);
        }
        return String.join(", ", l.subList(0, l.size() - 1)) + " y " + l.get(l.size() - 1);
    }

    private static List<String> distintos(List<String> elementos) {
        Set<String> vistos = new LinkedHashSet<>();
        for (String e : elementos) {
            if (e != null && !e.isBlank()) {
                vistos.add(e.strip());
            }
        }
        return List.copyOf(vistos);
    }

    static LocalTime hora(String texto) {
        return LocalTime.parse(nulo(texto).strip());
    }

    /** «las catorce horas», «las nueve horas con treinta minutos», «la una hora». */
    static String horaEnPalabras(LocalTime hora) {
        int h = hora.getHour();
        String horas = h == 1 ? "la una hora" : "las " + numero(h, true) + " horas";
        int m = hora.getMinute();
        if (m == 0) {
            return horas;
        }
        return horas + " con " + (m == 1 ? "un minuto" : numero(m, false) + " minutos");
    }

    private static final String[] UNIDADES = {"cero", "uno", "dos", "tres", "cuatro", "cinco", "seis", "siete", "ocho",
            "nueve", "diez", "once", "doce", "trece", "catorce", "quince", "dieciséis", "diecisiete", "dieciocho",
            "diecinueve", "veinte", "veintiuno", "veintidós", "veintitrés", "veinticuatro", "veinticinco", "veintiséis",
            "veintisiete", "veintiocho", "veintinueve"};
    private static final String[] DECENAS = {"", "", "", "treinta", "cuarenta", "cincuenta"};

    /** 0 a 59 con letra. femenino: «una», «veintiuna» (horas); si no, «un», «veintiún» (antes de «minutos»). */
    static String numero(int n, boolean femenino) {
        String texto = n < 30 ? UNIDADES[n]
                : DECENAS[n / 10] + (n % 10 == 0 ? "" : " y " + UNIDADES[n % 10]);
        if (texto.endsWith("veintiuno")) {
            return texto.replace("veintiuno", femenino ? "veintiuna" : "veintiún");
        }
        if (texto.endsWith("uno")) {
            return texto.substring(0, texto.length() - 3) + (femenino ? "una" : "un");
        }
        return texto;
    }

    private static List<String> renglones(String texto) {
        return texto.lines().map(String::strip).filter(s -> !s.isEmpty()).toList();
    }

    private static String cantidad(BigDecimal valor) {
        DecimalFormat f = new DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(ES_MX));
        return valor == null ? "" : f.format(valor);
    }

    private static String dinero(BigDecimal valor) {
        DecimalFormat f = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(ES_MX));
        return valor == null ? "" : f.format(valor);
    }

    private static String nulo(String texto) {
        return texto == null ? "" : texto;
    }

    /** La fecha larga de los oficios: «02 de septiembre de 2026». */
    static String fechaLarga(LocalDate fecha) {
        return fecha.format(FECHA_LARGA);
    }
}
