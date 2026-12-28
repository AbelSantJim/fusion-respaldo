-- Integración de SIGEPA (módulo Rescisión de contratos). Ver docs/bitacora-fusion-bd.md.
-- Compatible con SQL Server 2012.
--
-- Viene de la V19 de SIGEPA. Diferencias:
--  * El contrato se identifica por empresa + proveedor + número (NoContratoInterno), igual que contrato_condicion_sancion
--    (V97): en SIGEPA era contrato.id, pero aquí intelisis_contrato se vuelve a llenar en cada sincronización.
--  * El pedido se liga por el compra_id de Intelisis (pedido_compra_id), sin llave foránea, como en V100.
--  * Quién registra cada cosa es un usuario de SICOMED (BIGINT con llave foránea a usuario).
--  * Lo recibido llega por clave (intelisis_entrada_pedido no trae el renglón): se asigna a la orden del primer renglón
--    de esa clave en el pedido, la misma regla del cálculo de sanciones.

-- 1) Faltas de cada contrato, calculadas al consultar (no guarda nada). Falta = una orden de suministro de un pedido de
--    medicinas con contrato que pasó su fecha límite (requerida + 15 días naturales) y llegó tarde o no tiene ninguna
--    entrada confirmada. Mismas reglas que las sanciones (ServicioSanciones.SANCIONABLE y CANTIDAD).
--      tipo TARDE: llegó algo, pero todo llegó después del límite o todavía falta una parte.
--      tipo SIN_RECEPCION: ninguna entrada confirmada.
--      dias_atraso: del límite a la última entrada (si llegó todo) o a hoy.
CREATE VIEW v_falta_orden_suministro AS
SELECT x.empresa, x.proveedor, x.contrato, x.pedido_compra_id, x.folio, x.orden_suministro, x.limite_natural,
       x.cantidad, x.recibido, x.ultima_recepcion, x.cancelada,
       CASE WHEN x.recibido <= 0 THEN 'SIN_RECEPCION' ELSE 'TARDE' END AS tipo,
       DATEDIFF(day, x.limite_natural, CASE WHEN x.recibido > 0 AND x.recibido >= x.cantidad THEN x.ultima_recepcion
                                            ELSE CAST(SYSDATETIME() AS date) END) AS dias_atraso
FROM (
    SELECT p.empresa, p.proveedor, LTRIM(RTRIM(p.contrato)) AS contrato, p.compra_id AS pedido_compra_id,
           p.mov_id AS folio, g.orden_suministro, DATEADD(day, 15, p.fecha_requerida) AS limite_natural,
           SUM(g.cantidad) AS cantidad, SUM(ISNULL(r.recibido, 0)) AS recibido, MAX(r.ultima) AS ultima_recepcion,
           MAX(g.cancelada) AS cancelada
    FROM intelisis_pedido p
    JOIN (SELECT pr.compra_id, ISNULL(LTRIM(RTRIM(pr.orden_suministro)), '') AS orden_suministro, pr.clave,
                 MIN(pr.renglon) AS primer_renglon,
                 SUM(pr.cantidad - CASE WHEN dc.id IS NULL THEN ISNULL(pr.cancelada, 0) ELSE 0 END) AS cantidad,
                 MAX(CASE WHEN dc.id IS NULL THEN 0 ELSE 1 END) AS cancelada
          FROM intelisis_pedido_partida pr
          LEFT JOIN decision_orden_suministro dc ON dc.pedido_compra_id = pr.compra_id
               AND dc.orden_suministro = ISNULL(LTRIM(RTRIM(pr.orden_suministro)), '')
               AND dc.decision = 'CANCELAR' AND dc.baja_en IS NULL
          GROUP BY pr.compra_id, ISNULL(LTRIM(RTRIM(pr.orden_suministro)), ''), pr.clave) g ON g.compra_id = p.compra_id
    -- Las entradas de la clave cuentan solo en la orden de su primer renglón
    OUTER APPLY (SELECT SUM(ep.cantidad) AS recibido, MAX(ep.fecha_emision) AS ultima
                 FROM intelisis_entrada_pedido ep
                 WHERE ep.pedido_compra_id = g.compra_id AND ep.clave = g.clave
                   AND g.primer_renglon = (SELECT MIN(z.renglon) FROM intelisis_pedido_partida z
                                           WHERE z.compra_id = g.compra_id AND z.clave = g.clave)) r
    WHERE p.fecha_requerida IS NOT NULL AND LTRIM(RTRIM(ISNULL(p.contrato, ''))) <> ''
      AND (p.estatus NOT IN ('CANCELADO', 'SINAFECTAR')
           OR (p.estatus = 'CANCELADO' AND g.cancelada = 1))
      AND EXISTS (SELECT 1 FROM intelisis_pedido_partida dm WHERE dm.compra_id = p.compra_id AND dm.partida = '25301')
    GROUP BY p.empresa, p.proveedor, LTRIM(RTRIM(p.contrato)), p.compra_id, p.mov_id, g.orden_suministro,
             p.fecha_requerida
) x
WHERE x.cantidad > 0
  AND x.limite_natural < CAST(SYSDATETIME() AS date)
  AND x.limite_natural >= ISNULL((SELECT TRY_CAST(valor AS date) FROM sancion_parametro
                                  WHERE clave = 'sanciones.desde'), '2026-01-01')
  AND (x.recibido <= 0 OR x.recibido < x.cantidad OR x.ultima_recepcion > x.limite_natural);
