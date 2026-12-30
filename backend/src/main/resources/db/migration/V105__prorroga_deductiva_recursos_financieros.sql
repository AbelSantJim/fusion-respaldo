-- Seguimiento de sanciones: prórroga al esperar una orden, oficio de deductiva y pago confirmado por Recursos
-- Financieros (decidido con el usuario el 28/12/2026). Ver docs/bitacora-fusion-bd.md. Compatible con SQL Server 2012.
--
--  1) Esperar una orden pasado el tope ya no es indefinido: Farmacia pone hasta qué fecha se espera (esperar_hasta). Si
--     la orden no llega completa para entonces, vuelve a «¿Cancelar o esperar?».
--  2) Al cancelar se cobran pena y deductiva en dos oficios distintos: el de pena (ATRASO, uno por orden) y el de
--     deductiva (DEDUCTIVA, uno por pedido con sus órdenes canceladas). DEDUCTIVA reemplaza al oficio de cancelación.
--  3) El paso 6 (pagó / no pagó, con los datos del pago) lo confirma Recursos Financieros: nueva área en los eventos.

-- 1) Prórroga
ALTER TABLE decision_orden_suministro ADD esperar_hasta DATE NULL;
GO

-- Las esperas registradas antes de la prórroga quedan vencidas el día que se decidieron: vuelven a decidirse.
UPDATE decision_orden_suministro SET esperar_hasta = fecha_decision WHERE decision = 'SANCIONAR' AND esperar_hasta IS NULL;

ALTER TABLE decision_orden_suministro ADD CONSTRAINT CK_dos_esperar
    CHECK (decision <> 'SANCIONAR' OR esperar_hasta IS NOT NULL);
GO

-- 2) Oficio de deductiva en lugar del de cancelación
ALTER TABLE sancion_expediente DROP CONSTRAINT CK_se_tipo;
GO

UPDATE sancion_expediente SET tipo = 'DEDUCTIVA' WHERE tipo = 'CANCELACION';

ALTER TABLE sancion_expediente ADD CONSTRAINT CK_se_tipo CHECK (tipo IN ('ATRASO', 'DEDUCTIVA'));

-- Textos del oficio: los de cancelación pasan a ser los de deductiva.
UPDATE sancion_parametro
SET clave = REPLACE(clave, 'oficio_cancelacion.', 'oficio_deductiva.'),
    descripcion = REPLACE(descripcion, N'oficio de cancelación', N'oficio de deductiva')
WHERE clave LIKE 'oficio_cancelacion.%';

UPDATE sancion_parametro
SET valor = 'PENA DEDUCTIVA', descripcion = N'Lo que se solicita en el oficio de deductiva'
WHERE clave = 'oficio_deductiva.solicitud' AND valor = 'PENA CONVENCIONAL';

-- 3) Recursos Financieros en los eventos del expediente
ALTER TABLE sancion_evento DROP CONSTRAINT CK_sev_area;
GO

ALTER TABLE sancion_evento ADD CONSTRAINT CK_sev_area
    CHECK (area IN ('FARMACIA', 'RECURSOS_MATERIALES', 'RECURSOS_FINANCIEROS'));
GO
