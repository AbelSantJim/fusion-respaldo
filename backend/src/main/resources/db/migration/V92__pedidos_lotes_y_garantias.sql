-- Integración de SIGEPA (módulo de Pedidos, con su desglose de sanciones). Ver docs/bitacora-fusion-bd.md.
-- Compatible con SQL Server 2012.

-- 1) Encabezado del pedido: importe, proyecto y tipo de licitación (Compra.Importe, Proyecto, TipoLicitacionBinaria).
--    mov_id pasa a admitir NULL: los pedidos SINAFECTAR que ahora se copian pueden no tener folio todavía. Almacén no
--    los ve (actualizarPedidosHaero solo toma PENDIENTE, CONCLUIDO y CANCELADO).
ALTER TABLE intelisis_pedido ADD importe DECIMAL(19, 4) NULL;
ALTER TABLE intelisis_pedido ADD proyecto VARCHAR(50) NULL;
ALTER TABLE intelisis_pedido ADD tipo_licitacion VARCHAR(50) NULL;
ALTER TABLE intelisis_pedido ALTER COLUMN mov_id VARCHAR(20) NULL;

-- 2) Descripción de cada renglón de pedido (Art.Descripcion1), igual que en intelisis_contrato_partida (V90).
ALTER TABLE intelisis_pedido_partida ADD descripcion VARCHAR(500) NULL;
GO

-- 3) Lotes de cada renglón de entrada aplicado a un pedido (SerieLoteMov, módulo COMS), de cualquier movimiento:
--    Ent. Compra Farmacia, Compra Farm Pasivo, Compra Pasivo... intelisis_recepcion_lote no sirve para esto: solo trae
--    Ent. Compra Farmacia de los últimos días configurados, por artículo y sin fecha de elaboración, y la usan los avisos
--    de lotes de Farmacia. Sin llave foránea, como las demás copias intelisis_*: la sincronización borra y vuelve a llenar.
CREATE TABLE intelisis_entrada_pedido_lote (
    compra_id         INT            NOT NULL,
    renglon_id        INT            NOT NULL,
    serie_lote        VARCHAR(50)    NOT NULL,
    cantidad          DECIMAL(19, 4) NOT NULL,
    fecha_caducidad   DATE           NULL,
    fecha_elaboracion DATE           NULL,
    CONSTRAINT PK_intelisis_entrada_pedido_lote PRIMARY KEY (compra_id, renglon_id, serie_lote)
);

-- 4) Garantía de cumplimiento de cada contrato con pedidos copiados (tabla Contrato de Intelisis; Compra.ContratoID).
--    monto_contrato: Σ máximo × costo de todas sus bolsas vigentes o concluidas, sin IVA, calculado en Intelisis.
CREATE TABLE intelisis_garantia_contrato (
    contrato_id    INT            NOT NULL CONSTRAINT PK_intelisis_garantia_contrato PRIMARY KEY,
    folio          VARCHAR(20)    NULL,
    estatus        VARCHAR(15)    NULL,
    tipo_garantia  VARCHAR(50)    NULL,
    monto_garantia DECIMAL(19, 4) NULL,
    monto_contrato DECIMAL(19, 4) NULL
);

-- 5) % de garantía contra el que se revisa el monto capturado en Intelisis (el mismo de SIGEPA).
INSERT INTO sancion_parametro (clave, valor, descripcion) VALUES
    ('sanciones.garantia_porcentaje', '10', N'La garantía de cumplimiento debe ser este % del monto del contrato sin IVA');
