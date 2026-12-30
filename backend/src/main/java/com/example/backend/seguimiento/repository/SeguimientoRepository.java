package com.example.backend.seguimiento.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.example.backend.sanciones.model.OrdenSancion;
import com.example.backend.sanciones.model.TipoOficio;
import com.example.backend.seguimiento.model.AreaSancion;
import com.example.backend.seguimiento.model.ClaveExpediente;
import com.example.backend.seguimiento.model.DecisionRegistrada;
import com.example.backend.seguimiento.model.EtapaSancion;
import com.example.backend.seguimiento.model.EventoSancion;
import com.example.backend.seguimiento.model.Expediente;
import com.example.backend.seguimiento.model.ExpedienteResumen;
import com.example.backend.seguimiento.model.FormaPago;
import com.example.backend.seguimiento.model.MedioReporte;
import com.example.backend.seguimiento.model.OrdenExpedientes;
import com.example.backend.seguimiento.model.PendienteEtapa;
import com.example.backend.seguimiento.model.Solicitante;

/**
 * Expedientes de sanción y su línea de tiempo (sancion_expediente, sancion_evento, V100). Viene de SIGEPA: el pedido es el
 * compra_id de Intelisis (pedido_compra_id, sin llave foránea) y quien registra es un usuario de SICOMED (usuario.id).
 */
@Repository
public class SeguimientoRepository {

    /** Datos del cálculo sugerido que se congelan al reportar. */
    public record Calculo(LocalDate fechaCorte, int diasAtraso, BigDecimal pena, BigDecimal deduccion) {}

    /**
     * Filtro del listado. etapas vacío = todas; busqueda null = sin búsqueda; estancadoHasta no null = solo expedientes
     * abiertos cuyo último avance fue en esa fecha o antes. desde / hasta (inclusivos, null = sin límite) acotan la
     * fecha del oficio de Farmacia. pedidos vacío = todos; si no, solo los expedientes de esos pedidos.
     */
    public record Filtro(List<EtapaSancion> etapas, String busqueda, LocalDate estancadoHasta, LocalDate desde,
                         LocalDate hasta, List<Long> pedidos) {}

    /** Quién registra un evento y cómo: área y usuario, nombre y oficina que escribió, y si marcó la confirmación. */
    public record Registro(Solicitante solicitante, String nombre, String oficina, boolean confirmado) {
        long usuarioId() {
            return solicitante.usuarioId();
        }
    }

    /** Datos del pago (paso 6, PAGADA). */
    public record Pago(FormaPago forma, BigDecimal monto, String referencia, String cuenta, String banco,
                       String factura) {}

    // Último evento del expediente: su fecha es cuándo entró (o se corrigió) la etapa actual.
    private static final String DESDE = """
             FROM sancion_expediente se
             LEFT JOIN v_pedido p ON p.compra_id = se.pedido_compra_id
             LEFT JOIN v_proveedor pv ON pv.proveedor = p.proveedor
             OUTER APPLY (SELECT TOP (1) ev.fecha_evento, ev.registrado_en FROM sancion_evento ev
                          WHERE ev.expediente_id = se.id ORDER BY ev.registrado_en DESC, ev.id DESC) ue
             WHERE se.baja_en IS NULL""";

    private static final String COLUMNAS_RESUMEN = """
            SELECT se.id, se.creado_en, se.pedido_compra_id, p.mov_id AS pedido_folio,
                   ISNULL(pv.nombre, p.proveedor) AS proveedor, LTRIM(RTRIM(p.contrato)) AS contrato, se.etapa,
                   CASE WHEN se.tipo = 'DEDUCTIVA' THEN se.deduccion_calculada ELSE se.pena_calculada END AS pena_calculada,
                   se.monto_final, se.oficio_farmacia,
                   se.fecha_oficio_farmacia, se.tipo, ue.fecha_evento AS ultima_fecha,
                   ue.registrado_en AS ultimo_registro,
                   ISNULL(DATEADD(day, 15, p.fecha_requerida), p.fecha_entrega) AS limite_natural,
                   p.fecha_entrega AS limite_erp, se.orden_suministro""";

