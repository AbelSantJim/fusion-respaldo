package com.example.backend.rescision.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.example.backend.rescision.model.AreaRescision;
import com.example.backend.rescision.model.EstatusRescision;
import com.example.backend.rescision.model.EtapaRescision;
import com.example.backend.rescision.model.EventoRescision;
import com.example.backend.rescision.model.OrdenFalta;
import com.example.backend.rescision.model.SancionContrato;
import com.example.backend.seguimiento.model.EtapaSancion;

/**
 * Rescisión de contratos (módulo de SIGEPA, V101): las faltas de cada contrato (vista v_falta_orden_suministro), sus
 * sanciones (sancion_expediente) y el trámite (rescision_contrato, rescision_evento y rescision_falta).
 *
 * El contrato es empresa + proveedor + número (NoContratoInterno), como en contrato_condicion_sancion (V97). Viaja como
 * una sola clave de texto, empresa|proveedor|número ({@link Contrato#clave()}).
 */
@Repository
public class RescisionRepository {

    /**
     * Contratos conocidos (k): los de los pedidos y las bolsas de Intelisis, y los que tienen una rescisión. Faltas por
     * contrato (f), sanciones por contrato (s).
     */
    private static final String CONTEOS = """
            WITH k AS (
                SELECT empresa, proveedor, LTRIM(RTRIM(contrato)) AS contrato FROM v_pedido
                WHERE LTRIM(RTRIM(ISNULL(contrato, ''))) <> ''
                UNION
                SELECT empresa, proveedor, LTRIM(RTRIM(contrato)) FROM v_contrato
                WHERE LTRIM(RTRIM(ISNULL(contrato, ''))) <> ''
                UNION
                SELECT empresa, proveedor, contrato FROM rescision_contrato),
            f AS (
                SELECT empresa, proveedor, contrato,
                       SUM(CASE WHEN tipo = 'TARDE' THEN 1 ELSE 0 END) AS tarde,
                       SUM(CASE WHEN tipo = 'SIN_RECEPCION' THEN 1 ELSE 0 END) AS sin_recepcion
                FROM v_falta_orden_suministro GROUP BY empresa, proveedor, contrato),
            s AS (
                SELECT p.empresa, p.proveedor, LTRIM(RTRIM(p.contrato)) AS contrato, COUNT(*) AS sanciones,
                       SUM(CASE WHEN se.etapa = 'PAGADA' THEN 1 ELSE 0 END) AS pagadas
                FROM sancion_expediente se
                JOIN v_pedido p ON p.compra_id = se.pedido_compra_id
                WHERE se.baja_en IS NULL AND LTRIM(RTRIM(ISNULL(p.contrato, ''))) <> ''
                GROUP BY p.empresa, p.proveedor, LTRIM(RTRIM(p.contrato)))
            """;

    private static final String COLUMNAS_CONTEO = """
            ISNULL(f.tarde, 0) AS ordenes_tarde, ISNULL(f.sin_recepcion, 0) AS ordenes_sin_recepcion,
            ISNULL(s.sanciones, 0) AS sanciones, ISNULL(s.pagadas, 0) AS sanciones_pagadas""";

    private static final String MISMO_CONTRATO = "%1$s.empresa = %2$s.empresa AND %1$s.proveedor = %2$s.proveedor"
            + " AND %1$s.contrato = %2$s.contrato";

    /** Cada contrato con sus conteos; CONTRATOS agrega que tenga algo que mostrar. */
    private static final String CONTRATO_BASE = """
            %s
            SELECT k.empresa, k.proveedor AS proveedor_clave, k.contrato, ISNULL(pv.nombre, k.proveedor) AS proveedor, %s,
                   r.id AS rescision_id, r.estatus AS rescision_estatus, r.creado_en AS rescision_creada,
                   COUNT(*) OVER () AS total
            FROM k
            LEFT JOIN v_proveedor pv ON pv.proveedor = k.proveedor
            LEFT JOIN f ON %s
            LEFT JOIN s ON %s
            LEFT JOIN rescision_contrato r ON %s AND r.estatus <> 'CANCELADA'
            WHERE 1 = 1""".formatted(CONTEOS, COLUMNAS_CONTEO, MISMO_CONTRATO.formatted("f", "k"),
            MISMO_CONTRATO.formatted("s", "k"), MISMO_CONTRATO.formatted("r", "k"));

