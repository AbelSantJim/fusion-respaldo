package com.example.backend.rescision.service;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.example.backend.rescision.model.DocumentoRescision;
import com.example.backend.rescision.model.EventoRescision;
import com.example.backend.rescision.model.FirmaDocumento;
import com.example.backend.rescision.model.OrdenFalta;
import com.example.backend.rescision.model.RenglonSolicitud;
import com.example.backend.rescision.model.TipoDocumentoRescision;
import com.example.backend.rescision.repository.DocumentosRescisionRepository;
import com.example.backend.rescision.repository.DocumentosRescisionRepository.DatosContrato;
import com.example.backend.rescision.repository.RescisionRepository;
import com.example.backend.rescision.repository.RescisionRepository.FilaRescision;
import com.example.backend.sanciones.excepcion.RecursoNoEncontradoException;
import com.example.backend.sanciones.excepcion.SolicitudInvalidaException;
import com.example.backend.seguimiento.repository.OficioRepository;

/**
 * Documentos en Word de la rescisión (29/12/2026): la solicitud de rescisión a Recursos Materiales, el acta
 * circunstanciada de hechos y el oficio de entrega a Recursos Materiales, uno por rescisión. La plataforma los llena
 * con los datos del contrato y de las órdenes sin recepción con que se inició (las congeladas), y con los textos de los
 * parámetros rescision_solicitud.*, rescision_acta.* y rescision_entrega.* (V105). Farmacia los revisa en pantalla,
 * descarga el Word y lo termina ahí (membrete, firmas): son una sugerencia, no un documento oficial.
 */
@Service
public class DocumentosRescisionService {

    /** Por si falta algún parámetro (mismos textos que V105). */
    private static final Map<String, String> PREDETERMINADOS = Map.ofEntries(
            Map.entry("oficio.prefijo", "HRAEO/DO/SSADT/FARM/"),
            Map.entry("oficio.lugar", "San Bartolo Coyotepec, Oax."),
            Map.entry("rescision_solicitud.asunto", "Solicitud de rescisión de contrato"),
            Map.entry("rescision_solicitud.descripcion_contrato", "contrato abierto para la adquisición consolidada de "
                    + "medicamentos y materiales de curación e insumos para la salud para el ejercicio fiscal {ejercicio}"),
            Map.entry("rescision_acta.ciudad", "Oaxaca de Juárez, Oaxaca"),
            Map.entry("rescision_acta.instalaciones", "HOSPITAL REGIONAL DE ALTA ESPECIALIDAD DE OAXACA"),
            Map.entry("rescision_acta.domicilio", "la calle de Aldama s/n, San Bartolo Coyotepec, Oaxaca"),
            Map.entry("rescision_acta.hora_inicio", "14:00"),
            Map.entry("rescision_acta.hora_fin", "15:00"),
            Map.entry("rescision_entrega.asunto", "ENTREGA DEL OFICIO PARA LA RESCISIÓN DE CONTRATO."));

    private static final int MAXIMO_FIRMAS = 6;

    private final RescisionRepository rescisiones;
    private final DocumentosRescisionRepository repository;
    private final OficioRepository oficios;
    private final GeneradorDocumentosRescision generador;

    public DocumentosRescisionService(RescisionRepository rescisiones, DocumentosRescisionRepository repository,
                                      OficioRepository oficios, GeneradorDocumentosRescision generador) {
        this.rescisiones = rescisiones;
        this.repository = repository;
        this.oficios = oficios;
        this.generador = generador;
    }