    private static final String POR_ETAPA = " AND se.etapa IN (:etapas)";
    private static final String ESTANCADOS = " AND se.etapa NOT IN ('PAGADA', 'NO_PAGADA') AND ue.fecha_evento <= :estancadoHasta";
    private static final String REPORTE_DESDE = " AND se.fecha_oficio_farmacia >= :desde";
    private static final String REPORTE_HASTA = " AND se.fecha_oficio_farmacia <= :hasta";
    private static final String DE_PEDIDOS = " AND se.pedido_compra_id IN (:pedidos)";
    private static final String BUSQUEDA = """
             AND (p.mov_id LIKE :busqueda OR pv.nombre LIKE :busqueda OR p.contrato LIKE :busqueda
                  OR se.oficio_farmacia LIKE :busqueda OR se.oficio_rm LIKE :busqueda
                  OR se.orden_suministro LIKE :busqueda)""";

    private static final String DETALLE = """
            SELECT se.*, p.mov_id AS pedido_folio, ISNULL(DATEADD(day, 15, p.fecha_requerida), p.fecha_entrega) AS fecha_entrega,
                   ISNULL(pv.nombre, p.proveedor) AS proveedor, LTRIM(RTRIM(p.contrato)) AS contrato
            FROM sancion_expediente se
            LEFT JOIN v_pedido p ON p.compra_id = se.pedido_compra_id
            LEFT JOIN v_proveedor pv ON pv.proveedor = p.proveedor
            WHERE se.id = :id AND se.baja_en IS NULL""";

    private static final String EVENTOS = """
            SELECT ev.id, ev.etapa, ev.fecha_evento, ev.detalle, ev.comentario, ev.correccion, ev.area, ev.nombre,
                   ev.oficina, ev.confirmado, u.nombre_completo AS registrado_por, ev.registrado_en
            FROM sancion_evento ev
            LEFT JOIN usuario u ON u.id = ev.registrado_por
            WHERE ev.expediente_id = :id ORDER BY ev.registrado_en, ev.id""";

    private static final String CLAVES = """
            SELECT clave, descripcion, cantidad, costo, recibida, pendiente, dias_pena, pena, deduccion
            FROM sancion_expediente_clave WHERE expediente_id = :id ORDER BY id""";

    private static final String INSERTAR_CLAVE = """
            INSERT INTO sancion_expediente_clave (expediente_id, clave, descripcion, cantidad, costo, recibida, pendiente,
                                                  dias_pena, pena, deduccion)
            VALUES (:expediente, :clave, :descripcion, :cantidad, :costo, :recibida, :pendiente, :dias, :pena, :deduccion)""";

    private static final String INSERTAR = """
            INSERT INTO sancion_expediente (pedido_compra_id, tipo, orden_suministro, etapa, fecha_corte, dias_atraso,
                                            pena_calculada, deduccion_calculada, oficio_farmacia, fecha_oficio_farmacia,
                                            creado_por)
            OUTPUT INSERTED.id
            VALUES (:pedido, :tipo, :orden, 'OFICIO_EMITIDO', :corte, :dias, :pena, :deduccion, :oficio, :fecha,
                    :por)""";

    private static final String INSERTAR_EVENTO = """
            INSERT INTO sancion_evento (expediente_id, etapa, fecha_evento, detalle, comentario, correccion, area, nombre,
                                        oficina, confirmado, registrado_por)
            VALUES (:expediente, :etapa, :fecha, :detalle, :comentario, :correccion, :area, :nombre, :oficina,
                    :confirmado, :por)""";

    // Cada UPDATE exige que el expediente siga en la etapa que se leyó: si alguien más lo movió, no cambia nada. En una
    // corrección :etapa es la misma etapa.
    private static final String CONDICION = " WHERE id = :id AND etapa = :anterior AND baja_en IS NULL";
    private static final String MODIFICADO = ", modificado_en = SYSDATETIME(), modificado_por = :por";

    private static final String ACTUALIZAR_EMISION = """
            UPDATE sancion_expediente SET etapa = :etapa, oficio_farmacia = :oficio, fecha_oficio_farmacia = :fecha""";

    private static final String ACTUALIZAR_ENVIO = """
            UPDATE sancion_expediente SET etapa = :etapa, fecha_reporte = :fecha, reportado_a = :reportadoA,
                   medio_reporte = :medio, correo_reporte = :correo""";

    private static final String ACTUALIZAR_RECEPCION = """
            UPDATE sancion_expediente SET etapa = :etapa, fecha_recepcion_rm = :fecha""";

