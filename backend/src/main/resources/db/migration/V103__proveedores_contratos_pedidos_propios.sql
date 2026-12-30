-- Integración de SIGEPA (CRUD de proveedores, contratos y pedidos propios). Ver docs/bitacora-fusion-bd.md.
-- Compatible con SQL Server 2012.
--
-- Viene de la V20 de SIGEPA (PR #32). En SIGEPA las filas propias (origen SISTEMA) viven en las mismas tablas que lo
-- copiado del ERP. Aquí no: las tablas intelisis_* las borra y las vuelve a llenar la sincronización, y Almacén las lee
-- tal cual. Por eso lo propio va en tablas aparte, que la sincronización no toca, y unas vistas v_* juntan las dos cosas
-- para los módulos de SIGEPA (Proveedores, Contratos, Pedidos, Sanciones, Seguimiento y Rescisión). Almacén y la
-- sincronización siguen leyendo solo intelisis_*.
--
-- Los id propios hacen de compra_id en las vistas. Para que nunca choquen con los de Intelisis (COMPRA.ID, hoy cerca de
-- 80 mil) empiezan en 1,000,000,000 (pedidos) y 1,500,000,000 (periodos de contrato).

-- 1) Proveedores capturados en la plataforma. La clave (como la de Intelisis) se arma con el id: SIS-00001.
CREATE TABLE proveedor_sistema (
    id             INT           IDENTITY(1, 1) NOT NULL CONSTRAINT PK_proveedor_sistema PRIMARY KEY,
    clave          AS CAST('SIS-' + RIGHT('00000' + CAST(id AS VARCHAR(10)), 5) AS VARCHAR(20)) PERSISTED NOT NULL,
    nombre         NVARCHAR(150) NOT NULL,
    rfc            VARCHAR(13)   NULL,
    contacto       NVARCHAR(100) NULL,
    correo         VARCHAR(100)  NULL,
    telefono       VARCHAR(30)   NULL,
    domicilio      NVARCHAR(250) NULL,
    notas          NVARCHAR(500) NULL,
    creado_en      DATETIME2(0)  NOT NULL CONSTRAINT DF_ps_creado_en DEFAULT (SYSDATETIME()),
    creado_por     BIGINT        NOT NULL CONSTRAINT FK_ps_creado_por REFERENCES usuario (id),
    modificado_en  DATETIME2(0)  NULL,
    modificado_por BIGINT        NULL CONSTRAINT FK_ps_modificado_por REFERENCES usuario (id),
    baja_en        DATETIME2(0)  NULL,
    baja_por       BIGINT        NULL CONSTRAINT FK_ps_baja_por REFERENCES usuario (id)
);
CREATE UNIQUE INDEX UQ_ps_clave ON proveedor_sistema (clave);
-- Un mismo RFC no se captura dos veces entre los proveedores propios vigentes.
CREATE UNIQUE INDEX UQ_ps_rfc_vigente ON proveedor_sistema (rfc) WHERE rfc IS NOT NULL AND baja_en IS NULL;
GO

-- 2) Contratos capturados en la plataforma: los datos generales. Sus bolsas son los periodos (tabla 3).
--    proveedor = clave del proveedor (de Intelisis o SIS-xxxxx); contrato = número (como NoContratoInterno).
CREATE TABLE contrato_sistema (
    id             INT           IDENTITY(1, 1) NOT NULL CONSTRAINT PK_contrato_sistema PRIMARY KEY,
    empresa        VARCHAR(5)    NOT NULL,
    proveedor      VARCHAR(20)   NOT NULL,
    contrato       VARCHAR(150)  NOT NULL,
    observaciones  NVARCHAR(500) NULL,
    creado_en      DATETIME2(0)  NOT NULL CONSTRAINT DF_cs_creado_en DEFAULT (SYSDATETIME()),
    creado_por     BIGINT        NOT NULL CONSTRAINT FK_cs_creado_por REFERENCES usuario (id),
    modificado_en  DATETIME2(0)  NULL,
    modificado_por BIGINT        NULL CONSTRAINT FK_cs_modificado_por REFERENCES usuario (id),
    baja_en        DATETIME2(0)  NULL,
    baja_por       BIGINT        NULL CONSTRAINT FK_cs_baja_por REFERENCES usuario (id)
);
-- No se repite el número (tampoco con uno dado de baja); contra los de Intelisis lo revisa el servicio.
CREATE UNIQUE INDEX UQ_cs_contrato ON contrato_sistema (contrato);
CREATE INDEX IX_cs_proveedor ON contrato_sistema (proveedor);
GO