    /** Datos sugeridos del documento, para revisarlos en pantalla antes de descargar. */
    public DocumentoRescision datos(long rescisionId, TipoDocumentoRescision tipo) {
        FilaRescision fila = rescisiones.rescision(rescisionId).orElseThrow(() ->
                new RecursoNoEncontradoException("No existe la rescisión " + rescisionId + "."));
        List<EventoRescision> eventos = rescisiones.eventos(rescisionId);
        Map<String, String> p = parametros();
        LocalDate hoy = LocalDate.now();
        LocalDate fecha = ultimo(eventos, tipo).map(EventoRescision::fecha).orElse(hoy);
        String contrato = fila.contrato().numero();
        String proveedor = fila.proveedorNombre();
        String numeroNuevo = valor(p, "oficio.prefijo") + "___/" + hoy.getYear();
        List<String> avisos = new ArrayList<>();

        return switch (tipo) {
            case SOLICITUD -> {
                List<RenglonSolicitud> renglones = renglones(rescisionId);
                if (renglones.isEmpty()) {
                    avisos.add("La rescisión no tiene órdenes sin recepción: la tabla va vacía. Llénala en Word.");
                }
                DatosContrato dc = repository.contrato(fila.contrato());
                int ejercicio = dc.ejercicio() != null ? dc.ejercicio() : fila.fechaInicio().getYear();
                if (dc.procedimiento() == null) {
                    avisos.add("El contrato no tiene número de procedimiento en el ERP: escríbelo.");
                }
                String vigencia;
                if (dc.hasta() != null) {
                    LocalDate desde = dc.desde() != null ? dc.desde() : LocalDate.of(ejercicio, 1, 1);
                    vigencia = "del " + GeneradorDocumentosRescision.fechaLarga(desde) + " al "
                            + GeneradorDocumentosRescision.fechaLarga(dc.hasta());
                } else {
                    vigencia = "del 01 de enero al 31 de diciembre de " + ejercicio;
                    avisos.add("El ERP no trae la vigencia del contrato: se propone la del ejercicio " + ejercicio
                            + ". Revísala.");
                }
                Optional<String> correos = repository.correosProveedor(fila.contrato().proveedor());
                if (correos.isEmpty()) {
                    avisos.add("No hay correo del proveedor en la plataforma: escribe los correos señalados en el "
                            + "contrato.");
                }
                String numero = ultimo(eventos, tipo).map(EventoRescision::documento).filter(s -> !s.isBlank())
                        .orElse(numeroNuevo);
                yield new DocumentoRescision(tipo, numero, fecha, valor(p, "oficio.lugar"),
                        valor(p, "rescision_solicitud.asunto"), valor(p, "rescision_solicitud.destinatario_nombre"),
                        renglonesDe(valor(p, "rescision_solicitud.destinatario_cargo")), null, contrato, proveedor,
                        dc.procedimiento(),
                        valor(p, "rescision_solicitud.descripcion_contrato").replace("{ejercicio}",
                                String.valueOf(ejercicio)),
                        vigencia, valor(p, "rescision_solicitud.correo_rm"), correos.orElse(""), null, null, null,
                        null, null, null, firmas(p, "rescision_solicitud.firma"), null, renglones, List.of(),
                        avisos);
            }
            case ACTA -> {
                List<String> claves = claves(renglones(rescisionId));
                if (claves.isEmpty()) {
                    avisos.add("La rescisión no tiene órdenes sin recepción: escribe en Word las claves que no se "
                            + "entregaron.");
                }
                yield new DocumentoRescision(tipo, null, fecha, null, null, null, null, null, contrato, proveedor,
                        null, null, null, null, null, valor(p, "rescision_acta.ciudad"),
                        valor(p, "rescision_acta.instalaciones"), valor(p, "rescision_acta.domicilio"),
                        valor(p, "rescision_acta.hora_inicio"), valor(p, "rescision_acta.hora_fin"), null,
                        firmas(p, "rescision_acta.firma"), null, List.of(), claves, avisos);
            }
            case ENTREGA -> {
                String solicitud = ultimo(eventos, TipoDocumentoRescision.SOLICITUD)
                        .map(EventoRescision::documento).filter(s -> !s.isBlank()).orElse("");
                if (solicitud.isEmpty()) {
                    avisos.add("Todavía no se registra el paso «Oficio de Farmacia»: escribe el número de la "
                            + "solicitud de rescisión.");
                }
                yield new DocumentoRescision(tipo, numeroNuevo, fecha, valor(p, "oficio.lugar"),
                        valor(p, "rescision_entrega.asunto"), valor(p, "rescision_entrega.destinatario_nombre"),
                        renglonesDe(valor(p, "rescision_entrega.destinatario_cargo")),
                        valor(p, "rescision_entrega.saludo"), contrato, proveedor, null, null, null, null, null,
                        null, null, null, null, null, solicitud, firmas(p, "rescision_entrega.firma"),
                        renglonesDe(valor(p, "rescision_entrega.ccp")), List.of(), List.of(), avisos);
            }
        };
    }