    private static final String ACTUALIZAR_OFICIO_RM = """
            UPDATE sancion_expediente SET etapa = :etapa, oficio_rm = :oficio, fecha_oficio_rm = :fecha,
                   monto_final = :monto""";

    private static final String ACTUALIZAR_NOTIFICACION = """
            UPDATE sancion_expediente SET etapa = :etapa, fecha_notificacion = :fecha,
                   datos_deposito_enviados = :datosDeposito""";

    private static final String ACTUALIZAR_RESOLUCION = """
            UPDATE sancion_expediente SET etapa = :etapa, fecha_resolucion = :fecha, forma_pago = :forma,
                   monto_pagado = :monto, referencia_pago = :referencia, cuenta_deposito = :cuenta,
                   banco_receptor = :banco, factura_descuento = :factura, motivo_no_pago = :motivo""";

    private final JdbcClient db;

    public SeguimientoRepository(JdbcClient db) {
        this.db = db;
    }

    // ------------------------------------------------------------------ Consultas

    /** El usuario de SICOMED de la sesión (id y nombre completo) para registrar a su nombre; vacío si no existe. */
    public Optional<Solicitante> solicitante(String nombreUsuario, AreaSancion area) {
        return db.sql("SELECT id, nombre_completo FROM usuario WHERE nombre_usuario = :usuario")
                .param("usuario", nombreUsuario)
                .query((rs, n) -> new Solicitante(area, rs.getLong("id"), rs.getString("nombre_completo")))
                .optional();
    }

    /** Pedidos que ya tienen algún expediente (de pena o de deductiva). */
    public Set<Long> pedidosConExpediente() {
        return Set.copyOf(db.sql("SELECT DISTINCT pedido_compra_id FROM sancion_expediente WHERE baja_en IS NULL")
                .query(Long.class).list());
    }

    /**
     * Órdenes que ya tienen su oficio de pena, como "pedidoId|orden". Los de pena anteriores a V18 (sin orden) abarcan
     * todo el pedido: van como "pedidoId|*".
     */
    public Set<String> ordenesConOficioDePena() {
        return Set.copyOf(db.sql("""
                        SELECT CAST(pedido_compra_id AS varchar(20)) + '|' + ISNULL(orden_suministro, '*')
                        FROM sancion_expediente WHERE tipo = 'ATRASO' AND baja_en IS NULL""")
                .query(String.class).list());
    }

    /** La orden ya tiene su oficio de pena (o el pedido tiene uno anterior a V18, que abarca todas). */
    public static boolean tieneOficioDePena(Set<String> conOficio, long pedidoId, String orden) {
        return conOficio.contains(pedidoId + "|" + (orden == null ? "" : orden)) || conOficio.contains(pedidoId + "|*");
    }

    /** Pedidos que ya tienen expediente de ese tipo. */
    public Set<Long> pedidosConExpediente(TipoOficio tipo) {
        return Set.copyOf(db.sql("SELECT pedido_compra_id FROM sancion_expediente WHERE tipo = :tipo AND baja_en IS NULL")
                .param("tipo", tipo.name()).query(Long.class).list());
    }

    /** Expedientes del pedido, el de atraso primero. */
    public List<Long> expedientesDelPedido(long pedidoId) {
        return db.sql("""
                        SELECT id FROM sancion_expediente WHERE pedido_compra_id = :pedido AND baja_en IS NULL
                        ORDER BY CASE tipo WHEN 'ATRASO' THEN 0 ELSE 1 END""")
                .param("pedido", pedidoId).query(Long.class).list();
    }

    /** El expediente del pedido de ese tipo; de deductiva puede haber varios: el más reciente. */
    public Optional<Long> expedienteDelPedido(long pedidoId, TipoOficio tipo) {
        return db.sql("""
                        SELECT TOP 1 id FROM sancion_expediente
                        WHERE pedido_compra_id = :pedido AND tipo = :tipo AND baja_en IS NULL
                        ORDER BY id DESC""")
                .param("pedido", pedidoId).param("tipo", tipo.name()).query(Long.class).optional();
    }

    public long contar(Filtro filtro) {
        var consulta = db.sql(unir("SELECT COUNT(*)", DESDE, condiciones(filtro)));
        return parametros(consulta, filtro).query(Long.class).single();
    }

    /** Página del listado en el orden elegido (por omisión, de la sanción más reciente a la más antigua). */
    public List<ExpedienteResumen> listar(Filtro filtro, int offset, int limite, LocalDate hoy) {
        return listar(filtro, OrdenExpedientes.FECHA_OFICIO, false, offset, limite, hoy);
    }

