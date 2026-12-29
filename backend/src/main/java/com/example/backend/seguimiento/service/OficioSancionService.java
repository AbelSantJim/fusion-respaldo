package com.example.backend.seguimiento.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Service;

import com.example.backend.sanciones.excepcion.ConflictoException;
import com.example.backend.sanciones.excepcion.RecursoNoEncontradoException;
import com.example.backend.sanciones.excepcion.SolicitudInvalidaException;
import com.example.backend.sanciones.model.SancionPedido;
import com.example.backend.sanciones.model.TipoOficio;
import com.example.backend.sanciones.service.ServicioSanciones;
import com.example.backend.seguimiento.model.DatosOficio;
import com.example.backend.seguimiento.model.EncabezadoOficio;
import com.example.backend.seguimiento.model.Expediente;
import com.example.backend.seguimiento.model.RenglonOficio;
import com.example.backend.seguimiento.repository.OficioRepository;
import com.example.backend.seguimiento.repository.OficioRepository.EntradaRenglon;
import com.example.backend.seguimiento.repository.OficioRepository.PedidoOficio;
import com.example.backend.seguimiento.repository.OficioRepository.RenglonPedido;

/**
 * Oficios de Farmacia en Word: el de atraso, que se envía a Recursos Materiales, y el de cancelación (órdenes de
 * suministro de las que no llegó nada), dirigido a la Dirección Médica y a la Dirección de Operaciones. La plataforma los
 * llena con los datos del pedido y Farmacia los revisa antes de firmarlos: son una sugerencia, no un documento oficial.
 * Ninguno lleva el monto de la sanción: lo calcula y decide Recursos Materiales.
 */
@Service
public class OficioSancionService {

    /** Mismos textos que el oficio que usa Farmacia, por si falta algún parámetro oficio.*. */
    private static final Map<String, String> PREDETERMINADOS = Map.of(
            "prefijo", "HRAEO/DO/SSADT/FARM/",
            "lugar", "San Bartolo Coyotepec, Oax.",
            "asunto", "Envío información para aplicación de penas convencionales.",
            "solicitud", "pena convencional");

    private final OficioRepository repository;
    private final ServicioSanciones sanciones;
    private final SeguimientoService seguimiento;
    private final GeneradorOficioWord generador;

    public OficioSancionService(OficioRepository repository, ServicioSanciones sanciones, SeguimientoService seguimiento,
                                GeneradorOficioWord generador) {
        this.repository = repository;
        this.sanciones = sanciones;
        this.seguimiento = seguimiento;
        this.generador = generador;
    }

    /** Datos sugeridos para el oficio de atraso del pedido. */
    public DatosOficio datos(long pedidoId) {
        return datos(pedidoId, TipoOficio.ATRASO);
    }

    /** Datos sugeridos para el oficio del pedido de ese tipo (para revisarlos en pantalla antes de descargar). */
    public DatosOficio datos(long pedidoId, TipoOficio tipo) {
        return datos(pedidoId, tipo, null);
    }

    /**
     * expedienteId: el oficio ya emitido que se vuelve a descargar. Importa en el de deductiva, porque un pedido puede
     * tener varios (cada uno con sus órdenes); sin él, el de deductiva lleva las canceladas que todavía no salen en uno.
     */
    public DatosOficio datos(long pedidoId, TipoOficio tipo, Long expedienteId) {
        return datos(pedidoId, tipo, expedienteId, null);
    }

