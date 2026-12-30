# Bitácora de la fusión de bases: SIGEPA → SICOMED

Registro de cada cambio de esquema que hace la integración de SIGEPA en la base de SICOMED (`farmacia`): tablas
ampliadas, tablas nuevas, vistas, llaves primarias, llaves foráneas e índices. Una entrada por migración, la más reciente
arriba. Sirve para revisar con el equipo de SICOMED qué se tocó de su base y por qué.

Reglas de la fusión:

- Antes de crear una tabla se revisa si SICOMED ya tiene esos datos. Si los tiene, se **amplía** su tabla en lugar de
  duplicarla (decisión del 23/12/2026).
- Todo cambio va en una migración de Flyway nueva (`backend/src/main/resources/db/migration/V<n>__...sql`). Nunca se
  edita una migración ya aplicada en el servidor.
- El número de la migración nueva es el siguiente libre **después de la última de la rama `updates` de SICOMED**, que
  sigue creciendo. Antes de crear una, traer `updates` y revisar su carpeta de migraciones (ver «Renumeración» abajo).
- El SQL debe correr en SQL Server 2012, que es el de producción: no se puede usar `STRING_AGG`, `TRIM`,
  `DROP ... IF EXISTS` ni `CREATE OR ALTER`.
- Las tablas `intelisis_*` son copias de solo lectura que llena la sincronización. No llevan entidad JPA.

Formato de cada entrada: migración y fecha, módulo, rama, estado, y por cada objeto qué cambió, con su llave primaria,
sus llaves foráneas, sus índices y quién lo lee o lo escribe.

También se anotan, como entradas **sin migración**, los cambios al código central de SICOMED (seguridad, permisos,
componentes compartidos) que hace la fusión aunque no toquen la base, para revisarlos con su equipo.

---

## Sin migración: se quita el ocultamiento de los módulos de SICOMED (30/12/2026)

- **Módulo:** frontend completo (menú lateral y rutas de todas las áreas).
- **Rama:** `feature/proveedores-sigepa`. **Estado:** en el commit `cc37754`, subido al repositorio de respaldo (`AbelSantJim/fusion-respaldo`) el 30/12/2026.
- **Base:** sin cambios.
- **Por qué:** decisión del 30/12/2026. El despliegue del 8091 también debe mostrar los módulos del equipo de SICOMED,
  no solo los de SIGEPA. Deshace lo de «Sin migración: compilación de solo SIGEPA, que oculta los módulos de SICOMED»
  (29/12/2026).
- **Qué se quitó:**
  - `shared/modulos-visibles.ts` (`RUTAS_SIGEPA`, `rutaVisible`, `inicioSigepa` y `moduloVisibleGuard`);
  - `moduloVisibleGuard` de las secciones de `app.routes.ts`;
  - el filtro de solo SIGEPA de `Sidebar.visible()`.
- **Qué se queda:**
  - `Sidebar.visible()` con `oculto` (de SICOMED) y `puestos` (la segregación de Contabilidad del 28/12/2026);
  - la sección `contabilidad` de `app.routes.ts` y su guarda por puesto; Supervisión conserva su `puestoGuard`;
  - `npm run build:sigepa`. La bandera de `shared/despliegue.ts` se renombró `SOLO_SIGEPA` → `API_POR_NGINX` y ya solo
    decide la dirección del backend: en esa compilación el frontend siempre llama a `/api`. En el servidor,
    `localhost:8080` es el backend de producción de SICOMED.
- **Avisar al equipo de SICOMED:** su menú lateral y `app.routes.ts` vuelven a ser como en `updates`, salvo la sección
  `contabilidad` y el filtro por puesto.
- **Cómo se comprobó:**
  - `ng build` y `ng build --configuration sigepa` sin errores;
  - `app.routes.ts`, `sidebar.ts` y `sidebar.html` comparados con `upstream/updates`: solo difieren en la sección
    `contabilidad` y en `visible()` con `puestos`;
  - en la compilación `sigepa`, la dirección del backend queda fija en `/api` (`PD&&!!0?"http://localhost:8080/api":"/api"`).

---

## Renumeración: V96–V106 pasan a ser V97–V107 (30/12/2026)

- **Motivo:** el 29/12/2026 el equipo de SICOMED agregó en `updates` su
  `V96__respuesta_conteo_responsable.sql` (commit `91ac7b9`), con el mismo número que nuestra V96. Dos migraciones
  con el mismo número impiden que Flyway arranque.
- **Rama:** `feature/proveedores-sigepa`. **Estado:** en los commits `a5afd56` y `f5893b0`, subido al repositorio de respaldo (`AbelSantJim/fusion-respaldo`) el 30/12/2026. Sin aplicar en producción.
- **Qué se hizo:**
  - se renumeraron las nuestras sin cambiar lo que hacen (commit `a5afd56`); también las menciones en el código, en
    los comentarios de las migraciones y en esta bitácora. Los títulos de abajo ya llevan el número nuevo;
  - después se unió `updates` (sus commits `33717a0`, `dfa251f` y `91ac7b9`).

  | Antes | Ahora | Contenido |
  |---|---|---|
  | V96 | V97 | Proveedores, contratos y sanciones |
  | V97 | V98 | Contratos, consumo y condiciones de sanción |
  | V98 | V99 | Pedidos de otros almacenes en las bolsas |
  | V99 | V100 | Pedidos con lotes y garantías |
  | V100 | V101 | Seguimiento de sanciones |
  | V101 | V102 | Rescisión de contratos |
  | V102 | V103 | Proveedores, contratos y pedidos propios |
  | V103 | V104 | Notificaciones por correo |
  | V104 | V105 | Prórroga, oficio de deductiva y Recursos Financieros |
  | V105 | V106 | Documentos en Word de la rescisión |
  | V106 | V107 | Deductiva con prórroga y prórroga excedida |

- **Su V96:** crea la tabla `conteo_responsable_respuesta` (PK `id`, FK `usuario_id` → `usuario`, índice
  `IX_conteo_respuesta_usuario`). No toca ninguna tabla nuestra.
- **Conflictos al unir `updates`:** dos, los dos en el frontend, y se conservó lo de los dos equipos:
  - `app.routes.ts`: Supervisión lleva su guarda nueva por puesto (`puestoGuard`) y la nuestra de módulos visibles
    (`moduloVisibleGuard`);
  - `sidebar.html`: el menú muestra sus subtítulos (opciones sin ruta) y sigue usando nuestro filtro `visible()`, que
    ya incluía su `oculto`.
- **Instalaciones:**
  - El paquete del 8091 (`paquete-sigepa-8091`) se hizo con la numeración vieja (V96–V105) y hay que rehacerlo antes
    de instalarlo.
  - En una base vacía no hace falta nada especial: corren V1…V96 de SICOMED y luego V97–V107.
  - Producción (8090) no tiene ninguna de las nuestras.
- **Base local:**
  - Se renumeraron las 11 filas de `flyway_schema_history` (versión, script y checksum). El checksum se calculó igual
    que Flyway y se comprobó contra los guardados antes de cambiarlos.
  - Su V96 se aplicó una sola vez con `SPRING_FLYWAY_OUT_OF_ORDER=true` (variable de entorno, no queda en el
    repositorio).
- **Cómo se comprobó:**
  - El backend compila, y el frontend compila en las dos versiones (normal y `build:sigepa`).
  - Base vacía de prueba (`Modern_Spanish_CI_AS`, compatibilidad 110 = SQL Server 2012):
    - corrieron las 107 migraciones en orden y la aplicación arrancó;
    - el esquema quedó igual al de la base local (1,918 elementos entre columnas, objetos, llaves, índices y
      vistas). La única
      diferencia es un comentario dentro de `v_pedido_partida_recibido`: la base local guarda los números de antes
      del 28/12;
    - la base de prueba se borró.
  - Base local, arrancando sin `OUT_OF_ORDER`: Flyway valida las 107 filas sin pedir nada.
    `v_falta_orden_suministro` sigue en 931 faltas y Seguimiento de sanciones responde (928 pendientes, 346
    órdenes por decidir).

---

## V107: deductiva también con prórroga, pena solo de lo que llegó tarde y prórroga excedida (30/12/2026)

- **Migración:** `V106__deductiva_con_prorroga_y_prorroga_excedida.sql`. Sigue a V106.
- **Numeración:** esta migración se creó como V106 y pasó a ser V107 el 30/12/2026, porque `updates` agregó su
  propia V96 (ver «Renumeración: V96–V106 pasan a ser V97–V107» arriba).
- **Módulo:** Seguimiento de sanciones (SIGEPA), con efecto en Pedidos, Proveedores y Rescisión de contratos.
- **Rama:** `feature/proveedores-sigepa`. **Estado:** en el commit `70062a3`, subido al repositorio de respaldo (`AbelSantJim/fusion-respaldo`) el 30/12/2026.
- **Por qué:** reglas que el usuario confirmó el 30/12/2026:
  1. **Pena convencional = atraso**, solo de lo que llegó tarde. Lo que nunca llega no lleva pena.
  2. **Deductiva = lo que no llegó**, el 10%. Se cobra de toda orden que Farmacia decide, **se cancele o se le dé
     prórroga**, sobre lo que faltaba el día de la decisión. Sirve para presionar al proveedor.
     - Tarde y en parte: pena de lo que llegó tarde y deductiva de lo que no llegó.
     - No llegó nada: solo deductiva.
  3. **Prórroga:** se proponen 45 días; la fecha final la elige el personal. Lo que llega en la prórroga lleva pena.
  4. **Si la prórroga se acaba** sin que la orden llegue completa, la orden se cancela con la categoría nueva
     **«Excedió la prórroga de tiempo adicional»**. Antes volvía a «¿Cancelar o esperar?».
  - «Llegó mal» (producto defectuoso o equivocado) se dejó fuera, por decisión del usuario.
- **Tablas nuevas:** ninguna. Se amplía `decision_orden_suministro` y se rehace la vista `v_falta_orden_suministro`.

### `decision_orden_suministro` (ampliada)

- **Columna nueva `tipo_cancelacion VARCHAR(20) NULL`:** con `CANCELAR`, quién la canceló:
  - `FARMACIA`: la decidió Farmacia;
  - `EXCEDIO_PRORROGA`: se acabó la prórroga sin que llegara completa (la registra la plataforma).
  - Con `SANCIONAR` va en `NULL`.
  - Datos existentes: las `CANCELAR` anteriores quedan como `FARMACIA`.
- **Restricción nueva:** `CK_dos_tipo_cancelacion`:
  `(decision = 'CANCELAR' AND tipo_cancelacion IN ('FARMACIA', 'EXCEDIO_PRORROGA')) OR (decision = 'SANCIONAR' AND tipo_cancelacion IS NULL)`.
- **Columna nueva `fecha_primera_decision DATE NOT NULL`:** el día en que se decidió la orden por primera vez. Cada
  decisión nueva de la misma orden (cambio de fecha, cancelación desde la prórroga o cancelación por exceder la
  prórroga) lo **hereda** de la anterior. La deductiva sale de lo que faltaba ese día, aunque después se cambie la
  decisión.
  - Datos existentes: el `MIN(fecha_decision)` de las decisiones de esa orden registradas hasta ella.
- **`registrado_por` admite `NULL`:** la cancelación por exceder la prórroga la registra la plataforma, sin usuario.
  - Para cambiar la nulabilidad se borró y se volvió a crear `FK_dos_registrado_por → usuario.id`, con el mismo nombre
    y la misma columna.
  - `baja_por` ya admitía `NULL`; con `NULL` y `baja_en` lleno, la baja la hizo la plataforma.
- **`expediente_id` (sin cambio de esquema; cambia qué guarda):** ahora también lo llevan las decisiones `SANCIONAR`,
  porque su deductiva sale el día de la decisión.
  - Al cambiar la fecha o cancelar desde la prórroga, la decisión nueva **hereda** `expediente_id` de la anterior, para
    que la deductiva no se cobre dos veces.
  - `ligarDeductivas` liga toda decisión vigente sin oficio, no solo las `CANCELAR`.
- **`esperar_hasta` (sin cambio de esquema):** en la cancelación `EXCEDIO_PRORROGA` guarda el último día de la
  prórroga. `CK_dos_esperar` lo permite, porque solo exige la fecha en `SANCIONAR`.
- **Datos existentes:** las esperas anteriores a V105 tenían `esperar_hasta = fecha_decision`, o sea, sin prórroga real.
  Se dan de baja (`baja_en`) para que Farmacia las vuelva a decidir. Con la regla nueva se habrían cancelado solas.
- **Sin cambios:**
  - llave primaria (`id`);
  - llaves foráneas `expediente_id → sancion_expediente.id` y `baja_por → usuario.id`;
  - índice único filtrado `UQ_dos_orden_activa` (una decisión vigente por pedido y orden);
  - `CK_dos_decision`, `CK_dos_dias` y `CK_dos_esperar`.
- **Índices nuevos:** ninguno. La tabla tiene una fila por orden decidida.

### `v_falta_orden_suministro` (vista rehecha con `ALTER VIEW`)

- Faltas por orden de suministro que usa Rescisión de contratos. Mismas columnas que en V103.
- Cambios:
  - en toda orden **decidida** (cancelada o con prórroga) cuenta lo que se pidió, aunque el ERP cancele después
    cantidades. Antes, solo en las canceladas;
  - `cancelada` sigue siendo 1 solo con `CANCELAR` (incluye `EXCEDIO_PRORROGA`);
  - de una orden **cerrada** solo cuentan las entradas hasta el cierre: el día de la cancelación, o el último día de la
    prórroga si se acabó;
  - un pedido `CANCELADO` en el ERP sigue contando si Farmacia decidió alguna de sus órdenes. Antes, solo si canceló
    alguna.

### Sin cambios en otras tablas