-- 3) Periodos (bolsas) de un contrato propio: uno por ejercicio y tipo. Equivalen a una fila de intelisis_contrato.
CREATE TABLE contrato_sistema_periodo (
    id               INT          IDENTITY(1500000000, 1) NOT NULL CONSTRAINT PK_contrato_sistema_periodo PRIMARY KEY,
    contrato_id      INT          NOT NULL CONSTRAINT FK_csp_contrato REFERENCES contrato_sistema (id),
    -- Como el Mov de Intelisis: Contrato Abierto, Plurianual, Ampliacion Contrato o Contrato
    mov              VARCHAR(30)  NOT NULL CONSTRAINT CK_csp_mov
                     CHECK (mov IN ('Contrato Abierto', 'Plurianual', 'Ampliacion Contrato', 'Contrato')),
    ejercicio        INT          NOT NULL,
    no_procedimiento VARCHAR(50)  NULL,
    estatus          VARCHAR(15)  NOT NULL CONSTRAINT CK_csp_estatus
                     CHECK (estatus IN ('BORRADOR', 'PENDIENTE', 'CONCLUIDO', 'CANCELADO')),
    fecha_emision    DATE         NULL,
    vigente_a        DATE         NULL,
    creado_en        DATETIME2(0) NOT NULL CONSTRAINT DF_csp_creado_en DEFAULT (SYSDATETIME()),
    creado_por       BIGINT       NOT NULL CONSTRAINT FK_csp_creado_por REFERENCES usuario (id),
    modificado_en    DATETIME2(0) NULL,
    modificado_por   BIGINT       NULL CONSTRAINT FK_csp_modificado_por REFERENCES usuario (id),
    baja_en          DATETIME2(0) NULL,
    baja_por         BIGINT       NULL CONSTRAINT FK_csp_baja_por REFERENCES usuario (id)
);
CREATE INDEX IX_csp_contrato ON contrato_sistema_periodo (contrato_id);
GO

-- 4) Medicinas de cada periodo, con su mínimo, máximo y costo (sin IVA). Equivalen a intelisis_contrato_partida.
--    clave = clave de intelisis_medicamento; sin llave foránea porque ese catálogo lo vuelve a llenar la sincronización.
CREATE TABLE contrato_sistema_partida (
    id             INT            IDENTITY(1, 1) NOT NULL CONSTRAINT PK_contrato_sistema_partida PRIMARY KEY,
    periodo_id     INT            NOT NULL CONSTRAINT FK_cspa_periodo REFERENCES contrato_sistema_periodo (id),
    clave          VARCHAR(30)    NOT NULL,
    unidad         VARCHAR(50)    NULL,
    minimo         DECIMAL(19, 4) NOT NULL CONSTRAINT CK_cspa_minimo CHECK (minimo >= 0),
    maximo         DECIMAL(19, 4) NOT NULL,
    costo          DECIMAL(19, 4) NOT NULL CONSTRAINT CK_cspa_costo CHECK (costo >= 0),
    creado_en      DATETIME2(0)   NOT NULL CONSTRAINT DF_cspa_creado_en DEFAULT (SYSDATETIME()),
    creado_por     BIGINT         NOT NULL CONSTRAINT FK_cspa_creado_por REFERENCES usuario (id),
    modificado_en  DATETIME2(0)   NULL,
    modificado_por BIGINT         NULL CONSTRAINT FK_cspa_modificado_por REFERENCES usuario (id),
    baja_en        DATETIME2(0)   NULL,
    baja_por       BIGINT         NULL CONSTRAINT FK_cspa_baja_por REFERENCES usuario (id),
    CONSTRAINT CK_cspa_rango CHECK (maximo >= minimo)
);
-- Una medicina una sola vez por periodo vigente
CREATE UNIQUE INDEX UQ_cspa_periodo_clave ON contrato_sistema_partida (periodo_id, clave) WHERE baja_en IS NULL;
GO