    /** El ORDER BY sale de la lista blanca OrdenExpedientes, nunca del texto del usuario. */
    public List<ExpedienteResumen> listar(Filtro filtro, OrdenExpedientes orden, boolean ascendente, int offset,
                                          int limite, LocalDate hoy) {
        var consulta = db.sql(unir(COLUMNAS_RESUMEN, DESDE, condiciones(filtro),
                        " ORDER BY " + orden.ordenSql(ascendente), """
                         OFFSET :offset ROWS FETCH NEXT :limite ROWS ONLY"""))
                .param("offset", offset).param("limite", limite);
        return parametros(consulta, filtro).query((rs, n) -> resumen(rs, hoy)).list();
    }

    /** Expedientes por etapa (todas las etapas, aunque sea con 0). */
    public Map<EtapaSancion, Integer> conteoPorEtapa() {
        Map<EtapaSancion, Integer> conteo = new EnumMap<>(EtapaSancion.class);
        for (EtapaSancion e : EtapaSancion.values()) {
            conteo.put(e, 0);
        }
        db.sql("SELECT etapa, COUNT(*) AS n FROM sancion_expediente WHERE baja_en IS NULL GROUP BY etapa")
                .query((ResultSet rs) -> {
                    conteo.put(EtapaSancion.valueOf(rs.getString("etapa")), rs.getInt("n"));
                });
        return conteo;
    }

    /** Por cada etapa abierta: cuántos expedientes hay y desde cuándo espera el más antiguo (todas, aunque sea con 0). */
    public List<PendienteEtapa> pendientesPorEtapa(LocalDate hoy) {
        Map<EtapaSancion, PendienteEtapa> porEtapa = new EnumMap<>(EtapaSancion.class);
        for (EtapaSancion e : EtapaSancion.values()) {
            if (!e.cierra()) {
                porEtapa.put(e, new PendienteEtapa(e, 0, 0));
            }
        }
        db.sql(unir("SELECT se.etapa, COUNT(*) AS n, MIN(ue.fecha_evento) AS mas_antigua", DESDE,
                        "AND se.etapa <> 'PAGADA' GROUP BY se.etapa"))
                .query((ResultSet rs) -> {
                    EtapaSancion etapa = EtapaSancion.valueOf(rs.getString("etapa"));
                    LocalDate antigua = fecha(rs, "mas_antigua");
                    int dias = antigua == null ? 0 : (int) Math.max(0, ChronoUnit.DAYS.between(antigua, hoy));
                    porEtapa.put(etapa, new PendienteEtapa(etapa, rs.getInt("n"), dias));
                });
        return List.copyOf(porEtapa.values());
    }

    /** Expedientes abiertos cuyo último avance fue hace 'dias' días o más. */
    public int estancados(LocalDate hoy, int dias) {
        return db.sql(unir("SELECT COUNT(*)", DESDE, """
                         AND se.etapa NOT IN ('PAGADA', 'NO_PAGADA') AND ue.fecha_evento <= :limite"""))
                .param("limite", Date.valueOf(hoy.minusDays(dias)))
                .query(Integer.class).single();
    }

