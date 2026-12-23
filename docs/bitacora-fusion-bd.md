# Bitácora de la fusión de bases: SIGEPA → SICOMED

Registro de cada cambio de esquema que hace la integración de SIGEPA en la base de SICOMED (`farmacia`): tablas
ampliadas, tablas nuevas, vistas, llaves primarias, llaves foráneas e índices. Una entrada por migración, la más reciente
arriba. Sirve para revisar con el equipo de SICOMED qué se tocó de su base y por qué.

Reglas de la fusión:

- Antes de crear una tabla se revisa si SICOMED ya tiene esos datos. Si los tiene, se **amplía** su tabla en lugar de
  duplicarla (decisión del 23/12/2026).
- Todo cambio va en una migración de Flyway nueva (`backend/src/main/resources/db/migration/V<n>__...sql`). Nunca se
  edita una migración ya aplicada en el servidor.
- El SQL debe correr en SQL Server 2012, que es el de producción: no se puede usar `STRING_AGG`, `TRIM`,
  `DROP ... IF EXISTS` ni `CREATE OR ALTER`.
- Las tablas `intelisis_*` son copias de solo lectura que llena la sincronización. No llevan entidad JPA.

Formato de cada entrada: migración y fecha, módulo, rama, estado, y por cada objeto qué cambió, con su llave primaria,
sus llaves foráneas, sus índices y quién lo lee o lo escribe.

---

## V91: Pedidos de otros almacenes en los totales de las bolsas (23/12/2026)

- **Módulo:** Contratos (detalle de Contratos y Partidas de contrato), rol Supervisión.
- **Rama:** `feature/proveedores-sigepa`, la misma de V89 y V90.
- **Estado:** solo local. Sin commit y sin aplicar en producción.
- **Archivo:** `backend/src/main/resources/db/migration/V91__contrato_partida_pedidos_no_copiados.sql`
- **Resuelve:** la diferencia pendiente de V90 (consumo 0 en las claves 060 y totales de bolsa más bajos).

### Tabla ampliada

**`intelisis_contrato_partida`** (V89, V90): se le agregan 2 columnas, las dos nulas.

| Columna | Tipo | Origen en Intelisis | Para qué |
|---|---|---|---|
| `pedido_no_copiado` | DECIMAL(19,4) | Σ `CompraD.Cantidad − CantidadCancelada` de los pedidos que la sincronización no copia | Lo pedido de ese renglón de bolsa por esos pedidos |
| `recibido_no_copiado` | DECIMAL(19,4) | Σ `CompraD.Cantidad` de las entradas concluidas de esos pedidos y ese artículo | Lo recibido de ese renglón por esos pedidos |

- **Llave primaria:** no cambia (`PK_intelisis_contrato_partida (compra_id, renglon)`).
- **Llaves foráneas e índices:** ninguno.
- **Qué pedidos cuentan:** los renglones de pedido aplicados a la bolsa (`Aplica`/`AplicaID` + artículo + empresa), de
  pedidos no cancelados ni sin afectar, que **no** se copian a `intelisis_pedido_partida`:
  - de otros almacenes (por ejemplo, material de curación del 25401);
  - de artículos que no son medicina;
  - de pedidos anteriores al periodo de la copia.

  Es el complemento exacto de `v_consumo_contrato_partida`, así que la suma de los dos da lo mismo que SIGEPA, que cuenta
  todos los pedidos aplicados a la bolsa.
- **Quién la escribe:** `ServicioSincronizacionIntelisis.leerPedidosNoCopiados`. Es una sola consulta agrupada; se
  suma a cada renglón en `leerPartidasContrato`. Llave bolsa + artículo en mayúsculas y sin espacios, igual en los dos
  lados.
- **Quién la lee:** `ServicioPartidasContrato`:
  - `bolsas()`: suma estas columnas a pedido y recibido, y las devuelve aparte como `importePedidoOtros` e
    `importeRecibidoOtros`. El detalle de Contratos avisa debajo de las bolsas cuánto viene de ahí.
  - `partidas()`: las suma a pedido, recibido y % consumido de cada renglón.
- **No cambia:** `v_consumo_contrato_partida`, Consumo de contratos, Proveedores, sanciones y las tablas de Almacén.
  Ninguno lee estas columnas, y los pedidos de otros almacenes siguen fuera de `intelisis_pedido`.

### Por qué no se copiaron esos pedidos a `intelisis_pedido`