- `sancion_expediente`, `sancion_expediente_clave` y `sancion_evento` guardan lo mismo. Lo que cambia es qué monto
  calcula la plataforma al emitir cada oficio:
  - **Oficio de pena (`ATRASO`):** solo lo que llegó tarde. Ya no lleva renglones «SIN ENTREGA» en el Word. Sale
    cuando la orden se **cierra**: llegó completa, se canceló o se acabó la prórroga. Mientras tiene prórroga se
    espera, porque lo que llegue en ella también lleva pena. Si nada llegó tarde, no hay oficio de pena.
  - **Oficio de deductiva (`DEDUCTIVA`):** uno por pedido, con las órdenes **decididas** (canceladas o con prórroga)
    que todavía no salen en otro. La base es (pedido − recibido hasta la primera decisión) × costo.
- `sancion_parametro`: sin cambios. Los 45 días sugeridos son una constante de la pantalla, no un parámetro.

### De dónde salen los datos y quién los usa

- **Origen:**
  - Lo recibido sale de `intelisis_entrada_pedido.cantidad` y `fecha_emision` (entradas de compra del ERP). La fecha
    decide si llegó tarde y si llegó antes del cierre.
  - Lo pedido y el costo salen de `v_pedido_partida.cantidad` y `costo`.
  - `esperar_hasta` lo captura Farmacia. La pantalla propone hoy + 45 días y tiene atajos de +15, +30 y +45.
- **Escritura:**
  - Farmacia, con `SeguimientoRepository.insertarDecision` y `darDeBajaEspera`. La decisión nueva hereda
    `fecha_primera_decision` y `expediente_id`.
  - **Tarea nueva `CancelacionProrrogas`:** corre al arrancar y cada hora, en el minuto 5 (propiedad
    `sanciones.prorrogas.cron`). Da de baja la espera y registra `CANCELAR` / `EXCEDIO_PRORROGA` con:
    - `fecha_decision` = día siguiente al fin de la prórroga;
    - `esperar_hasta` = último día de la prórroga;
    - `registrado_por` = `NULL`;
    - comentario «Excedió la prórroga de tiempo adicional (se esperaba hasta el …)».
  - **Margen antes de darla por excedida** (`ServicioSanciones.DIAS_MARGEN_PRORROGA` = 1 y `corteProrrogas`):
    - la orden no se da por excedida hasta que pasa un día después del último día de la prórroga y se lee Intelisis
      después: hace falta una fila `OK` en `intelisis_sincronizacion` que empiece terminado ese día;
    - así, si Almacén captura al día siguiente lo que llegó el último día, o una sincronización falla, la orden no
      queda marcada como excedida cuando sí llegó a tiempo;
    - en el día de margen la orden sigue «Con prórroga»: se puede ampliar o cancelar, y su oficio de pena no está
      listo. Lo que llega después del último día de la prórroga ya no cuenta, como antes;
    - sin ninguna sincronización correcta, ninguna prórroga se da por excedida.
  - Desde ese corte, y antes de que corra la tarea, `ServicioSanciones` ya trata la orden como cancelada.
- **Lectura:**
  - `ServicioSanciones`: une la decisión vigente de cualquier tipo (`JOIN_DECISION`, antes solo `CANCELAR`) y quita
    las entradas posteriores al cierre (`cierre()`);
  - `OficioRepository.renglones` (Word);
  - `SeguimientoRepository.decisiones` (historial: «Plataforma (automático)» cuando `registrado_por` es `NULL`);
  - `RescisionRepository` (`FALTAS_SANCIONADAS` acepta la deductiva ligada a una decisión `SANCIONAR`) y
    `DocumentosRescisionRepository`;
  - `BitacoraSigepa`: «Orden de suministro: excedió la prórroga de tiempo adicional (cancelada)»;
  - el correo de sanciones: ya no existe «venció la prórroga: ¿cancelar o esperar?».

### Código de SICOMED que se adaptó

- Solo código del módulo de SIGEPA. No se tocó nada central de SICOMED: la tarea nueva usa el `@EnableScheduling` que
  ya existía.
- **Backend:**
  - `CalculadoraSanciones`: la pena de cada día es de lo que faltaba al empezar el día **y llegó** ese día o después.
    La deducción es de lo que faltaba el día de la primera decisión; sin decisión, de lo que falta hoy (estimado).
  - `OrdenSancion`: `tipoCancelacion`, `excedioProrroga()` y `cerrada()`. `porDecidir()` ya no incluye las prórrogas
    vencidas. `ameritaOficioDePena()` pide pena > 0 y la orden cerrada.
  - `ServicioSanciones`, `SeguimientoService` (decidir, emitir oficio y `cancelarProrrogasExcedidas`),
    `OficioSancionService`, `CancelacionProrrogas` (nuevo).
- **Frontend (Seguimiento de sanciones):**
  - el modal de decisión propone 45 días al elegir «Esperar hasta…» y explica qué oficio sale;
  - se quitaron las marcas de «Prórroga vencida»;
  - la categoría «Excedió la prórroga de tiempo adicional» sale en los oficios por emitir y en el historial;
  - la deductiva se lee «Lo que no llegó», con cuántas órdenes están canceladas y cuántas con prórroga;
  - ayuda de las etapas con los caminos nuevos;
  - en Pedidos, el desglose por día dice «Valor que llegó tarde».

### Cómo se comprobó

- `./mvnw compile` sin errores; `ng build --configuration sigepa` sin errores.
- `./mvnw test` completo: 354 pruebas, 0 fallas. Las de unidad (sanciones, usuarios, seguridad) pasan. Los 40
  errores son de las pruebas de integración que levantan el contexto contra `localhost\sqlexpress` y no se conectan
  (el SQL Server Browser no responde en el puerto 1434). Es del entorno, no de este cambio.
- `CalculadoraSancionesTest`: 11/11, con casos nuevos:
  - si no llega nada, solo hay deductiva;
  - tarde y en parte: pena de lo que llegó tarde (37.50) y deductiva de lo que no llegó (50);
  - lo que llega en la prórroga lleva pena por todos los días y la deductiva no cambia;
  - sin decisión, la deducción se estima con lo que falta hoy.
- V107 se aplicó a la base local (`flyway_schema_history` en 106, número de entonces). Rellenó `tipo_cancelacion` y
  `fecha_primera_decision` de las 4 decisiones que había.
- Flujo por el API contra la base local (script de prueba, 0 fallas):
  - **No llegó nada y se cancela:** no hay oficio de pena; emitirlo responde 409 «No llegó nada con atraso». La
    deductiva está lista y es el 10% de todo (15,403.00).
  - **Tarde y en parte, y se cancela:**
    - oficio de pena listo (49.92), con solo las entradas tardías en el Word;
    - deductiva = 10% de lo que no llegó (164.67), igual al Word (1,646.70 de importe).
  - **No llegó nada y se da prórroga de 45 días:**
    - la deductiva está lista de inmediato (6,536.70) y se emite;
    - el oficio de pena espera (`EN_PRORROGA`, emitirlo responde 409);
    - al cambiar la fecha, la decisión nueva conserva `expediente_id` y `fecha_primera_decision`, y la deductiva no se
      repite.
  - **Se acaba la prórroga** (`esperar_hasta` movida a ayer, con una entrada de prueba hace 2 días y otra hoy):
    - la orden sale de «Con prórroga» y de «¿Cancelar o esperar?»;
    - su oficio de pena queda listo (`EXCEDIO_PRORROGA`) con la pena de lo que llegó en la prórroga por los 4 días
      (3,228.00). La entrada de hoy, posterior al cierre, no cuenta;
    - volver a esperarla responde 409.
  - **Al reiniciar el backend**, `CancelacionProrrogas` registró 1 cancelación:
    - `CANCELAR` / `EXCEDIO_PRORROGA`, `registrado_por` en `NULL`, `esperar_hasta` = ayer;
    - conserva el oficio de deductiva y la primera decisión;
    - el historial dice «Plataforma (automático)»;
    - el oficio de pena se emitió (3,228.00) y no salió otra deductiva.
  - `v_falta_orden_suministro` sigue dando 931 faltas, igual que antes.
  - Estas pruebas se hicieron antes de agregar el margen; con el margen, el fin de prórroga se probó aparte (abajo).
- **Margen de la prórroga** (script de prueba, 0 fallas; la última sincronización local correcta era del 23/12):
  - dos órdenes sin entrega con prórroga: X vencida ayer (día de margen) e Y vencida hace 5 días;
  - con la sincronización vieja, las dos siguen «Con prórroga» e Y todavía se puede ampliar;
  - con una sincronización `OK` de hoy (fila de prueba), Y queda excedida (ampliarla responde 409; no lleva oficio
    de pena porque no llegó nada) y X sigue «Con prórroga»;
  - al reiniciar, `CancelacionProrrogas` registró solo Y (`CANCELAR` / `EXCEDIO_PRORROGA`, `registrado_por` en
    `NULL`); X siguió esperada.
- Al terminar se borraron las decisiones, expedientes, eventos, claves, entradas de prueba y la sincronización de
  prueba. La base volvió a 2 expedientes y 4 decisiones.

---

## Sin migración: la sanción sin pagar queda como obligación pendiente (29/12/2026)

- **Módulo:** Seguimiento de sanciones (paso 6, Recursos Financieros), bandejas de Recursos Materiales y Recursos
  Financieros, evidencia del contrato en Rescisión de contratos y correo diario de Sanciones.
- **Rama:** `feature/proveedores-sigepa`. **Estado:** en el commit `cec4b56`, subido al repositorio de respaldo (`AbelSantJim/fusion-respaldo`) el 30/12/2026. En SIGEPA, commit `3492cde` (V21) de `feature/sanciones-prorroga-deductiva-rf`, subida a `AbelSantJim/HRAEO` el 30/12/2026.
- **Base:** sin cambios de esquema. No hay tablas, columnas, vistas, llaves ni índices nuevos. Lo que cambia es **qué
  significa** un valor que ya se guardaba: `sancion_expediente.etapa = 'NO_PAGADA'` (y `sancion_evento.etapa`) ya no es
  un expediente cerrado, sino una **obligación pendiente**. Los `CHECK` `CK_se_etapa` y `CK_sev_etapa` de V101 ya
  aceptan los 7 valores, así que no hace falta migración.
- **Decisión (29/12/2026):** cuando Recursos Financieros confirma que el proveedor no pagó, el expediente no se cierra:
  queda abierto como «Obligación pendiente» hasta que se registre el pago. Solo `PAGADA` cierra el expediente.

### Qué cambió

| Objeto | Antes | Ahora |
|---|---|---|
| `EtapaSancion.NO_PAGADA` | «No pagada», cierra el expediente | «Obligación pendiente», sigue abierto; método nuevo `cierra()` (solo `PAGADA`) |
| Avance `NO_PAGADA → PAGADA` | era una corrección del paso 6 | es el pago posterior: **no** se marca como corrección y limpia el motivo |
| Avance `PAGADA → NO_PAGADA` | corrección | sigue siendo corrección (mismo paso) |
| Bandeja de Recursos Financieros «En proceso» | solo `NOTIFICADA` | `NOTIFICADA` y `NO_PAGADA` (grupo «Obligación pendiente: registrar el pago cuando el proveedor pague») |
| «Concluidas» (Farmacia y RF) | `PAGADA` y `NO_PAGADA` | solo `PAGADA` |
| «En curso» / conteo de «En Recursos Materiales» | pasos 1 a 5 | pasos 1 a 5 y `NO_PAGADA` |
| Estancados | sin `PAGADA` ni `NO_PAGADA` | igual: la obligación pendiente no se marca como estancada todos los días |
| `SancionContrato.concluida` (evidencia del contrato) | `PAGADA` o `NO_PAGADA` | solo `PAGADA`; la insignia de `NO_PAGADA` sigue en rojo |
| Bitácora de movimientos (`BitacoraSigepa`) | «Sanción: no pagada» | «Sanción: obligación pendiente» |
| Correo diario de Sanciones | sin esa sección | sección «Obligaciones pendientes» (hasta 30, con el total); **por sí sola no manda el correo**, para no repetirlo a diario mientras el proveedor no pague |

### Quién lo lee o lo escribe

- **Escribe:** Recursos Financieros (`/api/supervision/recursos-financieros/expedientes/{id}/avances`) y Farmacia, que
  puede registrar el paso en su nombre (queda anotado).
- **Lee:** `SeguimientoRepository.pendientesPorEtapa` (ahora `etapa <> 'PAGADA'`), `listar` (en curso / concluidas),
  `RescisionRepository` (evidencia), `BitacoraSigepa`, `NotificacionService` (correo).

### Código adaptado

- Backend: `EtapaSancion`, `SeguimientoService` (`PENDIENTES_RF`, `CONCLUIDAS`, `EN_CURSO`, `avanzar`, `siguientes`),
  `SeguimientoRepository`, `RescisionRepository`, `SancionContrato`, `AvanceSancion`, `BitacoraSigepa`,
  `CorreoSanciones`, `NotificacionService`.
- Frontend: `seguimiento.models.ts`, `formulario-paso`, `estado-sancion`, `linea-pasos`, `pasos-sancion`,
  `seguimiento-sanciones`, `bandeja-rm` (nuevo `pasoPorConfirmar`: la obligación pendiente sigue en «Paso 6 de 6»),
  `expediente-rm`, `evidencia-contrato`.
- Nada de esto toca código de SICOMED fuera de los módulos de SIGEPA.

### Cómo se comprobó

- `mvnw compile`, `ng build` (development) y `npm run build:sigepa` sin errores.
- Prueba por la API con un expediente de prueba: Farmacia emite y envía, RM confirma 3–5, RF registra la obligación
  pendiente (sin motivo → 400), sigue en «En proceso» de RF y «En curso» de Farmacia, no está en concluidas ni en
  estancados, `porEtapa.NO_PAGADA = 1`; luego RF registra el pago (no cuenta como corrección, motivo en blanco) y pasa a
  concluidas; la corrección `PAGADA → NO_PAGADA` sigue marcada como corrección. 0 fallas.
- La vista previa del correo trae la sección y el renglón del resumen; la evidencia del contrato muestra
  `NO_PAGADA · Obligación pendiente · concluida = false`.