GO

-- 2) El trámite de rescisión de un contrato. Guarda el estado actual; el historial está en rescision_evento.
CREATE TABLE rescision_contrato (
    id                    BIGINT        IDENTITY(1, 1) NOT NULL CONSTRAINT PK_rescision_contrato PRIMARY KEY,
    empresa               VARCHAR(5)    NOT NULL,
    proveedor             VARCHAR(20)   NOT NULL,
    contrato              VARCHAR(150)  NOT NULL,
    formalizado           BIT           NOT NULL,   -- lo indica el personal: define el flujo
    etapa                 VARCHAR(30)   NOT NULL,   -- último paso registrado (EtapaRescision)
    estatus               VARCHAR(12)   NOT NULL CONSTRAINT CK_rc_estatus
                                        CHECK (estatus IN ('EN_PROCESO', 'RESCINDIDO', 'CANCELADA')),
    fecha_inicio          DATE          NOT NULL,
    motivo                VARCHAR(1000) NULL,
    -- Faltas al iniciar (el detalle congelado está en rescision_falta)
    ordenes_tarde         INT           NOT NULL,
    ordenes_sin_recepcion INT           NOT NULL,
    sanciones             INT           NOT NULL,
    fecha_conclusion      DATE          NULL,
    cancelada_en          DATETIME2(0)  NULL,
    cancelada_por         BIGINT        NULL CONSTRAINT FK_rc_cancelada_por REFERENCES usuario (id),
    motivo_cancelacion    VARCHAR(1000) NULL,
    creado_en             DATETIME2(0)  NOT NULL CONSTRAINT DF_rc_creado_en DEFAULT (SYSDATETIME()),
    creado_por            BIGINT        NOT NULL CONSTRAINT FK_rc_creado_por REFERENCES usuario (id),
    modificado_en         DATETIME2(0)  NULL,
    modificado_por        BIGINT        NULL CONSTRAINT FK_rc_modificado_por REFERENCES usuario (id)
);
-- Solo una rescisión vigente por contrato; las canceladas quedan en el historial.
CREATE UNIQUE INDEX UQ_rc_contrato_vigente ON rescision_contrato (empresa, proveedor, contrato)
    WHERE estatus <> 'CANCELADA';
CREATE INDEX IX_rc_estatus ON rescision_contrato (estatus, etapa);
GO

-- 3) Línea de tiempo: un renglón por paso registrado (también el inicio y la cancelación). No se edita ni se borra.
CREATE TABLE rescision_evento (
    id             BIGINT        IDENTITY(1, 1) NOT NULL CONSTRAINT PK_rescision_evento PRIMARY KEY,
    rescision_id   BIGINT        NOT NULL CONSTRAINT FK_rev_rescision REFERENCES rescision_contrato (id),
    etapa          VARCHAR(30)   NOT NULL,
    fecha          DATE          NOT NULL,
    detalle        VARCHAR(500)  NOT NULL,
    documento      VARCHAR(100)  NULL,
    destinatario   VARCHAR(150)  NULL,
    comentario     VARCHAR(1000) NULL,
    correccion     BIT           NOT NULL CONSTRAINT DF_rev_correccion DEFAULT (0),
    area           VARCHAR(20)   NOT NULL CONSTRAINT CK_rev_area
                                 CHECK (area IN ('FARMACIA', 'RECURSOS_MATERIALES', 'JURIDICO')),
    nombre         VARCHAR(150)  NOT NULL,
    oficina        VARCHAR(150)  NULL,
    confirmado     BIT           NOT NULL CONSTRAINT DF_rev_confirmado DEFAULT (0),
    registrado_por BIGINT        NOT NULL CONSTRAINT FK_rev_registrado_por REFERENCES usuario (id),
    registrado_en  DATETIME2(0)  NOT NULL CONSTRAINT DF_rev_registrado_en DEFAULT (SYSDATETIME())
);
CREATE INDEX IX_rev_rescision ON rescision_evento (rescision_id, registrado_en);
GO

-- 4) Las faltas con que se inició, congeladas: son el soporte del trámite aunque después llegue lo que faltaba.
CREATE TABLE rescision_falta (
    id               BIGINT         IDENTITY(1, 1) NOT NULL CONSTRAINT PK_rescision_falta PRIMARY KEY,
    rescision_id     BIGINT         NOT NULL CONSTRAINT FK_rfa_rescision REFERENCES rescision_contrato (id),
    pedido_compra_id INT            NOT NULL,
    folio            VARCHAR(20)    NULL,          -- el folio del pedido al iniciar (Intelisis puede no tenerlo después)
    orden_suministro VARCHAR(50)    NOT NULL,
    tipo             VARCHAR(15)    NOT NULL CONSTRAINT CK_rfa_tipo CHECK (tipo IN ('TARDE', 'SIN_RECEPCION')),
    limite_natural   DATE           NOT NULL,
    cantidad         DECIMAL(19, 6) NOT NULL,
    recibido         DECIMAL(19, 6) NOT NULL,
    ultima_recepcion DATE           NULL,
    dias_atraso      INT            NOT NULL
);
CREATE INDEX IX_rfa_rescision ON rescision_falta (rescision_id);
GO

INSERT INTO sancion_parametro (clave, valor, descripcion) VALUES
    ('rescision.faltas_aviso', '3', N'Faltas (órdenes tarde o sin recepción) con que un contrato amerita rescisión');
