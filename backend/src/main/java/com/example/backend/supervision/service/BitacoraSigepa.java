package com.example.backend.supervision.service;

import java.util.Arrays;
import java.util.stream.Stream;

/**
 * Partes de la bitácora de movimientos con lo que se trajo de SIGEPA (área = rol de quien lo hizo): pasos de las sanciones y de
 * las rescisiones, decisiones por orden de suministro, condiciones de sanción por contrato, altas / cambios / bajas de
 * proveedores, contratos y pedidos propios, y la asignación y el envío manual de correos.
 *
 * <p>El área es el rol de quien hizo el movimiento (ver {@link #area}). Mismas columnas y mismos dos parámetros (desde, hasta) que {@link ServicioBitacora#PARTES}. Solo lee las tablas
 * donde cada pantalla ya guarda quién hizo qué (V98, V101–V104); no agrega tablas.
 *
 * <p>Límites de lo que se puede saber: de un cambio a un proveedor, contrato o pedido propio solo queda el último
 * (modificado_en / modificado_por). Las bajas en cascada (una partida que se da de baja con su contrato) no se repiten:
 * sale solo la del contrato.
 */
final class BitacoraSigepa {

    private BitacoraSigepa() {
    }

    /**
     * Área del renglón = el rol de quien lo hizo: Contabilidad (Farmacia o Almacén) lleva proveedores, contratos, pedidos, sanciones y
     * rescisiones (FARMACIA o ALMACEN); Recursos Materiales y Jurídico siguen en Supervisión (SUPERVISION) y los correos los
     * maneja Administración (ADMIN).
     */
    private static String area(String usuario) {
        return "(SELECT ro.nombre FROM usuario uo JOIN rol ro ON ro.id = uo.rol_id WHERE uo.id = " + usuario + ")";
    }

    /** Folio del pedido (de Intelisis o propio) por el compra_id que guardan sanciones y decisiones. */
    private static final String FOLIO_PEDIDO = "COALESCE(ip.mov_id, ps.folio)";
    private static final String JOIN_PEDIDO = """
            LEFT JOIN intelisis_pedido ip ON ip.compra_id = %1$s.pedido_compra_id
            LEFT JOIN pedido_sistema ps ON ps.id = %1$s.pedido_compra_id""";

    private static final String DINERO = "N'$' + CONVERT(VARCHAR(30), CAST(%s AS MONEY), 1)";

    /** Mismo momento (la misma acción): las bajas en cascada y las correcciones se hacen en la misma transacción. */
    private static String mismoMomento(String a, String b) {
        return "ABS(DATEDIFF(second, " + a + ", " + b + ")) <= 5";
    }