    /**
     * ordenSuministro: la orden del oficio de pena que todavía no se emite ('' = sin orden capturada). Con expediente se
     * toma la del expediente (null en los anteriores a V18, que abarcan todo el pedido).
     */
    public DatosOficio datos(long pedidoId, TipoOficio tipo, Long expedienteId, String ordenSuministro) {
        PedidoOficio pedido = repository.pedido(pedidoId)
                .orElseThrow(() -> new RecursoNoEncontradoException("No existe el pedido " + pedidoId + "."));
        Optional<Expediente> expediente = expedienteId == null ? Optional.empty()
                : Optional.of(seguimiento.detalle(expedienteId));
        if (expediente.isPresent() && (expediente.get().pedidoId() != pedidoId || expediente.get().tipo() != tipo)) {
            throw new SolicitudInvalidaException("El expediente " + expedienteId + " no corresponde a ese oficio de "
                    + "este pedido.");
        }
        String orden = tipo == TipoOficio.DEDUCTIVA ? null
                : expediente.isPresent() ? expediente.get().ordenSuministro() : ordenSuministro;
        List<RenglonPedido> delPedido = repository.renglones(pedidoId, tipo, expediente.map(Expediente::id).orElse(null),
                orden);
        List<RenglonOficio> renglones;
        if (tipo == TipoOficio.DEDUCTIVA) {
            if (delPedido.isEmpty()) {
                throw new ConflictoException("El pedido no tiene órdenes de suministro canceladas pendientes de oficio.");
            }
            renglones = renglonesDeductiva(delPedido, pedido.fechaEntrega());
        } else {
            SancionPedido sancion = sanciones.detalle((int) pedidoId, tipo, orden);
            if (!sancion.aplica()) {
                throw new ConflictoException("La orden no tiene sanción por atraso: " + sancion.motivo());
            }
            // Lo que falta lleva los días de atraso hasta hoy (o hasta la fecha del oficio ya emitido)
            LocalDate hasta = expediente.map(Expediente::fechaOficioFarmacia).orElse(LocalDate.now());
            renglones = renglones(delPedido, pedido.fechaEntrega(), hasta);
        }
        BigDecimal total = renglones.stream().map(RenglonOficio::importe).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new DatosOficio(pedido.id(), pedido.folio(), pedido.proveedor(), pedido.contrato(),
                sugerido(expediente, tipo), renglones, total, avisos(pedido, renglones, tipo), tipo);
    }

    /** El oficio de atraso en Word (.docx) con el encabezado que capturó Farmacia. */
    public byte[] generar(long pedidoId, EncabezadoOficio encabezado) {
        return generar(pedidoId, TipoOficio.ATRASO, encabezado);
    }

    /** El oficio en Word (.docx) del tipo indicado, con el encabezado que capturó Farmacia. */
    public byte[] generar(long pedidoId, TipoOficio tipo, EncabezadoOficio encabezado) {
        return generar(pedidoId, tipo, null, encabezado);
    }

    public byte[] generar(long pedidoId, TipoOficio tipo, Long expedienteId, EncabezadoOficio encabezado) {
        return generar(pedidoId, tipo, expedienteId, null, encabezado);
    }

    public byte[] generar(long pedidoId, TipoOficio tipo, Long expedienteId, String ordenSuministro,
                          EncabezadoOficio encabezado) {
        EncabezadoOficio limpio = validar(encabezado);
        DatosOficio d = datos(pedidoId, tipo, expedienteId, ordenSuministro);
        return generador.generar(limpio, conFechas(d, encabezado.fechasEntrega()));
    }

    /**
     * La tabla con las fechas de entrega que capturó Farmacia (null = la del ERP); los días de atraso se vuelven a contar
     * desde la fecha límite.
     */
    static DatosOficio conFechas(DatosOficio d, List<LocalDate> fechas) {
        if (fechas == null || fechas.isEmpty()) {
            return d;
        }
        List<RenglonOficio> filas = new ArrayList<>();
        for (int i = 0; i < d.renglones().size(); i++) {
            RenglonOficio r = d.renglones().get(i);
            LocalDate f = i < fechas.size() ? fechas.get(i) : null;
            if (f != null && r.fechaLimite() != null && f.isBefore(r.fechaLimite().minusYears(1))) {
                throw new SolicitudInvalidaException("La fecha de entrega del renglón " + (i + 1) + " no es válida.");
            }
            filas.add(f == null ? r : new RenglonOficio(r.clave(), r.descripcion(), r.ordenSuministro(), r.fechaLimite(),
                    f, r.cantidadSolicitada(), r.cantidadRecibida(), r.factura(), dias(r.fechaLimite(), f),
                    r.importe(), r.movimiento()));
        }
        return new DatosOficio(d.pedidoId(), d.pedido(), d.proveedor(), d.contrato(), d.encabezado(), filas, d.totalImporte(),
                d.avisos(), d.tipo());
    }

