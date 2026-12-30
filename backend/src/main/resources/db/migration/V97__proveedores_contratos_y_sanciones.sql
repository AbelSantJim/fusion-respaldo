-- Integración de SIGEPA (módulo de Proveedores): lo que hace falta de Intelisis para ver por proveedor sus contratos,
-- sus pedidos y las sanciones por atraso. Todo es copia de solo lectura (la llena la sincronización con Intelisis),
-- salvo los parámetros y los días inhábiles del cálculo de sanciones.
-- SQL Server 2012: sin STRING_AGG, TRIM, DROP ... IF EXISTS ni CREATE OR ALTER.

-- 1) Pedido: datos que pide el cálculo de sanciones. La fecha límite de una sanción es la fecha requerida + 15 días
--    naturales (proceso de Farmacia, 11/12/2026); fecha_entrega es la fecha límite que captura Intelisis.
ALTER TABLE intelisis_pedido ADD empresa VARCHAR(5) NULL;
ALTER TABLE intelisis_pedido ADD fecha_requerida DATE NULL;
ALTER TABLE intelisis_pedido ADD fecha_conclusion DATE NULL;
ALTER TABLE intelisis_pedido ADD no_procedimiento VARCHAR(50) NULL;

-- 2) Partidas del pedido: una fila por renglón de Intelisis (antes, una por clave). Así cada renglón conserva su
--    orden de suministro, su costo y la bolsa del contrato que consume. La tabla se vuelve a llenar en cada
--    sincronización, así que se reconstruye vacía. Quien la leía por clave ahora suma sus renglones.
DROP TABLE intelisis_pedido_partida;
CREATE TABLE intelisis_pedido_partida (
    compra_id INT NOT NULL,
    -- CompraD.Renglon (en Intelisis es decimal: 2048, 4096...).
    renglon DECIMAL(19, 4) NOT NULL,
    clave VARCHAR(30) NOT NULL,
    cucop VARCHAR(20) NULL,
    -- Art.ObjetoGasto: '25301' = medicinas y productos farmacéuticos.
    partida VARCHAR(20) NULL,
    unidad VARCHAR(50) NULL,
    cantidad DECIMAL(19, 4) NOT NULL,
    pendiente DECIMAL(19, 4) NOT NULL,
    cancelada DECIMAL(19, 4) NOT NULL,
    -- Precio unitario sin IVA.
    costo DECIMAL(19, 4) NULL,
    orden_suministro VARCHAR(50) NULL,
    -- Bolsa del contrato a la que se aplica el renglón (CompraD.Aplica/AplicaID resuelto a Compra.ID).
    contrato_compra_id INT NULL,
    CONSTRAINT PK_intelisis_pedido_partida PRIMARY KEY (compra_id, renglon)
);
CREATE INDEX IX_intelisis_pedido_partida_clave ON intelisis_pedido_partida (compra_id, clave);
CREATE INDEX IX_intelisis_pedido_partida_contrato ON intelisis_pedido_partida (contrato_compra_id);

-- 3) Contratos: cada bolsa (Contrato Abierto, Plurianual, Ampliacion Contrato o Contrato) es un periodo con sus
--    mínimos, máximos y costos por clave. Cada bolsa se muestra por separado, por ejercicio; no se suman años.
CREATE TABLE intelisis_contrato (
    compra_id INT NOT NULL CONSTRAINT PK_intelisis_contrato PRIMARY KEY,
    empresa VARCHAR(5) NULL,
    mov VARCHAR(30) NOT NULL,
    mov_id VARCHAR(20) NULL,
    proveedor VARCHAR(20) NULL,
    -- NoContratoInterno: el número visible del contrato (lo comparten todas sus bolsas).
    contrato VARCHAR(150) NULL,
    -- Compra.ContratoID: el contrato en la tabla Contrato de Intelisis (garantía).
    contrato_id INT NULL,
    no_procedimiento VARCHAR(50) NULL,
    ejercicio INT NULL,
    estatus VARCHAR(15) NOT NULL,
    fecha_emision DATE NULL,
    vigente_a DATE NULL
);
CREATE INDEX IX_intelisis_contrato_proveedor ON intelisis_contrato (proveedor);