    private static final String CONTRATOS = CONTRATO_BASE
            + " AND (f.contrato IS NOT NULL OR s.contrato IS NOT NULL OR r.id IS NOT NULL)";

    /**
     * Faltas que ya tienen su sanción emitida (expediente vigente, en cualquier etapa): oficio de pena de esa orden u
     * oficio de cancelación que incluye la orden. Para el correo «Contratos y sus rescisiones» (17/12/2026): aunque una
     * orden amerite sanción, solo cuenta si ya se emitió.
     */
    private static final String FALTAS_SANCIONADAS = """
            FROM v_falta_orden_suministro v
                WHERE EXISTS (SELECT 1 FROM sancion_expediente se
                              WHERE se.pedido_compra_id = v.pedido_compra_id AND se.baja_en IS NULL AND se.tipo = 'ATRASO'
                                AND (se.orden_suministro = v.orden_suministro OR se.orden_suministro IS NULL))
                   OR EXISTS (SELECT 1 FROM decision_orden_suministro dc
                              JOIN sancion_expediente sx ON sx.id = dc.expediente_id AND sx.baja_en IS NULL
                              WHERE dc.pedido_compra_id = v.pedido_compra_id
                                AND dc.orden_suministro = v.orden_suministro
                                AND dc.decision = 'CANCELAR' AND dc.baja_en IS NULL)
                GROUP BY empresa, proveedor, contrato),""";

    private static final String FALTAS_TODAS = "FROM v_falta_orden_suministro GROUP BY empresa, proveedor, contrato),";

    private static final String ORDEN_CONTRATOS = " ORDER BY ISNULL(f.tarde, 0) + ISNULL(f.sin_recepcion, 0) DESC,"
            + " ISNULL(s.sanciones, 0) DESC, k.contrato COLLATE Modern_Spanish_CI_AS, k.proveedor";

    private static final String RESCISIONES = """
            %s
            SELECT rc.id, rc.empresa, rc.proveedor AS proveedor_clave, rc.contrato,
                   ISNULL(pv.nombre, rc.proveedor) AS proveedor, rc.formalizado,
                   rc.estatus, rc.etapa, rc.fecha_inicio, rc.creado_en, rc.motivo, rc.fecha_conclusion,
                   rc.cancelada_en, rc.motivo_cancelacion, rc.ordenes_tarde AS tarde_inicio,
                   rc.ordenes_sin_recepcion AS sin_recepcion_inicio, rc.sanciones AS sanciones_inicio,
                   (SELECT MAX(ev.registrado_en) FROM rescision_evento ev WHERE ev.rescision_id = rc.id)
                       AS ultimo_registro,
                   %s,
                   COUNT(*) OVER () AS total
            FROM rescision_contrato rc
            LEFT JOIN v_proveedor pv ON pv.proveedor = rc.proveedor
            LEFT JOIN f ON %s
            LEFT JOIN s ON %s
            WHERE 1 = 1""".formatted(CONTEOS, COLUMNAS_CONTEO, MISMO_CONTRATO.formatted("f", "rc"),
            MISMO_CONTRATO.formatted("s", "rc"));

    private static final String INSERTAR_EVENTO = """
            INSERT INTO rescision_evento (rescision_id, etapa, fecha, detalle, documento, destinatario, comentario,
                                          correccion, area, nombre, oficina, confirmado, registrado_por)
            VALUES (:rescision, :etapa, :fecha, :detalle, :documento, :destinatario, :comentario, :correccion,
                    :area, :nombre, :oficina, :confirmado, :por)""";

    /** Un contrato: empresa + proveedor (clave de Intelisis) + número. */
    public record Contrato(String empresa, String proveedor, String numero) {
        /** empresa|proveedor|número: la clave con que viaja al frontend. */
        public String clave() {
            return empresa + "|" + proveedor + "|" + numero;
        }
    }