Era la opción que se había anotado en V90. Habría pedido una columna `almacen` en `intelisis_pedido` y un filtro en cada
lector de SICOMED (Almacén, Proveedores, sanciones). Con dos columnas en la bolsa, ningún lector existente cambia.
**Límite:** esos pedidos no aparecen en «Pedidos del contrato» ni en sus medicinas; solo en los totales.

### Validación

| Qué | Antes | Después |
|---|---|---|
| Bolsas por contrato (importes de pedido y recibido) | 73 contratos distintos de SIGEPA | 509 de 509 iguales |
| Partidas de contrato (pedido, recibido, %) | 131 renglones 060 distintos | Iguales; solo quedan las claves con tabulador |
| Consumo por periodo, por contrato, filtros, pedidos de medicinas | Iguales | Iguales |

- 132 de 2,152 renglones de bolsa tienen pedidos no copiados, y todos son claves 060. Ninguna medicina cambió.
- Ejemplo: `IB-HRAEO-AD-PB-C-038-2026`, Contrato Abierto 3695. Su pedido y su recibido, $5,775.00, vienen completos de
  pedidos de otro almacén.
- **Tiempo de la sincronización** con `intelisis_prueba`: de 3–4 s a unos 6.5 s.
  - Una primera versión con subconsultas por renglón de bolsa tardaba casi un minuto.
  - La consulta agrupada tarda alrededor de 0.15 s con caché, y unos 20 s la primera vez en frío.

---

## V90: Contratos, consumo y condiciones de sanción (23/12/2026)

- **Módulo:** Contratos, con sus tres pantallas: Partidas de contrato, Contratos y Consumo de contratos. Por ahora
  solo para el rol Supervisión (`/api/supervision/contratos`); después se repartirán entre las áreas.
- **Rama:** `feature/proveedores-sigepa`, la misma de V89.
- **Estado:** solo local. Sin commit y sin aplicar en producción.
- **Archivo:** `backend/src/main/resources/db/migration/V90__contratos_consumo_y_condiciones_sancion.sql`
- **Primeras vistas en la base de SICOMED:** hasta V89 no había ninguna.

### Tabla ampliada

**`intelisis_contrato_partida`** (V89): se le agregan 2 columnas, las dos nulas.

| Columna | Tipo | Origen en Intelisis | Para qué |
|---|---|---|---|
| `descripcion` | VARCHAR(500) | `Art.Descripcion1` | Descripción de la partida en las tres pantallas |
| `cucop` | VARCHAR(20) | `Art.CveCucop` | Clave CUCOP y su filtro |

- **Llave primaria:** no cambia (`PK_intelisis_contrato_partida (compra_id, renglon)`).
- **Llaves foráneas:** ninguna.
- **`unidad`:** la columna ya existía. Ahora, si el renglón de la bolsa no trae unidad, se usa la del artículo
  (`Art.Unidad`), igual que en SIGEPA.
- **Por qué no se amplió `intelisis_articulo`:** guarda la clave «limpia» (`limpiarArticulo`), mientras que las bolsas
  la guardan como viene de Intelisis, y además solo trae las claves 010/040. Ampliarla no habría cubierto 111 de las
  686 claves con contrato, y la usan pantallas de SICOMED.

### Vistas nuevas

**`v_pedido_partida_recibido`**: lo recibido de cada renglón de pedido.

- **Equivale en SIGEPA a** `v_pedido_renglon_recibido`.
- **Columnas:** `compra_id`, `renglon`, `recibido` y `ultima_recepcion`.
- **Cálculo:** entradas concluidas (`intelisis_entrada_pedido`) del mismo pedido y la misma clave.

**`v_consumo_contrato_partida`**: lo pedido y lo recibido de cada renglón de bolsa.

- **Equivale en SIGEPA a** `v_consumo_periodo_medicamento`.
- **Columnas:** `compra_id`, `renglon`, `clave`, `pedido` y `recibido`.
- **Pedido:** cantidad menos lo cancelado, de los pedidos que no están cancelados ni sin afectar.
- **Recibido:** solo las entradas concluidas.

### Tabla nueva

**`contrato_condicion_sancion`**: días máximos y % de pena por contrato. Es dato del hospital, no copia de Intelisis, y
la sincronización no la toca.

- **Llave primaria:** `PK_contrato_condicion_sancion (id)`, `BIGINT IDENTITY`.
- **Llaves foráneas:**
  - `FK_ccs_registrado_por (registrado_por) → usuario(id)`
  - `FK_ccs_baja_por (baja_por) → usuario(id)`
- **Índice único filtrado:** `UX_contrato_condicion_sancion_vigente (empresa, proveedor, contrato) WHERE baja_en IS NULL`.
  Garantiza una sola fila vigente por contrato.