    /**
     * El expediente con sus eventos y su desglose guardado. claves llega vacío si es anterior al 11/12/2026 (el servicio
     * lo calcula al momento).
     */
    public Optional<Expediente> buscar(long id) {
        List<EventoSancion> eventos = db.sql(EVENTOS).param("id", id)
                .query((rs, n) -> new EventoSancion(rs.getLong("id"), EtapaSancion.valueOf(rs.getString("etapa")),
                        fecha(rs, "fecha_evento"), rs.getString("detalle"), rs.getString("comentario"),
                        rs.getBoolean("correccion"), AreaSancion.valueOf(rs.getString("area")), rs.getString("nombre"),
                        rs.getString("oficina"), rs.getBoolean("confirmado"), rs.getString("registrado_por"),
                        rs.getTimestamp("registrado_en").toLocalDateTime()))
                .list();
        List<ClaveExpediente> claves = claves(id);
        return db.sql(DETALLE).param("id", id)
                .query((rs, n) -> {
                    String medio = rs.getString("medio_reporte");
                    String forma = rs.getString("forma_pago");
                    Object deposito = rs.getObject("datos_deposito_enviados");
                    return new Expediente(rs.getLong("id"),
                            folio(rs.getLong("id"), rs.getTimestamp("creado_en").toLocalDateTime()),
                            rs.getLong("pedido_compra_id"), rs.getString("pedido_folio"), rs.getString("proveedor"),
                            rs.getString("contrato"), fecha(rs, "fecha_entrega"),
                            EtapaSancion.valueOf(rs.getString("etapa")),
                            fecha(rs, "fecha_corte"), rs.getInt("dias_atraso"), rs.getBigDecimal("pena_calculada"),
                            rs.getBigDecimal("deduccion_calculada"),
                            rs.getString("oficio_farmacia"), fecha(rs, "fecha_oficio_farmacia"),
                            fecha(rs, "fecha_reporte"), rs.getString("reportado_a"),
                            medio == null ? null : MedioReporte.valueOf(medio), rs.getString("correo_reporte"),
                            fecha(rs, "fecha_recepcion_rm"),
                            rs.getString("oficio_rm"), fecha(rs, "fecha_oficio_rm"), rs.getBigDecimal("monto_final"),
                            fecha(rs, "fecha_notificacion"), deposito == null ? null : rs.getBoolean("datos_deposito_enviados"),
                            fecha(rs, "fecha_resolucion"), forma == null ? null : FormaPago.valueOf(forma),
                            rs.getBigDecimal("monto_pagado"), rs.getString("referencia_pago"),
                            rs.getString("cuenta_deposito"), rs.getString("banco_receptor"),
                            rs.getString("factura_descuento"), rs.getString("motivo_no_pago"),
                            claves, !claves.isEmpty(), eventos, TipoOficio.valueOf(rs.getString("tipo")),
                            rs.getString("orden_suministro"));
                })
                .optional();
    }

    // ------------------------------------------------------------------ Escritura

    /** Crea el expediente en el paso 1 (oficio emitido) y devuelve su id. */
    public long insertar(long pedidoId, TipoOficio tipo, String ordenSuministro, Calculo calculo, String oficio,
                         LocalDate fecha, long por) {
        return db.sql(INSERTAR)
                .param("pedido", pedidoId).param("tipo", tipo.name()).param("orden", ordenSuministro).param("corte", Date.valueOf(calculo.fechaCorte()))
                .param("dias", calculo.diasAtraso()).param("pena", calculo.pena())
                .param("deduccion", calculo.deduccion())
                .param("oficio", oficio).param("fecha", Date.valueOf(fecha)).param("por", por)
                .query(Long.class).single();
    }

    /** Guarda el cálculo por clave congelado al emitir el oficio. */
    public void insertarClaves(long expedienteId, List<ClaveExpediente> claves) {
        for (ClaveExpediente c : claves) {
            db.sql(INSERTAR_CLAVE)
                    .param("expediente", expedienteId).param("clave", recortar(c.clave(), 30))
                    .param("descripcion", recortar(c.descripcion(), 500)).param("cantidad", c.cantidad())
                    .param("costo", c.costo()).param("recibida", c.recibida()).param("pendiente", c.pendiente())
                    .param("dias", c.diasPena()).param("pena", c.pena()).param("deduccion", c.deduccion())
                    .update();
        }
    }

    public List<ClaveExpediente> claves(long expedienteId) {
        return db.sql(CLAVES).param("id", expedienteId)
                .query((rs, n) -> new ClaveExpediente(rs.getString("clave"), rs.getString("descripcion"),
                        rs.getBigDecimal("cantidad"), rs.getBigDecimal("costo"), rs.getBigDecimal("recibida"),
                        rs.getBigDecimal("pendiente"), rs.getInt("dias_pena"), rs.getBigDecimal("pena"),
                        rs.getBigDecimal("deduccion")))
                .list();
    }

    /**
     * La decisión vigente de una orden: la decisión, el día de la primera decisión de la orden y el oficio de deductiva
     * en que ya salió lo que faltaba (null si todavía no).
     */
    public record DecisionVigente(String decision, LocalDate primeraDecision, Long expedienteId) {}

    public Optional<DecisionVigente> decisionVigente(long pedidoId, String ordenSuministro) {
        return db.sql("""
                        SELECT decision, fecha_primera_decision, expediente_id FROM decision_orden_suministro
                        WHERE pedido_compra_id = :pedido AND orden_suministro = :orden AND baja_en IS NULL""")
                .param("pedido", pedidoId).param("orden", ordenSuministro)
                .query((rs, n) -> new DecisionVigente(rs.getString("decision"),
                        rs.getDate("fecha_primera_decision").toLocalDate(), rs.getObject("expediente_id", Long.class)))
                .optional();
    }