    static final String[] PARTES = {
            // ---------- Seguimiento de sanciones ----------
            """
            SELECT CAST(ev.fecha_evento AS DATETIME2(0)), ev.registrado_en, %s, N'Seguimiento de sanciones',
                   CASE ev.etapa WHEN 'OFICIO_EMITIDO' THEN N'Sanción: oficio emitido' WHEN 'ENVIADO_RM' THEN N'Sanción: enviada a RM'
                        WHEN 'RECIBIDO_RM' THEN N'Sanción: recibida por RM' WHEN 'OFICIO_RM' THEN N'Sanción: oficio de RM elaborado'
                        WHEN 'NOTIFICADA' THEN N'Sanción: notificada al proveedor' WHEN 'PAGADA' THEN N'Sanción: pagada'
                        ELSE N'Sanción: obligación pendiente' END,
                   ev.registrado_por, NULL, NULL, NULL, NULL, ev.comentario,
                   CASE WHEN ev.correccion = 1 THEN N'Corrección · ' ELSE N'' END
                       + CASE WHEN se.tipo = 'DEDUCTIVA' THEN N'Deductiva · ' ELSE N'' END + ev.detalle
                       + COALESCE(N' · ' + ev.nombre + COALESCE(N' (' + ev.oficina + N')', N''), N''),
                   %s + COALESCE(N' · OS ' + se.orden_suministro, N'')
            FROM sancion_evento ev JOIN sancion_expediente se ON se.id = ev.expediente_id
            %s
            WHERE ev.fecha_evento >= ? AND ev.fecha_evento < ?""".formatted(area("ev.registrado_por"), FOLIO_PEDIDO, JOIN_PEDIDO.formatted("se")),
            """
            SELECT d.registrado_en, NULL, %s, N'Seguimiento de sanciones',
                   CASE WHEN d.tipo_cancelacion = 'EXCEDIO_PRORROGA' THEN N'Orden de suministro: excedió la prórroga de tiempo adicional (cancelada)'
                        WHEN d.decision = 'CANCELAR' THEN N'Orden de suministro: cancelar' ELSE N'Orden de suministro: esperar (prórroga)' END,
                   d.registrado_por, NULL, NULL, d.dias_sancion, N'días de atraso', d.comentario,
                   CASE WHEN EXISTS (SELECT 1 FROM decision_orden_suministro a WHERE a.pedido_compra_id = d.pedido_compra_id
                                     AND a.orden_suministro = d.orden_suministro AND a.id <> d.id AND %s)
                        THEN N'Corrige la decisión anterior · ' ELSE N'' END
                       + N'Pena calculada ' + %s + N' · decidida el ' + CONVERT(VARCHAR(10), d.fecha_decision, 103)
                       + COALESCE(N' · esperar hasta el ' + CONVERT(VARCHAR(10), d.esperar_hasta, 103), N''),
                   %s + N' · OS ' + d.orden_suministro
            FROM decision_orden_suministro d
            %s
            WHERE d.registrado_en >= ? AND d.registrado_en < ?""".formatted(area("d.registrado_por"), mismoMomento("a.baja_en", "d.registrado_en"),
                    DINERO.formatted("d.pena_calculada"), FOLIO_PEDIDO, JOIN_PEDIDO.formatted("d")),
            """
            SELECT d.baja_en, NULL, %s, N'Seguimiento de sanciones', N'Orden de suministro: decisión quitada', d.baja_por,
                   NULL, NULL, NULL, NULL, NULL, N'Era ' + LOWER(d.decision), %s + N' · OS ' + d.orden_suministro
            FROM decision_orden_suministro d
            %s
            WHERE d.baja_en IS NOT NULL
              AND NOT EXISTS (SELECT 1 FROM decision_orden_suministro n WHERE n.pedido_compra_id = d.pedido_compra_id
                              AND n.orden_suministro = d.orden_suministro AND n.id <> d.id AND %s)
              AND d.baja_en >= ? AND d.baja_en < ?""".formatted(area("d.baja_por"), FOLIO_PEDIDO, JOIN_PEDIDO.formatted("d"),
                    mismoMomento("n.registrado_en", "d.baja_en")),
            """
            SELECT c.registrado_en, NULL, %s, N'Contratos', N'Condiciones de sanción: registradas', c.registrado_por,
                   NULL, NULL, c.dias_maximos, N'días máximos', c.motivo,
                   CASE WHEN EXISTS (SELECT 1 FROM contrato_condicion_sancion a WHERE a.empresa = c.empresa AND a.proveedor = c.proveedor
                                     AND a.contrato = c.contrato AND a.id <> c.id AND %s)
                        THEN N'Reemplaza las anteriores · ' ELSE N'' END
                       + COALESCE(N'Pena ' + CAST(c.pena_porcentaje AS VARCHAR(10)) + N'%%', N'Pena por omisión'),
                   c.contrato
            FROM contrato_condicion_sancion c WHERE c.registrado_en >= ? AND c.registrado_en < ?"""
                    .formatted(area("c.registrado_por"), mismoMomento("a.baja_en", "c.registrado_en")),
            """
            SELECT c.baja_en, NULL, %s, N'Contratos', N'Condiciones de sanción: quitadas', c.baja_por, NULL, NULL, NULL, NULL,
                   NULL, N'Vuelve a las condiciones por omisión', c.contrato
            FROM contrato_condicion_sancion c
            WHERE c.baja_en IS NOT NULL
              AND NOT EXISTS (SELECT 1 FROM contrato_condicion_sancion n WHERE n.empresa = c.empresa AND n.proveedor = c.proveedor
                              AND n.contrato = c.contrato AND n.id <> c.id AND %s)
              AND c.baja_en >= ? AND c.baja_en < ?""".formatted(area("c.baja_por"), mismoMomento("n.registrado_en", "c.baja_en")),

            // ---------- Rescisión de contratos (el inicio y la cancelación también son pasos) ----------
            """
            SELECT CAST(e.fecha AS DATETIME2(0)), e.registrado_en, %s, N'Rescisión de contratos',
                   CASE e.etapa WHEN 'INICIADA' THEN N'Rescisión: iniciada' WHEN 'OFICIO_FARMACIA' THEN N'Rescisión: oficio de Farmacia'
                        WHEN 'ACTA_FARMACIA' THEN N'Rescisión: acta de Farmacia' WHEN 'ENVIADO_RM' THEN N'Rescisión: enviada a RM'
                        WHEN 'RECIBIDO_RM' THEN N'Rescisión: recibida por RM' WHEN 'ENVIADO_CONTRALORIA' THEN N'Rescisión: enviada a Contraloría'
                        WHEN 'SOLICITUD_RESCISION' THEN N'Rescisión: solicitud de rescisión' WHEN 'ACTA_RM' THEN N'Rescisión: acta de RM'
                        WHEN 'EVIDENCIA_CORREOS' THEN N'Rescisión: correos de evidencia' WHEN 'ENVIADO_JURIDICO' THEN N'Rescisión: enviada a Jurídico'
                        WHEN 'RECIBIDO_JURIDICO' THEN N'Rescisión: recibida por Jurídico'
                        WHEN 'ENVIADO_JURIDICO_IMSS' THEN N'Rescisión: enviada a Jurídico IMSS-Bienestar'
                        WHEN 'CANCELADA' THEN N'Rescisión: cancelada' ELSE N'Rescisión: ' + e.etapa END,
                   e.registrado_por, NULL, NULL, NULL, NULL, e.comentario,
                   CASE WHEN e.correccion = 1 THEN N'Corrección · ' ELSE N'' END + e.detalle
                       + COALESCE(N' · Documento ' + e.documento, N'') + COALESCE(N' · Para ' + e.destinatario, N'')
                       + N' · ' + e.nombre + COALESCE(N' (' + e.oficina + N')', N''),
                   r.contrato
            FROM rescision_evento e JOIN rescision_contrato r ON r.id = e.rescision_id
            WHERE e.fecha >= ? AND e.fecha < ?""".formatted(area("e.registrado_por")),

            // ---------- Proveedores propios ----------
            """
            SELECT p.creado_en, NULL, %s, N'Proveedores propios', N'Proveedor propio: alta', p.creado_por, NULL, NULL, NULL, NULL, NULL,
                   p.nombre + COALESCE(N' · RFC ' + p.rfc, N''), p.clave
            FROM proveedor_sistema p WHERE p.creado_en >= ? AND p.creado_en < ?""".formatted(area("p.creado_por")),
            """
            SELECT p.modificado_en, NULL, %s, N'Proveedores propios', N'Proveedor propio: cambio', p.modificado_por, NULL, NULL, NULL, NULL,
                   NULL, p.nombre + N' · último cambio', p.clave
            FROM proveedor_sistema p WHERE p.modificado_en >= ? AND p.modificado_en < ?""".formatted(area("p.modificado_por")),
            """
            SELECT p.baja_en, NULL, %s, N'Proveedores propios', N'Proveedor propio: baja', p.baja_por, NULL, NULL, NULL, NULL, NULL,
                   p.nombre, p.clave
            FROM proveedor_sistema p WHERE p.baja_en >= ? AND p.baja_en < ?""".formatted(area("p.baja_por")),

            // ---------- Contratos propios: contrato, periodos y partidas ----------
            """
            SELECT c.creado_en, NULL, %1$s, N'Gestión de contratos', N'Contrato propio: alta', c.creado_por, NULL, NULL, NULL, NULL,
                   c.observaciones, N'Proveedor ' + c.proveedor + COALESCE(N' · ' + vp.nombre, N''), c.contrato
            FROM contrato_sistema c LEFT JOIN v_proveedor vp ON vp.proveedor = c.proveedor
            WHERE c.creado_en >= ? AND c.creado_en < ?""".formatted(area("c.creado_por")),
            """
            SELECT c.modificado_en, NULL, %s, N'Gestión de contratos', N'Contrato propio: cambio', c.modificado_por, NULL, NULL, NULL, NULL,
                   c.observaciones, N'Proveedor ' + c.proveedor + N' · último cambio', c.contrato
            FROM contrato_sistema c WHERE c.modificado_en >= ? AND c.modificado_en < ?""".formatted(area("c.modificado_por")),
            """
            SELECT c.baja_en, NULL, %s, N'Gestión de contratos', N'Contrato propio: baja', c.baja_por, NULL, NULL, NULL, NULL, NULL,
                   N'Con sus periodos y partidas', c.contrato
            FROM contrato_sistema c WHERE c.baja_en >= ? AND c.baja_en < ?""".formatted(area("c.baja_por")),
            """
            SELECT p.creado_en, NULL, %s, N'Gestión de contratos', N'Contrato propio: periodo agregado', p.creado_por, NULL, NULL, NULL, NULL,
                   NULL, p.mov + N' ' + CAST(p.ejercicio AS VARCHAR(4)) + N' · ' + p.estatus, c.contrato
            FROM contrato_sistema_periodo p JOIN contrato_sistema c ON c.id = p.contrato_id
            WHERE p.creado_en >= ? AND p.creado_en < ?""".formatted(area("p.creado_por")),
            """
            SELECT p.modificado_en, NULL, %s, N'Gestión de contratos', N'Contrato propio: periodo cambiado', p.modificado_por, NULL, NULL,
                   NULL, NULL, NULL, p.mov + N' ' + CAST(p.ejercicio AS VARCHAR(4)) + N' · ' + p.estatus + N' · último cambio', c.contrato
            FROM contrato_sistema_periodo p JOIN contrato_sistema c ON c.id = p.contrato_id
            WHERE p.modificado_en >= ? AND p.modificado_en < ?""".formatted(area("p.modificado_por")),
            """
            SELECT p.baja_en, NULL, %s, N'Gestión de contratos', N'Contrato propio: periodo quitado', p.baja_por, NULL, NULL, NULL, NULL,
                   NULL, p.mov + N' ' + CAST(p.ejercicio AS VARCHAR(4)) + N' · con sus partidas', c.contrato
            FROM contrato_sistema_periodo p JOIN contrato_sistema c ON c.id = p.contrato_id
            WHERE NOT (c.baja_en IS NOT NULL AND %s) AND p.baja_en >= ? AND p.baja_en < ?"""
                    .formatted(area("p.baja_por"), mismoMomento("c.baja_en", "p.baja_en")),
            """
            SELECT pa.creado_en, NULL, %s, N'Gestión de contratos', N'Contrato propio: partida agregada', pa.creado_por, pa.clave, NULL,
                   CAST(pa.maximo AS INT), pa.unidad, NULL,
                   N'Mínimo ' + CAST(CAST(pa.minimo AS INT) AS VARCHAR(12)) + N' · costo ' + %s + N' · ' + p.mov + N' ' + CAST(p.ejercicio AS VARCHAR(4)),
                   c.contrato
            FROM contrato_sistema_partida pa JOIN contrato_sistema_periodo p ON p.id = pa.periodo_id JOIN contrato_sistema c ON c.id = p.contrato_id
            WHERE pa.creado_en >= ? AND pa.creado_en < ?""".formatted(area("pa.creado_por"), DINERO.formatted("pa.costo")),
            """
            SELECT pa.modificado_en, NULL, %s, N'Gestión de contratos', N'Contrato propio: partida cambiada', pa.modificado_por, pa.clave,
                   NULL, CAST(pa.maximo AS INT), pa.unidad, NULL,
                   N'Mínimo ' + CAST(CAST(pa.minimo AS INT) AS VARCHAR(12)) + N' · costo ' + %s + N' · último cambio', c.contrato
            FROM contrato_sistema_partida pa JOIN contrato_sistema_periodo p ON p.id = pa.periodo_id JOIN contrato_sistema c ON c.id = p.contrato_id
            WHERE pa.modificado_en >= ? AND pa.modificado_en < ?""".formatted(area("pa.modificado_por"), DINERO.formatted("pa.costo")),
            """
            SELECT pa.baja_en, NULL, %s, N'Gestión de contratos', N'Contrato propio: partida quitada', pa.baja_por, pa.clave, NULL,
                   CAST(pa.maximo AS INT), pa.unidad, NULL, p.mov + N' ' + CAST(p.ejercicio AS VARCHAR(4)), c.contrato
            FROM contrato_sistema_partida pa JOIN contrato_sistema_periodo p ON p.id = pa.periodo_id JOIN contrato_sistema c ON c.id = p.contrato_id
            WHERE NOT (p.baja_en IS NOT NULL AND %s) AND pa.baja_en >= ? AND pa.baja_en < ?"""
                    .formatted(area("pa.baja_por"), mismoMomento("p.baja_en", "pa.baja_en")),

            // ---------- Pedidos propios: pedido y renglones ----------
            """
            SELECT p.creado_en, NULL, %s, N'Pedidos', N'Pedido propio: alta', p.creado_por, NULL, NULL, NULL, NULL, NULL,
                   N'Contrato ' + p.contrato + N' · importe ' + %s + N' · ' + p.estatus, p.folio
            FROM pedido_sistema p WHERE p.creado_en >= ? AND p.creado_en < ?""".formatted(area("p.creado_por"), DINERO.formatted("p.importe")),
            """
            SELECT p.modificado_en, NULL, %s, N'Pedidos', N'Pedido propio: cambio', p.modificado_por, NULL, NULL, NULL, NULL, NULL,
                   N'Contrato ' + p.contrato + N' · importe ' + %s + N' · ' + p.estatus + N' · último cambio', p.folio
            FROM pedido_sistema p
            WHERE NOT (p.fecha_cancelacion IS NOT NULL AND p.modificado_en = p.fecha_cancelacion)
              AND p.modificado_en >= ? AND p.modificado_en < ?""".formatted(area("p.modificado_por"), DINERO.formatted("p.importe")),
            """
            SELECT p.fecha_cancelacion, NULL, %s, N'Pedidos', N'Pedido propio: cancelado', p.modificado_por, NULL, NULL, NULL, NULL, NULL,
                   N'Contrato ' + p.contrato, p.folio
            FROM pedido_sistema p WHERE p.modificado_en = p.fecha_cancelacion AND p.fecha_cancelacion >= ? AND p.fecha_cancelacion < ?"""
                    .formatted(area("p.modificado_por")),
            """
            SELECT p.baja_en, NULL, %s, N'Pedidos', N'Pedido propio: baja', p.baja_por, NULL, NULL, NULL, NULL, NULL,
                   N'Contrato ' + p.contrato + N' · con sus renglones', p.folio
            FROM pedido_sistema p WHERE p.baja_en >= ? AND p.baja_en < ?""".formatted(area("p.baja_por")),
            """
            SELECT r.creado_en, NULL, %s, N'Pedidos', N'Pedido propio: renglón agregado', r.creado_por, r.clave, NULL, CAST(r.cantidad AS INT),
                   r.unidad, NULL, COALESCE(N'OS ' + r.orden_suministro, N''), p.folio
            FROM pedido_sistema_renglon r JOIN pedido_sistema p ON p.id = r.pedido_id
            WHERE r.creado_en >= ? AND r.creado_en < ?""".formatted(area("r.creado_por")),
            """
            SELECT r.modificado_en, NULL, %s, N'Pedidos', N'Pedido propio: renglón cambiado', r.modificado_por, r.clave, NULL,
                   CAST(r.cantidad AS INT), r.unidad, NULL, N'Último cambio' + COALESCE(N' · OS ' + r.orden_suministro, N''), p.folio
            FROM pedido_sistema_renglon r JOIN pedido_sistema p ON p.id = r.pedido_id
            WHERE r.modificado_en >= ? AND r.modificado_en < ?""".formatted(area("r.modificado_por")),
            """
            SELECT r.baja_en, NULL, %s, N'Pedidos', N'Pedido propio: renglón quitado', r.baja_por, r.clave, NULL, CAST(r.cantidad AS INT),
                   r.unidad, NULL, COALESCE(N'OS ' + r.orden_suministro, N''), p.folio
            FROM pedido_sistema_renglon r JOIN pedido_sistema p ON p.id = r.pedido_id
            WHERE NOT (p.baja_en IS NOT NULL AND %s) AND r.baja_en >= ? AND r.baja_en < ?"""
                    .formatted(area("r.baja_por"), mismoMomento("p.baja_en", "r.baja_en")),

            // ---------- Correos ----------
            """
            SELECT s.creado_en, NULL, %s, N'Correos', N'Correo asignado', s.creado_por, NULL, NULL, NULL, NULL, NULL,
                   N'A ' + u.nombre_completo + N' · ' + %s, NULL
            FROM notificacion_suscripcion s JOIN usuario u ON u.id = s.usuario_id
            WHERE s.creado_en >= ? AND s.creado_en < ?""".formatted(area("s.creado_por"), categoria("s.categoria")),
            """
            SELECT s.baja_en, NULL, %s, N'Correos', N'Correo quitado', s.baja_por, NULL, NULL, NULL, NULL, NULL,
                   N'A ' + u.nombre_completo + N' · ' + %s, NULL
            FROM notificacion_suscripcion s JOIN usuario u ON u.id = s.usuario_id
            WHERE s.baja_en >= ? AND s.baja_en < ?""".formatted(area("s.baja_por"), categoria("s.categoria")),
            """
            SELECT e.enviado_en, NULL, %s, N'Correos', N'Correo enviado a mano', e.solicitado_por, NULL, NULL, e.elementos, N'elementos',
                   e.error, N'A ' + u.nombre_completo + N' · ' + %s + CASE WHEN e.tipo = 'PRUEBA' THEN N' · prueba' ELSE N'' END
                       + CASE WHEN e.estado = 'ERROR' THEN N' · no se pudo enviar' ELSE N'' END, NULL
            FROM notificacion_envio e JOIN usuario u ON u.id = e.usuario_id
            WHERE e.solicitado_por IS NOT NULL AND e.enviado_en >= ? AND e.enviado_en < ?""".formatted(area("e.solicitado_por"), categoria("e.categoria")),
    };

    private static String categoria(String columna) {
        return "CASE " + columna + " WHEN 'SANCIONES' THEN N'resumen de sanciones' WHEN 'CONSUMO_CONTRATOS' THEN N'consumo de contratos'"
                + " ELSE N'rescisión de contratos' END";
    }

    /** Las partes de SICOMED seguidas de las de SIGEPA. */
    static String[] conSigepa(String[] partes) {
        return Stream.concat(Arrays.stream(partes), Arrays.stream(PARTES)).toArray(String[]::new);
    }
}