- Capturas de la bandeja y el expediente de RF y del listado de Farmacia.
- El expediente de prueba se borró y las identidades volvieron a su valor: `sancion_expediente` 2, `sancion_evento` 7,
  `sancion_expediente_clave` 2, `decision_orden_suministro` 4 filas, igual que antes.

---

## V106 — Documentos en Word de la rescisión y oficios sin membrete (29/12/2026)

- **Módulo:** Rescisión de contratos (SIGEPA) y Seguimiento de sanciones (oficios de pena y deductiva).
- **Rama:** `feature/proveedores-sigepa`. **Estado:** en el commit `a38d3ca`, subido al repositorio de respaldo (`AbelSantJim/fusion-respaldo`) el 30/12/2026.
- **Por qué:** Farmacia pidió generar desde la plataforma, **solo en Word** (para editarlos), los formatos que usa en la
  rescisión:
  - la **solicitud de rescisión** a Recursos Materiales (paso «Oficio de Farmacia»);
  - el **acta circunstanciada de hechos** (paso «Acta de Farmacia»);
  - el **oficio de entrega** a Recursos Materiales, que RM sella como acuse (paso «Enviado a RM»). Hay uno por rescisión.
- **Sin membrete:** el membrete cambia cada año. Todos los Word salen limpios, incluidos los oficios de pena y deductiva,
  y Farmacia pega el membrete vigente.

### `sancion_parametro` (V97): solo filas nuevas

- **Esquema:** sin cambios. No hay columnas, llaves ni índices nuevos. La llave primaria sigue siendo `clave`.
- **Filas nuevas:** 23, con los textos que la plataforma sugiere y Farmacia ajusta antes de descargar:
  - `rescision_solicitud.*`:
    - `asunto`;
    - `destinatario_nombre` y `destinatario_cargo`;
    - `descripcion_contrato`: lleva `{ejercicio}`, que se reemplaza por el ejercicio del contrato;
    - `correo_rm`: el correo de RM desde el que se envían las órdenes;
    - `firma1`–`firma4`.
  - `rescision_acta.*`:
    - `ciudad`, `instalaciones` y `domicilio`;
    - `hora_inicio` y `hora_fin`, en formato HH:mm;
    - `firma1`–`firma3`. La `firma1` preside: se nombra primero y firma al centro, abajo.
  - `rescision_entrega.*`:
    - `asunto`;
    - `destinatario_nombre` y `destinatario_cargo`;
    - `saludo`;
    - `firma1`;
    - `ccp`.
- **Formato de los valores:** las firmas van como `NOMBRE|renglón del cargo|…`. En los demás valores, `|` separa
  renglones.
- **Número de oficio y lugar:** se toman de `oficio.prefijo` y `oficio.lugar` (V101).

### De dónde salen los datos (solo lectura)

- **Órdenes:** las órdenes **sin recepción** con que se inició la rescisión, es decir, las faltas congeladas en
  `rescision_falta` (V102). Las que llegaron tarde no van (decisión del 29/12/2026).
- **Renglones:**
  - salen de `v_pedido_partida`;
  - en las órdenes que Farmacia canceló, la cantidad es la pedida;
  - lo recibido sale de `intelisis_entrada_pedido`, aplicado al primer renglón de la clave, igual que en
    `v_falta_orden_suministro`;
  - la fecha de envío de la orden es `v_pedido.fecha_emision` (Intelisis `Compra.FechaEmision`).
- **Procedimiento y vigencia:** de `v_contrato` (`no_procedimiento`, `ejercicio`, `fecha_emision`, `vigente_a`). Si
  falta el procedimiento, se toma el de `v_pedido`. Si el ERP no trae `vigente_a`, se propone la vigencia del ejercicio
  y se pide revisarla.
- **Correos del proveedor:** de `proveedor_contacto.correo` (V90, lo captura Transparencia). Si no hay, se usa el
  `intelisis_compra.proveedor_correo` más reciente.
- **Número de la solicitud:** sale del evento de «Oficio de Farmacia» (`rescision_evento.documento`). Lo usan la misma
  solicitud y el oficio de entrega.

### Código

- **Backend nuevo (lo escribe SIGEPA):**
  - `rescision/model`: `TipoDocumentoRescision`, `DocumentoRescision`, `FirmaDocumento` y `RenglonSolicitud`;
  - `rescision/repository/DocumentosRescisionRepository`;
  - `rescision/service`: `DocumentosRescisionService` y `GeneradorDocumentosRescision`.
- **Endpoints nuevos** en `RescisionController`, en la ruta de Farmacia ya protegida:
  - `GET /api/supervision/rescisiones/{id}/documentos/{SOLICITUD|ACTA|ENTREGA}` devuelve los datos sugeridos;
  - `POST` en la misma ruta devuelve el `.docx`. La tabla y las claves se vuelven a leer de la base y no viajan del
    navegador.
- **Oficios de pena y deductiva** (`GeneradorOficioWord`):
  - ya no apuntan al encabezado ni al pie;
  - de `plantillas/oficio-sancion.docx` se quitaron `header1.xml`, `footer1.xml` y la imagen del membrete. Se conservan
    los estilos y los márgenes, que dejan el espacio del membrete;
  - `empaquetar()` ahora es pública y la reutilizan los documentos de la rescisión.
- **Frontend:**
  - modal nuevo `supervision/rescisiones/documento-rescision`;
  - en el detalle de la rescisión, botones «Word: …» en los pasos 2, 3 y 4. Solo los ve Farmacia, y no aparecen si la
    rescisión está cancelada;
  - `errorDeBlob` de `oficio-word` ahora se exporta.
- **Código de SICOMED:** no se tocó.

### Cómo se comprobó

- **Arranque:** V106 se aplicó al arrancar el backend local, con 23 filas. Los acentos se guardaron bien (`UNICODE`
  = 205 en «Í»).
- **Prueba por el API** con una rescisión de prueba (contrato con 9 órdenes sin recepción), 0 fallas:
  - salen los tres documentos: la solicitud con 9 renglones, procedimiento y 4 firmas; el acta con 9 claves y 3
    firmas; el oficio de entrega;
  - se rechazan una hora inválida y un tipo inválido;
  - con el paso «Oficio de Farmacia» registrado, la solicitud y el oficio de entrega toman su número.
- **Revisión visual:** los Word se abrieron en Word y se revisaron como imagen:
  - texto legal igual al formato de Farmacia;
  - las firmas no se separan del cierre;
  - ningún documento trae membrete.
- **Oficio de pena:** se volvió a descargar. No trae `header`, `footer` ni imágenes, y la tabla y el texto no cambian.
- **Pantalla:** se probó en el navegador con `auxcon-abel` (botones, modales y descarga). La rescisión de prueba se
  borró al terminar.
- **Compilación:** `ng build` (development y sigepa) y `mvnw compile` sin errores.

---

## Sin migración: compilación de solo SIGEPA, que oculta los módulos de SICOMED (29/12/2026)

> El 30/12/2026 se quitó el ocultamiento: ver «Sin migración: se quita el ocultamiento de los módulos de SICOMED».

- **Módulo:** frontend completo (menú lateral y rutas de todas las áreas).
- **Rama:** `feature/proveedores-sigepa`. **Estado:** en el commit `a38d3ca`, subido al repositorio de respaldo (`AbelSantJim/fusion-respaldo`) el 30/12/2026.
- **Base:** sin cambios. No hay tablas, vistas, llaves ni índices nuevos.
- **Por qué:** desplegar esta versión en el puerto 8091 del servidor (base `sigepa`) mostrando solo los módulos de
  SIGEPA. Nada de SICOMED se borra: solo se oculta en esa compilación.
- **Avisar al equipo de SICOMED:** toca su menú lateral compartido, `app.routes.ts`, `api-config.ts` y `angular.json`.
  Con su compilación normal (`npm run build`) **nada cambia**.

### Qué hace

- `npm run build:sigepa` (configuración nueva `sigepa` de `angular.json`, igual a `production`) reemplaza
  `shared/despliegue.ts` (`SOLO_SIGEPA = false`) por `shared/despliegue.sigepa.ts` (`SOLO_SIGEPA = true`).
- Con `SOLO_SIGEPA` solo se ven las pantallas de `shared/modulos-visibles.ts` (`RUTAS_SIGEPA`):
  - `/contabilidad/...`: Proveedores, Contratos, Pedidos, Seguimiento de sanciones y Rescisión de contratos;
  - `/supervision/recursos-materiales`, `/supervision/recursos-financieros` y `/supervision/juridico`;
  - de Administración, lo indispensable: Usuarios, Bitácora (de usuarios) y Correos.
- **Menú:** `Sidebar.visible()` esconde las opciones que no llevan a esas pantallas y los grupos que se quedan vacíos.
- **Rutas:** `moduloVisibleGuard` (`canActivateChild` en las secciones almacen, farmacia, contabilidad, supervision y
  admin) manda una ruta oculta a la pantalla de inicio de quien entra: Contabilidad → Seguimiento de sanciones,
  Supervisión → Recursos Materiales, Administración → Usuarios. Un puesto sin módulos de SIGEPA va a «Sin acceso».
  Así también el Inicio de cada área, al que lleva el login, cae en una pantalla de SIGEPA.
- **`api-config.ts`:** en esa compilación el frontend siempre llama a `/api`. En el servidor, `localhost:8080` es el
  backend de producción de SICOMED; abrir la página en el propio servidor no debe llegar a él.
- El backend no cambia: sus rutas siguen protegidas por rol igual que antes.

### Cómo se comprobó

- `ng build --configuration sigepa` y `--configuration development` sin errores. Los avisos de tamaño de estilos son
  los mismos que ya daba la compilación de producción.
- Con `ng serve --configuration sigepa`, en el navegador:
  - Contabilidad (`auxcon-abel`): `/farmacia` lleva a `/contabilidad/seguimiento`; el menú solo tiene Proveedores,
    Contratos, Pedidos y Sanciones; `/farmacia/dispensacion/nueva` lleva a Seguimiento.
  - Supervisión: `/supervision` lleva a Recursos Materiales; el menú solo tiene Sanciones (RM, RF y Jurídico);
    `/supervision/alertas` lleva a Recursos Materiales.
  - Administración: `/admin` lleva a Usuarios; el menú tiene Usuarios, Bitácora y Correos.
- Con la compilación normal, los tres usuarios ven su menú completo de siempre y las mismas rutas abren normalmente.
- **Ensayo de instalación desde cero** (lo que pasará en el servidor): base vacía con intercalación
  `Modern_Spanish_CI_AS`, compatibilidad 110 (SQL Server 2012) y un login con idioma Español, como `sigepa_app`.
  El jar aplicó V1–V104 de entonces (hoy V1–V95 y V97–V105) sin errores, la sincronización con Intelisis (base de prueba) copió lo mismo que la base local
  (1,488 pedidos, 2,038 entradas, 955 contratos, 931 faltas) y la prueba del flujo de sanciones por el API pasó completa
  (36 comprobaciones). La base de ensayo se borró al terminar.

---

## V105: prórroga, oficio de deductiva y Recursos Financieros (28/12/2026)

- **Migración:** `V104__prorroga_deductiva_recursos_financieros.sql`. Sigue a V104; `updates` de SICOMED sigue en V95
  (revisado el 28/12/2026).
- **Módulo:** Seguimiento de sanciones (SIGEPA).
- **Rama:** `feature/proveedores-sigepa`. **Estado:** en el commit `a38d3ca`, subido al repositorio de respaldo (`AbelSantJim/fusion-respaldo`) el 30/12/2026.
- **Por qué:** el diagrama de sanciones del 28/12/2026 cambió tres cosas del proceso:
  1. Al llegar el día de decisión, la orden que no llegó completa se cancela o se espera **hasta una fecha**. Ya no se
     espera sin fecha.
  2. Al cancelar se cobran la pena **y** la deductiva, en dos oficios distintos.
  3. El pago lo confirma **Recursos Financieros**.
- **Tablas nuevas:** ninguna. Solo se amplían tres tablas de V101 y se renombran parámetros de V101/V102.

### `decision_orden_suministro` (ampliada)

- **Columna nueva:** `esperar_hasta DATE NULL`. Con la decisión `SANCIONAR` («esperar») es la fecha hasta la que se
  espera la orden (prórroga). Con `CANCELAR` va en `NULL`.
- **Restricción nueva:** `CK_dos_esperar CHECK (decision <> 'SANCIONAR' OR esperar_hasta IS NOT NULL)`.
- **Sin cambios:**
  - llave primaria (`id`);
  - llave foránea `expediente_id → sancion_expediente.id`, que ahora apunta al oficio de **deductiva**;
  - índice único filtrado `UQ_dos_orden_activa` (una decisión vigente por pedido y orden).
- **Datos existentes:** las decisiones `SANCIONAR` anteriores quedan con `esperar_hasta = fecha_decision`. Su prórroga
  ya venció, así que vuelven a «¿Cancelar o esperar?» para ponerles fecha.
- **Cambiar la fecha o cancelar desde la prórroga:** la decisión vigente se da de baja (`baja_en`, `baja_por`) y se
  inserta una nueva. El historial se conserva, igual que antes.

### `sancion_expediente` (cambia lo que se guarda en `tipo`)

- **`tipo`:** `CK_se_tipo` pasa de `('ATRASO', 'CANCELACION')` a `('ATRASO', 'DEDUCTIVA')`. Los expedientes que eran
  `CANCELACION` se actualizan a `DEDUCTIVA`.
- **Oficio de pena (`ATRASO`):** uno por orden. Ahora también sale de las órdenes canceladas. Guarda solo la pena:
  `deduccion_calculada = 0` y `sancion_expediente_clave.deduccion = 0`.
- **Oficio de deductiva (`DEDUCTIVA`):** uno por pedido, con las órdenes canceladas que todavía no salen en otro.
  Guarda solo la deducción: `pena_calculada = 0` y `sancion_expediente_clave.pena = 0`. La base es el importe de lo que
  ya no se recibirá:
  - si no llegó nada de la clave, todo su importe;
  - si llegó una parte, (pedido − recibido) × costo.