- **Restricciones:**
  - `CK_ccs_dias`: `dias_maximos` es nulo o va de 1 a 30.
  - `CK_ccs_pena`: `pena_porcentaje` es nulo, o mayor que 0 y hasta 100.
  - `DF_ccs_registrado_en`: `SYSDATETIME()`.
- **Columnas:** `empresa`, `proveedor`, `contrato` (`NoContratoInterno`), `dias_maximos`, `pena_porcentaje`, `motivo`,
  `registrado_por`, `registrado_en`, `baja_en` y `baja_por`. Un valor nulo significa que se usa el predeterminado de
  `sancion_parametro`.
- **Por qué no tiene llave foránea al contrato:** el contrato se identifica por empresa + proveedor + número. En SIGEPA
  apuntaba a `contrato.id`, pero en SICOMED `intelisis_contrato` se borra y se vuelve a llenar en cada sincronización,
  así que no hay un id estable.
- **Historial:** cada cambio da de baja la fila vigente (`baja_en`, `baja_por`) e inserta otra. Nunca se borra.
- **Quién la escribe:** Supervisión, con `PUT /api/supervision/contratos/condiciones-sancion`. Los puestos auxiliares
  solo consultan (`JwtAuthenticationFilter`). En SIGEPA se usaba la clave de administrador; aquí basta el inicio de
  sesión.
- **Quién la lee:**
  - La pantalla Contratos.
  - El cálculo de sanciones de Proveedores (`ServicioProveedores` → `ServicioCondicionesSancion.vigentes()`), que ya no
    usa siempre los valores por omisión.
- **Equivale en SIGEPA a** `contrato_condicion_sancion` (V13 y V14).

### Validación contra SIGEPA

Mismos datos: SIGEPA en modo sin red, en el puerto 8081 con `HRAEO_DEMO`; SICOMED con `intelisis_prueba`, que es una
copia de `HRAEO_DEMO`. Se compararon las bolsas de 2023 en adelante con `comparar_contratos.py`, un script que no se
versiona.

| Qué | Resultado |
|---|---|
| Consumo por periodo | 746 de 746 periodos iguales en importes, %, avisos y última recepción |
| Medicinas de cada periodo | Iguales, salvo las claves con tabulador (ver abajo) |
| Orden por omisión de los periodos | Igual |
| Consumo por contrato | 434 de 434 contratos iguales |
| Filtros (ejercicio, tipo, rango de consumo, búsqueda) | Mismo resultado en las dos vistas |
| Pedidos de cada medicina | Iguales (muestra de 40) |
| Partidas de contrato | 2,130 en los dos sistemas |

**Diferencias que se aceptaron:**

- SICOMED quita los tabuladores que Intelisis deja al final de algunas claves (por ejemplo `010.000.5637.00\t`). SIGEPA
  los conserva, pero es la misma medicina.
- SIGEPA trae contratos desde 2020; SICOMED solo desde el ejercicio anterior, como se decidió.

**Diferencia pendiente de decidir** (resuelta en V91): el consumo de las partidas de almacén (claves 060) da 0 en SICOMED.

- **Causa:** esos pedidos son del almacén 25401, y SICOMED solo copia los pedidos del almacén principal (25301).
- **Pantallas:** no muestran esas partidas, porque SIGEPA tampoco las muestra (claves 060 y CUCOP 2540).
- **Efecto visible:** en el detalle de Contratos, los totales de pedido y recibido de las bolsas que mezclan medicinas y
  material salen más bajos (73 de 509 contratos).
- **Para igualarlo:** habría que copiar también los pedidos de otros almacenes. Eso pide una columna `almacen` en
  `intelisis_pedido` para que la copia de Almacén (`actualizarPedidosHaero`) siga tomando solo los del principal.
  Se probó copiar solo los renglones aplicados a bolsas y no agregó nada, así que se revirtió.

**Lado de Almacén:** `pedido` (835) y `pedido_detalle` (1,540) se compararon antes y después de la sincronización y
salieron sin diferencias. Proveedores respondió idéntico byte por byte (no hay condiciones capturadas todavía).

**Prueba de punta a punta de las condiciones** (contrato `IB-HRAEO-AD-B-C-107-2025`, NBR / PR-0001935, 4 pedidos con
sanción). Se probó con el usuario supervision-abel:

