package com.example.backend.sanciones.service;

import com.example.backend.contratos.service.ServicioCondicionesSancion;
import com.example.backend.sanciones.model.GarantiaSancion;
import com.example.backend.sanciones.model.OrdenSancion;
import com.example.backend.sanciones.model.PedidoConPena;
import com.example.backend.sanciones.model.ResumenSancion;
import com.example.backend.sanciones.model.SancionClave;
import com.example.backend.sanciones.model.SancionPedido;
import com.example.backend.sanciones.model.SancionVigente;
import com.example.backend.sanciones.model.TipoOficio;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Sanciones de pedidos atrasados (módulo de SIGEPA): pena convencional y deducción (ver {@link CalculadoraSanciones}).
 * La plataforma solo las reporta; nada se guarda: se calcula en cada consulta con la fecha del servidor. Lee las copias
 * de Intelisis (intelisis_*), las condiciones por contrato (V97), los parámetros y los días inhábiles (V96) y las
 * decisiones de Farmacia sobre cada orden de suministro (V100). Lo usan Proveedores, Pedidos y Seguimiento de sanciones.
 * <p>
 * Flujo de Farmacia (28/12/2026, revisado el 30/12/2026): la sanción corre desde el día siguiente a la fecha límite
 * natural (fecha requerida + 15) y se cobran como máximo los días del contrato (4 si no tiene). El día siguiente es el de
 * decisión: de cada orden de suministro que no llegó completa, Farmacia decide si la cancela o la espera hasta una fecha
 * (prórroga; se sugieren 45 días). En los dos casos, lo que faltaba ese día va al oficio de deductiva del pedido. La pena
 * convencional es solo de lo que llegó tarde (también en la prórroga) y su oficio sale cuando la orden se cierra: llegó
 * completa, se canceló o se acabó la prórroga. Si la prórroga termina sin que llegue completa, la orden queda cancelada
 * («Excedió la prórroga de tiempo adicional»); lo que llegue después ya no cuenta. Si Farmacia decidió alguna orden, la
 * sanción se conserva aunque después se cancele el pedido en Intelisis; de ese pedido solo cuentan las órdenes decididas.
 */
@Service
public class ServicioSanciones {

    /** Días naturales que tiene el proveedor desde la fecha requerida (proceso de Farmacia, 11/12/2026). */
    public static final int DIAS_PLAZO = 15;

    /** Fecha límite de la sanción del pedido p: fecha requerida + 15 días naturales; sin fecha requerida, la de Intelisis. */
    public static final String LIMITE = "ISNULL(DATEADD(day, " + DIAS_PLAZO + ", p.fecha_requerida), p.fecha_entrega)";

    /**
     * Pedido p que puede tener sanciones: no cancelado ni sin afectar en Intelisis. Excepción (16/12/2026): si Farmacia
     * decidió alguna de sus órdenes de suministro en la plataforma (cancelarla o esperarla), la sanción se conserva aunque
     * después se cancele el pedido en Intelisis (de ese pedido solo cuentan las órdenes decididas, ver sancionables).
     */
    public static final String SANCIONABLE = "(p.estatus NOT IN ('CANCELADO', 'SINAFECTAR')"
            + " OR (p.estatus = 'CANCELADO' AND EXISTS (SELECT 1 FROM decision_orden_suministro dx"
            + " WHERE dx.pedido_compra_id = p.compra_id AND dx.baja_en IS NULL)))";

    /** Orden de suministro del renglón pr como se guarda en decision_orden_suministro ('' si no tiene). */
    private static final String ORDEN = "ISNULL(LTRIM(RTRIM(pr.orden_suministro)), '')";

    /**
     * Decisión vigente sobre la orden del renglón pr (dc: cancelarla o esperarla) y, si lo que faltaba ya salió en un
     * oficio de deductiva, ese expediente (sx). Hay a lo más una decisión vigente por pedido y orden (índice único): el
     * LEFT JOIN no repite renglones.
     */
    private static final String JOIN_DECISION = " LEFT JOIN decision_orden_suministro dc"
            + " ON dc.pedido_compra_id = pr.compra_id AND dc.orden_suministro = " + ORDEN + " AND dc.baja_en IS NULL"
            + " LEFT JOIN sancion_expediente sx ON sx.id = dc.expediente_id AND sx.baja_en IS NULL";

    /**
     * Cantidad que se sanciona del renglón pr: sin lo cancelado en Intelisis, salvo en las órdenes que Farmacia ya decidió
     * (dc), donde cuenta lo que se pidió aunque Intelisis cancele después las cantidades.
     */
    private static final String CANTIDAD = "(pr.cantidad - CASE WHEN dc.id IS NULL THEN pr.cancelada ELSE 0 END)";

    /** Solo pedidos de farmacia (partida 25301), como la pantalla Pedidos. */
    private static final String SOLO_MEDICINAS = "EXISTS (SELECT 1 FROM v_pedido_partida dm"
            + " WHERE dm.compra_id = p.compra_id AND dm.partida = '25301')";

    /** Diferencia aceptada entre la garantía de Intelisis y el porcentaje calculado (redondeos de captura). */
    private static final BigDecimal TOLERANCIA_GARANTIA = BigDecimal.ONE;
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final int TAMANO_LOTE = 1000;

    private static final String ESTADO_SIGUE = "SIGUE_ATRASADO";
    private static final String ESTADO_DEDUCTIVA = "ORDENES_DECIDIDAS";
    private static final String ESTADO_COMPLETO = "ENTREGADO_CON_ATRASO";
    private static final String ESTADO_ORDEN_CANCELADA = "ORDEN_CANCELADA";
    private static final String ESTADO_EN_PRORROGA = "EN_PRORROGA";
    private static final String ESTADO_EXCEDIO_PRORROGA = "EXCEDIO_PRORROGA";

    /**
     * Decisión vigente de Farmacia sobre una orden de suministro: CANCELAR (tipoCancelacion FARMACIA o EXCEDIO_PRORROGA)
     * o SANCIONAR (esperar hasta esperarHasta).
     */
    private record Decision(String decision, LocalDate esperarHasta, String tipoCancelacion) {}