- **Sin cambios:**
  - llave primaria;
  - llaves foráneas;
  - índice `UQ_se_orden_atraso_activo` (un oficio de pena vigente por orden);
  - el resto de las columnas, incluidas las del pago (`forma_pago`, `monto_pagado`, `referencia_pago`,
    `cuenta_deposito`, `banco_receptor`, `factura_descuento`, `motivo_no_pago`).

### `sancion_evento` (cambia lo que se guarda en `area`)

- **`area`:** `CK_sev_area` acepta además `RECURSOS_FINANCIEROS`.
- **Quién registra qué:**
  - Recursos Materiales: pasos 3 a 5.
  - Recursos Financieros: paso 6 (`PAGADA` o `NO_PAGADA`, con los datos del pago).
  - Farmacia puede registrar cualquier paso y queda anotado que fue ella.
- **Sin cambios:** llaves e índices.

### `sancion_parametro` (datos)

- Las claves `oficio_cancelacion.*` pasan a `oficio_deductiva.*` y su descripción a «oficio de deductiva».
- `oficio_deductiva.solicitud` pasa de `PENA CONVENCIONAL` a `PENA DEDUCTIVA`, solo si nadie lo había cambiado.

### De dónde salen los datos y quién los usa

- **Origen:**
  - `esperar_hasta` lo captura Farmacia en «¿Cancelar o esperar?». Tiene un calendario y atajos de +7, +15 y +30
    días; acepta de mañana a un año.
  - Lo recibido sale de `intelisis_entrada_pedido.cantidad` (entradas de compra del ERP).
  - Lo pedido y el costo salen de `v_pedido_partida.cantidad` y `costo` (sin lo cancelado en el ERP, salvo en las
    órdenes que Farmacia canceló).
- **Lectura:**
  - `ServicioSanciones.decisiones()` y `OficioRepository.renglones()`;
  - el listado de expedientes (`SeguimientoRepository`, columnas del resumen y orden «pena» de
    `OrdenExpedientes`): en el de deductiva devuelve `deduccion_calculada` como monto calculado;
  - el correo de sanciones: las prórrogas vencidas aparecen en «sin atender»;
  - `BitacoraSigepa`: la decisión se lee «esperar (prórroga)» con su fecha, y los eventos de la deductiva llevan
    «Deductiva ·».
- **Escritura:**
  - `SeguimientoRepository.insertarDecision`, `darDeBajaEspera` y `ligarDeductivas`;
  - los avances de RM (`/api/supervision/recursos-materiales`) y de RF (`/api/supervision/recursos-financieros`,
    controlador nuevo).

### Código de SICOMED que se adaptó

- Solo código del módulo de SIGEPA. No se tocó nada central de SICOMED.
- **Frontend:**
  - menú «Sanciones» de Supervisión: opción nueva «Recursos Financieros»;
  - ruta nueva `/supervision/recursos-financieros`, que usa las mismas pantallas que RM con `data.area`.
- **Seguridad:** la regla de `/api/supervision/**` (Supervisión) ya cubre la ruta nueva del API. No se agregó otra.

### Cómo se comprobó

- `./mvnw -q compile` sin errores.
- `CalculadoraSancionesTest`: 10/10, con un caso nuevo: orden cancelada que llegó en parte, cuya deductiva es el 10% de
  lo que falta.
- `ng build --configuration development` sin errores ni avisos nuevos.
- Antes de aplicar V105, la base local no tenía decisiones ni expedientes. V105 se aplicó con éxito
  (`flyway_schema_history`) y renombró los parámetros `oficio_cancelacion.*`.
- Flujo por el API contra la base local (script de prueba, 36 comprobaciones, 0 fallas):
  - esperar sin fecha o con fecha de hoy → 400; con +7 días → 201 y la orden pasa a «Con prórroga»;
  - mientras espera, su oficio de pena está listo (`EN_PRORROGA`) y no hay deductiva;
  - cambiar la fecha da de baja la decisión anterior; cancelar sin motivo → 400; cancelar → 201; el historial queda con
    3 decisiones y 1 vigente; esperar después de cancelar → 409;
  - la deductiva es el 10% del importe cancelado (205.20) y, en una orden que llegó en parte, el 10% de lo que falta
    (4.40 sobre 44.00); el Word lleva el mismo importe;
  - se emiten los dos oficios: el de pena con deducción 0 y el de deductiva con pena 0;
  - RM registra los pasos 3 a 5 y no puede registrar el pago (409); RF no ve el expediente antes de la notificación
    (404), lo ve después en su bandeja (y deja de estar en la de RM), y registra `PAGADA` con `area = RECURSOS_FINANCIEROS`.
- Prórroga vencida (se movió `esperar_hasta` a ayer): la orden regresa a «¿Cancelar o esperar?», su oficio de pena
  sigue listo (`PRORROGA_VENCIDA`) y se le puede dar fecha nueva.
- El listado de expedientes muestra en cada uno el monto de su tipo (deductiva 205.20, pena 205.20).
- Capturas de pantalla de la barra de etapas, el modal de decidir (esperar y cancelar), «Con prórroga», «Oficios por
  emitir» con los botones de pena y deductiva, y la bandeja y el expediente de RF.
- Al terminar se borraron los datos de prueba (decisiones, expedientes, eventos y claves) y se reiniciaron sus
  contadores; «¿Cancelar o esperar?» volvió a 348 órdenes, como antes de las pruebas.

---

## Sin migración: Contabilidad (Farmacia y Almacén), Correos en Administración y bitácora de movimientos (28/12/2026)

- **Módulos:** Proveedores, Contratos, Pedidos, Seguimiento de sanciones y Rescisión de contratos (SIGEPA); Auditoría
  (bitácora de movimientos).
- **Rama:** `feature/proveedores-sigepa`. **Estado:** en el commit `a38d3ca`, subido al repositorio de respaldo (`AbelSantJim/fusion-respaldo`) el 30/12/2026.
- **Base:** sin cambios. No hay tablas, vistas, llaves ni índices nuevos.
- **Avisar al equipo de SICOMED:** toca su seguridad central (`SecurityConfig`, `JwtAuthenticationFilter`,
  `ServicioPermisos`) y su menú lateral compartido.

### Qué cambia para los usuarios

| | Farmacia o Almacén + Auxiliar de Contabilidad | Supervisión | Otros puestos de Farmacia y Almacén |
|---|---|---|---|
| Proveedores, Contratos, Pedidos, Seguimiento, Rescisión | Consulta y captura (altas y ediciones) | Ya no las ve | No las ve |
| Recursos Materiales, Jurídico | No | Igual que antes | No |
| Correos (quién recibe cada aviso, envíos, vista previa) | No | Ya no la ve | No |
| El resto de su área | Solo consulta (regla de los auxiliares) | — | Igual que antes |

Farmacia y Almacén ven y hacen exactamente lo mismo en estos módulos; cada quien los ve con el menú de su área.

La pantalla de **Correos** pasó a **Administración** (rol ADMIN): solo el administrador decide quién recibe los avisos de
sanciones, consumo de contratos y rescisiones, manda envíos a demanda y ve la vista previa y la bitácora de envíos.

Es una excepción a la regla de SICOMED de que los puestos `AUXILIAR_*` solo consultan: el auxiliar de contabilidad sí
escribe, pero solo en estos módulos. Las rutas del API se quedan en `/api/supervision/...`; solo cambia quién entra.

### Código de SICOMED que se adaptó

- **`usuarios/service/ServicioPermisos.java`:**
  - `RUTAS_CONTABILIDAD`: `/api/supervision/{proveedores,contratos,pedidos,seguimiento,rescisiones,gestion}/**`.
  - Autoridad nueva `CONTABILIDAD` y `contabilidad(rol, puesto)`, que solo es verdadero para rol `FARMACIA` o `ALMACEN`
    con puesto `AUXILIAR_CONTABILIDAD`.
  - `escrituraPropia` deja escribir al `AUXILIAR_CONTABILIDAD` en esas rutas. Lo de Transparencia y Auditoría no cambia.
- **`security/JwtAuthenticationFilter.java`:** al autenticar, agrega la autoridad `CONTABILIDAD` cuando el rol y el
  puesto coinciden. Para los demás usuarios la lista de autoridades sigue siendo solo `ROLE_<rol>`.
- **`security/SecurityConfig.java`:** regla nueva **antes** de `/api/supervision/**`:
  `RUTAS_CONTABILIDAD → hasAuthority(CONTABILIDAD)`. Por eso Supervisión recibe 403 en esas rutas; el resto de
  `/api/supervision/**` sigue siendo solo de Supervisión.
- **`contratos/service/ServicioCondicionesSancion.java`:** la edición de condiciones de sanción queda disponible para el
  auxiliar de contabilidad. Sigue pidiendo la clave de administrador.
- **`notificaciones/service/Correo*.java`:** los enlaces de los correos van a `/contabilidad/seguimiento`,
  `/contabilidad/contratos/consumo` y `/contabilidad/rescisiones`. La URL base acepta también las rutas anteriores.
- **Correos a Administración:**
  - `notificaciones/controller/NotificacionController.java` pasa de `/api/supervision/notificaciones` a
    `/api/usuarios/notificaciones`. Esa ruta ya era solo de ADMIN en `SecurityConfig` (`/api/usuarios/**`), así que no se
    agregó otra regla de seguridad.
  - Frontend: la ruta `/supervision/correos` y su opción de menú se quitaron; ahora es `/admin/correos`, con el
    contenedor nuevo `admin/seccion-admin.ts` (menú del Administrador) y la opción «Correos» en `admin-nav.ts`.
- **Menú lateral compartido (`shared/sidebar/sidebar.ts` y `.html`):** campo opcional `puestos` en `ItemMenu`. Si viene,
  la opción (grupo o hijo) solo la ven esos puestos. Sin el campo, el menú se comporta igual que antes.
- **Frontend:**
  - Las cinco secciones pasaron de `supervision.routes.ts` a una sección nueva, `contabilidad/contabilidad.routes.ts`
    (`/contabilidad/...`, cargada desde `app.routes.ts`), protegida por `roleGuard` (FARMACIA o ALMACEN) y
    `contabilidadGuard` (puesto).
  - El contenedor `contabilidad/seccion-contabilidad.ts` muestra el menú del área de quien entra (Farmacia o Almacén).
  - Se quitaron esas opciones de `supervision-nav.ts`. Los grupos están en `MENU_CONTABILIDAD` (`contabilidad/contabilidad.ts`,
    con `puestos: ['AUXILIAR_CONTABILIDAD']`) y se agregan al final de `farmacia-nav.ts` y de `almacen-nav.ts`.
  - Los enlaces internos de esas pantallas ahora apuntan a `/contabilidad/...`.
- **Bitácora de movimientos (`supervision/service/ServicioBitacora.java` y `reportes/bitacora.ts`):**
  - Se suman a su lista las partes de `BitacoraSigepa.java`: pasos de sanción y de rescisión, decisiones por orden de
    suministro, condiciones de sanción, altas, cambios y bajas de lo propio, y asignación y envío manual de correos.
  - Solo lee tablas de V98 y V101–V104.
  - El área de cada renglón es el rol de quien lo hizo.
  - El filtro de personas incluye a Supervisión y a Administración, y la pantalla agrega las áreas «Supervisión» y
    «Administración» y los tipos nuevos. Lo de correos sale con área Administración.
  - De un cambio a algo propio solo queda el último (`modificado_en`).
- **Exportación de Seguimiento (`seguimiento/exportacion.service.ts`):** el Excel y el PDF dicen «Generado el … por
  [nombre]», como el pie de los reportes de SICOMED.

### Cómo se comprobó (base local)

- **Usuarios de prueba:** `auxcon-abel` (FARMACIA) y `auxcon-almacen-abel` (ALMACEN), los dos AUXILIAR_CONTABILIDAD. Las
  primeras pruebas se hicieron con `contabilidad-abel`, que quedó desactivado.
- **Accesos:** 21 de 21 con cada uno de los dos usuarios.
  - Las 7 rutas movidas: 200 para Contabilidad y 403 para Supervisión.
  - Las 5 que se quedan (RM, Jurídico, Correos, bitácora): al revés.
  - Contabilidad da de alta y de baja; Supervisión ya no puede.
  - Con puesto Despachador, el mismo usuario recibe 403.
  - En lo demás de su área el auxiliar sigue sin escribir.
- **Flujos completos con los dos usuarios:**
  - CRUD propio: 39 de 39 como Farmacia y sin fallas como Almacén (la bitácora lo registra con área Almacén).
  - Seguimiento: los pasos de Farmacia a nombre de Contabilidad y los de RM a nombre de Supervisión.
  - Rescisión hasta Jurídico: sin fallas.
- **Bitácora:**
  - 70 eventos, todos con el área de quien los hizo.
  - Cuadra con las tablas: 6 pasos de sanción, 19 de rescisión, 3 decisiones, más las altas.
  - Las bajas en cascada no se repiten.
- **Pruebas de SICOMED:**
  - `ServicioUsuariosTest` pasa 31 de 31.
  - `SupervisionReportesTest` no se pudo usar para comparar: la base local no tiene lotes ni movimientos de Farmacia o
    Almacén. Se saltó su prueba de bitácora y falla la de responsables, que busca un lote antes de revisar si hay datos.
    Falta revisar la bitácora con datos reales de Farmacia.
- **Correos en Administración:** 10 de 10.
  - Configuración, usuarios, envíos y vista previa: 200 para `admin-abel`, 403 para Supervisión y para Contabilidad.
  - La ruta anterior (`/api/supervision/notificaciones`) ya no existe (404).
  - El administrador asigna y quita correos; Supervisión ya no puede.
  - La bitácora registra esas acciones con área Administración, y el filtro de personas incluye a los administradores.
- **Frontend:** compila sin errores.
- **Datos de prueba:** borrados.

### Pendiente

- Acordar con el equipo de SICOMED la excepción de escritura para `AUXILIAR_CONTABILIDAD` y la regla nueva de
  `SecurityConfig`.