| Cambio | Resultado en Proveedores |
|---|---|
| Ninguno (predeterminado: 4 días, 2.5%) | Total general 9,428,061.36. Pedido 8419: 758,600.00 |
| Pena al 5% | Las 4 penas del contrato se duplican (8419: 1,517,200.00). Total 10,818,986.57 |
| 2 días y 5% | Los días se topan en 2 (8419: 758,600.00) |
| Mismos valores otra vez | Rechazado: «No hay cambios» |
| Regreso al predeterminado | Total otra vez 9,428,061.36 |

- La primera prueba sacó un error: con días en NULL, el contrato tomaba 0 días y sus pedidos perdían la sanción.
  `vigentes()` leía `wasNull()` después de otra columna. Ya se corrigió.
- Igual que en SIGEPA, volver al predeterminado solo da de baja la fila vigente. El motivo de ese regreso no se guarda.
- Las filas de prueba se borraron de la base local.

---

## V89: Proveedores, contratos y sanciones (23/12/2026)

- **Módulo:** Proveedores, solo para el rol Supervisión (`/api/supervision/proveedores`).
- **Rama:** `feature/proveedores-sigepa`, creada desde `updates`.
- **Estado:** solo local. Sin commit y sin aplicar en producción.
- **Archivo:** `backend/src/main/resources/db/migration/V89__proveedores_contratos_y_sanciones.sql`
- **Validación:** se comparó contra SIGEPA en modo sin red, con los mismos datos.
  - Sanciones: iguales al centavo (490 pedidos, $9,428,061.36).
  - Contratos: los 739 periodos iguales.
  - Lado de Almacén: `pedido` y `pedido_detalle` de SICOMED sin ninguna diferencia.

### Tablas ampliadas

**`intelisis_pedido`** (V18): se le agregan 4 columnas, todas nulas.

| Columna | Tipo | Origen en Intelisis | Para qué |
|---|---|---|---|
| `empresa` | VARCHAR(5) | `Compra.Empresa` | Ligar pedidos con bolsas y entradas de la misma empresa |
| `fecha_requerida` | DATE | `Compra.FechaRequerida` | Fecha límite de la sanción = requerida + 15 días naturales |
| `fecha_conclusion` | DATE | `Compra.FechaConclusion` | Un pedido concluido y completo deja de sancionarse ese día |
| `no_procedimiento` | VARCHAR(50) | `Compra.NoProcedimiento` | Mostrar el procedimiento |

- **Llave primaria:** no cambia (`PK_intelisis_pedido` sobre `compra_id`).
- **Llaves foráneas:** ninguna.
- **Ventana:** la sincronización ahora la llena **desde el 1 de enero del ejercicio anterior** (antes, solo los
  últimos 400 días). Así el consumo de los contratos de ese ejercicio queda completo.
- **Sin cambio para Almacén:** su copia a `pedido`/`pedido_detalle` (`actualizarPedidosHaero`) sigue tomando solo los
  400 días de siempre.

**`intelisis_pedido_partida`** (V18, V71): se **reconstruye** (`DROP TABLE` + `CREATE TABLE`).

- **Por qué:** antes guardaba una fila por clave y solo conservaba una orden de suministro por clave. Ahora guarda una
  fila por renglón de Intelisis. Se puede borrar sin perder nada porque la sincronización la vuelve a llenar completa.
- **Llave primaria:** antes `PK_intelisis_pedido_partida (compra_id, clave)`; ahora
  `PK_intelisis_pedido_partida (compra_id, renglon)`.
- **Columnas nuevas:**

  | Columna | Tipo | Origen en Intelisis |
  |---|---|---|
  | `renglon` | DECIMAL(19,4) | `CompraD.Renglon` |
  | `partida` | VARCHAR(20) | `Art.ObjetoGasto`; `'25301'` = medicinas |
  | `unidad` | VARCHAR(50) | `CompraD.Unidad` |
  | `costo` | DECIMAL(19,4) | `CompraD.Costo`, precio unitario sin IVA |
  | `contrato_compra_id` | INT | `CompraD.Aplica`/`AplicaID` resuelto al `Compra.ID` de la bolsa |

- **Columnas que siguen:** `clave`, `cucop`, `cantidad`, `pendiente`, `cancelada` y `orden_suministro`. Ahora valen
  por renglón.
- **Índices nuevos:** `IX_intelisis_pedido_partida_clave (compra_id, clave)` e
  `IX_intelisis_pedido_partida_contrato (contrato_compra_id)`.
- **Llaves foráneas:** ninguna. `contrato_compra_id` apunta a `intelisis_contrato.compra_id`, pero sin restricción,
  igual que el resto de las copias de Intelisis.