    public record Parametros(LocalDate desde, BigDecimal pena, BigDecimal deduccion, int diasMaximos,
                             BigDecimal porcentajeGarantia) {}

    /**
     * Encabezado de un pedido para la sanción. limite = fecha requerida + 15 (o la de Intelisis). diasMaximos y
     * porcentajePena: los del contrato del pedido o, si no tiene, los predeterminados.
     */
    public record Encabezado(int id, String folio, String estatus, LocalDate fechaEntrega, LocalDate limite,
                             LocalDate fechaConclusion, Integer contratoId, int diasMaximos, BigDecimal porcentajePena,
                             LocalDate fechaRequerida) {}

    /** Un pedido con sanción: su encabezado y el cálculo. */
    public record Resultado(Encabezado pedido, CalculadoraSanciones.Calculo calculo) {}

    /** Proveedor, contrato y órdenes de suministro (distintas, en orden de renglón) de un pedido. */
    private record DatosAviso(String proveedor, String contrato, String ordenesSuministro) {}

    private record Garantia(String folio, BigDecimal montoGarantia) {}

    private final JdbcTemplate jdbc;
    private final ServicioCondicionesSancion condiciones;

    public ServicioSanciones(JdbcTemplate jdbc, ServicioCondicionesSancion condiciones) {
        this.jdbc = jdbc;
        this.condiciones = condiciones;
    }

    public Parametros parametros() {
        Map<String, String> v = new HashMap<>();
        jdbc.query("SELECT clave, valor FROM sancion_parametro WHERE clave LIKE 'sanciones.%'",
                rs -> { v.put(rs.getString(1), rs.getString(2).trim()); });
        return new Parametros(LocalDate.parse(v.getOrDefault("sanciones.desde", "2026-01-01")),
                new BigDecimal(v.getOrDefault("sanciones.pena_porcentaje", "2.5")),
                new BigDecimal(v.getOrDefault("sanciones.deduccion_porcentaje", "10")),
                Integer.parseInt(v.getOrDefault("sanciones.dias_maximos", "4")),
                new BigDecimal(v.getOrDefault("sanciones.garantia_porcentaje", "10")));
    }

    public Set<LocalDate> diasInhabiles() {
        Set<LocalDate> dias = new HashSet<>();
        jdbc.query("SELECT fecha FROM dia_inhabil", rs -> { dias.add(rs.getDate(1).toLocalDate()); });
        return dias;
    }

    /** Día de sanción: 1 el día siguiente a la fecha límite natural; 0 o negativo si todavía no vence. */
    public static int diaSancion(LocalDate limiteNatural, LocalDate hoy) {
        return (int) ChronoUnit.DAYS.between(limiteNatural, hoy);
    }

    /**
     * Sanción de cada pedido indicado que la tiene (todas sus claves, canceladas o no): sancionable, con fecha límite
     * desde sanciones.desde y ya vencida, y al menos un día de atraso con algo pendiente. Los demás no vienen en el mapa.
     */
    public Map<Integer, Resultado> calcular(List<Integer> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        Parametros par = parametros();
        Set<LocalDate> inhabiles = diasInhabiles();
        LocalDate hoy = LocalDate.now();
        Map<Integer, Resultado> resultado = new LinkedHashMap<>();
        sancionables(ids, par, hoy).forEach((enc, claves) -> calcular(enc, claves, par, inhabiles, hoy)
                .ifPresent(c -> resultado.put(enc.id(), new Resultado(enc, c))));
        return resultado;
    }

    /** Resumen para la columna Sanciones; solo vienen los pedidos que tienen sanciones. */
    public Map<Integer, ResumenSancion> resumenes(List<Integer> ids) {
        Map<Integer, ResumenSancion> resumen = new HashMap<>();
        calcular(ids).forEach((id, r) -> resumen.put(id, new ResumenSancion(r.calculo().diasAtraso(),
                r.calculo().enCurso(), r.calculo().totalPena(), r.calculo().totalDeduccion(), r.pedido().diasMaximos())));
        return resumen;
    }

    /** Detalle día por día de un pedido; si no tiene sanciones responde aplica = false con el motivo. 404 si no existe. */
    public SancionPedido detalle(int id) {
        return detalle(id, null, null);
    }

    /**
     * Detalle de las claves de un oficio: tipo ATRASO, todas (también las de órdenes canceladas) y solo la pena;
     * DEDUCTIVA, solo las de órdenes decididas (canceladas o con prórroga) que todavía no salen en un oficio y solo la
     * deducción; null, todas con ambos montos.
     * ordenSuministro: en el de pena, solo las claves de esa orden ('' = renglones sin orden capturada); null = todas las
     * del tipo.
     */
    public SancionPedido detalle(int id, TipoOficio tipo, String ordenSuministro) {
        Parametros par = parametros();
        Set<LocalDate> inhabiles = diasInhabiles();
        LocalDate hoy = LocalDate.now();
        Encabezado e = encabezados(List.of(id), par, null, null).values().stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No existe un pedido a proveedor con id " + id));
        Optional<CalculadoraSanciones.Calculo> calculo = sancionables(List.of(id), par, hoy).values().stream().findFirst()
                .map(claves -> tipo == null ? claves : delTipo(claves, tipo))
                .map(claves -> ordenSuministro == null ? claves
                        : claves.stream().filter(k -> k.ordenSuministro().equals(ordenSuministro)).toList())
                .filter(claves -> !claves.isEmpty())
                .flatMap(claves -> calcular(e, claves, par, inhabiles, hoy));
        GarantiaSancion garantia = e.contratoId() == null ? null : garantia(e.contratoId(), par);
        if (calculo.isEmpty()) {
            return new SancionPedido(id, e.folio(), false, motivo(e, par, hoy), e.limite(), null, false, 0, 0,
                    e.porcentajePena(), par.deduccion(), BigDecimal.ZERO, BigDecimal.ZERO, null, garantia, List.of(),
                    List.of(), e.fechaEntrega(), e.diasMaximos());
        }
        CalculadoraSanciones.Calculo c = calculo.get();
        // Cada oficio cobra lo suyo: el de pena, solo la pena; el de deductiva, solo la deducción
        BigDecimal pena = tipo == TipoOficio.DEDUCTIVA ? BigDecimal.ZERO : c.totalPena();
        BigDecimal deduccion = tipo == TipoOficio.ATRASO ? BigDecimal.ZERO : c.totalDeduccion();
        List<SancionClave> deLasClaves = tipo == null ? c.claves() : c.claves().stream().map(k -> new SancionClave(
                k.clave(), k.descripcion(), k.cantidad(), k.costo(), k.recibida(), k.pendienteAlCorte(),
                k.ultimaRecepcion(), k.montoMaximoAdjudicado(), k.deduccionDiaria(), k.diasConPena(),
                k.diasConDeduccion(), tipo == TipoOficio.DEDUCTIVA ? BigDecimal.ZERO : k.totalPena(),
                tipo == TipoOficio.ATRASO ? BigDecimal.ZERO : k.totalDeduccion())).toList();
        return new SancionPedido(id, e.folio(), true, null, e.limite(), c.fechaCorte(), c.enCurso(), c.diasAtraso(),
                c.diasHabiles(), e.porcentajePena(), par.deduccion(), pena, deduccion, null, garantia,
                deLasClaves, c.dias(), e.fechaEntrega(), e.diasMaximos());
    }