- Recursos Materiales y Jurídico siguen en Supervisión; Correos ya está en Administración. Si se segregan, mismo patrón (autoridad + rutas + `puestos` en el
  menú) o roles nuevos, lo que se decida con su equipo.

---

## Renumeración: V89–V96 pasan a ser V96–V103 (28/12/2026)

> El 30/12/2026 todas subieron un número más (V96–V103 → V97–V104): ver «Renumeración: V96–V106 pasan a ser
> V97–V107». Esta entrada se deja con los números de entonces.

- **Motivo:** mientras hacíamos la fusión, el equipo de SICOMED agregó en `updates` sus propias V89–V95 (compras y
  contratos de Intelisis, contacto de proveedor, carta canje, historial de responsables, fabricante por lote, cajas de
  quirófano y revisión de alertas de auditoría). Dos migraciones con el mismo número impiden que Flyway arranque.
- **Qué se hizo:** se unió `updates` (c0e0e57) a `feature/proveedores-sigepa` y se renumeraron las nuestras, sin cambiar
  lo que hacen. Los títulos de abajo ya llevan el número nuevo:

  | Antes | Ahora | Contenido |
  |---|---|---|
  | V89 | V96 | Proveedores, contratos y sanciones |
  | V90 | V97 | Contratos, consumo y condiciones de sanción |
  | V91 | V98 | Pedidos de otros almacenes en las bolsas |
  | V92 | V99 | Pedidos con lotes y garantías |
  | V93 | V100 | Seguimiento de sanciones |
  | V94 | V101 | Rescisión de contratos |
  | V95 | V102 | Proveedores, contratos y pedidos propios |
  | V96 | V103 | Notificaciones por correo |

- **Producción:** la etiqueta `sicomed-47` va en V65, así que ninguna de estas migraciones (ni las del equipo de SICOMED
  ni las nuestras) se ha aplicado en el servidor.
- **Sin choque de objetos:** las V89–V95 de SICOMED crean y modifican tablas distintas a las nuestras
  (`intelisis_compra*`, `proveedor_contacto*`, `carta_canje_*`, `lote_fuente`, `documento_firmado`,
  `clave_responsable_historial`, `lote_fabricante*`, `auditoria_alerta_revision`).
- **Para revisar después (regla de no duplicar):** su V89 copia de Intelisis compras, entradas y lotes con su contrato
  (`intelisis_compra*`), y su V90 guarda contacto y correo de proveedores sin correo en Intelisis
  (`proveedor_contacto`). Se parecen a lo que nosotros ampliamos en `intelisis_pedido`, `intelisis_entrada_pedido*` e
  `intelisis_contrato` (V96–V99). Conviene decidir con su equipo si una de las dos copias puede leer de la otra.
- **Cómo se comprobó:**
  - Base local: se renumeraron las 8 filas de `flyway_schema_history` (versión, script y checksum, calculado igual que
    Flyway) y se aplicaron sus V89–V95 una sola vez con `SPRING_FLYWAY_OUT_OF_ORDER=true` (variable de entorno, no
    queda en el repositorio).
  - Base vacía de prueba: corrieron las 103 migraciones en el orden real (V1…V95 de SICOMED y luego V96–V103) y la
    aplicación arrancó. Su esquema quedó idéntico al de la base local (616 objetos, sin diferencias en tablas,
    columnas, vistas, llaves ni índices). La base de prueba se borró.
  - Respuestas de los módulos de SIGEPA: 282 de 282 idénticas a antes de V102; prueba del CRUD 39 de 39.

---

## V104: Notificaciones por correo (28/12/2026)

- **Módulo:** Correos de SIGEPA en Supervisión (Sanciones → Correos). Hay tres correos:
  - **Sanciones:** diario, de lunes a viernes hábiles.
  - **Consumo de contratos:** semanal, los lunes.
  - **Contratos y sus rescisiones:** semanal, los lunes.
- **Rama:** `feature/proveedores-sigepa`.
- **Estado:** en el commit d03fcc3, subido al repositorio de respaldo (`AbelSantJim/fusion-respaldo`). Sin aplicar en producción.
- **Origen:** V6, V7, V11 y la parte de correos de V19 de SIGEPA (paquete `notificaciones/`).
- **Decisión:** SIGEPA guardaba los destinatarios en su propia tabla (`notificacion_destinatario`, nombre y correo),
  porque el hospital no tenía un sistema de usuarios con correo. SICOMED sí lo tiene: su tabla `usuario` ya guarda
  `nombre_completo` y `correo`. Por eso **no se crea tabla de destinatarios**. Los destinatarios son los usuarios activos
  de SICOMED (`usuario.activo = 1`), con el correo de su cuenta.

### Tablas nuevas

**`notificacion_suscripcion`**: qué correos recibe cada usuario. Quitar uno pone `baja_en` (nunca `DELETE`); volver a
asignarlo agrega otra fila.

- **PK:** `PK_notificacion_suscripcion (id BIGINT IDENTITY(1,1))`.
- **FK:** `FK_ns_usuario (usuario_id) → usuario (id)`; `FK_ns_creado_por (creado_por) → usuario (id)`;
  `FK_ns_baja_por (baja_por) → usuario (id)`.
- **Checks:** `CK_ns_categoria`: SANCIONES, CONSUMO_CONTRATOS, RESCISION_CONTRATOS.
- **Índices:** `UQ_ns_vigente (usuario_id, categoria) WHERE baja_en IS NULL`.

**`notificacion_envio`**: bitácora, con un renglón por correo intentado.

- **Columnas:**
  - `tipo`: DIARIO, SEMANAL o PRUEBA (`CK_ne_tipo`);
  - `fecha_resumen`: el día, o el lunes de la semana;
  - `elementos`: renglones del correo;
  - `estado`: ENVIADO o ERROR (`CK_ne_estado`);
  - `error`;
  - `solicitado_por`: `NULL` si lo mandó el envío programado.
- **PK:** `PK_notificacion_envio (id BIGINT IDENTITY(1,1))`.
- **FK:** `FK_ne_usuario (usuario_id) → usuario (id)`; `FK_ne_solicitado_por (solicitado_por) → usuario (id)`.
- **Índices:** `IX_ne_resumen (categoria, tipo, fecha_resumen, usuario_id)`, que sirve para no mandar dos veces el
  programado del mismo periodo; `IX_ne_enviado (enviado_en DESC, id DESC)`, para la bitácora.
- **Diferencias con SIGEPA:**
  - `usuario_id` y `solicitado_por` son `BIGINT` con FK a `usuario`. En SIGEPA eran texto.
  - La columna `pedidos` se llama `elementos`, porque también cuenta contratos.

### Quién lee y escribe

- **Leen datos que ya existen:**
  - el correo de sanciones: `ServicioSanciones.ordenes` y `SeguimientoService.sinAtender` / `pendientes`;
  - el de consumo: `ServicioConsumoContratos.contratos`, vista por contrato, con el ejercicio y menos del umbral;
  - el de rescisiones: `RescisionService.queAmeritan`.
  - Lo único que escriben es `notificacion_suscripcion` y `notificacion_envio`.
- **Paquete nuevo** `com.example.backend.notificaciones`, con el endpoint `/api/supervision/notificaciones`.
  - Las plantillas HTML (`CorreoSanciones`, `CorreoConsumoContratos`, `CorreoRescisionContratos`) se copiaron de SIGEPA.
    Solo cambian las ligas, que llevan a las pantallas de SICOMED (`/supervision/seguimiento`,
    `/supervision/contratos/consumo`, `/supervision/rescisiones`).
- **Frontend:**
  - pantalla `supervision/correos`;
  - Consumo de contratos ahora lee `?vista=contrato&ejercicio=&consumoHasta=` de la liga del correo.

### Configuración (fuera del repositorio)

- **Dependencia:** `spring-boot-starter-mail`.
- **SMTP:** sale de variables de entorno del servidor: `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`, `SPRING_MAIL_USERNAME`,
  `SPRING_MAIL_PASSWORD`, `NOTIFICACIONES_REMITENTE` y `NOTIFICACIONES_URL_PLATAFORMA`.
- **Autenticación:** `NOTIFICACIONES_SMTP_AUTH` y `NOTIFICACIONES_SMTP_STARTTLS` valen `true` por omisión (para Gmail).
  Un relevo interno sin usuario necesita `false`.
- **Sin `SPRING_MAIL_HOST`:** no se crea el enviador. La pantalla lo avisa y no se envía nada.
- **Programados:** solo corren con `NOTIFICACIONES_HABILITADA=true`. Por omisión están apagados, para que una copia local
  no mande correos.

### Cómo se comprobó

- **La migración** aplicó al arrancar (v96).
- **Pantalla y API** (`e2e_correos.py`):
  - asignar, cambiar y quitar correos;
  - un usuario inexistente da 404 y una categoría desconocida da 400;
  - sin SMTP, la prueba da 409 y el envío programado no manda nada;
  - sin token, la llamada se rechaza.
- **Contra SIGEPA (8081), con los mismos datos:** el texto de las tres vistas previas es idéntico. Sanciones: 581
  oficios por emitir y 35 incompletas. Consumo: 233 contratos, con los mismos importes. Rescisiones: 0 contratos. Las
  ligas son las mismas con las rutas de SICOMED. La única diferencia es el número de pedido de la liga: SICOMED usa
  `compra_id` y SIGEPA su `pedido.id`.
- **Envío real contra un SMTP de prueba local** (127.0.0.1, sin reenvío; `e2e_envios.py`, 13 de 13):
  - la prueba llega;
  - el programado de sanciones sale una sola vez por día (la segunda corrida omite a los 2 suscritos);
  - «a todos» se registra como PRUEBA;
  - asunto y HTML en UTF-8, con el saludo y la liga de SICOMED;
  - la bitácora guarda quién lo pidió.
  - Esta prueba destapó que `mail.smtp.auth=true` fijo falla contra un relevo sin usuario. Por eso ahora es
    configurable.
- **Foto de las respuestas** de Proveedores, Contratos, Pedidos, Seguimiento y Rescisión: 282 de 282 idénticas a la foto
  de antes de V103.
- **Limpieza:** los datos de prueba se borraron y las identidades se reiniciaron.

---

## V103: Proveedores, contratos y pedidos propios (28/12/2026)