    /**
     * El Word del documento con los datos que revisó Farmacia. La tabla de la solicitud y las claves del acta se vuelven
     * a leer de la plataforma (no viajan del navegador).
     */
    public byte[] generar(long rescisionId, TipoDocumentoRescision tipo, DocumentoRescision capturado) {
        if (capturado == null) {
            throw new SolicitudInvalidaException("Faltan los datos del documento.");
        }
        if (capturado.fecha() == null) {
            throw new SolicitudInvalidaException("Falta la fecha del documento.");
        }
        DocumentoRescision base = datos(rescisionId, tipo);
        boolean oficio = tipo != TipoDocumentoRescision.ACTA;
        boolean solicitud = tipo == TipoDocumentoRescision.SOLICITUD;
        boolean acta = tipo == TipoDocumentoRescision.ACTA;
        boolean entrega = tipo == TipoDocumentoRescision.ENTREGA;
        if (acta) {
            hora(capturado.horaInicio(), "la hora en que se abre el acta");
            hora(capturado.horaFin(), "la hora en que se cierra el acta");
        }
        List<FirmaDocumento> firmas = validarFirmas(capturado.firmas());
        DocumentoRescision limpio = new DocumentoRescision(tipo,
                oficio ? texto(capturado.numero(), 80, "el número de oficio") : null,
                capturado.fecha(),
                oficio ? texto(capturado.lugar(), 120, "el lugar") : null,
                oficio ? texto(capturado.asunto(), 300, "el asunto") : null,
                oficio ? texto(capturado.destinatarioNombre(), 150, "a quién va dirigido") : null,
                oficio ? opcional(capturado.destinatarioCargo(), 300) : null,
                entrega ? opcional(capturado.saludo(), 200) : null,
                texto(capturado.contrato(), 150, "el contrato"),
                texto(capturado.proveedor(), 200, "el proveedor"),
                solicitud ? opcional(capturado.procedimiento(), 100) : null,
                solicitud ? texto(capturado.descripcionContrato(), 500, "la descripción del contrato") : null,
                solicitud ? texto(capturado.vigencia(), 200, "la vigencia del contrato") : null,
                solicitud ? texto(capturado.correoRm(), 200, "el correo de Recursos Materiales") : null,
                solicitud ? opcional(capturado.correosProveedor(), 500) : null,
                acta ? texto(capturado.ciudad(), 150, "la ciudad") : null,
                acta ? texto(capturado.instalaciones(), 200, "las instalaciones") : null,
                acta ? texto(capturado.domicilio(), 300, "el domicilio") : null,
                acta ? capturado.horaInicio().strip() : null,
                acta ? capturado.horaFin().strip() : null,
                entrega ? texto(capturado.oficioSolicitud(), 80, "el número de la solicitud de rescisión") : null,
                firmas,
                entrega ? opcional(capturado.ccp(), 800) : null,
                base.renglones(), base.claves(), List.of());
        return generador.generar(limpio);
    }

    // ------------------------------------------------------------------ Datos

    /** Renglones de las órdenes sin recepción con que se inició la rescisión (las congeladas). */
    private List<RenglonSolicitud> renglones(long rescisionId) {
        List<RenglonSolicitud> renglones = new ArrayList<>();
        List<OrdenFalta> faltas = new ArrayList<>(rescisiones.faltasCongeladas(rescisionId).stream()
                .filter(o -> "SIN_RECEPCION".equals(o.tipo())).toList());
        // Las más antiguas primero, como se enviaron
        faltas.sort((a, b) -> a.limiteNatural().compareTo(b.limiteNatural()));
        for (OrdenFalta o : faltas) {
            renglones.addAll(repository.renglones(o.pedidoId(), o.ordenSuministro(), o.limiteNatural()));
        }
        return renglones;
    }