    /** Contrato con sus conteos (fila de la búsqueda). */
    public record FilaContrato(Contrato contrato, String proveedorNombre, int ordenesTarde, int ordenesSinRecepcion,
                               int sanciones, int sancionesPagadas, Long rescisionId, String rescisionEstatus,
                               LocalDateTime rescisionCreada) {}

    /** Rescisión con los conteos de hoy de su contrato y los congelados al iniciar. */
    public record FilaRescision(long id, Contrato contrato, String proveedorNombre, boolean formalizado,
                                EstatusRescision estatus, EtapaRescision etapa, LocalDate fechaInicio,
                                LocalDateTime creadoEn, String motivo, LocalDate fechaConclusion,
                                LocalDateTime canceladaEn, String motivoCancelacion, int tardeAlIniciar,
                                int sinRecepcionAlIniciar, int sancionesAlIniciar, LocalDateTime ultimoRegistro,
                                int ordenesTarde, int ordenesSinRecepcion, int sanciones, int sancionesPagadas) {}

    /** Quién registra un paso: su área, lo que escribe y su usuario de SICOMED. */
    public record Registro(AreaRescision area, String nombre, String oficina, boolean confirmado, long usuarioId) {}

    private final JdbcClient db;

    public RescisionRepository(JdbcClient db) {
        this.db = db;
    }

    /** rescision.faltas_aviso (3 si no está). */
    public int faltasAviso() {
        return db.sql("SELECT valor FROM sancion_parametro WHERE clave = 'rescision.faltas_aviso'")
                .query(String.class).optional()
                .map(v -> {
                    try {
                        return Integer.parseInt(v.trim());
                    } catch (NumberFormatException ex) {
                        return 3;
                    }
                })
                .orElse(3);
    }

    /** id y nombre completo del usuario activo de SICOMED con ese nombre de usuario. */
    public Optional<Object[]> usuario(String nombreUsuario) {
        return db.sql("SELECT id, nombre_completo FROM usuario WHERE nombre_usuario = :usuario")
                .param("usuario", nombreUsuario)
                .query((rs, n) -> new Object[] {rs.getLong(1), rs.getString(2)})
                .optional();
    }

    // ------------------------------------------------------------------ Contratos y faltas

    /**
     * Contratos con alguna falta, sanción o rescisión vigente; los de más faltas primero. contrato y proveedor: texto a
     * buscar (null = sin filtro). minimoFaltas: 0 = todos. limite 0 = sin paginar. soloSancionadas: cuenta solo las
     * faltas con sanción emitida (correo).
     */
    public List<FilaContrato> contratos(String contrato, String proveedor, int minimoFaltas, boolean soloSancionadas,
                                        int offset, int limite, long[] total) {
        StringBuilder sql = new StringBuilder(soloSancionadas ? CONTRATOS.replace(FALTAS_TODAS, FALTAS_SANCIONADAS)
                : CONTRATOS);
        if (contrato != null) {
            sql.append(" AND k.contrato LIKE :contrato");
        }
        if (proveedor != null) {
            sql.append(" AND (pv.nombre LIKE :proveedor OR k.proveedor LIKE :proveedor)");
        }
        if (minimoFaltas > 0) {
            sql.append(" AND ISNULL(f.tarde, 0) + ISNULL(f.sin_recepcion, 0) >= :minimo");
        }
        sql.append(ORDEN_CONTRATOS);
        if (limite > 0) {
            sql.append(" OFFSET :offset ROWS FETCH NEXT :limite ROWS ONLY");
        }
        JdbcClient.StatementSpec consulta = db.sql(sql.toString());
        if (contrato != null) {
            consulta = consulta.param("contrato", "%" + contrato + "%");
        }
        if (proveedor != null) {
            consulta = consulta.param("proveedor", "%" + proveedor + "%");
        }
        if (minimoFaltas > 0) {
            consulta = consulta.param("minimo", minimoFaltas);
        }
        if (limite > 0) {
            consulta = consulta.param("offset", offset).param("limite", limite);
        }
        return consulta.query((rs, n) -> {
            total[0] = rs.getLong("total");
            return filaContrato(rs);
        }).list();
    }