- **Módulo:** captura en la plataforma de proveedores, contratos y pedidos que no vienen del ERP (CRUD de SIGEPA, PR #32).
  Va en el rol Supervisión: Proveedores → Proveedores propios, Contratos → Gestión de contratos, Pedidos → Nuevo pedido.
- **Rama:** `feature/proveedores-sigepa`.
- **Estado:** en el commit d03fcc3, subido al repositorio de respaldo (`AbelSantJim/fusion-respaldo`). Sin aplicar en producción.
- **Origen:** V20 de SIGEPA. SIGEPA guarda los registros propios en las mismas tablas que lo copiado del ERP. En SICOMED
  esas tablas son las `intelisis_*`, que llena y reescribe la sincronización, así que los registros propios van en tablas
  aparte y se juntan con los del ERP en vistas `v_*` (decisión del 28/12/2026).

### Tablas nuevas

Todas llevan auditoría: `creado_en` / `creado_por`, `modificado_en` / `modificado_por` y `baja_en` / `baja_por`. Los
`*_por` son `BIGINT` con FK a `usuario (id)` (`FK_<prefijo>_creado_por`, `_modificado_por`, `_baja_por`). La baja es
lógica: una fila con `baja_en` deja de salir en las vistas. La sincronización no lee ni escribe estas tablas.

| Tabla | PK | FK | Índices | Qué guarda |
|---|---|---|---|---|
| `proveedor_sistema` | `PK_proveedor_sistema (id INT IDENTITY(1,1))` | auditoría | `UQ_ps_clave (clave)`; `UQ_ps_rfc_vigente (rfc) WHERE rfc IS NOT NULL AND baja_en IS NULL` | Proveedor propio. `clave` es calculada y persistida (`'SIS-'` + id a 5 dígitos) y hace las veces de `intelisis_proveedor.proveedor`. Nombre, RFC, contacto, correo, teléfono, domicilio y notas. |
| `contrato_sistema` | `PK_contrato_sistema (id INT IDENTITY(1,1))` | auditoría | `UQ_cs_contrato (contrato)`; `IX_cs_proveedor (proveedor)` | Contrato propio: `empresa`, `proveedor` (clave del ERP o `SIS-…`) y `contrato` (número), igual que la llave de `intelisis_contrato`; observaciones. |
| `contrato_sistema_periodo` | `PK_contrato_sistema_periodo (id INT IDENTITY(1500000000,1))` | `FK_csp_contrato → contrato_sistema (id)`; auditoría | `IX_csp_contrato (contrato_id)` | Un ejercicio (bolsa) del contrato. Equivale a una fila de `intelisis_contrato`. Su `id` hace de `compra_id` y arranca en 1,500,000,000 para no chocar con los del ERP. Columnas: `mov` (`CK_csp_mov`: Contrato Abierto, Plurianual, Ampliacion Contrato, Contrato), `ejercicio`, `no_procedimiento`, `estatus` (`CK_csp_estatus`: BORRADOR, PENDIENTE, CONCLUIDO, CANCELADO), `fecha_emision` y `vigente_a`. |
| `contrato_sistema_partida` | `PK_contrato_sistema_partida (id INT IDENTITY(1,1))` | `FK_cspa_periodo → contrato_sistema_periodo (id)`; auditoría | `UQ_cspa_periodo_clave (periodo_id, clave) WHERE baja_en IS NULL` | Medicina del ejercicio: `clave`, `unidad`, `minimo`, `maximo` y `costo` (`DECIMAL(19,4)`). Checks: `CK_cspa_minimo` y `CK_cspa_costo` (≥ 0) y `CK_cspa_rango` (máximo ≥ mínimo). Equivale a `intelisis_contrato_partida`. |
| `pedido_sistema` | `PK_pedido_sistema (id INT IDENTITY(1000000000,1))` | auditoría | `UQ_pes_folio (folio)`; `IX_pes_contrato (empresa, proveedor, contrato)` | Pedido propio. Equivale a `intelisis_pedido`. Su `id` hace de `compra_id` y arranca en 1,000,000,000. Columnas: `estatus` (`CK_pes_estatus`), empresa, proveedor y contrato; fechas de emisión, requerida (= entrega − 15 días), entrega, conclusión y cancelación; importe, proyecto y tipo de licitación. |
| `pedido_sistema_renglon` | `PK_pedido_sistema_renglon (id INT IDENTITY(1,1))` | `FK_pesr_pedido → pedido_sistema (id)`; auditoría | `IX_pesr_pedido (pedido_id)`; `IX_pesr_bolsa (contrato_compra_id, clave)` | Medicina del pedido: `contrato_compra_id`, `clave`, `unidad`, `cantidad` (`CK_pesr_cantidad` > 0), `costo` y `orden_suministro`. `contrato_compra_id` es la bolsa: el `compra_id` de `intelisis_contrato` o el `id` de `contrato_sistema_periodo`. No lleva FK porque puede apuntar a cualquiera de las dos. |

### Vistas nuevas

Cada vista une lo del ERP (`intelisis_*`) con lo propio vigente y agrega la columna `origen` (`ERP` o `SISTEMA`). Tiene
las mismas columnas que la tabla `intelisis_*` a la que sustituye en las consultas, así que en el código solo cambia el
nombre de la tabla.

| Vista | ERP | Propio |
|---|---|---|
| `v_proveedor` | `intelisis_proveedor` | `proveedor_sistema` (`proveedor` = `clave`) |
| `v_contrato` | `intelisis_contrato` | `contrato_sistema_periodo` + `contrato_sistema` (`compra_id` = id del periodo, `mov_id` = `'SIS-'` + id) |
| `v_contrato_partida` | `intelisis_contrato_partida` | `contrato_sistema_partida`. La descripción sale de `intelisis_medicamento` (nombre genérico + presentación) y la partida es `25301`. |
| `v_pedido` | `intelisis_pedido` | `pedido_sistema` (`compra_id` = id, `mov_id` = folio) |
| `v_pedido_partida` | `intelisis_pedido_partida` | `pedido_sistema_renglon`. Pendiente = cantidad, o 0 si el pedido está CANCELADO. |

### Vistas modificadas (`ALTER VIEW`)

`v_pedido_partida_recibido` y `v_consumo_contrato_partida` (de V98) y `v_falta_orden_suministro` (de V102) ahora leen las
`v_*` en vez de las `intelisis_*`. Salvo los nombres de las tablas, su texto es idéntico al de V98 y V102 (se comparó con
`diff`).

### Código de SICOMED que se adaptó

- **Módulos de SIGEPA** que ahora leen `v_*` en vez de `intelisis_*`: `ServicioCondicionesSancion`,
  `ServicioConsumoContratos`, `ServicioPartidasContrato`, `ServicioPedidosProveedor`, `ServicioProveedores`,
  `RescisionRepository`, `ServicioSanciones`, `OficioRepository` y `SeguimientoRepository`.
- **No se tocó** lo propio de SICOMED: Almacén, Farmacia y la sincronización siguen leyendo `intelisis_*`. Un pedido
  propio no se puede recibir en Almacén porque no existe en Intelisis. Pasa lo mismo en SIGEPA, donde lo recibido viene
  del ERP.
- **Paquete nuevo** `com.example.backend.gestion`, con los endpoints `/api/supervision/gestion/proveedores`,
  `/api/supervision/gestion/contratos` y `/api/supervision/gestion/pedidos`. Aplica las mismas reglas que SIGEPA:
  - el número de contrato y el folio no se repiten; también se buscan en el ERP;
  - solo puede haber un pedido PENDIENTE por contrato;
  - un pedido no puede pasar del máximo de la bolsa;
  - un pedido de un contrato plurianual sale de un solo ejercicio;
  - un contrato con pedidos no puede cambiar de número ni de proveedor;
  - un proveedor con contratos o pedidos no se puede dar de baja;
  - lo del ERP es de solo lectura (responde 404 o 409).
- **Frontend:** `supervision/gestion/` (Gestión de contratos, editor de pedidos y Proveedores propios). En Pedidos se
  agregó «Nuevo pedido» y, en el detalle de un pedido propio, «Editar».

### Cómo se comprobó

- **Dry run** de V103 en una transacción con `ROLLBACK`: con las tablas propias vacías, cada vista devuelve lo mismo que
  su tabla `intelisis_*` (pedido 1,488; pedido_partida 3,260; contrato 955; contrato_partida 2,152; proveedor 482), y
  `v_falta_orden_suministro` sigue en 931 faltas.
- **Foto de las respuestas** de Proveedores, Contratos, Pedidos, Seguimiento y Rescisión (282 llamadas), antes y después
  de V103: 282 de 282 idénticas. Con caché caliente tardó 19.9 s, contra 21 s antes.
- **Prueba de punta a punta** (`e2e_crud.py`, 39 de 39):
  - se crearon el proveedor `SIS-00001`, el contrato `NBR|SIS-00001|PRUEBA-E2E-001` y el pedido `E2E-0001` (id
    1,000,000,000);
  - el pedido apareció en Partidas, Consumo, Pedidos, Sanciones (pena 22), Rescisión (1 falta) y Seguimiento;
  - también se probaron el cambio de importe, los 409, la cancelación (libera el consumo) y las bajas;
  - al final se borraron los datos de prueba y se reiniciaron las identidades. La foto volvió a dar 282 de 282
    idénticas.

---

## V102: Rescisión de contratos (28/12/2026)

- **Módulo:** Rescisión de contratos (Farmacia), con las pantallas de Recursos Materiales y de Jurídico. Las tres van en
  el rol Supervisión mientras SICOMED no tenga esos roles. Cada paso queda a nombre del área y del usuario de la sesión.
- **Rama:** `feature/proveedores-sigepa`.
- **Estado:** en el commit d03fcc3, subido al repositorio de respaldo (`AbelSantJim/fusion-respaldo`). Sin aplicar en producción.
- **Origen:** V19 de SIGEPA (paquete `rescision/`).

### Vista nueva

**`v_falta_orden_suministro`**: las faltas de cada contrato. Se calcula al consultar y no guarda nada.

- **Qué es una falta:** una orden de suministro de un pedido de medicinas con contrato que pasó su fecha límite
  (requerida + 15 días naturales, desde `sanciones.desde`) y llegó tarde (`TARDE`) o sin ninguna entrada confirmada
  (`SIN_RECEPCION`). Sigue las mismas reglas que las sanciones (`ServicioSanciones.SANCIONABLE` y `CANTIDAD`):
  - un pedido cancelado en el ERP cuenta solo si Farmacia canceló la orden en la plataforma;
  - en ese caso no se resta la cantidad cancelada.
- **Columnas:** `empresa`, `proveedor`, `contrato`, `pedido_compra_id`, `folio`, `orden_suministro`, `limite_natural`,
  `cantidad`, `recibido`, `ultima_recepcion`, `cancelada`, `tipo` y `dias_atraso`.
- **Datos que lee:**

  | Tabla | Columnas |
  |---|---|
  | `intelisis_pedido` | `compra_id`, `mov_id`, `empresa`, `proveedor`, `contrato` (NoContratoInterno), `estatus`, `fecha_requerida` |
  | `intelisis_pedido_partida` | `orden_suministro`, `clave`, `renglon`, `cantidad`, `cancelada`, `partida` (25301 = medicinas) |
  | `intelisis_entrada_pedido` | entradas CONCLUIDO por clave |
  | `decision_orden_suministro` | V101 |
  | `sancion_parametro` | `sanciones.desde` |

- **Diferencia con SIGEPA:** `intelisis_entrada_pedido` no trae el renglón del pedido. Lo recibido de una clave se asigna
  a la orden del primer renglón de esa clave, la misma regla del cálculo de sanciones de V100 y V101.
- **Quién la lee:** `rescision/repository/RescisionRepository`.

### Tablas nuevas

Las tablas se crearon nuevas porque SICOMED no tiene nada sobre rescisiones.

El contrato se identifica igual que en `contrato_condicion_sancion` (V98): `empresa` VARCHAR(5) + `proveedor`
VARCHAR(20) + `contrato` VARCHAR(150), donde `contrato` es `LTRIM(RTRIM(NoContratoInterno))`. En SIGEPA era
`contrato.id`. Aquí no se puede usar una llave numérica porque `intelisis_contrato` se vuelve a llenar en cada
sincronización. No lleva llave foránea al contrato por esa misma razón.

**`rescision_contrato`**: el trámite de un contrato y su estado actual.

- **PK:** `PK_rescision_contrato` (`id` BIGINT IDENTITY).
- **FK:** `FK_rc_creado_por`, `FK_rc_modificado_por` y `FK_rc_cancelada_por`, las tres a `usuario(id)`.
- **Checks:** `CK_rc_estatus` (`EN_PROCESO`, `RESCINDIDO`, `CANCELADA`).
- **Índices:**
  - `UQ_rc_contrato_vigente`: único en (`empresa`, `proveedor`, `contrato`) `WHERE estatus <> 'CANCELADA'`. Permite una
    sola rescisión vigente por contrato; las canceladas se conservan.
  - `IX_rc_estatus` (`estatus`, `etapa`): para las bandejas de RM y Jurídico.
- **Columnas:**
  - `formalizado`: lo indica el personal; el ERP no lo sabe. Define el flujo.
  - `etapa`: el último paso registrado.
  - `ordenes_tarde`, `ordenes_sin_recepcion` y `sanciones`: los conteos al iniciar.
  - `motivo`, `fecha_inicio` y `fecha_conclusion`.
  - `cancelada_en` y `motivo_cancelacion`.
- **Quién la escribe:** `RescisionService` al iniciar, avanzar y cancelar.

**`rescision_evento`**: la línea de tiempo, un renglón por paso registrado, incluidos el inicio y la cancelación. No se
edita ni se borra.

- **PK:** `PK_rescision_evento`.
- **FK:**
  - `FK_rev_rescision` → `rescision_contrato(id)`;
  - `FK_rev_registrado_por` → `usuario(id)`.
- **Checks:** `CK_rev_area` (`FARMACIA`, `RECURSOS_MATERIALES`, `JURIDICO`).
- **Índices:** `IX_rev_rescision` (`rescision_id`, `registrado_en`).
- **Columnas:**
  - `etapa`, `fecha`, `detalle`, `documento`, `destinatario` y `comentario`;
  - `correccion`: el paso corrige el actual;
  - `area`, `nombre` y `oficina`: lo que escribe quien registra;
  - `confirmado`: la casilla de RM y Jurídico;
  - `registrado_por` y `registrado_en`.
- **Quién la lee:** el historial lo muestra con `usuario.nombre_completo`.

**`rescision_falta`**: las faltas congeladas al iniciar. Son el soporte del trámite aunque después llegue lo que
faltaba.

- **PK:** `PK_rescision_falta`.
- **FK:** `FK_rfa_rescision` → `rescision_contrato(id)`. `pedido_compra_id` (compra_id de Intelisis) no lleva FK, igual
  que en V101.
- **Checks:** `CK_rfa_tipo` (`TARDE`, `SIN_RECEPCION`).
- **Índices:** `IX_rfa_rescision` (`rescision_id`).
- **Columnas:**
  - `folio`: el del pedido al iniciar;
  - `orden_suministro`, `tipo`, `limite_natural`, `cantidad`, `recibido`, `ultima_recepcion` y `dias_atraso`.

### Dato nuevo en una tabla existente

`sancion_parametro`: se agregó la fila `rescision.faltas_aviso` = 3, las faltas con que un contrato amerita
rescisión. No cambia la estructura de la tabla.

### Código de SICOMED que se adaptó

**Backend (nuevo), paquete `com.example.backend.rescision`:**

- `model/`: copiado de SIGEPA. `ContratoFaltas`, `NuevaRescision` y `RescisionResumen` llevan `contratoClave`
  (`empresa|proveedor|número`) en lugar de `contratoId`.
- `repository/RescisionRepository`:
  - **Contratos que se listan:** los de `intelisis_pedido` e `intelisis_contrato` más los que ya tienen rescisión.
  - **Nombre del proveedor:** de `intelisis_proveedor`.
  - **Sanciones del contrato:** `sancion_expediente` unida a `intelisis_pedido`.
  - **Desempate del orden:** usa `COLLATE Modern_Spanish_CI_AS` para quedar igual que SIGEPA.
- `service/RescisionService`:
  - el usuario se resuelve con `authentication.getName()` y la tabla `usuario`; si no existe, responde 403;
  - la clave del contrato se valida y responde 400 si viene mal.
- **Controladores:**
  - `RescisionController`: `/api/supervision/rescisiones`. La evidencia es `GET contratos/evidencia?clave=`.
  - `RescisionRecursosMaterialesController`: `/api/supervision/recursos-materiales/rescisiones`.
  - `JuridicoController`: `/api/supervision/juridico/rescisiones`.

**Frontend:**

- Nueva carpeta `supervision/rescisiones/`, copiada de SIGEPA con `portar_rescision.py`:
  - pantalla principal, bandeja de RM y Jurídico, detalle, evidencia e iniciar;
  - modelos y servicio (`API_BASE_URL` y token de la sesión);
  - la firma se guarda por usuario y la primera vez propone el nombre completo de la sesión;
  - las ligas a pedidos van a `/supervision/pedidos?busqueda=<folio>`;
  - las ligas a sanciones van a `/supervision/seguimiento?expediente=<id>`.
- `supervision.routes.ts`: rutas nuevas `rescisiones`, `recursos-materiales/rescisiones` y `juridico`.
- `supervision-nav.ts`: el menú «Sanciones» suma «Rescisión de contratos» y «Jurídico».
- La bandeja de RM recupera su liga a «Rescisiones».

**Sin cambios:** la sincronización, Almacén, y las tablas `intelisis_*` y `sancion_*`. La vista y las tablas nuevas
solo leen de ellas.

### Validación (base local, `intelisis_prueba`, contra SIGEPA en el 8081 con los mismos datos)

**Antes de aplicar:** V102 se probó dentro de una transacción con `ROLLBACK`. La vista dio 931 faltas: 589 tarde y 342
sin recepción.

**Contra SIGEPA** (`comparar_rescision.py`):

| Qué | Resultado |
|---|---|
| Contratos listados | 278 en SICOMED y 278 en SIGEPA, ninguno de más ni de menos |
| Conteos por contrato (tarde, sin recepción, faltas, sanciones, pagadas, amerita, estado) | idénticos |
| Orden de la lista | idéntico |
| Contratos que ameritan rescisión | 74 en los dos |
| Evidencia (órdenes con folio, orden, tipo, límite, cantidades, última recepción, días, cancelada; sanciones con etapa) | 278 de 278 contratos idénticos |

**De punta a punta** (`e2e_rescision.py`, usuario `supervision-abel`): 37 de 37 comprobaciones bien.

- **Validaciones:** sin «formalizado», clave mal formada y contrato inexistente.
- **Flujo formalizado:**
  - Farmacia → RM → Jurídico, 11 pasos, termina RESCINDIDO;
  - las 110 faltas se congelan al iniciar;
  - no se puede iniciar una segunda rescisión del mismo contrato (409) ni saltarse pasos;
  - cada área solo registra sus pasos, y RM sin la casilla recibe 400;
  - RM y Jurídico solo ven la rescisión cuando ya les llegó;
  - se puede corregir el último paso;
  - una rescisión ya rescindida no se puede cancelar.
- **Flujo no formalizado:**
  - 6 pasos;
  - Jurídico no lo ve;
  - cancelar exige motivo;
  - al cancelar, el contrato queda libre y se puede iniciar otra.

Al terminar se borraron los datos de prueba y se reiniciaron las identidades.

**Compilación:** el backend compila, y `ng build --configuration development` también. El único aviso es el que ya
existía en `caducados.html`.

### Pendiente

- El correo semanal «Contratos y sus rescisiones» se agrega con el módulo de correos.
- Los oficios y actas en Word, igual que en SIGEPA, esperan los formatos del hospital.

---

## V101: Seguimiento de sanciones, decisiones por orden de suministro y oficios en Word (23/12/2026)

- **Módulo:** Seguimiento de sanciones (Farmacia) y las pantallas de Recursos Materiales para las sanciones. Las dos van
  en el rol Supervisión:
  - Farmacia: `/api/supervision/seguimiento`, pantalla `/supervision/seguimiento`;
  - Recursos Materiales: `/api/supervision/recursos-materiales`, pantallas `/supervision/recursos-materiales`.
- **Rama:** `feature/proveedores-sigepa`, la misma de V97–V100.
- **Estado:** en el commit d03fcc3, subido al repositorio de respaldo (`AbelSantJim/fusion-respaldo`). Sin aplicar en producción.
- **Archivo:** `backend/src/main/resources/db/migration/V93__seguimiento_sanciones.sql`
- **Origen:** las migraciones V8, V9, V12 y V15–V18 de SIGEPA, ya con su forma final. Hay dos diferencias:
  - el pedido se liga por el `compra_id` de Intelisis (`pedido_compra_id`), sin llave foránea, porque
    `intelisis_pedido` es una copia que la sincronización borra y vuelve a llenar. Es el mismo criterio que
    `contrato_condicion_sancion` (V98);
  - quien registra cada cosa es un usuario de SICOMED (`BIGINT` con llave foránea a `usuario`). En SIGEPA era un texto.
- **Decisiones del usuario (23/12/2026):**
  - Las acciones de Farmacia van en el rol Supervisión.
  - Las pantallas de Recursos Materiales también van en Supervisión, hasta que SICOMED tenga el rol de RM. Cada paso
    queda a nombre del área (Farmacia o RM) y del usuario de la sesión.
  - El correo diario de sanciones se integra después, en otra entrega.
  - No se copian los 295 pedidos PENDIENTE de 2016–2023 (ver V100).
- **Pendiente:**
  - el correo diario;
  - el rol de Recursos Materiales;
  - la liga «Ir a la sanción» desde el panel de sanciones de Pedidos.

### Tablas nuevas

**`sancion_expediente`**: un oficio de Farmacia y sus 6 pasos, hasta el pago o el no pago.
- **Tipos:**
  - `ATRASO`: uno por pedido y orden de suministro;
  - `CANCELACION`: varios por pedido, cada uno con las órdenes canceladas que todavía no salían en un oficio.
- **Columnas:**
  - el cálculo congelado al emitir: `fecha_corte`, `dias_atraso`, `pena_calculada`, `deduccion_calculada`;
  - los datos de cada paso: oficio de Farmacia, envío a RM, recepción, oficio de RM con `monto_final`, notificación y
    resolución;
  - la auditoría: `creado_*`, `modificado_*`, `baja_*`.
- **Llave primaria:** `PK_sancion_expediente (id)`, BIGINT IDENTITY. El folio que se muestra es `SAN-<año>-<id:0000>`.
- **Llaves foráneas:** `FK_se_creado_por`, `FK_se_modificado_por` y `FK_se_baja_por`, todas a `usuario (id)`.
  `pedido_compra_id` va sin llave foránea.
- **Revisiones (CHECK):**
  - `CK_se_tipo`, `CK_se_etapa` (7 etapas), `CK_se_medio` (CORREO o FISICO) y `CK_se_forma_pago` (DEPOSITO o
    DESCUENTO_FACTURA);
  - `CK_se_correo`: si el medio es correo, la dirección es obligatoria.
- **Índices:**
  - `UQ_se_orden_atraso_activo (pedido_compra_id, orden_suministro) WHERE baja_en IS NULL AND tipo = 'ATRASO'`: un solo
    oficio de pena vigente por orden;
  - `IX_se_etapa (etapa)`;
  - `IX_se_pedido (pedido_compra_id)`.
- **Quién la escribe:** `SeguimientoRepository`:
  - Farmacia emite el oficio (paso 1) y lo envía a RM (paso 2);
  - RM, o Farmacia en su nombre, registra los pasos 3 a 6.
- **Quién la lee:**
  - las dos pantallas;
  - `ServicioSanciones`, para saber qué órdenes ya tienen oficio.

**`sancion_evento`**: la línea de tiempo del expediente, con un evento por paso registrado o corregido.
- **Columnas:** `area` (FARMACIA o RECURSOS_MATERIALES), `nombre` y `oficina` que escribe la persona, `confirmado`
  (casilla obligatoria del paso 3 en adelante) y `correccion`.
- **Llave primaria:** `PK_sancion_evento (id)`.
- **Llaves foráneas:**
  - `FK_sev_expediente` a `sancion_expediente (id)`;
  - `FK_sev_registrado_por` a `usuario (id)`. Es el usuario de la sesión; su `nombre_completo` sale en la pantalla.
- **Revisiones (CHECK):** `CK_sev_etapa` y `CK_sev_area`.
- **Índice:** `IX_sev_expediente (expediente_id, registrado_en)`.

**`sancion_expediente_clave`**: el cálculo por clave, congelado al emitir el oficio. Es lo que ve RM.
- **Llave primaria:** `PK_sancion_expediente_clave (id)`.
- **Llave foránea:** `FK_sec_expediente` a `sancion_expediente (id)`.
- **Índice:** `IX_sec_expediente (expediente_id)`.

**`decision_orden_suministro`**: la decisión de Farmacia en el día de decisión, para cada orden de la que no llegó nada.
- **Decisiones:**
  - `CANCELAR`: la orden va al oficio de cancelación y se pide el motivo;
  - `SANCIONAR`: se sigue esperando la orden.
- **Corrección:** cancelar después da de baja la decisión anterior (`baja_en`, `baja_por`) y registra otra.
- **Llave primaria:** `PK_decision_orden_suministro (id)`.
- **Llaves foráneas:**
  - `FK_dos_expediente` a `sancion_expediente (id)`: el oficio de cancelación que incluyó la orden;
  - `FK_dos_registrado_por` y `FK_dos_baja_por` a `usuario (id)`.
  - `pedido_compra_id` va sin llave foránea.
- **Revisiones (CHECK):** `CK_dos_decision` y `CK_dos_dias` (0 a 30).
- **Índice:** `UQ_dos_orden_activa (pedido_compra_id, orden_suministro) WHERE baja_en IS NULL`, una decisión vigente
  por orden.
- **Quién la escribe:** `SeguimientoRepository.decidir` y `reportar`, que liga las órdenes canceladas a su oficio.
- **Quién la lee:** `ServicioSanciones` (ver abajo) y el historial de decisiones del pedido.

### Tablas ampliadas

**`intelisis_entrada_pedido`** (V97): 1 columna nueva, nula.

| Columna | Tipo | Origen en Intelisis | Para qué |
|---|---|---|---|
| `no_factura` | VARCHAR(50) | `LTRIM(RTRIM(Compra.NoFactura))` de la entrada | Columna Factura de la tabla del oficio de atraso |

- **Llave primaria e índices:** no cambian.
- **Quién la escribe:** `ServicioSincronizacionIntelisis.leerEntradasPedido`. La consulta y el INSERT llevan 11
  columnas.

**`sancion_parametro`** (V97):
- `valor` pasa de VARCHAR(200) a VARCHAR(500), porque el `ccp` del oficio de cancelación tiene unos 330 caracteres.
- 16 filas nuevas con los textos sugeridos de los oficios, con los mismos valores que SIGEPA (V9 y V16):
  - 9 de `oficio.*`;
  - 7 de `oficio_cancelacion.*`.
- **Quién la lee:** `OficioRepository`, con el prefijo de cada tipo de oficio. `ServicioSanciones.parametros()` ahora
  filtra `clave LIKE 'sanciones.%'`, así que no ve estas filas.

### Sin cambios

- No se creó la vista `v_plazo_orden_suministro` de SIGEPA, porque ningún código la usa.

### Código de SICOMED que se adaptó

- **Cálculo de sanciones** (`ServicioSanciones`, `CalculadoraSanciones`). Ahora tiene en cuenta las decisiones de
  Farmacia:
  - una orden con decisión `CANCELAR` vigente sale del cálculo de atraso. Pasa al de cancelación, con su cantidad
    completa;
  - un pedido CANCELADO en Intelisis solo sigue en el cálculo por las órdenes que Farmacia canceló.

  **Mientras no haya decisiones, Proveedores y Pedidos dan lo mismo que antes** (comprobado abajo). En cuanto Farmacia
  cancele una orden, la pena de ese pedido en Proveedores y en Pedidos baja por lo cancelado, igual que en SIGEPA.

  `CalculadoraSanciones.Clave` gana `ordenSuministro`, `cancelada` y `enOficio`. Los constructores anteriores siguen.
- **Paquete nuevo** `com.example.backend.seguimiento`:
  - copiado de SIGEPA;
  - `Solicitante` pasa a ser área + usuario de la sesión, en lugar de un texto;
  - el oficio toma el pedido, los renglones y las entradas de las tablas `intelisis_*`.

  Una diferencia con SIGEPA: Intelisis solo da la clave de cada entrada, así que en la tabla del oficio la entrada se
  asigna al primer renglón de esa clave en el pedido. Es la misma regla del cálculo de sanciones.
- **Plantilla:** `backend/src/main/resources/plantillas/oficio-sancion.docx`, copiada de SIGEPA.
- **Excepciones:**
  - `sanciones/excepcion/` (400, 404 y 409) extienden `ResponseStatusException`;
  - el `GlobalExceptionHandler` de SICOMED las responde como `{mensaje}`.
- **Frontend:** `supervision/seguimiento/` y `supervision/recursos-materiales/`.
  - Los componentes de SIGEPA se copiaron con un script:
    - se ajustaron los imports;
    - se quitaron los íconos de bootstrap-icons, que SICOMED no tiene;
    - los errores se leen de `error.mensaje`.
  - Los servicios usan `API_BASE_URL` y el token de la sesión.
  - Los estilos de SIGEPA van en `sigepa-comun.scss`, anidados bajo `.mod-sigepa`. Los carga el contenedor
    `ModuloSigepa`, así que no tocan las demás pantallas.
  - El nombre de quien firma cada paso se recuerda por usuario. La primera vez se propone su nombre completo.
  - El ojo de cada fila abre el detalle de Pedidos de SICOMED.
  - La exportación usa `xlsx` y `jspdf`, que SICOMED ya tenía.
  - Rutas `seguimiento` y `recursos-materiales` en `supervision.routes.ts`, y el menú «Sanciones» en
    `supervision-nav.ts`.
- **Permisos:** los puestos `AUXILIAR_*` no pueden hacer POST (`ServicioPermisos.soloConsulta`), así que tampoco pueden
  descargar el oficio en Word, que es un POST.

### Validación (base local, `intelisis_prueba`, contra SIGEPA en el 8081 con los mismos datos)

| Qué | Resultado |
|---|---|
| Resumen del tablero | Igual: 651 por reportar, 278 órdenes por decidir, 0 sin avances, 0 en margen, 0 estancados |
| Oficios por emitir (`pendientes`), por folio + tipo + orden | 929 de 929 iguales en 15 campos (estado, días, pena, deducción, límite, por decidir, listo…) |
| Órdenes por decidir y sin avance | 278 de 278 y 0 de 0, iguales |
| Datos del oficio y sanción congelada, 40 oficios de atraso | Iguales: encabezado, renglones (factura y movimiento incluidos), avisos, total, días, pena y deducción |
| `no_factura` tras sincronizar | 2,038 de 2,038 entradas con factura |
| Flujo completo en SICOMED (`supervision-abel`) | Funciona (detalle abajo) |
| Acentos del Word (Martínez, Elaboró…) | Correctos |
| Pedidos contra su foto previa | 1,487 de 1,487 iguales; en 40 con sanción, el detalle coincide con el resumen |
| Proveedores contra su foto previa | Igual que tras V100 |
| Pruebas `CalculadoraSancionesTest` | 16 de 16 pasan |
| `ng build --configuration development` | Sin errores. El único aviso es uno anterior de `caducados.html` |

Pasos del flujo completo que se probaron:

- cancelar sin motivo: 400;
- cancelar una orden;
- no cancelar otra y cancelarla después: queda el historial con la baja;
- oficio de cancelación: solo sale cuando se decidieron todas las órdenes del pedido;
- Word de cancelación y de atraso;
- emitir el mismo oficio dos veces: 409;
- pasos 2 a 6, con los de RM pidiendo la casilla de confirmación;
- cada evento queda con su área y con «Abel (supervisión local)» en `registrado_por`.

Los datos de prueba se borraron después (`sancion_*` y `decision_orden_suministro` vacías, identidad reiniciada). Tras
borrarlos, el tablero vuelve a ser igual al de SIGEPA.

**Diferencia que queda:** la misma de V100. SICOMED no tiene los 295 pedidos PENDIENTE de 2016–2023.

---

## V100: Pedidos a proveedor con lotes, garantías y desglose de sanciones (23/12/2026)

- **Módulo:** Pedidos, con su pestaña de sanciones completa (por día, por clave y garantía). Rol Supervisión
  (`/api/supervision/pedidos`, pantalla `/supervision/pedidos`).
- **Rama:** `feature/proveedores-sigepa`, la misma de V97–V99.
- **Estado:** en el commit d03fcc3, subido al repositorio de respaldo (`AbelSantJim/fusion-respaldo`). Sin aplicar en producción.
- **Archivo:** `backend/src/main/resources/db/migration/V92__pedidos_lotes_y_garantias.sql`
- **Decisiones del usuario (23/12/2026):**
  - Se copian también los pedidos SINAFECTAR. Se ven en gris y no entran a Almacén ni a Trazabilidad.
  - Los lotes se traen de todas las entradas aplicadas al pedido, no solo de las de Farmacia.
  - Las sanciones se traen completas.
- **Pendiente:** el Seguimiento de sanciones ya entró en V101. Queda la liga «Ir a la sanción» desde el panel de
  sanciones de Pedidos.

### Tablas ampliadas

**`intelisis_pedido`** (V18, V97): 3 columnas nuevas, todas nulas, y `mov_id` pasa a admitir NULL.

| Columna | Tipo | Origen en Intelisis | Para qué |
|---|---|---|---|
| `importe` | DECIMAL(19,4) | `Compra.Importe` (money) | Importe del pedido en el listado, el calendario y el detalle |
| `proyecto` | VARCHAR(50) | `Compra.Proyecto` | Columna y filtro Proyecto |
| `tipo_licitacion` | VARCHAR(50) | `Compra.TipoLicitacionBinaria` | Columna Tipo de licitación |
| `mov_id` (cambio) | VARCHAR(20) **NULL** | `Compra.MovID` | Los SINAFECTAR pueden no tener folio. Se buscan y se muestran por `compra_id` |

- **Qué filas guarda ahora:** antes solo PENDIENTE, CONCLUIDO y CANCELADO. Ahora guarda todo pedido con estatus
  (`ISNULL(c.Estatus,'') <> ''`), que en la práctica suma los SINAFECTAR: 1,418 → 1,488 filas (+70).
- **Llave primaria:** no cambia (`PK_intelisis_pedido (compra_id)`).
- **Llaves foráneas e índices:** ninguno nuevo.
- **Quién la escribe:** `ServicioSincronizacionIntelisis.leerPedidos`. La consulta lleva 17 columnas.

**`intelisis_pedido_partida`** (V97): 1 columna nueva, nula. Ahora también guarda los renglones de los SINAFECTAR.

| Columna | Tipo | Origen en Intelisis | Para qué |
|---|---|---|---|
| `descripcion` | VARCHAR(500) | `Art.Descripcion1`, sin espacios a los lados | Descripción de la medicina en el detalle del pedido y en sanciones por clave |

- **Llave primaria e índices:** no cambian.
- **Quién la escribe:** `leerPartidasPedido`.

### Tablas nuevas

**`intelisis_entrada_pedido_lote`**: los lotes de cada renglón de entrada aplicado a un pedido.

| Columna | Tipo | Origen en Intelisis |
|---|---|---|
| `compra_id` | INT NOT NULL | `SerieLoteMov.ID` (la entrada) |
| `renglon_id` | INT NOT NULL | `SerieLoteMov.RenglonID` |
| `serie_lote` | VARCHAR(50) NOT NULL | `LTRIM(RTRIM(SerieLoteMov.SerieLote))` |
| `cantidad` | DECIMAL(19,4) NOT NULL | Σ `SerieLoteMov.Cantidad` |
| `fecha_caducidad` | DATE NULL | MIN `SerieLoteMov.FechaCaducidad` |
| `fecha_elaboracion` | DATE NULL | MIN `SerieLoteMov.FechaElaboracion` |

- **Llave primaria:** `PK_intelisis_entrada_pedido_lote (compra_id, renglon_id, serie_lote)`.
  - Apunta a la misma llave que `intelisis_entrada_pedido (compra_id, renglon_id)`, pero sin llave foránea: igual que las
    demás copias `intelisis_*`, se borra y se vuelve a llenar en cada sincronización.
  - Dos lotes que solo cambian en mayúsculas se juntan en una fila, porque la base compara sin distinguirlas.
- **Llaves foráneas e índices:** ninguno.
- **Qué guarda:** `SerieLoteMov` del módulo COMS, de las entradas concluidas (que no sean «Pedido Proveedor») desde la
  fecha de la copia. Solo se guardan los renglones que ya están en `intelisis_entrada_pedido`.
  - Trae lote de Ent. Compra Farmacia, Compra Farm Pasivo, Compra Pasivo y Entrada Compra.
  - Las entradas tipo Gasto no registran lote en Intelisis.
- **Por qué no se usó `intelisis_recepcion_lote`:**
  - solo trae Ent. Compra Farmacia de los últimos días configurados, por artículo;
  - no trae la fecha de elaboración;
  - la usan los avisos de lotes de Farmacia, que no deben cambiar.
- **Quién la escribe:** `ServicioSincronizacionIntelisis.leerLotesEntradaPedido`.
- **Quién la lee:** `ServicioPedidosProveedor.articulos`. La une con `intelisis_entrada_pedido` por entrada y renglón
  para saber el pedido, la clave y el folio de la entrada.

**`intelisis_garantia_contrato`**: la garantía de cumplimiento de cada contrato que tiene pedidos copiados.

| Columna | Tipo | Origen en Intelisis |
|---|---|---|
| `contrato_id` | INT NOT NULL | `Contrato.ID` (= `Compra.ContratoID` del pedido) |
| `folio` | VARCHAR(20) NULL | `Contrato.MovID` |
| `estatus` | VARCHAR(15) NULL | `Contrato.Estatus` |
| `tipo_garantia` | VARCHAR(50) NULL | `Contrato.TipoGarantia` |
| `monto_garantia` | DECIMAL(19,4) NULL | `Contrato.MontoGarantia` |
| `monto_contrato` | DECIMAL(19,4) NULL | Σ máximo × costo de las bolsas PENDIENTE o CONCLUIDO del contrato, sin IVA |

- **Llave primaria:** `PK_intelisis_garantia_contrato (contrato_id)`.
- **Llaves foráneas e índices:** ninguno.
- **Qué guarda:** 680 contratos, los que tienen algún «Pedido Proveedor» del almacén de farmacia desde la fecha de la
  copia.
- **Quién la escribe:** `leerGarantias`.
- **Quién la lee:** `ServicioSanciones.garantia`. Compara la garantía con el porcentaje del contrato (tolerancia de $1) y
  suma la pena de todos los pedidos con ese `contrato_id`.

### Dato nuevo en una tabla existente

**`sancion_parametro`** (V97): fila `sanciones.garantia_porcentaje = 10`. Es el porcentaje del monto del contrato que
debe valer la garantía, el mismo de SIGEPA.

### Código de SICOMED que se adaptó

- **Almacén** (`ServicioSincronizacionIntelisis.actualizarPedidosHaero`) solo toma PENDIENTE, CONCLUIDO y CANCELADO
  (constante `ESTATUS_ALMACEN`). Eso aplica en dos lugares:
  - al copiar pedidos a `pedido`;
  - en el cruce `#par_clave` con `pedido_detalle`.

  Así los SINAFECTAR no llegan a Almacén.
- **Trazabilidad** (`ServicioTrazabilidad`, cruce con `intelisis_pedido`): el mismo filtro de estatus.
- **Complemento de V99** (`leerPedidosNoCopiados`): ahora excluye todo pedido con estatus, en vez de solo los tres de
  antes. Así los SINAFECTAR no se cuentan dos veces en las bolsas.
- **Sanciones:** el cálculo salió de Proveedores a un paquete propio, `com.example.backend.sanciones`.
  - `CalculadoraSanciones` es la copia de la de SIGEPA, con el desglose por día y por clave.
  - `ServicioSanciones` da el resumen de cada pedido y el detalle con la garantía.
  - `model/` lleva los records con los mismos nombres de campo que SIGEPA.
  - Proveedores (`ServicioProveedores`) ahora usa `ServicioSanciones`. Su prueba pasó a
    `sanciones/service/CalculadoraSancionesTest`, con dos casos nuevos: desglose por día y por clave, y día inhábil.
- **Módulo nuevo:**
  - backend `com.example.backend.pedidos`: `ServicioPedidosProveedor` y `PedidosProveedorController`. Se llaman así
    porque Almacén ya tiene un `ServicioPedidos`.
  - frontend `supervision/pedidos/`.
  - `TablaReporte` gana la entrada opcional `claseFila`, con la que se pinta el semáforo de cada renglón. Los demás
    reportes no la usan y no cambian.

### Validación (base local, `intelisis_prueba`)

| Qué | Resultado |
|---|---|
| Almacén: `pedido` y `pedido_detalle` contra una foto previa | 835 y 1,540 filas, 0 diferencias |
| Lotes: Σ cantidad por renglón contra `intelisis_entrada_pedido` | 2,340 lotes en 1,978 renglones, 0 diferencias, 0 huérfanos |
| Pedidos comunes con SIGEPA (por folio + proveedor) | 1,487 de 1,487 iguales en estatus, fechas, importe, proyecto, licitación, contrato y resumen de sanción |
| Medicinas, lotes y sanciones de los 1,487 (490 con sanción) | Iguales, incluida la garantía. Solo cambian los ids y los tabuladores que SIGEPA deja al final de claves y descripciones |
| Semáforos, parcial, filtros (búsqueda, contrato, ejercicio, clave, fechas, proyecto), orden, calendario de 12 meses, próximas entregas | Iguales sobre los mismos pedidos |
| Proveedores contra su foto previa | Mismos 218 proveedores y mismas sanciones. Sube el número de pedidos de 53 proveedores: son sus SINAFECTAR |
| Contratos (`comparar_contratos`) | Igual que tras V99 |
| Pruebas `CalculadoraSancionesTest` | Pasan |
| Tiempo de la sincronización | 3.6 s |

**Diferencias que quedan:**

- SIGEPA tiene 295 pedidos PENDIENTE de 2016 a 2023 que SICOMED no copia, porque su copia empieza en 2025. Por eso
  SIGEPA muestra 915 en rojo y SICOMED 620, y el filtro de proveedores de SICOMED tiene 24 menos.
- En 4 renglones, dos entradas del mismo día con el mismo lote y la misma caducidad salen en distinto orden. Son los
  mismos lotes.

---

## V99: Pedidos de otros almacenes en los totales de las bolsas (23/12/2026)

- **Módulo:** Contratos (detalle de Contratos y Partidas de contrato), rol Supervisión.
- **Rama:** `feature/proveedores-sigepa`, la misma de V97 y V98.
- **Estado:** en el commit b6e560d, subido al repositorio de respaldo (`AbelSantJim/fusion-respaldo`). Sin aplicar en producción.
- **Archivo:** `backend/src/main/resources/db/migration/V91__contrato_partida_pedidos_no_copiados.sql`
- **Resuelve:** la diferencia pendiente de V98 (consumo 0 en las claves 060 y totales de bolsa más bajos).

### Tabla ampliada

**`intelisis_contrato_partida`** (V97, V98): se le agregan 2 columnas, las dos nulas.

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

Era la opción que se había anotado en V98. Habría pedido una columna `almacen` en `intelisis_pedido` y un filtro en cada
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

## V98: Contratos, consumo y condiciones de sanción (23/12/2026)

- **Módulo:** Contratos, con sus tres pantallas: Partidas de contrato, Contratos y Consumo de contratos. Por ahora
  solo para el rol Supervisión (`/api/supervision/contratos`); después se repartirán entre las áreas.
- **Rama:** `feature/proveedores-sigepa`, la misma de V97.
- **Estado:** en el commit b6e560d, subido al repositorio de respaldo (`AbelSantJim/fusion-respaldo`). Sin aplicar en producción.
- **Archivo:** `backend/src/main/resources/db/migration/V90__contratos_consumo_y_condiciones_sancion.sql`
- **Primeras vistas en la base de SICOMED:** hasta V97 no había ninguna.

### Tabla ampliada

**`intelisis_contrato_partida`** (V97): se le agregan 2 columnas, las dos nulas.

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

**Diferencia pendiente de decidir** (resuelta en V99): el consumo de las partidas de almacén (claves 060) da 0 en SICOMED.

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

## V97: Proveedores, contratos y sanciones (23/12/2026)

- **Módulo:** Proveedores, solo para el rol Supervisión (`/api/supervision/proveedores`).
- **Rama:** `feature/proveedores-sigepa`, creada desde `updates`.
- **Estado:** en el commit b6e560d, subido al repositorio de respaldo (`AbelSantJim/fusion-respaldo`). Sin aplicar en producción.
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

- ~~`contrato_condicion_sancion`: días máximos y % de pena por contrato.~~ Ya existe desde V98.
- `decision_orden_suministro`: cancelar o seguir esperando una orden.
- `sancion_expediente`: los oficios.
