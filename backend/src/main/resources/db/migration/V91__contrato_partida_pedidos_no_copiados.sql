-- Integración de SIGEPA (módulo de Contratos). Ver docs/bitacora-fusion-bd.md. Compatible con SQL Server 2012.
--
-- Lo pedido y lo recibido de cada renglón de bolsa por pedidos que la sincronización NO copia a
-- intelisis_pedido / intelisis_pedido_partida: pedidos de otros almacenes (p. ej. material de curación, almacén
-- 25401), renglones que no son medicina y pedidos anteriores al periodo. Con esto los totales de la bolsa en el
-- detalle de Contratos cuadran con SIGEPA, sin meter esos pedidos en las tablas que lee Almacén.
-- Mismo criterio que v_consumo_contrato_partida: pedido = cantidad − cancelada de pedidos no cancelados ni sin
-- afectar; recibido = entradas concluidas de esos pedidos y esa clave.
ALTER TABLE intelisis_contrato_partida ADD pedido_no_copiado DECIMAL(19, 4) NULL;
ALTER TABLE intelisis_contrato_partida ADD recibido_no_copiado DECIMAL(19, 4) NULL;