- **Qué renglones entran:** los de clave `010/040.000.*` (el criterio de siempre) **o** de partida 25301 (el criterio
  de SIGEPA).
- **Código adaptado:**
  - `actualizarPedidosHaero` ahora suma los renglones por clave en `#par_clave`, así que el resultado es el mismo de
    antes.
  - `ServicioTrazabilidad` (búsqueda por orden de suministro) no cambió; ahora encuentra todas las órdenes de una clave.

### Tablas nuevas

**`intelisis_contrato`**: una fila por bolsa de contrato (Contrato Abierto, Plurianual, Ampliacion Contrato o Contrato).

- **Llave primaria:** `PK_intelisis_contrato (compra_id)`.
- **Índice:** `IX_intelisis_contrato_proveedor (proveedor)`.
- **Llaves foráneas:** ninguna.
- **Columnas:** `empresa`, `mov`, `mov_id`, `proveedor`, `contrato` (`NoContratoInterno`), `contrato_id`
  (`Compra.ContratoID`), `no_procedimiento`, `ejercicio`, `estatus`, `fecha_emision` y `vigente_a`.
- **Qué bolsas entran:** las del ejercicio anterior en adelante, las emitidas en la ventana, o las que consume algún
  pedido copiado.

**`intelisis_contrato_partida`**: los renglones de cada bolsa, con su mínimo, máximo y costo.

- **Llave primaria:** `PK_intelisis_contrato_partida (compra_id, renglon)`.
- **Llaves foráneas:** ninguna. `compra_id` apunta a `intelisis_contrato`.
- **Columnas:** `clave`, `partida`, `unidad`, `minimo` (`CantidadMin2`), `maximo` (`CantidadMax2`) y `costo`.
- **Qué renglones entran:** los de farmacia o almacén, con el mismo criterio que la pantalla de Contratos de SIGEPA.

**`intelisis_entrada_pedido`**: renglones de entradas CONCLUIDAS de cualquier movimiento (Ent. Compra Farmacia,
Compra Farm Pasivo, Gasto...) aplicados a un Pedido Proveedor. Es lo recibido de cada pedido.

- **Llave primaria:** `PK_intelisis_entrada_pedido (compra_id, renglon_id)`.
- **Índice:** `IX_intelisis_entrada_pedido_pedido (pedido_compra_id, clave)`.
- **Llaves foráneas:** ninguna. `pedido_compra_id` apunta a `intelisis_pedido.compra_id`.
- **Columnas:** `empresa`, `mov`, `mov_id`, `fecha_emision`, `clave`, `cantidad` y `costo`.
- **Por qué no se amplió `intelisis_recepcion`:** esa tabla solo guarda lo que recibe Farmacia, con sus lotes. Si se
  le agregaran los otros movimientos, cambiarían las pantallas de Almacén que la leen.

**`sancion_parametro`**: los parámetros del cálculo de sanciones. No es copia de Intelisis.

- **Llave primaria:** `PK_sancion_parametro (clave)`.
- **Columnas:** `clave`, `valor` y `descripcion`.
- **Valores iniciales:**

  | Clave | Valor |
  |---|---|
  | `sanciones.desde` | `2026-01-01` |
  | `sanciones.pena_porcentaje` | `2.5` |
  | `sanciones.deduccion_porcentaje` | `10` |
  | `sanciones.dias_maximos` | `4` |

- **Equivale en SIGEPA a** las claves `sanciones.*` de su tabla `parametro`.

**`dia_inhabil`**: días festivos de 2026 y 2027 (18), copiados de SIGEPA.

- **Llave primaria:** `PK_dia_inhabil (fecha)`.
- **Columnas:** `fecha` y `descripcion`.
- **Uso:** Proveedores todavía no la usa (el atraso corre en días naturales). Queda lista para el módulo de Seguimiento
  de sanciones, que marca qué días fueron hábiles.

### Sin cambios

- **Vistas:** no se crearon ni se modificaron.
- **Llaves foráneas:** no se agregó ninguna.
- **Tablas propias de SICOMED** (`pedido`, `pedido_detalle`, `medicamento`...): no se modificó ninguna.

### Pendiente para módulos siguientes

Las tablas de SIGEPA que guardan decisiones del personal todavía no existen en SICOMED. Mientras no existan, el
cálculo usa los valores por omisión. Son estas, y se crearán cuando se integre su módulo:

- ~~`contrato_condicion_sancion`: días máximos y % de pena por contrato.~~ Ya existe desde V90.
- `decision_orden_suministro`: cancelar o seguir esperando una orden.
- `sancion_expediente`: los oficios.