    public Optional<FilaContrato> contrato(Contrato c) {
        return db.sql(CONTRATO_BASE + " AND k.empresa = :empresa AND k.proveedor = :proveedor AND k.contrato = :numero")
                .param("empresa", c.empresa()).param("proveedor", c.proveedor()).param("numero", c.numero())
                .query((rs, n) -> filaContrato(rs))
                .optional();
    }

    /** Órdenes que hoy cuentan como falta del contrato, las más recientes primero. */
    public List<OrdenFalta> faltas(Contrato c) {
        return db.sql("""
                        SELECT pedido_compra_id, folio, orden_suministro, tipo, limite_natural, cantidad, recibido,
                               ultima_recepcion, dias_atraso, cancelada
                        FROM v_falta_orden_suministro
                        WHERE empresa = :empresa AND proveedor = :proveedor AND contrato = :numero
                        ORDER BY limite_natural DESC, folio, orden_suministro""")
                .param("empresa", c.empresa()).param("proveedor", c.proveedor()).param("numero", c.numero())
                .query((rs, n) -> new OrdenFalta(rs.getLong("pedido_compra_id"), rs.getString("folio"),
                        rs.getString("orden_suministro"), rs.getString("tipo"), fecha(rs, "limite_natural"),
                        rs.getBigDecimal("cantidad"), rs.getBigDecimal("recibido"), fecha(rs, "ultima_recepcion"),
                        rs.getInt("dias_atraso"), rs.getInt("cancelada") == 1))
                .list();
    }

    /** Expedientes de sanción del contrato (en cualquier etapa), los más recientes primero. */
    public List<SancionContrato> sanciones(Contrato c) {
        return db.sql("""
                        SELECT se.id, se.creado_en, se.pedido_compra_id, p.mov_id AS folio, se.orden_suministro,
                               se.tipo, se.etapa, se.oficio_farmacia, se.fecha_oficio_farmacia
                        FROM sancion_expediente se
                        JOIN v_pedido p ON p.compra_id = se.pedido_compra_id
                        WHERE p.empresa = :empresa AND p.proveedor = :proveedor AND LTRIM(RTRIM(p.contrato)) = :numero
                          AND se.baja_en IS NULL
                        ORDER BY se.fecha_oficio_farmacia DESC, se.id DESC""")
                .param("empresa", c.empresa()).param("proveedor", c.proveedor()).param("numero", c.numero())
                .query((rs, n) -> {
                    EtapaSancion etapa = EtapaSancion.valueOf(rs.getString("etapa"));
                    long id = rs.getLong("id");
                    return new SancionContrato(id, folioSancion(id, rs.getTimestamp("creado_en")),
                            rs.getLong("pedido_compra_id"), rs.getString("folio"), rs.getString("orden_suministro"),
                            rs.getString("tipo"), etapa.name(), etapa.etiqueta(), etapa.esFinal(),
                            rs.getString("oficio_farmacia"), fecha(rs, "fecha_oficio_farmacia"));
                })
                .list();
    }

    // ------------------------------------------------------------------ Rescisiones

    /**
     * Rescisiones, las más recientes primero. estatus vacío = todas. etapas vacío = cualquier etapa. soloFormalizadas:
     * solo el flujo con Jurídico. contrato / proveedor: filtros por separado; busqueda: uno u otro (null = sin filtro).
     */
    public List<FilaRescision> rescisiones(List<EstatusRescision> estatus, List<EtapaRescision> etapas,
                                           boolean soloFormalizadas, String contrato, String proveedor,
                                           String busqueda, int offset, int limite, long[] total) {
        StringBuilder sql = new StringBuilder(RESCISIONES);
        if (!estatus.isEmpty()) {
            sql.append(" AND rc.estatus IN (:estatus)");
        }
        if (!etapas.isEmpty()) {
            sql.append(" AND rc.etapa IN (:etapas)");
        }
        if (soloFormalizadas) {
            sql.append(" AND rc.formalizado = 1");
        }
        if (contrato != null) {
            sql.append(" AND rc.contrato LIKE :contrato");
        }
        if (proveedor != null) {
            sql.append(" AND (pv.nombre LIKE :proveedor OR rc.proveedor LIKE :proveedor)");
        }
        if (busqueda != null) {
            sql.append(" AND (rc.contrato LIKE :busqueda OR pv.nombre LIKE :busqueda OR rc.proveedor LIKE :busqueda)");
        }
        sql.append(" ORDER BY rc.creado_en DESC, rc.id DESC");
        if (limite > 0) {
            sql.append(" OFFSET :offset ROWS FETCH NEXT :limite ROWS ONLY");
        }
        JdbcClient.StatementSpec consulta = db.sql(sql.toString());
        if (!estatus.isEmpty()) {
            consulta = consulta.param("estatus", estatus.stream().map(Enum::name).toList());
        }
        if (!etapas.isEmpty()) {
            consulta = consulta.param("etapas", etapas.stream().map(Enum::name).toList());
        }
        if (contrato != null) {
            consulta = consulta.param("contrato", "%" + contrato + "%");
        }
        if (proveedor != null) {
            consulta = consulta.param("proveedor", "%" + proveedor + "%");
        }
        if (busqueda != null) {
            consulta = consulta.param("busqueda", "%" + busqueda + "%");
        }
        if (limite > 0) {
            consulta = consulta.param("offset", offset).param("limite", limite);
        }
        return consulta.query((rs, n) -> {
            total[0] = rs.getLong("total");
            return filaRescision(rs);
        }).list();
    }

