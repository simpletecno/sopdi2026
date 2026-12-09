# Pruebas manuales — certificación FEL con Infile

Cubren las cinco pantallas que certifican con Infile y que ahora registran cada envío en `certificado_fel_infile`. Complementan las pruebas automáticas (`mvn -o test`), que no tocan Infile ni las pantallas.

## Advertencia: solo existe producción

No hay ambiente de pruebas de Infile: lo que decidan las credenciales del `Emisor` es lo que se usa. Por eso:

- Los casos **(1) certificación normal** y **(5) fallo de PDF** generan **DTE reales**. Hacerlos con el **monto mínimo** posible y **anular** el documento después (caso de Anulación).
- Los casos de fallo contable (sección 6) requieren una base de datos de prueba o un fallo provocado a propósito; **no** forzarlos en la base de producción.
- Los casos (2) rechazo y (3) sin red no generan DTE. (4) doble clic no debe generar más de uno.
- Empezar por la pantalla de menor riesgo y revisar la tabla después de cada caso.

## Orden de despliegue

El renombre `Fecha` → `FechaCertificacion` hace que las clases viejas dejen de poder escribir en la tabla, y las nuevas no funcionan sin la migración. Entre la migración y la recarga de las clases **nadie puede certificar** (ni pantallas ni API):

- Clases viejas + tabla migrada: la pantalla certifica en Infile y luego falla con `Unknown column 'Fecha'`; el DTE queda en la SAT sin nada en SOPDI.
- Clases nuevas + tabla sin migrar: las pantallas fallan antes de enviar (no se certifica nada), pero la API certifica y luego falla su `INSERT`.

Por eso se hace **fuera de horario**, con los usuarios de FEL fuera del sistema (sin facturación), en este orden y sin pausas entre los pasos 3 y 4:

1. **Respaldo** de la tabla en las dos bases: `CREATE TABLE certificado_fel_infile_bak_20261207 AS SELECT * FROM certificado_fel_infile;` (más un respaldo normal de la base).
2. **Paso previo** (solo lectura) en las dos bases: el inicio de la Parte 2 de `src/main/resources/certificado_fel_infile_setup.sql` (revisar `quedarian_null` y `fecha_no_parseable`; comparar `SELECT Estado, COUNT(*) … GROUP BY Estado` y `SHOW CREATE TABLE certificado_fel_infile` entre las dos bases). Revisar también acentos (ver "Antes de migrar" en `estado-actual.md`). Correr el cliente con `--default-character-set=utf8mb4`.
3. **Migración en las DOS bases** (`sopdi` y la de `sopdi_fundamex`), con el cliente de línea de comandos, una por una.
4. **Inmediatamente, desplegar las clases** (`mvn compile` + `deploy-classes`), que recarga `sopdi` y `sopdi_fundamex` juntas. La Fase 2 se despliega **completa** (las cinco pantallas y la API), nunca parcial. **Ojo:** `deploy-classes` copia todo `target/classes`, así que cualquier otro cambio sin commit del árbol de trabajo (por ejemplo `compras/OrdenCompraForm`, `OrdenCompraParcial`) se despliega también; confirmarlo con `git status` antes de desplegar.
5. Verificación del script: `SELECT COUNT(*) total, SUM(FechaCertificacion IS NULL) sin_fecha, SUM(ContabilizadoEn IS NULL) sin_contabilizar FROM certificado_fel_infile;`
6. Correr los casos de este documento y, al terminar, `docs/sql/fel-infile-resolver-intento.sql` (a) y (b): no deben quedar filas sin resolver ni certificados sin contabilidad por las pruebas.

Reversión: sección final del script de migración (solo si hay que volver a las clases anteriores).

## Cómo provocar cada caso

