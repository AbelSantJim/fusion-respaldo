-- Integración de SIGEPA (módulo de Contratos: Partidas de contrato, Contratos y Consumo de contratos). Ver
-- docs/bitacora-fusion-bd.md. Compatible con SQL Server 2012.

-- 1) Descripción y CUCOP de cada renglón de bolsa, leídos de Art en la misma consulta que ya llena la tabla.
--    No se amplía intelisis_articulo porque ahí la clave se guarda "limpia" (limpiarArticulo) y en las bolsas tal como
--    viene de Intelisis; además, intelisis_articulo solo trae las claves 010/040 y la usan pantallas de SICOMED.
ALTER TABLE intelisis_contrato_partida ADD descripcion VARCHAR(500) NULL;
ALTER TABLE intelisis_contrato_partida ADD cucop VARCHAR(20) NULL;
GO

-- 2) Lo recibido de cada renglón de pedido: entradas concluidas de ese pedido y esa clave (equivale a
--    v_pedido_renglon_recibido de SIGEPA: se agrupa por pedido + clave, no por renglón).
CREATE VIEW v_pedido_partida_recibido AS
SELECT pp.compra_id,
       pp.renglon,
       ISNULL(r.recibido, 0) AS recibido,
       r.ultima_recepcion
FROM intelisis_pedido_partida pp
OUTER APPLY (
    SELECT SUM(ep.cantidad) AS recibido, MAX(ep.fecha_emision) AS ultima_recepcion
    FROM intelisis_entrada_pedido ep
    WHERE ep.pedido_compra_id = pp.compra_id AND ep.clave = pp.clave
) r;
GO

-- 3) Consumo de cada renglón de bolsa: lo pedido (sin pedidos cancelados ni sin afectar, menos lo cancelado del
--    renglón) y lo recibido (solo entradas concluidas). Equivale a v_consumo_periodo_medicamento de SIGEPA.
CREATE VIEW v_consumo_contrato_partida AS
SELECT cp.compra_id,
       cp.renglon,
       cp.clave,
       ISNULL(c.pedido, 0) AS pedido,
       ISNULL(c.recibido, 0) AS recibido
FROM intelisis_contrato_partida cp
OUTER APPLY (
    SELECT SUM(pp.cantidad - ISNULL(pp.cancelada, 0)) AS pedido, SUM(v.recibido) AS recibido
    FROM intelisis_pedido_partida pp
    JOIN intelisis_pedido p ON p.compra_id = pp.compra_id AND p.estatus NOT IN ('CANCELADO', 'SINAFECTAR')
    JOIN v_pedido_partida_recibido v ON v.compra_id = pp.compra_id AND v.renglon = pp.renglon
    WHERE pp.contrato_compra_id = cp.compra_id AND pp.clave = cp.clave
) c;
GO

-- 4) Condiciones de sanción por contrato (días máximos y % de pena). Dato propio del hospital: Intelisis no lo tiene y
--    la sincronización no toca esta tabla. Cada cambio da de baja la fila vigente y registra otra (historial).
--    El contrato es empresa + proveedor + número (NoContratoInterno): intelisis_contrato se borra y se vuelve a llenar,
--    así que no hay id estable al que apuntar con una llave foránea. NULL en una columna = valor predeterminado
--    (sancion_parametro).
CREATE TABLE contrato_condicion_sancion (
    id              BIGINT IDENTITY(1, 1) NOT NULL CONSTRAINT PK_contrato_condicion_sancion PRIMARY KEY,
    empresa         VARCHAR(5)    NOT NULL,
    proveedor       VARCHAR(20)   NOT NULL,
    contrato        VARCHAR(150)  NOT NULL,
    dias_maximos    INT           NULL CONSTRAINT CK_ccs_dias CHECK (dias_maximos IS NULL OR dias_maximos BETWEEN 1 AND 30),
    pena_porcentaje DECIMAL(5, 2) NULL
        CONSTRAINT CK_ccs_pena CHECK (pena_porcentaje IS NULL OR (pena_porcentaje > 0 AND pena_porcentaje <= 100)),
    motivo          NVARCHAR(500) NOT NULL,
    registrado_por  BIGINT        NOT NULL CONSTRAINT FK_ccs_registrado_por REFERENCES usuario (id),
    registrado_en   DATETIME2(0)  NOT NULL CONSTRAINT DF_ccs_registrado_en DEFAULT (SYSDATETIME()),
    baja_en         DATETIME2(0)  NULL,
    baja_por        BIGINT        NULL CONSTRAINT FK_ccs_baja_por REFERENCES usuario (id)
);
-- Una sola fila vigente por contrato.
CREATE UNIQUE INDEX UX_contrato_condicion_sancion_vigente
    ON contrato_condicion_sancion (empresa, proveedor, contrato) WHERE baja_en IS NULL;