    public Optional<FilaRescision> rescision(long id) {
        return db.sql(RESCISIONES + " AND rc.id = :id")
                .param("id", id)
                .query((rs, n) -> filaRescision(rs))
                .optional();
    }

    /** La rescisión vigente (en proceso o concluida) del contrato, si hay. */
    public Optional<Long> vigenteDelContrato(Contrato c) {
        return db.sql("""
                        SELECT id FROM rescision_contrato
                        WHERE empresa = :empresa AND proveedor = :proveedor AND contrato = :numero
                          AND estatus <> 'CANCELADA'""")
                .param("empresa", c.empresa()).param("proveedor", c.proveedor()).param("numero", c.numero())
                .query(Long.class).optional();
    }

    public long crear(Contrato c, boolean formalizado, LocalDate fecha, String motivo, int tarde, int sinRecepcion,
                      int sanciones, long por) {
        return db.sql("""
                        INSERT INTO rescision_contrato (empresa, proveedor, contrato, formalizado, etapa, estatus,
                                                        fecha_inicio, motivo, ordenes_tarde, ordenes_sin_recepcion,
                                                        sanciones, creado_por)
                        OUTPUT INSERTED.id
                        VALUES (:empresa, :proveedor, :numero, :formalizado, 'INICIADA', 'EN_PROCESO', :fecha, :motivo,
                                :tarde, :sin, :sanciones, :por)""")
                .param("empresa", c.empresa()).param("proveedor", c.proveedor()).param("numero", c.numero())
                .param("formalizado", formalizado).param("fecha", Date.valueOf(fecha))
                .param("motivo", motivo).param("tarde", tarde).param("sin", sinRecepcion)
                .param("sanciones", sanciones).param("por", por)
                .query(Long.class).single();
    }

    /** Congela las faltas con que se inició. */
    public void congelarFaltas(long rescisionId, List<OrdenFalta> ordenes) {
        for (OrdenFalta o : ordenes) {
            db.sql("""
                            INSERT INTO rescision_falta (rescision_id, pedido_compra_id, folio, orden_suministro, tipo,
                                                         limite_natural, cantidad, recibido, ultima_recepcion,
                                                         dias_atraso)
                            VALUES (:rescision, :pedido, :folio, :orden, :tipo, :limite, :cantidad, :recibido, :ultima,
                                    :dias)""")
                    .param("rescision", rescisionId).param("pedido", o.pedidoId()).param("folio", o.pedidoFolio())
                    .param("orden", o.ordenSuministro()).param("tipo", o.tipo())
                    .param("limite", Date.valueOf(o.limiteNatural()))
                    .param("cantidad", cero(o.cantidad())).param("recibido", cero(o.recibido()))
                    .param("ultima", o.ultimaRecepcion() == null ? null : Date.valueOf(o.ultimaRecepcion()))
                    .param("dias", o.diasAtraso())
                    .update();
        }
    }