| Caso | Cómo |
|---|---|
| Rechazo | NIT receptor inválido, o (en NC/exención/anulación) un documento base inválido o un UUID ya anulado. |
| Sin red | Desconectar la red del servidor o apuntar el DNS de `certificador.feel.com.gt` a un host inválido en el equipo de prueba. Debe fallar **antes** de enviar. |
| Resultado incierto | Cortar la red **después** de enviar (timeout de lectura, 30 s). Difícil de reproducir en producción; ver las pruebas automáticas de `InfileClient`/`CertificacionFel`. |
| Fallo de PDF | Bloquear la ruta `DTE_PATH`/`ArchivoNombre` (sin permiso) o la URL de descarga. |
| Doble clic | Hacer clic dos veces rápido en el botón de la pantalla. |

Después de cada caso, mirar la fila:

```sql
SELECT Id, Estado, Pantalla, TipoDocumento, CodigoPartida, UUID, Serie, Numero, FechaCertificacion,
       FechaEmision, ContabilizadoEn, Error, MotivoResolucion
FROM certificado_fel_infile WHERE IdEmpresa = :IdEmpresa ORDER BY Id DESC LIMIT 5;
```

Mensajes esperados: la columna "Pantalla" indica lo que ve el usuario; los textos entre comillas son los del código.

## 1. Pagos de cuotas (`extras/PagosCuotasInfileView`, `Pantalla = PAGOS_CUOTAS`)

| # | Pasos | Mensaje en pantalla | Fila en `certificado_fel_infile` |
|---|---|---|---|
| 1 | Pagar cuotas con monto mínimo (FACT o RDON). | "RECIBO/FACTURA … GENERADA EXITOSAMENTE". | `INGRESADO`, UUID/Serie/Numero llenos, `ContabilizadoEn` lleno. |
| 2 | Pagar con un NIT inválido. | ERROR "Infile rechazó el documento: …". | `RECHAZADA`, `JsonResponse` guardado, sin contabilidad, `ContabilizadoEn` NULL. |
| 3 | Pagar sin red (DNS, conexión rechazada o timeout de conexión). | WARNING "No se pudo certificar el documento en Infile: …" (o "motivo local (datos incompletos)" si no hubo excepción). | `NO_ENVIADA`, `Error` lleno, sin contabilidad. Se puede reintentar. |
| 4 | Doble clic en pagar. | Botón deshabilitado; un segundo envío da ERROR "Hay un envío anterior a Infile pendiente de resolver (identificador …): resultado desconocido o contabilidad pendiente. No reintente; avise a contabilidad.". | Una sola fila `INGRESADO`. |
| 5 | Bloquear la descarga del PDF. | WARNING de PDF; el pago continúa. | `INGRESADO` con `ContabilizadoEn` lleno; el PDF queda sin archivo. |
| 6 | Fallo contable tras certificar (BD de prueba): hacer fallar un INSERT de partidas/cuotas. | ERROR "Documento certificado y registrado (UUID …), pero la contabilidad falló; no reintente el pago, avise."; la boleta se limpia y "Pagar Cuotas" queda deshabilitado. Un nuevo intento del mismo cliente y monto (al reabrir la pantalla) da bloqueo hasta marcar la contabilidad en (b). | `INGRESADO`, `ContabilizadoEn` NULL (aparece en (b) del script de resolución). Rollback: sin partidas ni cuotas nuevas. |
| 7 | Resultado incierto (cortar red tras enviar). | ERROR "No se pudo confirmar si Infile certificó …". No reintentar. | `INDETERMINADA`; un nuevo intento da bloqueo. Resolver con el script. |

## 2. Factura de venta (`ventas/FacturaVentaInfileForm`, `Pantalla = FACTURA_VENTA`)