-- 5) Pedidos capturados en la plataforma, de un contrato de Intelisis o propio. Equivalen a intelisis_pedido.
CREATE TABLE pedido_sistema (
    id               INT            IDENTITY(1000000000, 1) NOT NULL CONSTRAINT PK_pedido_sistema PRIMARY KEY,
    folio            VARCHAR(20)    NOT NULL,
    estatus          VARCHAR(15)    NOT NULL CONSTRAINT CK_pes_estatus
                     CHECK (estatus IN ('BORRADOR', 'PENDIENTE', 'CONCLUIDO', 'CANCELADO')),
    empresa          VARCHAR(5)     NOT NULL,
    proveedor        VARCHAR(20)    NOT NULL,
    contrato         VARCHAR(150)   NOT NULL,
    no_procedimiento VARCHAR(50)    NULL,
    fecha_emision    DATE           NOT NULL,
    -- Se guarda como límite − 15 días: las sanciones cuentan su plazo desde requerida + 15 (igual que en SIGEPA)
    fecha_requerida  DATE           NOT NULL,
    fecha_entrega    DATE           NOT NULL,
    fecha_conclusion DATE           NULL,
    fecha_cancelacion DATETIME2(0)  NULL,
    importe          DECIMAL(19, 4) NOT NULL,
    proyecto         VARCHAR(50)    NULL,
    tipo_licitacion  VARCHAR(50)    NULL,
    creado_en        DATETIME2(0)   NOT NULL CONSTRAINT DF_pes_creado_en DEFAULT (SYSDATETIME()),
    creado_por       BIGINT         NOT NULL CONSTRAINT FK_pes_creado_por REFERENCES usuario (id),
    modificado_en    DATETIME2(0)   NULL,
    modificado_por   BIGINT         NULL CONSTRAINT FK_pes_modificado_por REFERENCES usuario (id),
    baja_en          DATETIME2(0)   NULL,
    baja_por         BIGINT         NULL CONSTRAINT FK_pes_baja_por REFERENCES usuario (id)
);
-- No se repite el folio (tampoco con uno dado de baja); contra los de Intelisis lo revisa el servicio.
CREATE UNIQUE INDEX UQ_pes_folio ON pedido_sistema (folio);
CREATE INDEX IX_pes_contrato ON pedido_sistema (empresa, proveedor, contrato);
GO

-- 6) Renglones de un pedido propio. Cada uno consume una medicina de una bolsa: contrato_compra_id es el compra_id de
--    intelisis_contrato o el id de contrato_sistema_periodo (sin llave foránea: puede ser cualquiera de los dos).
CREATE TABLE pedido_sistema_renglon (
    id                 INT            IDENTITY(1, 1) NOT NULL CONSTRAINT PK_pedido_sistema_renglon PRIMARY KEY,
    pedido_id          INT            NOT NULL CONSTRAINT FK_pesr_pedido REFERENCES pedido_sistema (id),
    contrato_compra_id INT            NOT NULL,
    clave              VARCHAR(30)    NOT NULL,
    unidad             VARCHAR(50)    NULL,
    cantidad           DECIMAL(19, 4) NOT NULL CONSTRAINT CK_pesr_cantidad CHECK (cantidad > 0),
    costo              DECIMAL(19, 4) NULL,
    orden_suministro   VARCHAR(50)    NULL,
    creado_en          DATETIME2(0)   NOT NULL CONSTRAINT DF_pesr_creado_en DEFAULT (SYSDATETIME()),
    creado_por         BIGINT         NOT NULL CONSTRAINT FK_pesr_creado_por REFERENCES usuario (id),
    modificado_en      DATETIME2(0)   NULL,
    modificado_por     BIGINT         NULL CONSTRAINT FK_pesr_modificado_por REFERENCES usuario (id),
    baja_en            DATETIME2(0)   NULL,
    baja_por           BIGINT         NULL CONSTRAINT FK_pesr_baja_por REFERENCES usuario (id)
);
CREATE INDEX IX_pesr_pedido ON pedido_sistema_renglon (pedido_id);
CREATE INDEX IX_pesr_bolsa ON pedido_sistema_renglon (contrato_compra_id, clave);
GO

-- 7) Vistas: lo de Intelisis (origen ERP) más lo propio vigente (origen SISTEMA), con las columnas de intelisis_*.
CREATE VIEW v_proveedor AS
SELECT proveedor, nombre, rfc, estatus, CAST('ERP' AS VARCHAR(7)) AS origen
FROM intelisis_proveedor
UNION ALL
SELECT clave, nombre, rfc, 'ALTA', 'SISTEMA'
FROM proveedor_sistema
WHERE baja_en IS NULL;
GO

