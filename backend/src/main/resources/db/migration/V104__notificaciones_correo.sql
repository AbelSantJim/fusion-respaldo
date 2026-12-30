-- V104: notificaciones por correo (módulo de SIGEPA, V6/V7/V11/V19 de su base).
-- Los destinatarios son los usuarios de SICOMED (tabla usuario, que ya tiene nombre_completo y correo): no se crea una
-- tabla de destinatarios. Aquí solo se guarda qué correos recibe cada usuario y la bitácora de lo que se envió.
-- Compatible con SQL Server 2012.

-- Qué correos recibe cada usuario. Quitar uno pone baja_en (nunca DELETE); volver a asignarlo agrega otra fila.
CREATE TABLE notificacion_suscripcion (
    id          BIGINT       IDENTITY(1, 1) NOT NULL CONSTRAINT PK_notificacion_suscripcion PRIMARY KEY,
    usuario_id  BIGINT       NOT NULL CONSTRAINT FK_ns_usuario REFERENCES usuario (id),
    categoria   VARCHAR(30)  NOT NULL CONSTRAINT CK_ns_categoria
                    CHECK (categoria IN ('SANCIONES', 'CONSUMO_CONTRATOS', 'RESCISION_CONTRATOS')),
    creado_en   DATETIME2(0) NOT NULL CONSTRAINT DF_ns_creado_en DEFAULT (SYSDATETIME()),
    creado_por  BIGINT       NOT NULL CONSTRAINT FK_ns_creado_por REFERENCES usuario (id),
    baja_en     DATETIME2(0) NULL,
    baja_por    BIGINT       NULL CONSTRAINT FK_ns_baja_por REFERENCES usuario (id)
);
CREATE UNIQUE INDEX UQ_ns_vigente ON notificacion_suscripcion (usuario_id, categoria) WHERE baja_en IS NULL;
GO

-- Bitácora: un renglón por correo intentado. DIARIO (sanciones) y SEMANAL (consumo y rescisiones) son el resumen
-- programado, uno por usuario, categoría y día o semana (fecha_resumen = el día o el lunes). PRUEBA = enviado a mano.
CREATE TABLE notificacion_envio (
    id             BIGINT        IDENTITY(1, 1) NOT NULL CONSTRAINT PK_notificacion_envio PRIMARY KEY,
    categoria      VARCHAR(30)   NOT NULL,
    tipo           VARCHAR(10)   NOT NULL CONSTRAINT CK_ne_tipo CHECK (tipo IN ('DIARIO', 'SEMANAL', 'PRUEBA')),
    usuario_id     BIGINT        NOT NULL CONSTRAINT FK_ne_usuario REFERENCES usuario (id),
    correo         VARCHAR(254)  NOT NULL,
    fecha_resumen  DATE          NOT NULL,
    elementos      INT           NOT NULL,
    estado         VARCHAR(10)   NOT NULL CONSTRAINT CK_ne_estado CHECK (estado IN ('ENVIADO', 'ERROR')),
    error          VARCHAR(500)  NULL,
    -- null: lo mandó el envío programado
    solicitado_por BIGINT        NULL CONSTRAINT FK_ne_solicitado_por REFERENCES usuario (id),
    enviado_en     DATETIME2(0)  NOT NULL CONSTRAINT DF_ne_enviado_en DEFAULT (SYSDATETIME())
);
CREATE INDEX IX_ne_resumen ON notificacion_envio (categoria, tipo, fecha_resumen, usuario_id);
CREATE INDEX IX_ne_enviado ON notificacion_envio (enviado_en DESC, id DESC);