| # | Pasos | Mensaje en pantalla | Fila |
|---|---|---|---|
| 1 | Grabar una factura FEL con monto mínimo. | "DOCUMENTO CERTIFICADO FEL OK!", "FACTURA VENTA GENERADA EXITOSAMENTE.", la ventana cierra y la lista se refresca. | `INGRESADO`, UUID/Serie/Numero, `ContabilizadoEn` lleno. |
| 2 | NIT inválido. | ERROR "Infile rechazó el documento: …"; ventana abierta, botón habilitado. | `RECHAZADA`; sin partidas ni cuenta corriente. |
| 3 | Sin red. | WARNING "No se pudo certificar el documento en Infile: …". | `NO_ENVIADA`; se puede reintentar. |
| 4 | Doble clic en Grabar. | Botón deshabilitado; segundo envío: ERROR de envío anterior. | Una sola fila `INGRESADO`. |
| 5 | Bloquear PDF. | WARNING "No se pudo descargar el PDF; se puede volver a obtener desde la lista de facturas". | `INGRESADO` con `ContabilizadoEn`; `Archivo` vacío. |
| 6 | Resultado incierto. | ERROR "No se pudo confirmar si Infile certificó … No reintente". | `INDETERMINADA`; el siguiente intento se bloquea. |
| 7 | Factura **sin FEL** (toggle apagado o sin `FelUser`), con UUID manual. | Igual que antes: aviso de éxito. | **Ninguna fila** (antes se insertaba una vacía). Cuenta corriente y partida creadas. |
| 8 | Fallo contable con FEL (BD de prueba; p. ej. `IdNomenclatura` inválida). | Un solo ERROR "Documento certificado y registrado (UUID …), pero la contabilidad falló; avise."; correo de alerta; ventana cerrada. | `INGRESADO`, `ContabilizadoEn` NULL. Rollback: ninguna fila de cuenta corriente ni partida con ese `CodigoPartida`. |
| 9 | Fallo contable sin FEL. | Un ERROR "HA OCURRIDO UN ERROR DE BASE DE DATOS : …"; ventana abierta, Grabar habilitado. | Sin fila; sin filas parciales. |
| 10 | (Opcional) Fecha de más de 30 días con token. | En éxito, el token queda `UTILIZADO` con el `CodigoPartida`. | — |

## 3. Nota de crédito (`ventas/NotaCreditoVentaInfileForm`, `Pantalla = NOTA_CREDITO`)

| # | Pasos | Mensaje en pantalla | Fila |
|---|---|---|---|
| 1 | NC sobre una factura FEL, monto mínimo. | Aviso de éxito, PDF descargado, ventana cierra, lista refresca. | `INGRESADO`, `TipoDocumento = NCRE`, `UuidReferencia` = UUID de la factura, `ContabilizadoEn` lleno. |
| 2 | Factura base inválida. | ERROR con la descripción; botón habilitado. | `RECHAZADA`; sin contabilidad. |
| 3 | Sin red. | WARNING con el último error. | `NO_ENVIADA`; se puede reintentar. |
| 4 | Doble clic en Grabar. | Botón deshabilitado; segundo envío concurrente: bloqueo con el identificador. | Una sola fila. |
| 5 | Bloquear PDF. | WARNING; la NC se contabiliza igual con `Archivo` vacío. | `INGRESADO` con `ContabilizadoEn`. |
| 6 | Resultado incierto. | ERROR de no confirmación; reintentar da bloqueo. | `INDETERMINADA`. |
| 7 | **Sin FEL** (`modoOg` apagado o sin `FelUser`). | Igual que antes; el token se marca como utilizado. | Ninguna fila. |
| 8 | Fallo contable con FEL (BD de prueba). | ERROR con el UUID, correo de alerta, ventana cerrada. | `INGRESADO`, `ContabilizadoEn` NULL; rollback de `proveedor_cuentacorriente` y `contabilidad_partida`. |
| 9 | Fallo contable sin FEL. | ERROR con el mensaje de la BD; ventana abierta, Grabar habilitado. | Sin fila; rollback. Si falló un INSERT, el token no se consume. |

## 4. Exención de IVA (`ventas/ExencionIvaInfileForm`, `Pantalla = EXENCION_IVA`)