CREATE TABLE intelisis_contrato_partida (
    compra_id INT NOT NULL,
    renglon DECIMAL(19, 4) NOT NULL,
    clave VARCHAR(30) NOT NULL,
    partida VARCHAR(20) NULL,
    unidad VARCHAR(50) NULL,
    minimo DECIMAL(19, 4) NULL,
    maximo DECIMAL(19, 4) NULL,
    costo DECIMAL(19, 4) NULL,
    CONSTRAINT PK_intelisis_contrato_partida PRIMARY KEY (compra_id, renglon)
);

-- 4) Entradas aplicadas a pedidos: un renglón por renglón de entrada CONCLUIDA de cualquier movimiento (Ent. Compra
--    Farmacia, Entrada Compra, Compra Pasivo, Gasto...). Es lo recibido de cada pedido: el consumo del contrato y lo
--    que se resta al calcular el atraso. intelisis_recepcion sigue siendo solo lo que recibe Farmacia, con sus lotes.
CREATE TABLE intelisis_entrada_pedido (
    compra_id INT NOT NULL,
    renglon_id INT NOT NULL,
    empresa VARCHAR(5) NULL,
    mov VARCHAR(30) NOT NULL,
    mov_id VARCHAR(20) NULL,
    fecha_emision DATE NULL,
    clave VARCHAR(30) NOT NULL,
    cantidad DECIMAL(19, 4) NOT NULL,
    costo DECIMAL(19, 4) NULL,
    -- Pedido al que se aplica (CompraD.Aplica/AplicaID resuelto a Compra.ID).
    pedido_compra_id INT NULL,
    CONSTRAINT PK_intelisis_entrada_pedido PRIMARY KEY (compra_id, renglon_id)
);
CREATE INDEX IX_intelisis_entrada_pedido_pedido ON intelisis_entrada_pedido (pedido_compra_id, clave);

-- 5) Parámetros del cálculo de sanciones (acordados con el hospital el 13/11/2026). Solo se reporta: no se aplica nada.
CREATE TABLE sancion_parametro (
    clave VARCHAR(60) NOT NULL CONSTRAINT PK_sancion_parametro PRIMARY KEY,
    valor VARCHAR(200) NOT NULL,
    descripcion NVARCHAR(300) NULL
);
INSERT INTO sancion_parametro (clave, valor, descripcion) VALUES
    ('sanciones.desde', '2026-01-01', N'Solo se sancionan pedidos con fecha límite desde esta fecha'),
    ('sanciones.pena_porcentaje', '2.5', N'Pena convencional: % diario del valor de lo no entregado'),
    ('sanciones.deduccion_porcentaje', '10', N'Deducción: % del importe pedido de una clave de la que no se entregó nada'),
    ('sanciones.dias_maximos', '4', N'Días de atraso que se cobran como máximo (el siguiente es el día de decisión)');

-- 6) Días inhábiles: el atraso corre en días naturales; se marcan para mostrar cuáles días fueron hábiles.
CREATE TABLE dia_inhabil (
    fecha DATE NOT NULL CONSTRAINT PK_dia_inhabil PRIMARY KEY,
    descripcion NVARCHAR(100) NOT NULL
);
INSERT INTO dia_inhabil (fecha, descripcion) VALUES
    ('2026-01-01', N'Año nuevo'),
    ('2026-02-02', N'Día de la Constitución'),
    ('2026-03-16', N'Natalicio de Benito Juárez'),
    ('2026-04-02', N'Jueves santo'),
    ('2026-04-03', N'Viernes santo'),
    ('2026-05-01', N'Día del trabajo'),
    ('2026-09-16', N'Día de la Independencia'),
    ('2026-11-16', N'Día de la Revolución'),
    ('2026-12-25', N'Navidad'),
    ('2027-01-01', N'Año nuevo'),
    ('2027-02-01', N'Día de la Constitución'),
    ('2027-03-15', N'Natalicio de Benito Juárez'),
    ('2027-03-25', N'Jueves santo'),
    ('2027-03-26', N'Viernes santo'),
    ('2027-05-01', N'Día del trabajo'),
    ('2027-09-16', N'Día de la Independencia'),
    ('2027-11-15', N'Día de la Revolución'),
    ('2027-12-25', N'Navidad');
