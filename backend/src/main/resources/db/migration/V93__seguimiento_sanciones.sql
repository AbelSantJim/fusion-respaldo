-- Integración de SIGEPA (módulo Seguimiento de sanciones). Ver docs/bitacora-fusion-bd.md.
-- Compatible con SQL Server 2012.
--
-- Viene de las migraciones V8, V9, V12, V15–V18 de SIGEPA, ya con su forma final. Dos diferencias:
--  * El pedido se liga por el compra_id de Intelisis (pedido_compra_id), sin llave foránea: intelisis_pedido es una
--    copia que la sincronización borra y vuelve a llenar (igual que contrato_condicion_sancion, V90).
--  * Quién registra cada cosa es un usuario de SICOMED (BIGINT con llave foránea a usuario), no un texto.

-- 1) Expediente de sanción: un oficio de Farmacia y sus 6 pasos hasta el pago o no pago.
--    ATRASO: uno por pedido y orden de suministro ('' = renglones sin orden). CANCELACION: varios por pedido, cada uno
--    con las órdenes que Farmacia canceló y que todavía no salían en un oficio.
CREATE TABLE sancion_expediente (
    id                      BIGINT         IDENTITY(1, 1) NOT NULL CONSTRAINT PK_sancion_expediente PRIMARY KEY,
    pedido_compra_id        INT            NOT NULL,
    tipo                    VARCHAR(15)    NOT NULL CONSTRAINT DF_se_tipo DEFAULT ('ATRASO')
                                           CONSTRAINT CK_se_tipo CHECK (tipo IN ('ATRASO', 'CANCELACION')),
    orden_suministro        VARCHAR(50)    NULL,
    etapa                   VARCHAR(20)    NOT NULL CONSTRAINT CK_se_etapa CHECK (etapa IN ('OFICIO_EMITIDO', 'ENVIADO_RM',
                                           'RECIBIDO_RM', 'OFICIO_RM', 'NOTIFICADA', 'PAGADA', 'NO_PAGADA')),
    -- Cálculo de la plataforma congelado al emitir el oficio (sugerencia; el monto lo decide Recursos Materiales)
    fecha_corte             DATE           NOT NULL,
    dias_atraso             INT            NOT NULL,
    pena_calculada          DECIMAL(19, 2) NOT NULL,
    deduccion_calculada     DECIMAL(19, 2) NOT NULL,
    -- 1. Oficio de Farmacia
    oficio_farmacia         VARCHAR(60)    NOT NULL,
    fecha_oficio_farmacia   DATE           NOT NULL,
    -- 2. Envío a Recursos Materiales
    fecha_reporte           DATE           NULL,
    reportado_a             VARCHAR(150)   NULL,
    medio_reporte           VARCHAR(10)    NULL CONSTRAINT CK_se_medio CHECK (medio_reporte IN ('CORREO', 'FISICO')),
    correo_reporte          VARCHAR(254)   NULL,
    -- 3. Recepción en RM
    fecha_recepcion_rm      DATE           NULL,
    -- 4. Oficio de RM
    oficio_rm               VARCHAR(60)    NULL,
    fecha_oficio_rm         DATE           NULL,
    monto_final             DECIMAL(19, 2) NULL,
    -- 5. Notificación al proveedor
    fecha_notificacion      DATE           NULL,
    datos_deposito_enviados BIT            NULL,
    -- 6. Resolución
    fecha_resolucion        DATE           NULL,
    forma_pago              VARCHAR(20)    NULL CONSTRAINT CK_se_forma_pago
                                           CHECK (forma_pago IN ('DEPOSITO', 'DESCUENTO_FACTURA')),
    monto_pagado            DECIMAL(19, 2) NULL,
    referencia_pago         VARCHAR(100)   NULL,
    cuenta_deposito         VARCHAR(50)    NULL,
    banco_receptor          VARCHAR(100)   NULL,
    factura_descuento       VARCHAR(50)    NULL,
    motivo_no_pago          VARCHAR(500)   NULL,
    creado_en               DATETIME2(0)   NOT NULL CONSTRAINT DF_se_creado_en DEFAULT (SYSDATETIME()),
    creado_por              BIGINT         NOT NULL CONSTRAINT FK_se_creado_por REFERENCES usuario (id),
    modificado_en           DATETIME2(0)   NULL,
    modificado_por          BIGINT         NULL CONSTRAINT FK_se_modificado_por REFERENCES usuario (id),
    baja_en                 DATETIME2(0)   NULL,
    baja_por                BIGINT         NULL CONSTRAINT FK_se_baja_por REFERENCES usuario (id),
    CONSTRAINT CK_se_correo CHECK (medio_reporte IS NULL OR medio_reporte <> 'CORREO' OR correo_reporte IS NOT NULL)
);
-- Un solo oficio de pena vigente por orden de suministro del pedido
CREATE UNIQUE INDEX UQ_se_orden_atraso_activo ON sancion_expediente (pedido_compra_id, orden_suministro)
    WHERE baja_en IS NULL AND tipo = 'ATRASO';