| # | Pasos | Mensaje en pantalla | Fila |
|---|---|---|---|
| 1 | Exención FEL válida, monto mínimo. | Aviso de éxito; ventana cierra y lista refresca. | `INGRESADO`, `TipoDocumento = CIVA`, `UuidReferencia` = UUID de la factura origen, `ContabilizadoEn` lleno; partida guardada y `Referencia = 'NO'` en la partida origen. |
| 2 | Rechazo de Infile. | ERROR con los errores; sin partida; botón habilitado. | `RECHAZADA`. |
| 3 | Sin red. | WARNING con el último error. | `NO_ENVIADA`; sin partida. |
| 4 | Doble clic en Guardar. | Botón deshabilitado; segundo intento bloqueado. | Una sola fila. |
| 5 | Bloquear PDF. | WARNING; el flujo sigue, ruta del PDF vacía. | `INGRESADO` con `ContabilizadoEn`. |
| 6 | **Sin FEL** (toggle apagado o sin `FelUser`). | Igual que antes. | Ninguna fila. |
| 7 | **Validación falla antes de certificar** (moneda DOLARES con tasa 0, partida descuadrada o vacía). | ERROR con el mensaje; ventana abierta. | **Ninguna fila nueva**; no se envió a Infile ni se consumió correlativo. |
| 8 | Fallo contable con FEL (BD de prueba; revocar INSERT en `contabilidad_partida`). | Un ERROR con el UUID; correo de alerta; ventana cerrada. | `INGRESADO`, `ContabilizadoEn` NULL; rollback (sin partida nueva y sin `Referencia = 'NO'`). |
| 9 | Fallo contable sin FEL. | ERROR "Error al insertar la EXENCIÓN IVA : …"; correo; ventana abierta. | Sin fila; rollback. |

## 5. Anulación (`ventas/FacturaVentaAnularForm`, `Pantalla = ANULACION`)

Probar anulando el DTE real que generaron los casos (1) y (5) de las otras pantallas.

| # | Pasos | Mensaje en pantalla | Fila y datos |
|---|---|---|---|
| 1 | Anular una factura de cuota (`cuota == 1`). | "ANULACION DE DOCUMENTO VENTA EXITOSA!" (solo si todo salió bien). | `ANULADO`, `TipoDocumento = ANUL`, `UuidReferencia` = UUID anulado, `FechaEmision` = fecha de anulación, `FechaCertificacion` llena, `ContabilizadoEn` lleno. Partida `ANULADO` con su propio `codigoCC`; partida `codigoCC` original eliminada; `cuotas.MontoPagado` rebajado. PDF de `ArchivoNombre` sobrescrito con la marca de anulado. (Cierra F8.) |
| 2 | Anular con `cuota != 1`. | Éxito. | Solo cambia `Estatus` de la partida; `ContabilizadoEn` lleno. |
| 3 | Rechazo (p. ej. un UUID ya anulado). | ERROR con la descripción. | `RECHAZADA`; la partida no cambia. |
| 4 | Sin red. | WARNING con el error local. | `NO_ENVIADA`; la partida no cambia. |
| 5 | Doble clic / dos usuarios. | Botón deshabilitado; un segundo envío del mismo UUID da bloqueo. | Una sola fila. |
| 6 | Resultado incierto (timeout de lectura). | ERROR de no confirmación. | `INDETERMINADA`; reintentar da bloqueo. Resolver con el script (si se anuló en la SAT: (c), que deja `ANULADO`). |
| 7 | Fallo del PDF. | WARNING; la anulación y la contabilidad quedan bien. | `ANULADO` con `ContabilizadoEn`. |
| 8 | Fallo contable tras certificar (BD de prueba; revocar UPDATE sobre `cuotas`). | ERROR "Documento certificado y registrado (UUID …), pero la contabilidad falló; avise." | `ANULADO` con `ContabilizadoEn` NULL; partida y cuota **sin cambios** (rollback). |
| 9 | Factura sin UUID o sin fila. | Sin acción (sale sin enviar nada). | Ninguna fila. |

## 6. Comprobaciones finales

- `docs/sql/fel-infile-resolver-intento.sql`, (a): sin filas `ENVIANDO` de más de 10 minutos ni `INDETERMINADA` inesperadas.
- Mismo script, (b): sin certificados sin contabilidad, salvo los provocados a propósito (resolverlos).
- Un solo `INGRESADO`/`ANULADO` por documento probado (revisar duplicados con `docs/sql/diagnostico-fel-infile.sql`, consulta a).
- La API (`api/PagoFacturaBackend`) sigue funcionando: su prueba automática `PagoFacturaRegressionTest` cubre el esquema nuevo (columna `FechaCertificacion`).
