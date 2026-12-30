-- Seguimiento de sanciones: reglas de pena y deductiva revisadas con el usuario el 30/12/2026. Ver
-- docs/bitacora-fusion-bd.md. Compatible con SQL Server 2012.
--
--  * Pena convencional = atraso, solo de lo que llegó tarde. Deductiva = lo que no llegó: se cobra de toda orden que
--    Farmacia decide (cancelarla o darle prórroga), sobre lo que faltaba el día de la primera decisión.
--  * Si la prórroga se acaba sin que la orden llegue completa, la plataforma la cancela con la categoría
--    «Excedió la prórroga de tiempo adicional» (antes volvía a «¿Cancelar o esperar?»).
--
--  1) tipo_cancelacion: quién canceló la orden (FARMACIA o EXCEDIO_PRORROGA).
--  2) fecha_primera_decision: el día en que se decidió la orden por primera vez; pasa a cada decisión nueva de la misma
--     orden (cambio de fecha o cancelación desde la prórroga). De ahí sale la deductiva.
--  3) registrado_por admite NULL: la cancelación por exceder la prórroga la registra la plataforma, sin usuario.
--  4) Las esperas anteriores a la prórroga (V104 les puso esperar_hasta = fecha_decision) se dan de baja para que
--     Farmacia vuelva a decidirlas; con la regla nueva se cancelarían solas.
--  5) v_falta_orden_suministro: en toda orden decidida cuenta lo que se pidió y, de las cerradas, solo lo que llegó
--     hasta el cierre.

-- 1) Categoría de la cancelación
ALTER TABLE decision_orden_suministro ADD tipo_cancelacion VARCHAR(20) NULL;
GO

UPDATE decision_orden_suministro SET tipo_cancelacion = 'FARMACIA' WHERE decision = 'CANCELAR';

ALTER TABLE decision_orden_suministro ADD CONSTRAINT CK_dos_tipo_cancelacion CHECK (
    (decision = 'CANCELAR' AND tipo_cancelacion IN ('FARMACIA', 'EXCEDIO_PRORROGA'))
    OR (decision = 'SANCIONAR' AND tipo_cancelacion IS NULL));
GO

-- 2) Día de la primera decisión de la orden
ALTER TABLE decision_orden_suministro ADD fecha_primera_decision DATE NULL;
GO

UPDATE d
SET fecha_primera_decision = (SELECT MIN(a.fecha_decision) FROM decision_orden_suministro a
                              WHERE a.pedido_compra_id = d.pedido_compra_id AND a.orden_suministro = d.orden_suministro
                                AND (a.registrado_en < d.registrado_en OR a.id = d.id))
FROM decision_orden_suministro d;

ALTER TABLE decision_orden_suministro ALTER COLUMN fecha_primera_decision DATE NOT NULL;
GO

-- 3) Decisiones registradas por la plataforma (sin usuario)
ALTER TABLE decision_orden_suministro DROP CONSTRAINT FK_dos_registrado_por;
GO

ALTER TABLE decision_orden_suministro ALTER COLUMN registrado_por BIGINT NULL;
GO

ALTER TABLE decision_orden_suministro ADD CONSTRAINT FK_dos_registrado_por
    FOREIGN KEY (registrado_por) REFERENCES usuario (id);
GO

-- 4) Esperas sin prórroga real (anteriores a V104): vuelven a decidirse
UPDATE decision_orden_suministro
SET baja_en = SYSDATETIME()
WHERE decision = 'SANCIONAR' AND baja_en IS NULL AND esperar_hasta <= fecha_decision;
GO

-- 5) Faltas por orden de suministro (rescisión): toda orden decidida cuenta completa y, cerrada, solo hasta el cierre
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
                 MAX(CASE WHEN dc.decision = 'CANCELAR' THEN 1 ELSE 0 END) AS cancelada,
                 MAX(CASE WHEN dc.id IS NULL THEN 0 ELSE 1 END) AS decidida,
                 -- Cierre: cancelada por Farmacia, el día de la cancelación; prórroga acabada, su último día
                 MAX(CASE WHEN dc.decision = 'CANCELAR' AND dc.tipo_cancelacion = 'EXCEDIO_PRORROGA' THEN dc.esperar_hasta
                          WHEN dc.decision = 'CANCELAR' THEN dc.fecha_decision
                          WHEN dc.decision = 'SANCIONAR' AND dc.esperar_hasta < CAST(SYSDATETIME() AS date)
                               THEN dc.esperar_hasta END) AS cierre
          FROM v_pedido_partida pr
          LEFT JOIN decision_orden_suministro dc ON dc.pedido_compra_id = pr.compra_id
               AND dc.orden_suministro = ISNULL(LTRIM(RTRIM(pr.orden_suministro)), '')
               AND dc.baja_en IS NULL
          GROUP BY pr.compra_id, ISNULL(LTRIM(RTRIM(pr.orden_suministro)), ''), pr.clave) g ON g.compra_id = p.compra_id
    -- Las entradas de la clave cuentan solo en la orden de su primer renglón
    OUTER APPLY (SELECT SUM(ep.cantidad) AS recibido, MAX(ep.fecha_emision) AS ultima
                 FROM intelisis_entrada_pedido ep
                 WHERE ep.pedido_compra_id = g.compra_id AND ep.clave = g.clave
                   AND (g.cierre IS NULL OR ep.fecha_emision IS NULL OR ep.fecha_emision <= g.cierre)
                   AND g.primer_renglon = (SELECT MIN(z.renglon) FROM v_pedido_partida z
                                           WHERE z.compra_id = g.compra_id AND z.clave = g.clave)) r
    WHERE p.fecha_requerida IS NOT NULL AND LTRIM(RTRIM(ISNULL(p.contrato, ''))) <> ''
      AND (p.estatus NOT IN ('CANCELADO', 'SINAFECTAR')
           OR (p.estatus = 'CANCELADO' AND g.decidida = 1))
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