CREATE INDEX IX_se_etapa ON sancion_expediente (etapa);
CREATE INDEX IX_se_pedido ON sancion_expediente (pedido_compra_id);

-- 2) Línea de tiempo del expediente: un evento por paso registrado o corregido.
CREATE TABLE sancion_evento (
    id             BIGINT        IDENTITY(1, 1) NOT NULL CONSTRAINT PK_sancion_evento PRIMARY KEY,
    expediente_id  BIGINT        NOT NULL CONSTRAINT FK_sev_expediente REFERENCES sancion_expediente (id),
    etapa          VARCHAR(20)   NOT NULL CONSTRAINT CK_sev_etapa CHECK (etapa IN ('OFICIO_EMITIDO', 'ENVIADO_RM',
                                 'RECIBIDO_RM', 'OFICIO_RM', 'NOTIFICADA', 'PAGADA', 'NO_PAGADA')),
    fecha_evento   DATE          NOT NULL,
    detalle        VARCHAR(500)  NOT NULL,
    comentario     VARCHAR(1000) NULL,
    correccion     BIT           NOT NULL CONSTRAINT DF_sev_correccion DEFAULT (0),
    area           VARCHAR(20)   NOT NULL CONSTRAINT DF_sev_area DEFAULT ('FARMACIA')
                                 CONSTRAINT CK_sev_area CHECK (area IN ('FARMACIA', 'RECURSOS_MATERIALES')),
    nombre         VARCHAR(150)  NULL,
    oficina        VARCHAR(150)  NULL,
    confirmado     BIT           NOT NULL CONSTRAINT DF_sev_confirmado DEFAULT (0),
    registrado_por BIGINT        NOT NULL CONSTRAINT FK_sev_registrado_por REFERENCES usuario (id),
    registrado_en  DATETIME2(0)  NOT NULL CONSTRAINT DF_sev_registrado_en DEFAULT (SYSDATETIME())
);
CREATE INDEX IX_sev_expediente ON sancion_evento (expediente_id, registrado_en);

-- 3) Cálculo por clave congelado al emitir el oficio (lo que ve Recursos Materiales).
CREATE TABLE sancion_expediente_clave (
    id            BIGINT         IDENTITY(1, 1) NOT NULL CONSTRAINT PK_sancion_expediente_clave PRIMARY KEY,
    expediente_id BIGINT         NOT NULL CONSTRAINT FK_sec_expediente REFERENCES sancion_expediente (id),
    clave         VARCHAR(30)    NOT NULL,
    descripcion   VARCHAR(500)   NULL,
    cantidad      DECIMAL(19, 6) NOT NULL,
    costo         DECIMAL(19, 6) NOT NULL,
    recibida      DECIMAL(19, 6) NOT NULL,
    pendiente     DECIMAL(19, 6) NOT NULL,
    dias_pena     INT            NOT NULL,
    pena          DECIMAL(19, 2) NOT NULL,
    deduccion     DECIMAL(19, 2) NOT NULL
);
CREATE INDEX IX_sec_expediente ON sancion_expediente_clave (expediente_id);

-- 4) Decisión del día de decisión de cada orden de suministro de la que no llegó nada: CANCELAR (va al oficio de
--    cancelación) o SANCIONAR (se sigue esperando). Una corrección da de baja la anterior y registra otra.
CREATE TABLE decision_orden_suministro (
    id               BIGINT         IDENTITY(1, 1) NOT NULL CONSTRAINT PK_decision_orden_suministro PRIMARY KEY,
    pedido_compra_id INT            NOT NULL,
    orden_suministro VARCHAR(50)    NOT NULL,
    decision         VARCHAR(10)    NOT NULL CONSTRAINT CK_dos_decision CHECK (decision IN ('SANCIONAR', 'CANCELAR')),
    fecha_decision   DATE           NOT NULL,
    fecha_requerida  DATE           NOT NULL,
    limite_natural   DATE           NOT NULL,
    limite_erp       DATE           NULL,
    dias_sancion     INT            NOT NULL CONSTRAINT CK_dos_dias CHECK (dias_sancion BETWEEN 0 AND 30),
    pena_calculada   DECIMAL(19, 2) NOT NULL,
    comentario       VARCHAR(1000)  NULL,
    expediente_id    BIGINT         NULL CONSTRAINT FK_dos_expediente REFERENCES sancion_expediente (id),
    registrado_por   BIGINT         NOT NULL CONSTRAINT FK_dos_registrado_por REFERENCES usuario (id),
    registrado_en    DATETIME2(0)   NOT NULL CONSTRAINT DF_dos_registrado_en DEFAULT (SYSDATETIME()),
    baja_en          DATETIME2(0)   NULL,
    baja_por         BIGINT         NULL CONSTRAINT FK_dos_baja_por REFERENCES usuario (id)
);
CREATE UNIQUE INDEX UQ_dos_orden_activa ON decision_orden_suministro (pedido_compra_id, orden_suministro)
    WHERE baja_en IS NULL;