CREATE VIEW v_contrato AS
SELECT compra_id, empresa, mov, mov_id, proveedor, contrato, contrato_id, no_procedimiento, ejercicio, estatus,
       fecha_emision, vigente_a, CAST('ERP' AS VARCHAR(7)) AS origen
FROM intelisis_contrato
UNION ALL
SELECT p.id, c.empresa, p.mov, CAST('SIS-' + CAST(p.id - 1500000000 AS VARCHAR(10)) AS VARCHAR(20)), c.proveedor,
       c.contrato, NULL, p.no_procedimiento, p.ejercicio, p.estatus, p.fecha_emision, p.vigente_a, 'SISTEMA'
FROM contrato_sistema_periodo p
JOIN contrato_sistema c ON c.id = p.contrato_id AND c.baja_en IS NULL
WHERE p.baja_en IS NULL;
GO

CREATE VIEW v_contrato_partida AS
SELECT compra_id, renglon, clave, partida, unidad, minimo, maximo, costo, descripcion, cucop, pedido_no_copiado,
       recibido_no_copiado, CAST('ERP' AS VARCHAR(7)) AS origen
FROM intelisis_contrato_partida
UNION ALL
SELECT pa.periodo_id, CAST(pa.id AS DECIMAL(19, 4)), pa.clave, '25301', pa.unidad, pa.minimo, pa.maximo, pa.costo,
       CAST(LEFT(m.nombre_generico + ' ' + m.presentacion, 500) AS VARCHAR(500)), m.clave_cucop, NULL, NULL, 'SISTEMA'
FROM contrato_sistema_partida pa
JOIN contrato_sistema_periodo p ON p.id = pa.periodo_id AND p.baja_en IS NULL
JOIN contrato_sistema c ON c.id = p.contrato_id AND c.baja_en IS NULL
LEFT JOIN intelisis_medicamento m ON m.clave = pa.clave
WHERE pa.baja_en IS NULL;
GO

CREATE VIEW v_pedido AS
SELECT compra_id, mov_id, estatus, fecha_emision, fecha_entrega, fecha_cancelacion, proveedor, contrato_id,
       CAST(contrato AS VARCHAR(150)) AS contrato, referencia, empresa, fecha_requerida, fecha_conclusion,
       no_procedimiento, importe, proyecto, tipo_licitacion, CAST('ERP' AS VARCHAR(7)) AS origen
FROM intelisis_pedido
UNION ALL
SELECT id, folio, estatus, fecha_emision, fecha_entrega, fecha_cancelacion, proveedor, NULL, contrato, NULL, empresa,
       fecha_requerida, fecha_conclusion, no_procedimiento, importe, proyecto, tipo_licitacion, 'SISTEMA'
FROM pedido_sistema
WHERE baja_en IS NULL;
GO

-- Un pedido propio no tiene entradas en Intelisis: lo pendiente es todo lo pedido (o nada si se canceló).
CREATE VIEW v_pedido_partida AS
SELECT compra_id, renglon, clave, cucop, partida, unidad, cantidad, pendiente, cancelada, costo, orden_suministro,
       contrato_compra_id, descripcion, CAST('ERP' AS VARCHAR(7)) AS origen
FROM intelisis_pedido_partida
UNION ALL
SELECT r.pedido_id, CAST(r.id AS DECIMAL(19, 4)), r.clave, m.clave_cucop, '25301', r.unidad, r.cantidad,
       CASE WHEN p.estatus = 'CANCELADO' THEN 0 ELSE r.cantidad END,
       CASE WHEN p.estatus = 'CANCELADO' THEN r.cantidad ELSE 0 END,
       r.costo, r.orden_suministro, r.contrato_compra_id,
       CAST(LEFT(m.nombre_generico + ' ' + m.presentacion, 500) AS VARCHAR(500)), 'SISTEMA'
FROM pedido_sistema_renglon r
JOIN pedido_sistema p ON p.id = r.pedido_id AND p.baja_en IS NULL
LEFT JOIN intelisis_medicamento m ON m.clave = r.clave
WHERE r.baja_en IS NULL;
GO