    private static List<String> claves(List<RenglonSolicitud> renglones) {
        Set<String> claves = new LinkedHashSet<>();
        renglones.forEach(r -> claves.add(r.clave()));
        return List.copyOf(claves);
    }

    /** El último registro del paso del documento (o de una corrección). */
    private static Optional<EventoRescision> ultimo(List<EventoRescision> eventos, TipoDocumentoRescision tipo) {
        EventoRescision ultimo = null;
        for (EventoRescision e : eventos) {
            if (e.etapa() == tipo.etapa()) {
                ultimo = e;
            }
        }
        return Optional.ofNullable(ultimo);
    }

    private Map<String, String> parametros() {
        Map<String, String> p = new java.util.HashMap<>();
        oficios.parametros("oficio").forEach((k, v) -> p.put("oficio." + k, v));
        for (String prefijo : List.of("rescision_solicitud", "rescision_acta", "rescision_entrega")) {
            oficios.parametros(prefijo).forEach((k, v) -> p.put(prefijo + "." + k, v));
        }
        return p;
    }

    private static String valor(Map<String, String> p, String clave) {
        return p.getOrDefault(clave, PREDETERMINADOS.getOrDefault(clave, ""));
    }

    /** prefijo1, prefijo2, … : «NOMBRE|cargo|cargo». */
    private static List<FirmaDocumento> firmas(Map<String, String> p, String prefijo) {
        List<FirmaDocumento> firmas = new ArrayList<>();
        for (int i = 1; i <= MAXIMO_FIRMAS; i++) {
            String valor = p.get(prefijo + i);
            if (valor == null || valor.isBlank()) {
                continue;
            }
            String[] partes = valor.split("\\|", 2);
            firmas.add(new FirmaDocumento(partes[0].strip(), partes.length > 1 ? renglonesDe(partes[1]) : ""));
        }
        return firmas;
    }

    /** En los parámetros, | separa renglones. */
    private static String renglonesDe(String valor) {
        return valor.replace("|", "\n");
    }

    // ------------------------------------------------------------------ Validación

    private static List<FirmaDocumento> validarFirmas(List<FirmaDocumento> firmas) {
        List<FirmaDocumento> limpias = new ArrayList<>();
        for (FirmaDocumento f : firmas == null ? List.<FirmaDocumento>of() : firmas) {
            if (f == null || (opcional(f.nombre(), 150).isEmpty() && opcional(f.cargo(), 300).isEmpty())) {
                continue;
            }
            limpias.add(new FirmaDocumento(texto(f.nombre(), 150, "el nombre de quien firma"), opcional(f.cargo(), 300)));
        }
        if (limpias.isEmpty()) {
            throw new SolicitudInvalidaException("Falta quién firma.");
        }
        if (limpias.size() > MAXIMO_FIRMAS) {
            throw new SolicitudInvalidaException("El documento lleva como máximo " + MAXIMO_FIRMAS + " firmas.");
        }
        return limpias;
    }

    private static void hora(String valor, String nombre) {
        try {
            GeneradorDocumentosRescision.hora(valor);
        } catch (DateTimeParseException ex) {
            throw new SolicitudInvalidaException("Escribe " + nombre + " como HH:mm (por ejemplo 14:00).");
        }
    }

    private static String texto(String valor, int maximo, String nombre) {
        String limpio = opcional(valor, maximo);
        if (limpio.isEmpty()) {
            throw new SolicitudInvalidaException("Falta " + nombre + ".");
        }
        return limpio;
    }

    private static String opcional(String valor, int maximo) {
        String limpio = valor == null ? "" : valor.strip();
        if (limpio.length() > maximo) {
            throw new SolicitudInvalidaException("Un texto del documento pasa de " + maximo + " caracteres.");
        }
        return limpio;
    }
}