    /** Las faltas congeladas al iniciar. */
    public List<OrdenFalta> faltasCongeladas(long rescisionId) {
        return db.sql("""
                        SELECT rf.pedido_compra_id, ISNULL(p.mov_id, rf.folio) AS folio, rf.orden_suministro, rf.tipo,
                               rf.limite_natural, rf.cantidad, rf.recibido, rf.ultima_recepcion, rf.dias_atraso,
                               CASE WHEN EXISTS (SELECT 1 FROM decision_orden_suministro dc
                                                 WHERE dc.pedido_compra_id = rf.pedido_compra_id
                                                   AND dc.orden_suministro = rf.orden_suministro
                                                   AND dc.decision = 'CANCELAR' AND dc.baja_en IS NULL)
                                    THEN 1 ELSE 0 END AS cancelada
                        FROM rescision_falta rf
                        LEFT JOIN v_pedido p ON p.compra_id = rf.pedido_compra_id
                        WHERE rf.rescision_id = :rescision
                        ORDER BY rf.limite_natural DESC, folio, rf.orden_suministro""")
                .param("rescision", rescisionId)
                .query((rs, n) -> new OrdenFalta(rs.getLong("pedido_compra_id"), rs.getString("folio"),
                        rs.getString("orden_suministro"), rs.getString("tipo"), fecha(rs, "limite_natural"),
                        rs.getBigDecimal("cantidad"), rs.getBigDecimal("recibido"), fecha(rs, "ultima_recepcion"),
                        rs.getInt("dias_atraso"), rs.getInt("cancelada") == 1))
                .list();
    }

    /**
     * Mueve la rescisión a 'etapa' si sigue en proceso y en 'anterior' (si no, alguien más la movió). concluye: el
     * paso es el último del flujo (queda RESCINDIDO con su fecha).
     */
    public boolean avanzar(long id, EtapaRescision anterior, EtapaRescision etapa, boolean concluye, LocalDate fecha,
                           long por) {
        return db.sql("""
                        UPDATE rescision_contrato
                        SET etapa = :etapa,
                            estatus = CASE WHEN :concluye = 1 THEN 'RESCINDIDO' ELSE estatus END,
                            fecha_conclusion = CASE WHEN :concluye = 1 THEN :fecha ELSE fecha_conclusion END,
                            modificado_en = SYSDATETIME(), modificado_por = :por
                        WHERE id = :id AND etapa = :anterior
                          AND (estatus = 'EN_PROCESO' OR (estatus = 'RESCINDIDO' AND :etapa = :anterior))""")
                .param("id", id).param("anterior", anterior.name()).param("etapa", etapa.name())
                .param("concluye", concluye ? 1 : 0).param("fecha", Date.valueOf(fecha))
                .param("por", por)
                .update() > 0;
    }

    public boolean cancelar(long id, String motivo, long por) {
        return db.sql("""
                        UPDATE rescision_contrato
                        SET estatus = 'CANCELADA', cancelada_en = SYSDATETIME(), cancelada_por = :por,
                            motivo_cancelacion = :motivo, modificado_en = SYSDATETIME(), modificado_por = :por
                        WHERE id = :id AND estatus = 'EN_PROCESO'""")
                .param("id", id).param("motivo", motivo).param("por", por)
                .update() > 0;
    }

    public void registrarEvento(long rescisionId, EtapaRescision etapa, LocalDate fecha, String detalle,
                                String documento, String destinatario, String comentario, boolean correccion,
                                Registro registro) {
        db.sql(INSERTAR_EVENTO)
                .param("rescision", rescisionId).param("etapa", etapa.name()).param("fecha", Date.valueOf(fecha))
                .param("detalle", recortar(detalle, 500)).param("documento", documento)
                .param("destinatario", destinatario).param("comentario", comentario).param("correccion", correccion)
                .param("area", registro.area().name()).param("nombre", recortar(registro.nombre(), 150))
                .param("oficina", recortar(registro.oficina(), 150)).param("confirmado", registro.confirmado())
                .param("por", registro.usuarioId())
                .update();
    }