    /**
     * Decisión de una orden de suministro, con los plazos y el cálculo congelados. esperarHasta: con SANCIONAR, hasta qué
     * fecha se espera (prórroga, V104); en la cancelada por exceder la prórroga, el día en que terminó. tipoCancelacion:
     * con CANCELAR, FARMACIA o EXCEDIO_PRORROGA (V106). primeraDecision: el día en que se decidió la orden por primera vez
     * (de ahí sale la deductiva); expedienteId: el oficio de deductiva en que ya salió. por: null = la plataforma. El
     * índice único filtrado impide dos decisiones vigentes para la misma orden del mismo pedido.
     */
    public void insertarDecision(OrdenSancion o, String decision, LocalDate fecha, LocalDate esperarHasta,
                                 String tipoCancelacion, BigDecimal pena, String comentario, Long por,
                                 LocalDate primeraDecision, Long expedienteId) {
        db.sql("""
                        INSERT INTO decision_orden_suministro (pedido_compra_id, orden_suministro, decision, fecha_decision,
                            fecha_requerida, limite_natural, limite_erp, dias_sancion, pena_calculada, comentario,
                            esperar_hasta, tipo_cancelacion, fecha_primera_decision, expediente_id, registrado_por)
                        VALUES (:pedido, :orden, :decision, :fecha, :requerida, :natural, :erp, :dias, :pena, :comentario,
                                :hasta, :tipo, :primera, :expediente, :por)""")
                .param("pedido", o.pedidoId()).param("orden", o.ordenSuministro()).param("decision", decision)
                .param("fecha", Date.valueOf(fecha))
                .param("hasta", esperarHasta == null ? null : Date.valueOf(esperarHasta))
                .param("tipo", tipoCancelacion)
                .param("primera", Date.valueOf(primeraDecision))
                .param("expediente", expedienteId)
                .param("requerida", o.fechaRequerida() == null ? Date.valueOf(o.limiteNatural().minusDays(15))
                        : Date.valueOf(o.fechaRequerida()))
                .param("natural", Date.valueOf(o.limiteNatural()))
                .param("erp", o.limiteErp() == null ? null : Date.valueOf(o.limiteErp()))
                .param("dias", o.diasSancion()).param("pena", pena)
                .param("comentario", comentario).param("por", por)
                .update();
    }

    /**
     * Da de baja la decisión de esperar vigente de la orden (para registrar después la de cancelar o una nueva fecha).
     * Devuelve false si ya no estaba vigente (alguien más la cambió). por: null = la plataforma.
     */
    public boolean darDeBajaEspera(long pedidoId, String ordenSuministro, Long por) {
        return db.sql("""
                        UPDATE decision_orden_suministro SET baja_en = SYSDATETIME(), baja_por = :por
                        WHERE pedido_compra_id = :pedido AND orden_suministro = :orden AND decision = 'SANCIONAR'
                          AND baja_en IS NULL""")
                .param("pedido", pedidoId).param("orden", ordenSuministro).param("por", por)
                .update() == 1;
    }

    /**
     * Liga al expediente de deductiva recién creado las órdenes decididas del pedido (canceladas o con prórroga) que no
     * tenían oficio.
     */
    public int ligarDeductivas(long pedidoId, long expedienteId) {
        return db.sql("""
                        UPDATE dc SET expediente_id = :expediente
                        FROM decision_orden_suministro dc
                        LEFT JOIN sancion_expediente sx ON sx.id = dc.expediente_id AND sx.baja_en IS NULL
                        WHERE dc.pedido_compra_id = :pedido AND dc.baja_en IS NULL AND sx.id IS NULL""")
                .param("pedido", pedidoId).param("expediente", expedienteId)
                .update();
    }