    /**
     * Renglones del oficio de cancelación: uno por renglón del pedido de las órdenes canceladas, con lo solicitado, lo
     * recibido (nada, porque solo se cancela lo que no llegó) y el importe de lo solicitado.
     */
    static List<RenglonOficio> renglonesDeductiva(List<RenglonPedido> pedido, LocalDate fechaLimite) {
        List<RenglonOficio> filas = new ArrayList<>();
        for (RenglonPedido r : pedido) {
            BigDecimal recibido = r.entradas().stream().map(EntradaRenglon::cantidad)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            // Importe de lo que ya no se recibirá: lo pedido menos lo que llegó (28/12/2026)
            BigDecimal falta = r.cantidad().subtract(recibido).max(BigDecimal.ZERO);
            filas.add(new RenglonOficio(r.clave(), r.descripcion(), r.ordenSuministro(), fechaLimite, null,
                    r.cantidad(), recibido, null, null, importe(falta, r.costo()), null));
        }
        return filas;
    }

    /**
     * Renglones de la tabla del oficio: cada entrada que llegó después de la fecha límite (las que llegaron a tiempo no
     * se sancionan) y, por cada renglón del pedido que no se entregó completo, uno "sin entrega" con lo pendiente al corte.
     * Los días cuentan como en el cálculo de sanciones: el día en que llegó la entrada todavía se sanciona.
     */
    static List<RenglonOficio> renglones(List<RenglonPedido> pedido, LocalDate fechaLimite, LocalDate hasta) {
        List<RenglonOficio> filas = new ArrayList<>();
        for (RenglonPedido r : pedido) {
            BigDecimal recibido = BigDecimal.ZERO;
            for (EntradaRenglon e : r.entradas()) {
                recibido = recibido.add(e.cantidad());
                if (e.fecha() != null && !e.fecha().isAfter(fechaLimite)) {
                    continue;
                }
                filas.add(new RenglonOficio(r.clave(), r.descripcion(), r.ordenSuministro(), fechaLimite, e.fecha(),
                        r.cantidad(), e.cantidad(), e.factura(), dias(fechaLimite, e.fecha()),
                        importe(e.cantidad(), r.costo()), e.movimiento()));
            }
            BigDecimal pendiente = r.cantidad().subtract(recibido);
            if (pendiente.signum() > 0) {
                filas.add(new RenglonOficio(r.clave(), r.descripcion(), r.ordenSuministro(), fechaLimite, null,
                        r.cantidad(), BigDecimal.ZERO, null, dias(fechaLimite, hasta),
                        importe(pendiente, r.costo()), null));
            }
        }
        return filas;
    }

    /**
     * Días reales de atraso, sin tope (el oficio los reporta así; la pena se cobra como máximo por los días del contrato).
     * El día en que llega cuenta.
     */
    private static Integer dias(LocalDate limite, LocalDate hasta) {
        return hasta == null || limite == null ? null : (int) Math.max(0, ChronoUnit.DAYS.between(limite, hasta));
    }

    private static BigDecimal importe(BigDecimal cantidad, BigDecimal costo) {
        return cantidad.multiply(costo).setScale(2, RoundingMode.HALF_UP);
    }