    // ------------------------------------------------------------------ Seguimiento de sanciones

    /** Oficios por emitir desde sanciones.desde (Seguimiento de sanciones). */
    public List<SancionVigente> vigentesDesdeInicio(LocalDate hoy) {
        return vigentes(hoy, parametros().desde());
    }

    /**
     * Oficios con sanción de pedidos de medicinas con fecha límite desde 'limiteDesde': uno de pena por orden de
     * suministro (canceladas incluidas; solo la pena, y solo si algo llegó tarde o todavía puede llegar) y uno de
     * deductiva por pedido (con lo que faltaba de las órdenes decididas que todavía no salen en un oficio; solo la
     * deducción). Primero los que siguen atrasados y, dentro de cada grupo, del más
     * atrasado al menos. La pena del contrato suma todos los pedidos de su garantía con sanción, de cualquier fecha.
     */
    public List<SancionVigente> vigentes(LocalDate hoy, LocalDate limiteDesde) {
        Parametros par = parametros();
        Set<LocalDate> inhabiles = diasInhabiles();
        LocalDate corte = corteProrrogas(hoy);

        Map<Integer, BigDecimal> penaPorContrato = new HashMap<>();
        Map<Encabezado, List<CalculadoraSanciones.Clave>> incluidos = new LinkedHashMap<>();
        for (List<Integer> lote : lotes(vencidos(par, hoy))) {
            sancionables(lote, par, hoy).forEach((enc, claves) -> {
                Optional<CalculadoraSanciones.Calculo> c = calcular(enc, claves, par, inhabiles, hoy);
                if (c.isEmpty()) {
                    return;
                }
                if (enc.contratoId() != null && c.get().totalPena().signum() > 0) {
                    penaPorContrato.merge(enc.contratoId(), c.get().totalPena(), BigDecimal::add);
                }
                if (!enc.limite().isBefore(limiteDesde)) {
                    incluidos.put(enc, claves);
                }
            });
        }

        List<Integer> ids = incluidos.keySet().stream().map(Encabezado::id).toList();
        Map<Integer, DatosAviso> datos = new HashMap<>();
        Map<Integer, Map<String, Decision>> decisiones = new HashMap<>();
        for (List<Integer> lote : lotes(ids)) {
            datos.putAll(datosAviso(lote));
            decisiones.putAll(decisiones(lote));
        }
        Map<Integer, Garantia> garantias = garantias(List.copyOf(penaPorContrato.keySet()));

        List<SancionVigente> vigentes = new ArrayList<>();
        incluidos.forEach((pedido, claves) -> {
            DatosAviso d = datos.getOrDefault(pedido.id(), new DatosAviso(null, null, null));
            Garantia g = pedido.contratoId() == null ? null : garantias.get(pedido.contratoId());
            BigDecimal penaContrato = g == null ? null : penaPorContrato.getOrDefault(pedido.contratoId(), BigDecimal.ZERO);
            boolean excede = g != null && g.montoGarantia() != null && penaContrato.compareTo(g.montoGarantia()) > 0;
            List<OrdenSancion> ords = ordenes(pedido, claves, d, decisiones.getOrDefault(pedido.id(), Map.of()), par,
                    inhabiles, hoy, corte);
            int porDecidir = (int) ords.stream().filter(OrdenSancion::porDecidir).count();
            int enProrroga = (int) ords.stream().filter(OrdenSancion::enProrroga).count();
            int canceladas = (int) ords.stream().filter(OrdenSancion::cancelada).count();
            // Deductiva: un renglón por pedido con lo que faltaba al decidir de las órdenes decididas (canceladas o con
            // prórroga) que todavía no salen en un oficio
            List<CalculadoraSanciones.Clave> decididas = delTipo(claves, TipoOficio.DEDUCTIVA);
            Optional<CalculadoraSanciones.Calculo> cc = decididas.isEmpty() ? Optional.empty()
                    : calcular(pedido, decididas, par, inhabiles, hoy);
            cc.filter(x -> x.totalDeduccion().signum() > 0).ifPresent(x -> vigentes.add(new SancionVigente(pedido.id(),
                    pedido.folio(), ESTADO_DEDUCTIVA, x.fechaCorte(), d.ordenesSuministro(), d.proveedor(), d.contrato(),
                    pedido.fechaEntrega(), x.diasAtraso(), BigDecimal.ZERO, x.totalDeduccion(),
                    g == null ? null : g.folio(), g == null ? null : g.montoGarantia(), penaContrato, excede,
                    pedido.limite(), porDecidir, pedido.diasMaximos(), TipoOficio.DEDUCTIVA, porDecidir == 0,
                    enProrroga, canceladas, null, diaSancion(pedido.limite(), x.fechaCorte()))));
            // Pena: un renglón por orden de suministro (también las canceladas)
            Map<String, List<CalculadoraSanciones.Clave>> porOrden = new LinkedHashMap<>();
            for (CalculadoraSanciones.Clave k : delTipo(claves, TipoOficio.ATRASO)) {
                porOrden.computeIfAbsent(k.ordenSuministro(), z -> new ArrayList<>()).add(k);
            }
            porOrden.forEach((orden, deLaOrden) -> calcular(pedido, deLaOrden, par, inhabiles, hoy).ifPresent(x -> {
                OrdenSancion o = ords.stream().filter(z -> z.ordenSuministro().equals(orden)).findFirst().orElse(null);
                boolean completa = llegoTodo(x);
                boolean tienePena = x.totalPena().signum() > 0;
                // Cerrada sin que nada llegara tarde: no hay pena que cobrar (solo la deductiva)
                if (!tienePena && (completa || (o != null && o.cancelada()))) {
                    return;
                }
                String estado = completa ? ESTADO_COMPLETO
                        : o == null ? estado(pedido, x)
                        : o.excedioProrroga() ? ESTADO_EXCEDIO_PRORROGA
                        : o.cancelada() ? ESTADO_ORDEN_CANCELADA
                        : o.enProrroga() ? ESTADO_EN_PRORROGA
                        : estado(pedido, x);
                // Se emite cuando la orden se cierra: llegó completa con atraso, se canceló o se acabó la prórroga
                boolean listo = tienePena && (completa || (o != null && o.ameritaOficioDePena()));
                vigentes.add(new SancionVigente(pedido.id(), pedido.folio(), estado, x.fechaCorte(),
                        orden.isEmpty() ? null : orden, d.proveedor(), d.contrato(), pedido.fechaEntrega(),
                        x.diasAtraso(), x.totalPena(), BigDecimal.ZERO, g == null ? null : g.folio(),
                        g == null ? null : g.montoGarantia(), penaContrato, excede, pedido.limite(),
                        o != null && o.porDecidir() ? 1 : 0, pedido.diasMaximos(), TipoOficio.ATRASO,
                        listo, o != null && o.enProrroga() ? 1 : 0, o != null && o.cancelada() ? 1 : 0, orden,
                        diasRetraso(pedido.limite(), x, hoy)));
            }));
        });
        vigentes.sort(Comparator.comparing((SancionVigente v) -> !ESTADO_SIGUE.equals(v.estado()))
                .thenComparing(Comparator.comparingInt(SancionVigente::diasAtraso).reversed())
                .thenComparing(SancionVigente::folio, Comparator.nullsLast(Comparator.naturalOrder())));
        return vigentes;
    }