    /** Historial, del más antiguo al más reciente. */
    public List<EventoRescision> eventos(long rescisionId) {
        return db.sql("""
                        SELECT ev.id, ev.etapa, ev.fecha, ev.detalle, ev.documento, ev.destinatario, ev.comentario,
                               ev.correccion, ev.area, ev.nombre, ev.oficina, ev.confirmado,
                               u.nombre_completo AS registrado_por, ev.registrado_en
                        FROM rescision_evento ev
                        JOIN usuario u ON u.id = ev.registrado_por
                        WHERE ev.rescision_id = :rescision
                        ORDER BY ev.registrado_en, ev.id""")
                .param("rescision", rescisionId)
                .query((rs, n) -> {
                    EtapaRescision etapa = EtapaRescision.valueOf(rs.getString("etapa"));
                    return new EventoRescision(rs.getLong("id"), etapa, etapa.etiqueta(), fecha(rs, "fecha"),
                            rs.getString("detalle"), rs.getString("documento"), rs.getString("destinatario"),
                            rs.getString("comentario"), rs.getBoolean("correccion"),
                            AreaRescision.valueOf(rs.getString("area")), rs.getString("nombre"),
                            rs.getString("oficina"), rs.getBoolean("confirmado"), rs.getString("registrado_por"),
                            fechaHora(rs, "registrado_en"));
                })
                .list();
    }

    // ------------------------------------------------------------------ Utilidades

    /** Folio visible de una rescisión: RES-<año de alta>-<id con 4 dígitos>. */
    public static String folio(long id, LocalDateTime creadoEn) {
        return "RES-" + creadoEn.getYear() + "-" + String.format("%04d", id);
    }

    /** El mismo folio que Seguimiento de sanciones (SAN-<año>-<id>). */
    private static String folioSancion(long id, Timestamp creadoEn) {
        int anio = creadoEn == null ? LocalDate.now().getYear() : creadoEn.toLocalDateTime().getYear();
        return "SAN-" + anio + "-" + String.format("%04d", id);
    }

    private static FilaContrato filaContrato(ResultSet rs) throws SQLException {
        Number rescision = (Number) rs.getObject("rescision_id");
        return new FilaContrato(contratoDe(rs), rs.getString("proveedor"),
                rs.getInt("ordenes_tarde"), rs.getInt("ordenes_sin_recepcion"), rs.getInt("sanciones"),
                rs.getInt("sanciones_pagadas"), rescision == null ? null : rescision.longValue(),
                rs.getString("rescision_estatus"), fechaHora(rs, "rescision_creada"));
    }

    private static FilaRescision filaRescision(ResultSet rs) throws SQLException {
        return new FilaRescision(rs.getLong("id"), contratoDe(rs), rs.getString("proveedor"),
                rs.getBoolean("formalizado"),
                EstatusRescision.valueOf(rs.getString("estatus")), EtapaRescision.valueOf(rs.getString("etapa")),
                fecha(rs, "fecha_inicio"), fechaHora(rs, "creado_en"), rs.getString("motivo"),
                fecha(rs, "fecha_conclusion"), fechaHora(rs, "cancelada_en"), rs.getString("motivo_cancelacion"),
                rs.getInt("tarde_inicio"), rs.getInt("sin_recepcion_inicio"), rs.getInt("sanciones_inicio"),
                fechaHora(rs, "ultimo_registro"), rs.getInt("ordenes_tarde"), rs.getInt("ordenes_sin_recepcion"),
                rs.getInt("sanciones"), rs.getInt("sanciones_pagadas"));
    }

    private static Contrato contratoDe(ResultSet rs) throws SQLException {
        return new Contrato(rs.getString("empresa"), rs.getString("proveedor_clave"), rs.getString("contrato"));
    }

    private static BigDecimal cero(BigDecimal valor) {
        return valor == null ? BigDecimal.ZERO : valor;
    }

    private static String recortar(String texto, int maximo) {
        return texto == null || texto.length() <= maximo ? texto : texto.substring(0, maximo);
    }

    private static LocalDate fecha(ResultSet rs, String columna) throws SQLException {
        Date valor = rs.getDate(columna);
        return valor == null ? null : valor.toLocalDate();
    }

    private static LocalDateTime fechaHora(ResultSet rs, String columna) throws SQLException {
        Timestamp valor = rs.getTimestamp(columna);
        return valor == null ? null : valor.toLocalDateTime();
    }
}