-- 5) Factura de cada entrada (Compra.NoFactura), para la tabla del oficio de atraso.
ALTER TABLE intelisis_entrada_pedido ADD no_factura VARCHAR(50) NULL;

-- 6) Textos sugeridos de los oficios en Word. Algunos pasan de 200 caracteres (el ccp del de cancelación tiene ~330).
ALTER TABLE sancion_parametro ALTER COLUMN valor VARCHAR(500) NOT NULL;
GO

INSERT INTO sancion_parametro (clave, valor, descripcion) VALUES
    ('oficio.prefijo', 'HRAEO/DO/SSADT/FARM/', N'Inicio del número de oficio de Farmacia; le sigue el consecutivo y el año'),
    ('oficio.lugar', 'San Bartolo Coyotepec, Oax.', N'Lugar de la fecha del oficio'),
    ('oficio.asunto', 'Envío información para aplicación de penas convencionales.', N'Asunto del oficio de sanción'),
    ('oficio.destinatario_nombre', 'L.A. CARLOS EDUARDO LUCAS PEREZ', N'Destinatario del oficio (Recursos Materiales)'),
    ('oficio.destinatario_cargo', 'SUBDIRECTOR DE RECURSOS MATERIALES|DEL HOSPITAL REGIONAL DE ALTA ESPECIALIDAD',
     N'Cargo del destinatario; cada | es un renglón'),
    ('oficio.firmante_nombre', 'L.F. IRVIN SANCHEZ RODRIGUEZ', N'Quien firma el oficio'),
    ('oficio.firmante_cargo', 'JEFE DEL AREA DE FARMACIA', N'Cargo de quien firma'),
    ('oficio.ccp', 'Dr. Hermes Alain Martínez López. - Subdirector de servicios auxiliares diagnóstico y tratamiento. Conocimiento.',
     N'Con copia para; cada | es un renglón'),
    ('oficio.elaboro', 'LAE. Lauro Ramírez Merlín', N'Quien elaboró el oficio'),
    ('oficio_cancelacion.destinatario_nombre', 'DR. ITHAMAR MARTÍNEZ MANUEL',
     N'Primer destinatario del oficio de cancelación'),
    ('oficio_cancelacion.destinatario_cargo',
     'ENCARGADO DEL DESPACHO DE LOS|ASUNTOS INHERENTES A LA DIRECCIÓN MÉDICA|DR. JORGE PÉREZ SANTIAGO|ENCARGADO DEL DESPACHO DE LOS ASUNTOS INHERENTES A LA DIRECCIÓN DE OPERACIONES',
     N'Cargo del primer destinatario y los renglones del segundo; cada | es un renglón'),
    ('oficio_cancelacion.solicitud', 'PENA CONVENCIONAL',
     N'Lo que se solicita (p. ej. PENA CONVENCIONAL Y RESCISIÓN DE CONTRATO)'),
    ('oficio_cancelacion.parrafo',
     'Así mismo, se solicita a la Subdirección de Recursos Financieros la gestión y entrega de la línea de captura a la Subdirección de Recursos Materiales para continuar con el trámite correspondiente.',
     N'Párrafo después de la tabla del oficio de cancelación'),
    ('oficio_cancelacion.firmante_cargo', 'JEFE DE FARMACIA DEL|HOSPITAL REGIONAL DE ALTA ESPECIALIDAD DE OAXACA',
     N'Cargo de quien firma el oficio de cancelación; cada | es un renglón'),
    ('oficio_cancelacion.ccp',
     'Dr. Hermes Alain Martínez López. - Subdirector de servicios auxiliares diagnóstico y tratamiento. Conocimiento.|Lic. Carlos Eduardo Lucas Pérez. - Subdirector de Recursos Materiales. Para cálculo de sanción.|C.P. Marina Inés Ortiz López. - Titular de la Subdirección de Recursos Financieros. Gestión y entrega de línea de captura.',
     N'Con copia para (oficio de cancelación); cada | es un renglón'),
    ('oficio_cancelacion.elaboro', 'C.P. Enrique Felix Lira', N'Quien elaboró el oficio de cancelación');