    /** Órdenes con sanción desde sanciones.desde (Seguimiento de sanciones: las que faltan por decidir). */
    public List<OrdenSancion> ordenesDesdeInicio(LocalDate hoy) {
        return ordenes(hoy, parametros().desde());
    }

    /**
     * Órdenes de suministro con sanción de pedidos de medicinas con fecha límite desde 'limiteDesde' (y ya vencida): una
     * por pedido y orden, con su situación (con lo recibido hasta hoy) y la decisión de Farmacia, incluidas las canceladas.
     */
    public List<OrdenSancion> ordenes(LocalDate hoy, LocalDate limiteDesde) {
        Parametros par = parametros();
        Set<LocalDate> inhabiles = diasInhabiles();
        LocalDate corte = corteProrrogas(hoy);
        List<OrdenSancion> ordenes = new ArrayList<>();
        for (List<Integer> lote : lotes(vencidos(par, hoy))) {
            Map<Encabezado, List<CalculadoraSanciones.Clave>> pedidos = new LinkedHashMap<>();
            sancionables(lote, par, hoy).forEach((enc, claves) -> {
                if (!enc.limite().isBefore(limiteDesde)) {
                    pedidos.put(enc, claves);
                }
            });
            List<Integer> ids = pedidos.keySet().stream().map(Encabezado::id).toList();
            Map<Integer, DatosAviso> datos = datosAviso(ids);
            Map<Integer, Map<String, Decision>> decisiones = decisiones(ids);
            pedidos.forEach((enc, claves) -> ordenes.addAll(ordenes(enc, claves,
                    datos.getOrDefault(enc.id(), new DatosAviso(null, null, null)),
                    decisiones.getOrDefault(enc.id(), Map.of()), par, inhabiles, hoy, corte)));
        }
        ordenes.sort(Comparator.comparing(OrdenSancion::limiteNatural)
                .thenComparing(OrdenSancion::folio, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(OrdenSancion::ordenSuministro));
        return ordenes;
    }

    /** Las órdenes con sanción de un pedido (vacío si no tiene sanción). */
    public List<OrdenSancion> ordenesDelPedido(int pedidoId, LocalDate hoy) {
        Parametros par = parametros();
        Set<LocalDate> inhabiles = diasInhabiles();
        List<OrdenSancion> ordenes = new ArrayList<>();
        sancionables(List.of(pedidoId), par, hoy).forEach((enc, claves) -> ordenes.addAll(ordenes(enc, claves,
                datosAviso(List.of(pedidoId)).getOrDefault(pedidoId, new DatosAviso(null, null, null)),
                decisiones(List.of(pedidoId)).getOrDefault(pedidoId, Map.of()), par, inhabiles, hoy,
                corteProrrogas(hoy))));
        return ordenes;
    }

    /** Las órdenes de suministro de un pedido que tienen sanción, cada una calculada por separado. */
    private static List<OrdenSancion> ordenes(Encabezado pedido, List<CalculadoraSanciones.Clave> claves, DatosAviso d,
                                              Map<String, Decision> decisiones, Parametros par, Set<LocalDate> inhabiles,
                                              LocalDate hoy, LocalDate corte) {
        Map<String, List<CalculadoraSanciones.Clave>> porOrden = new LinkedHashMap<>();
        for (CalculadoraSanciones.Clave c : claves) {
            porOrden.computeIfAbsent(c.ordenSuministro(), k -> new ArrayList<>()).add(c);
        }
        List<OrdenSancion> ordenes = new ArrayList<>();
        int dia = diaSancion(pedido.limite(), hoy);
        porOrden.forEach((orden, deLaOrden) -> calcular(pedido, deLaOrden, par, inhabiles, hoy).ifPresent(c -> {
            Decision dec = decisiones.get(orden);
            String situacion = situacion(c);
            String decision = dec == null ? null : dec.decision();
            String tipoCancelacion = dec == null ? null : dec.tipoCancelacion();
            // Se acabó la prórroga sin que llegara completa (y ya se leyó Intelisis después del día de margen): queda
            // cancelada aunque todavía no se registre (CancelacionProrrogas la registra)
            if (excedioProrroga(dec, situacion, corte)) {
                decision = OrdenSancion.CANCELAR;
                tipoCancelacion = OrdenSancion.EXCEDIO_PRORROGA;
            }
            ordenes.add(new OrdenSancion(pedido.id(), pedido.folio(), orden, d.proveedor(), d.contrato(),
                    pedido.fechaRequerida(), pedido.limite(), pedido.fechaEntrega(), dia, c.diasAtraso(),
                    pedido.diasMaximos(), situacion, c.totalPena(), decision,
                    dec == null ? null : dec.esperarHasta(), tipoCancelacion));
        }));
        return ordenes;
    }

    /** Se esperaba hasta una fecha que ya no pasa del corte (ver corteProrrogas) y no llegó completa para entonces. */
    private static boolean excedioProrroga(Decision dec, String situacion, LocalDate corte) {
        return dec != null && OrdenSancion.SANCIONAR.equals(dec.decision()) && dec.esperarHasta() != null
                && corte != null && !dec.esperarHasta().isAfter(corte) && !OrdenSancion.ENTREGADA_TARDE.equals(situacion);
    }

    /**
     * Días que se espera, después del último día de la prórroga, a que Intelisis tenga capturadas las entradas de ese
     * día (Almacén a veces las captura al día siguiente con la fecha en que llegaron).
     */
    public static final int DIAS_MARGEN_PRORROGA = 1;

    /**
     * Último día de prórroga que ya se puede dar por excedido: para que la orden quede como «Excedió la prórroga» tiene
     * que haber pasado el día de margen y haberse leído Intelisis después (una sincronización correcta que empezó
     * terminado el margen). Si Intelisis no se ha podido leer, se espera: no se cancela con datos viejos. null = ninguna.
     */
    public LocalDate corteProrrogas(LocalDate hoy) {
        LocalDateTime ultima = jdbc.queryForList(
                "SELECT MAX(inicio) FROM intelisis_sincronizacion WHERE estatus = 'OK'", LocalDateTime.class)
                .stream().filter(java.util.Objects::nonNull).findFirst().orElse(null);
        if (ultima == null) {
            return null;
        }
        LocalDate leido = ultima.toLocalDate().isAfter(hoy) ? hoy : ultima.toLocalDate();
        return leido.minusDays(1L + DIAS_MARGEN_PRORROGA);
    }

    /**
     * Último día en que cuenta lo que llega de una orden decidida: la cancelada por Farmacia, el día de la cancelación;
     * la que excedió la prórroga (registrada o no), el último día de la prórroga. null = sigue abierta. Lo que llega
     * después ya no se cobra ni se toma en cuenta (30/12/2026).
     */
    public static LocalDate cierre(String decision, LocalDate fechaDecision, LocalDate esperarHasta,
                                   String tipoCancelacion, LocalDate hoy) {
        if (OrdenSancion.CANCELAR.equals(decision)) {
            return OrdenSancion.EXCEDIO_PRORROGA.equals(tipoCancelacion) && esperarHasta != null ? esperarHasta
                    : fechaDecision;
        }
        if (OrdenSancion.SANCIONAR.equals(decision) && esperarHasta != null && esperarHasta.isBefore(hoy)) {
            return esperarHasta;
        }
        return null;
    }

    /**
     * Órdenes que excedieron su prórroga y que todavía figuran en la base como esperadas: las que CancelacionProrrogas
     * registra como canceladas (EXCEDIO_PRORROGA).
     */
    public List<OrdenSancion> prorrogasExcedidasSinRegistrar(LocalDate hoy) {
        LocalDate corte = corteProrrogas(hoy);
        if (corte == null) {
            return List.of();
        }
        List<Integer> ids = jdbc.queryForList("""
                SELECT DISTINCT pedido_compra_id FROM decision_orden_suministro
                WHERE decision = 'SANCIONAR' AND baja_en IS NULL AND esperar_hasta <= ?""", Integer.class,
                Date.valueOf(corte));
        Parametros par = parametros();
        Set<LocalDate> inhabiles = diasInhabiles();
        List<OrdenSancion> excedidas = new ArrayList<>();
        for (List<Integer> lote : lotes(ids)) {
            Map<Integer, DatosAviso> datos = datosAviso(lote);
            Map<Integer, Map<String, Decision>> decisiones = decisiones(lote);
            sancionables(lote, par, hoy).forEach((enc, claves) -> {
                Map<String, Decision> delPedido = decisiones.getOrDefault(enc.id(), Map.of());
                ordenes(enc, claves, datos.getOrDefault(enc.id(), new DatosAviso(null, null, null)), delPedido, par,
                        inhabiles, hoy, corte).stream()
                        .filter(o -> o.excedioProrroga() && delPedido.containsKey(o.ordenSuministro())
                                && OrdenSancion.SANCIONAR.equals(delPedido.get(o.ordenSuministro()).decision()))
                        .forEach(excedidas::add);
            });
        }
        return excedidas;
    }

    /**
     * Cómo va la orden con todo lo recibido hasta hoy (no solo hasta el tope): si llegó todo, ya no hay nada que decidir y
     * solo falta su oficio de pena.
     */
    private static String situacion(CalculadoraSanciones.Calculo c) {
        if (llegoTodo(c)) {
            return OrdenSancion.ENTREGADA_TARDE;
        }
        boolean nada = c.claves().stream().allMatch(k -> k.recibida().signum() <= 0);
        return nada ? OrdenSancion.SIN_ENTREGAR : OrdenSancion.ENTREGA_INCOMPLETA;
    }

    private static String estado(Encabezado pedido, CalculadoraSanciones.Calculo c) {
        if (c.enCurso()) {
            return ESTADO_SIGUE;
        }
        boolean faltaba = c.claves().stream().anyMatch(k -> k.pendienteAlCorte().signum() > 0);
        if (!faltaba) {
            return ESTADO_COMPLETO;
        }
        // Concluido con algo pendiente; un pedido abierto con faltantes siempre está en curso
        return "CONCLUIDO".equals(pedido.estatus()) ? "CERRADO_INCOMPLETO" : ESTADO_SIGUE;
    }

    /**
     * Días reales de atraso (sin tope) de lo calculado: hasta la última recepción si ya llegó todo; si falta algo, hasta
     * hoy (sigue atrasada aunque ya no se cobre).
     */
    static int diasRetraso(LocalDate limite, CalculadoraSanciones.Calculo c, LocalDate hoy) {
        LocalDate hasta = llegoTodo(c)
                ? c.claves().stream().map(SancionClave::ultimaRecepcion).filter(Objects::nonNull)
                        .max(Comparator.naturalOrder()).orElse(c.fechaCorte())
                : hoy;
        return Math.max(0, diaSancion(limite, hasta));
    }

    /** Ya llegó todo lo que se pidió de esas claves (aunque haya sido tarde). */
    private static boolean llegoTodo(CalculadoraSanciones.Calculo c) {
        return c.claves().stream().allMatch(k -> k.recibida().compareTo(k.cantidad()) >= 0);
    }

    /**
     * Solo las claves del oficio de ese tipo: ATRASO, todas (la pena se cobra también de las órdenes canceladas);
     * DEDUCTIVA, las de órdenes decididas (canceladas o con prórroga) que todavía no salen en un oficio de deductiva (las
     * que ya salieron están en su expediente).
     */
    private static List<CalculadoraSanciones.Clave> delTipo(List<CalculadoraSanciones.Clave> claves, TipoOficio tipo) {
        return tipo == TipoOficio.ATRASO ? claves
                : claves.stream().filter(c -> c.decidida() && !c.enOficio()).toList();
    }

    private static Optional<CalculadoraSanciones.Calculo> calcular(Encabezado e, List<CalculadoraSanciones.Clave> claves,
                                                                    Parametros par, Set<LocalDate> inhabiles,
                                                                    LocalDate hoy) {
        return CalculadoraSanciones.calcular(new CalculadoraSanciones.Pedido(e.id(), e.estatus(), e.limite(),
                e.fechaConclusion(), e.diasMaximos(), claves), e.porcentajePena(), par.deduccion(), inhabiles, hoy);
    }

    // ------------------------------------------------------------------ Garantía

    /** Garantía del contrato de Intelisis y la pena convencional acumulada de todos sus pedidos con sanción. */
    private GarantiaSancion garantia(int contratoId, Parametros par) {
        List<Object[]> filas = jdbc.query("""
                SELECT folio, tipo_garantia, monto_garantia, monto_contrato
                FROM intelisis_garantia_contrato WHERE contrato_id = ?""",
                (rs, n) -> new Object[]{rs.getString(1), rs.getString(2), rs.getBigDecimal(3), rs.getBigDecimal(4)},
                contratoId);
        if (filas.isEmpty()) {
            return null;
        }
        String folio = (String) filas.get(0)[0];
        String tipo = (String) filas.get(0)[1];
        BigDecimal montoGarantia = (BigDecimal) filas.get(0)[2];
        BigDecimal montoContrato = (BigDecimal) filas.get(0)[3];

        List<Integer> ids = jdbc.queryForList("SELECT compra_id FROM v_pedido WHERE contrato_id = ?", Integer.class,
                contratoId);
        BigDecimal penaContrato = BigDecimal.ZERO;
        List<PedidoConPena> pedidos = new ArrayList<>();
        for (Resultado r : calcular(ids).values()) {
            if (r.calculo().totalPena().signum() > 0) {
                penaContrato = penaContrato.add(r.calculo().totalPena());
                pedidos.add(new PedidoConPena(r.pedido().id(), r.pedido().folio(), r.pedido().limite(),
                        r.calculo().diasAtraso(), r.calculo().enCurso(), r.calculo().totalPena()));
            }
        }
        BigDecimal calculada = montoContrato == null ? null
                : CalculadoraSanciones.porcentaje(montoContrato, par.porcentajeGarantia());
        boolean cumple = calculada != null && montoGarantia != null
                && montoGarantia.subtract(calculada).abs().compareTo(TOLERANCIA_GARANTIA) <= 0;
        BigDecimal usado = montoGarantia == null || montoGarantia.signum() <= 0 ? null
                : penaContrato.multiply(BigDecimal.valueOf(100)).divide(montoGarantia, 2, RoundingMode.HALF_UP);
        boolean excede = montoGarantia != null && penaContrato.compareTo(montoGarantia) > 0;
        pedidos.sort(Comparator.comparing(PedidoConPena::pena).reversed());
        return new GarantiaSancion(folio, tipo, montoContrato, montoGarantia, par.porcentajeGarantia(), calculada, cumple,
                penaContrato, pedidos.size(), usado, excede, List.copyOf(pedidos));
    }

    private static String motivo(Encabezado p, Parametros par, LocalDate hoy) {
        if ("CANCELADO".equals(p.estatus())) {
            return "El pedido está CANCELADO en Intelisis: solo generan sanción las órdenes de suministro que Farmacia "
                    + "decidió en la plataforma (cancelarlas o darles prórroga).";
        }
        if ("SINAFECTAR".equals(p.estatus())) {
            return "El pedido está SINAFECTAR: no genera sanciones.";
        }
        if (p.limite() == null) {
            return "El pedido no tiene fecha requerida ni fecha límite de entrega.";
        }
        if (p.limite().isBefore(par.desde())) {
            return "Solo se calculan sanciones de pedidos con fecha límite desde el " + par.desde().format(FECHA) + ".";
        }
        if (!p.limite().isBefore(hoy)) {
            return "El plazo de entrega aún no vence (" + p.limite().format(FECHA) + ": fecha requerida + 15 días).";
        }
        return "Se entregó completo dentro del plazo.";
    }

    // ------------------------------------------------------------------ Consultas

    /** Pedidos de medicinas que pueden tener sanción a 'hoy' (vencidos desde sanciones.desde), incluidos los concluidos. */
    private List<Integer> vencidos(Parametros par, LocalDate hoy) {
        return jdbc.queryForList("SELECT p.compra_id FROM v_pedido p WHERE " + SANCIONABLE
                        + " AND %1$s >= ? AND %1$s < ? AND ".formatted(LIMITE) + SOLO_MEDICINAS, Integer.class,
                Date.valueOf(par.desde()), Date.valueOf(hoy));
    }

    /** Proveedor, contrato y órdenes de suministro de cada pedido. */
    private Map<Integer, DatosAviso> datosAviso(List<Integer> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Integer, String[]> encabezados = new LinkedHashMap<>();
        Map<Integer, Set<String>> ordenes = new HashMap<>();
        for (List<Integer> lote : lotes(ids)) {
            String en = marcadores(lote.size());
            jdbc.query("""
                    SELECT p.compra_id, ISNULL(pv.nombre, p.proveedor), LTRIM(RTRIM(p.contrato))
                    FROM v_pedido p
                    LEFT JOIN v_proveedor pv ON pv.proveedor = p.proveedor
                    WHERE p.compra_id IN (%s)""".formatted(en),
                    rs -> { encabezados.put(rs.getInt(1), new String[]{rs.getString(2), rs.getString(3)}); },
                    lote.toArray());
            jdbc.query("""
                    SELECT compra_id, LTRIM(RTRIM(orden_suministro))
                    FROM v_pedido_partida
                    WHERE compra_id IN (%s) AND orden_suministro IS NOT NULL AND LTRIM(RTRIM(orden_suministro)) <> ''
                    ORDER BY compra_id, renglon""".formatted(en),
                    rs -> { ordenes.computeIfAbsent(rs.getInt(1), k -> new LinkedHashSet<>()).add(rs.getString(2)); },
                    lote.toArray());
        }
        Map<Integer, DatosAviso> datos = new HashMap<>();
        encabezados.forEach((id, e) -> {
            Set<String> o = ordenes.get(id);
            datos.put(id, new DatosAviso(e[0], e[1], o == null ? null : String.join(", ", o)));
        });
        return datos;
    }

    /** Decisiones vigentes por pedido: orden de suministro → CANCELAR o SANCIONAR (esperar hasta una fecha). */
    private Map<Integer, Map<String, Decision>> decisiones(List<Integer> ids) {
        Map<Integer, Map<String, Decision>> decisiones = new HashMap<>();
        for (List<Integer> lote : lotes(ids)) {
            jdbc.query("""
                    SELECT pedido_compra_id, orden_suministro, decision, esperar_hasta, tipo_cancelacion
                    FROM decision_orden_suministro
                    WHERE pedido_compra_id IN (%s) AND baja_en IS NULL""".formatted(marcadores(lote.size())),
                    rs -> { decisiones.computeIfAbsent(rs.getInt(1), k -> new HashMap<>())
                            .put(rs.getString(2), new Decision(rs.getString(3), fecha(rs, 4), rs.getString(5))); },
                    lote.toArray());
        }
        return decisiones;
    }

    /** Folio y monto de la garantía de cada contrato. */
    private Map<Integer, Garantia> garantias(List<Integer> contratos) {
        Map<Integer, Garantia> garantias = new HashMap<>();
        for (List<Integer> lote : lotes(contratos)) {
            jdbc.query("SELECT contrato_id, folio, monto_garantia FROM intelisis_garantia_contrato WHERE contrato_id IN (%s)"
                            .formatted(marcadores(lote.size())),
                    rs -> { garantias.put(rs.getInt(1), new Garantia(rs.getString(2), rs.getBigDecimal(3))); },
                    lote.toArray());
        }
        return garantias;
    }

    /**
     * Encabezados de los pedidos indicados. Con desde y hoy, solo los que pueden tener sanción (SANCIONABLE) y con fecha
     * límite en [desde, hoy).
     */
    private Map<Integer, Encabezado> encabezados(List<Integer> ids, Parametros par, LocalDate desde, LocalDate hoy) {
        Map<String, ServicioCondicionesSancion.Valores> propias = condiciones.vigentes();
        Map<Integer, Encabezado> encabezados = new LinkedHashMap<>();
        for (List<Integer> lote : lotes(ids)) {
            List<Object> p = new ArrayList<>(lote);
            String filtro = "";
            if (desde != null) {
                filtro = " AND " + SANCIONABLE + " AND %1$s >= ? AND %1$s < ?".formatted(LIMITE);
                p.add(Date.valueOf(desde));
                p.add(Date.valueOf(hoy));
            }
            jdbc.query("""
                    SELECT p.compra_id, p.mov_id, p.estatus, p.fecha_entrega, %s AS limite, p.fecha_conclusion,
                           p.contrato_id, p.empresa, p.proveedor, LTRIM(RTRIM(p.contrato)), p.fecha_requerida
                    FROM v_pedido p
                    WHERE p.compra_id IN (%s)""".formatted(LIMITE, marcadores(lote.size())) + filtro,
                    rs -> {
                        ServicioCondicionesSancion.Valores v = propias.get(
                                ServicioCondicionesSancion.llave(rs.getString(8), rs.getString(9), rs.getString(10)));
                        int dias = v != null && v.diasMaximos() != null ? v.diasMaximos() : par.diasMaximos();
                        BigDecimal pena = v != null && v.porcentajePena() != null ? v.porcentajePena() : par.pena();
                        int contrato = rs.getInt(7);
                        Integer contratoId = rs.wasNull() ? null : contrato;
                        encabezados.put(rs.getInt(1), new Encabezado(rs.getInt(1), rs.getString(2), rs.getString(3),
                                fecha(rs, 4), fecha(rs, 5), fecha(rs, 6), contratoId, dias, pena, fecha(rs, 11)));
                    }, p.toArray());
        }
        return encabezados;
    }

    /**
     * Pedidos que pueden tener sanción, con sus claves por orden de suministro y lo recibido de cada una (en la orden del
     * primer renglón de esa clave en el pedido). Las claves de órdenes que Farmacia ya decidió traen el día de la primera
     * decisión; de un pedido CANCELADO en Intelisis solo vienen esas. De una orden cerrada (cancelada o con la prórroga
     * acabada) solo cuenta lo que llegó hasta el cierre.
     */
    private Map<Encabezado, List<CalculadoraSanciones.Clave>> sancionables(List<Integer> ids, Parametros par, LocalDate hoy) {
        Map<Integer, Encabezado> encabezados = encabezados(ids, par, par.desde(), hoy);
        Map<Encabezado, List<CalculadoraSanciones.Clave>> resultado = new LinkedHashMap<>();
        if (encabezados.isEmpty()) {
            return resultado;
        }
        Map<Integer, List<CalculadoraSanciones.Clave>> claves = new HashMap<>();
        Map<String, List<CalculadoraSanciones.Recepcion>> recepciones = new HashMap<>();
        for (List<Integer> lote : lotes(List.copyOf(encabezados.keySet()))) {
            String en = marcadores(lote.size());
            jdbc.query("""
                    SELECT ep.pedido_compra_id, ISNULL(LTRIM(RTRIM(o.orden_suministro)), '') AS orden, ep.clave,
                           ep.fecha_emision, SUM(ep.cantidad)
                    FROM intelisis_entrada_pedido ep
                    CROSS APPLY (SELECT TOP 1 x.orden_suministro FROM v_pedido_partida x
                                 WHERE x.compra_id = ep.pedido_compra_id AND x.clave = ep.clave ORDER BY x.renglon) o
                    WHERE ep.pedido_compra_id IN (%s)
                    GROUP BY ep.pedido_compra_id, ISNULL(LTRIM(RTRIM(o.orden_suministro)), ''), ep.clave, ep.fecha_emision"""
                            .formatted(en),
                    rs -> {
                        recepciones.computeIfAbsent(llave(rs.getInt(1), rs.getString(2), rs.getString(3)), k -> new ArrayList<>())
                                .add(new CalculadoraSanciones.Recepcion(fecha(rs, 4), rs.getBigDecimal(5)));
                    }, lote.toArray());
            jdbc.query("""
                    SELECT pr.compra_id, %1$s AS orden, pr.clave,
                           SUM(%2$s) AS cantidad, SUM(%2$s * ISNULL(pr.costo, 0)) AS importe,
                           MAX(pr.descripcion) AS descripcion, MAX(m.monto) AS monto_maximo,
                           MAX(dc.decision) AS decision, MAX(dc.fecha_decision) AS fecha_decision,
                           MAX(dc.esperar_hasta) AS esperar_hasta, MAX(dc.tipo_cancelacion) AS tipo_cancelacion,
                           MAX(dc.fecha_primera_decision) AS primera_decision,
                           MAX(CASE WHEN sx.id IS NULL THEN 0 ELSE 1 END) AS en_oficio
                    FROM v_pedido_partida pr
                    OUTER APPLY (SELECT MAX(cp.maximo * cp.costo) AS monto FROM v_contrato_partida cp
                                 WHERE cp.compra_id = pr.contrato_compra_id AND cp.clave = pr.clave) m
                    %3$s
                    WHERE pr.compra_id IN (%4$s)
                    GROUP BY pr.compra_id, %1$s, pr.clave
                    ORDER BY pr.compra_id, MIN(pr.renglon)""".formatted(ORDEN, CANTIDAD, JOIN_DECISION, en),
                    rs -> {
                        int id = rs.getInt(1);
                        String orden = rs.getString(2);
                        String clave = rs.getString(3);
                        String decision = rs.getString(8);
                        // Pedido cancelado en Intelisis: solo siguen las órdenes que Farmacia decidió en la plataforma
                        if (decision == null && "CANCELADO".equals(encabezados.get(id).estatus())) {
                            return;
                        }
                        LocalDate cierre = cierre(decision, fecha(rs, 9), fecha(rs, 10), rs.getString(11), hoy);
                        List<CalculadoraSanciones.Recepcion> suyas = recepciones.getOrDefault(llave(id, orden, clave),
                                List.of());
                        if (cierre != null) {
                            suyas = suyas.stream().filter(r -> r.fecha() == null || !r.fecha().isAfter(cierre)).toList();
                        }
                        claves.computeIfAbsent(id, k -> new ArrayList<>()).add(new CalculadoraSanciones.Clave(clave,
                                rs.getString(6), orden, cero(rs.getBigDecimal(4)), cero(rs.getBigDecimal(5)),
                                rs.getBigDecimal(7), suyas, rs.getInt(13) == 1, fecha(rs, 12)));
                    }, lote.toArray());
        }
        encabezados.forEach((id, e) -> resultado.put(e, claves.getOrDefault(id, List.of())));
        return resultado;
    }

    /** SQL Server admite hasta 2100 parámetros por consulta: se consulta de 1000 en 1000. */
    private static List<List<Integer>> lotes(List<Integer> ids) {
        List<List<Integer>> lotes = new ArrayList<>();
        for (int i = 0; i < ids.size(); i += TAMANO_LOTE) {
            lotes.add(ids.subList(i, Math.min(i + TAMANO_LOTE, ids.size())));
        }
        return lotes;
    }

    private static String marcadores(int n) {
        return String.join(",", Collections.nCopies(n, "?"));
    }

    private static String llave(int pedido, String orden, String clave) {
        return pedido + "|" + orden + "|" + clave;
    }

    private static LocalDate fecha(ResultSet rs, int columna) throws SQLException {
        Date d = rs.getDate(columna);
        return d == null ? null : d.toLocalDate();
    }

    private static BigDecimal cero(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