    private List<String> avisos(PedidoOficio pedido, List<RenglonOficio> renglones, TipoOficio tipo) {
        List<String> avisos = new ArrayList<>();
        if (pedido.contrato() == null) {
            avisos.add("El pedido no tiene número de contrato en el ERP: complétalo en el oficio.");
        }
        if (tipo == TipoOficio.DEDUCTIVA) {
            if (renglones.stream().anyMatch(r -> r.cantidadRecibida().signum() > 0)) {
                avisos.add("Llegó una parte de alguna orden cancelada: el importe es solo de lo que ya no se recibirá.");
            }
            return avisos;
        }
        // Un renglón con movimiento es una entrada; sin movimiento, lo que quedó sin entregar.
        long sinFactura = renglones.stream().filter(r -> r.movimiento() != null && r.factura() == null).count();
        if (sinFactura > 0) {
            avisos.add(sinFactura + " entrada(s) sin factura en la plataforma: escríbela en el oficio (la sincronización "
                    + "nocturna trae las facturas del ERP).");
        }
        long sinEntrega = renglones.stream().filter(r -> r.movimiento() == null).count();
        if (sinEntrega > 0) {
            avisos.add(sinEntrega + " clave(s) no se entregaron completas: van como \"SIN ENTREGA\" con lo que falta y los "
                    + "días de atraso hasta hoy.");
        }
        if (renglones.stream().anyMatch(r -> r.diasSancion() == null)) {
            avisos.add("Hay entradas sin fecha capturada en el ERP: revisa la fecha de entrega y los días de sanción.");
        }
        return avisos;
    }

    private EncabezadoOficio sugerido(Optional<Expediente> expediente, TipoOficio tipo) {
        Map<String, String> p = repository.parametros("oficio");
        // El de deductiva toma sus propios textos (oficio_deductiva.*) y, si falta alguno, el del oficio de pena
        Map<String, String> c = tipo == TipoOficio.DEDUCTIVA ? repository.parametros("oficio_deductiva") : Map.of();
        LocalDate hoy = LocalDate.now();
        String numero = expediente.map(Expediente::oficioFarmacia)
                .orElse(valor(p, c, "prefijo") + "___/" + hoy.getYear());
        LocalDate fecha = expediente.map(Expediente::fechaOficioFarmacia).orElse(hoy);
        return new EncabezadoOficio(numero, fecha, valor(p, c, "lugar"), valor(p, c, "asunto"),
                valor(p, c, "destinatario_nombre"), renglonesDe(valor(p, c, "destinatario_cargo")),
                valor(p, c, "firmante_nombre"), renglonesDe(valor(p, c, "firmante_cargo")),
                renglonesDe(valor(p, c, "ccp")), valor(p, c, "elaboro"), valor(p, c, "solicitud"),
                tipo == TipoOficio.DEDUCTIVA ? valor(p, c, "parrafo") : "");
    }

    private static String valor(Map<String, String> generales, Map<String, String> propios, String clave) {
        return propios.getOrDefault(clave, generales.getOrDefault(clave, PREDETERMINADOS.getOrDefault(clave, "")));
    }

    /** En los parámetros, | separa renglones. */
    private static String renglonesDe(String valor) {
        return valor.replace("|", "\n");
    }

    private static EncabezadoOficio validar(EncabezadoOficio e) {
        if (e == null) {
            throw new SolicitudInvalidaException("Faltan los datos del oficio.");
        }
        if (e.fecha() == null) {
            throw new SolicitudInvalidaException("Falta la fecha del oficio.");
        }
        return new EncabezadoOficio(
                texto(e.numero(), 80, "el número de oficio"), e.fecha(),
                texto(e.lugar(), 120, "el lugar"), texto(e.asunto(), 300, "el asunto"),
                texto(e.destinatarioNombre(), 150, "el destinatario"), opcional(e.destinatarioCargo(), 300),
                texto(e.firmanteNombre(), 150, "quién firma"), opcional(e.firmanteCargo(), 150),
                opcional(e.ccp(), 600), opcional(e.elaboro(), 150), opcional(e.solicitud(), 200),
                opcional(e.parrafo(), 600), e.fechasEntrega());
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
            throw new SolicitudInvalidaException("Un texto del oficio pasa de " + maximo + " caracteres.");
        }
        return limpio;
    }
}