    /**
     * Todas las decisiones de las órdenes del pedido, vigentes y dadas de baja, de la más antigua a la más reciente. Las
     * que registró la plataforma (cancelación por exceder la prórroga) dicen «Plataforma (automático)».
     */
    public List<DecisionRegistrada> decisiones(long pedidoId) {
        return db.sql("""
                        SELECT d.orden_suministro, d.decision, d.fecha_decision, d.dias_sancion, d.comentario,
                               d.esperar_hasta, d.tipo_cancelacion,
                               CASE WHEN d.registrado_por IS NULL THEN N'Plataforma (automático)'
                                    ELSE ur.nombre_completo END AS registrado_por,
                               d.registrado_en, d.baja_en,
                               CASE WHEN d.baja_en IS NOT NULL AND d.baja_por IS NULL THEN N'Plataforma (automático)'
                                    ELSE ub.nombre_completo END AS baja_por,
                               d.expediente_id
                        FROM decision_orden_suministro d
                        LEFT JOIN usuario ur ON ur.id = d.registrado_por
                        LEFT JOIN usuario ub ON ub.id = d.baja_por
                        WHERE d.pedido_compra_id = :pedido
                        ORDER BY d.orden_suministro, d.registrado_en, d.id""")
                .param("pedido", pedidoId)
                .query((rs, n) -> new DecisionRegistrada(rs.getString("orden_suministro"), rs.getString("decision"),
                        rs.getDate("fecha_decision").toLocalDate(), rs.getInt("dias_sancion"),
                        rs.getString("comentario"), rs.getString("registrado_por"),
                        rs.getTimestamp("registrado_en").toLocalDateTime(),
                        rs.getTimestamp("baja_en") == null ? null : rs.getTimestamp("baja_en").toLocalDateTime(),
                        rs.getString("baja_por"), rs.getObject("expediente_id", Long.class),
                        rs.getDate("esperar_hasta") == null ? null : rs.getDate("esperar_hasta").toLocalDate(),
                        rs.getString("tipo_cancelacion")))
                .list();
    }

    public void registrarEvento(long expedienteId, EtapaSancion etapa, LocalDate fecha, String detalle,
                                String comentario, boolean correccion, Registro registro) {
        db.sql(INSERTAR_EVENTO)
                .param("expediente", expedienteId).param("etapa", etapa.name()).param("fecha", Date.valueOf(fecha))
                .param("detalle", recortar(detalle, 500)).param("comentario", comentario)
                .param("correccion", correccion).param("area", registro.solicitante().area().name())
                .param("nombre", recortar(registro.nombre(), 150)).param("oficina", recortar(registro.oficina(), 150))
                .param("confirmado", registro.confirmado()).param("por", registro.usuarioId())
                .update();
    }

    // Los actualizar* devuelven true si el expediente seguía en 'anterior' y se actualizó.

    public boolean actualizarEmision(long id, EtapaSancion anterior, String oficio, LocalDate fecha, long por) {
        return actualizar(ACTUALIZAR_EMISION, id, anterior, EtapaSancion.OFICIO_EMITIDO, fecha, por)
                .param("oficio", oficio).update() > 0;
    }

    public boolean actualizarEnvio(long id, EtapaSancion anterior, LocalDate fecha, String reportadoA,
                                   MedioReporte medio, String correo, long por) {
        return actualizar(ACTUALIZAR_ENVIO, id, anterior, EtapaSancion.ENVIADO_RM, fecha, por)
                .param("reportadoA", reportadoA).param("medio", medio.name()).param("correo", correo)
                .update() > 0;
    }

    public boolean actualizarRecepcion(long id, EtapaSancion anterior, LocalDate fecha, long por) {
        return actualizar(ACTUALIZAR_RECEPCION, id, anterior, EtapaSancion.RECIBIDO_RM, fecha, por).update() > 0;
    }

    public boolean actualizarOficioRm(long id, EtapaSancion anterior, String oficio, LocalDate fecha, BigDecimal monto,
                                      long por) {
        return actualizar(ACTUALIZAR_OFICIO_RM, id, anterior, EtapaSancion.OFICIO_RM, fecha, por)
                .param("oficio", oficio).param("monto", monto).update() > 0;
    }

    public boolean actualizarNotificacion(long id, EtapaSancion anterior, LocalDate fecha, boolean datosDeposito,
                                          long por) {
        return actualizar(ACTUALIZAR_NOTIFICACION, id, anterior, EtapaSancion.NOTIFICADA, fecha, por)
                .param("datosDeposito", datosDeposito).update() > 0;
    }