-- 8) Las vistas de V98 y V102 leen ahora las vistas v_* (mismo resultado mientras no haya nada propio).
ALTER VIEW v_pedido_partida_recibido AS
SELECT pp.compra_id,
       pp.renglon,
       ISNULL(r.recibido, 0) AS recibido,
       r.ultima_recepcion
FROM v_pedido_partida pp
OUTER APPLY (
    SELECT SUM(ep.cantidad) AS recibido, MAX(ep.fecha_emision) AS ultima_recepcion
    FROM intelisis_entrada_pedido ep
    WHERE ep.pedido_compra_id = pp.compra_id AND ep.clave = pp.clave
) r;
GO

ALTER VIEW v_consumo_contrato_partida AS
SELECT cp.compra_id,
       cp.renglon,
       cp.clave,
       ISNULL(c.pedido, 0) AS pedido,
       ISNULL(c.recibido, 0) AS recibido
FROM v_contrato_partida cp
OUTER APPLY (
    SELECT SUM(pp.cantidad - ISNULL(pp.cancelada, 0)) AS pedido, SUM(v.recibido) AS recibido
    FROM v_pedido_partida pp
    JOIN v_pedido p ON p.compra_id = pp.compra_id AND p.estatus NOT IN ('CANCELADO', 'SINAFECTAR')
    JOIN v_pedido_partida_recibido v ON v.compra_id = pp.compra_id AND v.renglon = pp.renglon
    WHERE pp.contrato_compra_id = cp.compra_id AND pp.clave = cp.clave
) c;
GO

ALTER VIEW v_falta_orden_suministro AS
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
    FROM v_pedido p
    JOIN (SELECT pr.compra_id, ISNULL(LTRIM(RTRIM(pr.orden_suministro)), '') AS orden_suministro, pr.clave,
                 MIN(pr.renglon) AS primer_renglon,
                 SUM(pr.cantidad - CASE WHEN dc.id IS NULL THEN ISNULL(pr.cancelada, 0) ELSE 0 END) AS cantidad,
                 MAX(CASE WHEN dc.id IS NULL THEN 0 ELSE 1 END) AS cancelada
          FROM v_pedido_partida pr
          LEFT JOIN decision_orden_suministro dc ON dc.pedido_compra_id = pr.compra_id
               AND dc.orden_suministro = ISNULL(LTRIM(RTRIM(pr.orden_suministro)), '')
               AND dc.decision = 'CANCELAR' AND dc.baja_en IS NULL
          GROUP BY pr.compra_id, ISNULL(LTRIM(RTRIM(pr.orden_suministro)), ''), pr.clave) g ON g.compra_id = p.compra_id
    -- Las entradas de la clave cuentan solo en la orden de su primer renglón
    OUTER APPLY (SELECT SUM(ep.cantidad) AS recibido, MAX(ep.fecha_emision) AS ultima
                 FROM intelisis_entrada_pedido ep
                 WHERE ep.pedido_compra_id = g.compra_id AND ep.clave = g.clave
                   AND g.primer_renglon = (SELECT MIN(z.renglon) FROM v_pedido_partida z
                                           WHERE z.compra_id = g.compra_id AND z.clave = g.clave)) r
    WHERE p.fecha_requerida IS NOT NULL AND LTRIM(RTRIM(ISNULL(p.contrato, ''))) <> ''
      AND (p.estatus NOT IN ('CANCELADO', 'SINAFECTAR')
           OR (p.estatus = 'CANCELADO' AND g.cancelada = 1))
      AND EXISTS (SELECT 1 FROM v_pedido_partida dm WHERE dm.compra_id = p.compra_id AND dm.partida = '25301')
    GROUP BY p.empresa, p.proveedor, LTRIM(RTRIM(p.contrato)), p.compra_id, p.mov_id, g.orden_suministro,
             p.fecha_requerida
) x
WHERE x.cantidad > 0
  AND x.limite_natural < CAST(SYSDATETIME() AS date)
  AND x.limite_natural >= ISNULL((SELECT TRY_CAST(valor AS date) FROM sancion_parametro
                                  WHERE clave = 'sanciones.desde'), '2026-01-01')
  AND (x.recibido <= 0 OR x.recibido < x.cantidad OR x.ultima_recepcion > x.limite_natural);
GO