    /** PAGADA con pago; NO_PAGADA con motivo (pago null). */
    public boolean actualizarResolucion(long id, EtapaSancion anterior, EtapaSancion etapa, LocalDate fecha, Pago pago,
                                        String motivo, long por) {
        return actualizar(ACTUALIZAR_RESOLUCION, id, anterior, etapa, fecha, por)
                .param("forma", pago == null ? null : pago.forma().name())
                .param("monto", pago == null ? null : pago.monto())
                .param("referencia", pago == null ? null : pago.referencia())
                .param("cuenta", pago == null ? null : pago.cuenta())
                .param("banco", pago == null ? null : pago.banco())
                .param("factura", pago == null ? null : pago.factura())
                .param("motivo", motivo).update() > 0;
    }

    private JdbcClient.StatementSpec actualizar(String set, long id, EtapaSancion anterior, EtapaSancion etapa,
                                                LocalDate fecha, long por) {
        return db.sql(unir(set + MODIFICADO, CONDICION))
                .param("id", id).param("anterior", anterior.name()).param("etapa", etapa.name())
                .param("fecha", Date.valueOf(fecha)).param("por", por);
    }

    // ------------------------------------------------------------------ Apoyo

    /** Folio visible: SAN-<año de alta>-<id con 4 dígitos>. */
    public static String folio(long id, LocalDateTime creadoEn) {
        return "SAN-" + creadoEn.getYear() + "-" + String.format("%04d", id);
    }

    private static String condiciones(Filtro filtro) {
        return unir(filtro.etapas().isEmpty() ? "" : POR_ETAPA, filtro.busqueda() == null ? "" : BUSQUEDA,
                filtro.estancadoHasta() == null ? "" : ESTANCADOS, filtro.desde() == null ? "" : REPORTE_DESDE,
                filtro.hasta() == null ? "" : REPORTE_HASTA, filtro.pedidos().isEmpty() ? "" : DE_PEDIDOS);
    }

    /** Une fragmentos de SQL con un espacio: un bloque """…""" pierde el espacio inicial al concatenarse. */
    private static String unir(String... partes) {
        return String.join(" ", partes);
    }

    private static JdbcClient.StatementSpec parametros(JdbcClient.StatementSpec consulta, Filtro filtro) {
        if (!filtro.etapas().isEmpty()) {
            consulta = consulta.param("etapas", filtro.etapas().stream().map(Enum::name).toList());
        }
        if (filtro.busqueda() != null) {
            consulta = consulta.param("busqueda", "%" + filtro.busqueda() + "%");
        }
        if (filtro.estancadoHasta() != null) {
            consulta = consulta.param("estancadoHasta", Date.valueOf(filtro.estancadoHasta()));
        }
        if (filtro.desde() != null) {
            consulta = consulta.param("desde", Date.valueOf(filtro.desde()));
        }
        if (filtro.hasta() != null) {
            consulta = consulta.param("hasta", Date.valueOf(filtro.hasta()));
        }
        if (!filtro.pedidos().isEmpty()) {
            consulta = consulta.param("pedidos", filtro.pedidos());
        }
        return consulta;
    }

    private static ExpedienteResumen resumen(ResultSet rs, LocalDate hoy) throws SQLException {
        LocalDate ultima = fecha(rs, "ultima_fecha");
        return new ExpedienteResumen(rs.getLong("id"),
                folio(rs.getLong("id"), rs.getTimestamp("creado_en").toLocalDateTime()),
                rs.getLong("pedido_compra_id"), rs.getString("pedido_folio"), rs.getString("proveedor"),
                rs.getString("contrato"), EtapaSancion.valueOf(rs.getString("etapa")),
                rs.getBigDecimal("pena_calculada"), rs.getBigDecimal("monto_final"), rs.getString("oficio_farmacia"),
                fecha(rs, "fecha_oficio_farmacia"), ultima,
                rs.getTimestamp("ultimo_registro") == null ? null : rs.getTimestamp("ultimo_registro").toLocalDateTime(),
                ultima == null ? 0 : ChronoUnit.DAYS.between(ultima, hoy), TipoOficio.valueOf(rs.getString("tipo")),
                fecha(rs, "limite_natural"), fecha(rs, "limite_erp"), rs.getString("orden_suministro"));
    }

    private static LocalDate fecha(ResultSet rs, String columna) throws SQLException {
        Date d = rs.getDate(columna);
        return d == null ? null : d.toLocalDate();
    }

    private static String recortar(String texto, int maximo) {
        return texto == null || texto.length() <= maximo ? texto : texto.substring(0, maximo);
    }
}
