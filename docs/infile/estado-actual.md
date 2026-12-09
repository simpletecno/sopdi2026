# Certificación FEL con Infile — estado actual

## Estado después de los cambios (2026-12-08)

Las secciones 1 a 7 de abajo son el análisis original del 2026-12-04 y se conservan como historia: describen el comportamiento **anterior**. Esta sección describe el código ya implementado en la rama `Jose_abril` (**sin desplegar**; el despliegue requiere aplicar antes la migración, ver `pruebas-manuales.md`).

### Flujo nuevo

Todas las pantallas (pagos de cuotas, factura de venta, nota de crédito, exención de IVA y anulación) certifican por un único punto: `extras/infile/CertificacionFel.certificar`. Cada pantalla crea un `InfileClient` nuevo por llamada y le pasa un `IntentoFel` (pantalla, tipo de documento, identificador, NIT, monto, UUID de referencia, usuario, estado de éxito).

```
1. Revisar bloqueo: ¿hay una fila ENVIANDO/INDETERMINADA, o certificada desde pantalla y sin contabilizar,
   con la misma llave?                                                          → BLOQUEADA, no se envía
2. INSERT de la fila con Estado = ENVIANDO (antes de enviar)
3. InfileClient envía y se clasifica la respuesta (CertificacionResultado)
4. UPDATE de la MISMA fila con el resultado:
     INGRESADO / ANULADO  (certificado)     RECHAZADA (Infile/SAT rechazó)
     NO_ENVIADA (falló antes de enviar)     INDETERMINADA (se envió y no se sabe)
5. Si certificó: la pantalla hace la contabilidad en su propia transacción (Transaccion.ejecutar)
   y, si termina bien, marca ContabilizadoEn = NOW() en la misma fila
6. PDF: se intenta bajar (InfileClient.descargarPdf, con timeouts); si falla, solo se avisa
```

- **Una sola tabla, una fila por envío**: `certificado_fel_infile` (migración `src/main/resources/certificado_fel_infile_setup.sql`). Incluye `Estado`, `Pantalla`, `TipoDocumento`, `NitReceptor`, `Monto`, `UuidReferencia`, `IdUsuario`, `HttpStatus`, `XmlEnviado`, `Error`, `ContabilizadoEn`, `ResueltoPor`, `MotivoResolucion`. `Fecha` pasó a `FechaCertificacion` (admite NULL) y se agregó `FechaEmision`.
- **Documentos válidos** = `Estado IN ('INGRESADO','ANULADO')`. **Contabilidad pendiente** = esos estados con `ContabilizadoEn IS NULL AND Pantalla IS NOT NULL`.
- **Un resultado incierto nunca se reintenta solo**: la fila `ENVIANDO`/`INDETERMINADA` bloquea un nuevo envío del mismo documento (empresa + tipo + NIT + monto + referencia) hasta resolverla a mano con `docs/sql/fel-infile-resolver-intento.sql`.
- **Los botones se deshabilitan** mientras se procesa; una excepción de `certificar` tras certificar deja la fila en `ENVIANDO` (bloquea y se resuelve) y la pantalla muestra el UUID.
- La contabilidad ya no puede quedar a medias en silencio: va en una transacción; si falla, el DTE queda `INGRESADO` con `ContabilizadoEn` NULL y el usuario ve "Documento certificado y registrado (UUID …), pero la contabilidad falló; avise.".
- Las facturas sin FEL ya no insertan una fila vacía en `certificado_fel_infile`.
- La API (`api/PagoFacturaBackend`) usa el nombre de columna nuevo (`FechaCertificacion`); su lógica no cambió.
- Credenciales del `Emisor`: no se registran en logs ni en la tabla; las cabeceras HTTP no se guardan.

### Escenarios F1–F9: qué corrige cada tarea

| # | Estado | Corregido por |
|---|---|---|
| F1 Rechazo sin registro | Corregido | Tarea 4–5 (repositorio y servicio guardan `RECHAZADA` con la respuesta) y Tareas 6–10 (pantallas). |
| F2 Fallo antes de enviar | Corregido | Tarea 5: fila `NO_ENVIADA` con `Error`; se puede reintentar. |
| F3 Fallo después de enviar tratado como rechazo | Corregido | Tarea 1 (clasificación y respuesta incompleta → `INDETERMINADA`) y Tarea 5 (bloqueo hasta resolver). Pendiente la carrera entre sesiones (ver limitaciones). |
| F4 Falla el PDF | Corregido | Tarea 2 (`descargarPdf` con timeouts, escritura a temporal, sin `Notification`) y Tarea 6 (el PDF ya no impide guardar). |
| F5 Falla un INSERT contable | Corregido | Tarea 6 (cuotas: el certificado ya no se pierde en el rollback) y Tareas 11, 12 y 13 (transacción por pantalla; `ContabilizadoEn` solo si terminó bien). |
| F6 Falla el INSERT del certificado | Corregido | Tarea 3 (`Descripcion` a 255, utf8mb4) y Tarea 4 (`PreparedStatement`, recorte de textos). |
| F7 Anulación con resultado incierto | Corregido | Tarea 10 (misma ruta que los demás: `INDETERMINADA` y bloqueo). |
| F8 NPE en anulación exitosa | Corregido | Hotfix 2026-12-08 y Tarea 10 (el INSERT concatenado desapareció). **Falta desplegar**; las anulaciones hechas desde 2026-09-17 en producción siguen pendientes de revisar (diagnóstico d del plan). |
| F9 NC con fecha ilegible | Corregido | Tarea 3 (`FechaCertificacion` admite NULL) y Tareas 5 y 8. |

### Limitaciones conocidas y pendientes

- **Carrera entre sesiones.** El `SELECT` de bloqueo y el `INSERT` de `ENVIANDO` no son atómicos: dos sesiones distintas que certifiquen el mismo documento al mismo tiempo pueden enviar ambas y duplicar el DTE. Dentro de una sesión no ocurre. Arreglo posible: `GET_LOCK` de MariaDB o `SELECT … FOR UPDATE` alrededor de revisión + registro.
- **Bloqueo por contabilidad pendiente (corregido en la revisión final, 2026-12-08).** El bloqueo también considera las filas `INGRESADO`/`ANULADO` con `ContabilizadoEn IS NULL AND Pantalla IS NOT NULL`, así que un documento certificado cuya contabilidad falló ya no permite emitir un segundo DTE. Costo aceptado: un documento legítimamente distinto con la misma empresa + tipo + NIT + monto + referencia queda bloqueado hasta marcar la contabilidad pendiente con (b) de `fel-infile-resolver-intento.sql`. Los certificados ya contabilizados, los históricos y los de la API (sin `Pantalla`) no bloquean; cada pantalla conserva su propia validación de "ya certificado". Además: en pagos de cuotas, tras un fallo contable con DTE certificado, "Pagar Cuotas" queda deshabilitado y la boleta se limpia; en los formularios, un fallo del correo de alerta (`enviarAlertaError` atrapa cualquier excepción) ya no impide cerrar la ventana. El bloqueo no compara montos `NULL`.
- **Fallo de red al conectar (corregido en la revisión final).** `InfileClient` conecta (`conn.connect()`) antes de marcar el envío como iniciado: DNS, conexión rechazada o timeout de conexión quedan `NO_ENVIADA` (se puede reintentar), no `INDETERMINADA`. Un timeout de lectura después de enviar sigue siendo `INDETERMINADA`.
- **Mensajes.** `BLOQUEADA` dice "pendiente de resolver … resultado desconocido o contabilidad pendiente"; `NO_ENVIADA` sin excepción muestra "motivo local (datos incompletos)" en vez de `null`.
- **Despliegue.** Ventana fuera de horario, sin nadie certificando entre la migración y la recarga de clases (ver `pruebas-manuales.md`, "Orden de despliegue"). `deploy-classes` copia todo `target/classes`: confirmar que no viajan otros cambios sin commit.
- **[PENDIENTE] Zona horaria de la JVM de Tomcat en producción.** `FechaCertificacion` y `FechaEmision` se escriben con la zona de la JVM; confirmar que es `America/Guatemala`.
- **[PENDIENTE] Antes de desplegar:** pasar un `JsonResponse` real de anulación (filas anteriores al 2026-09-17) por `CertificacionResultado.analizar` y confirmar que sale `CERTIFICADA`; correr la migración y un ciclo de `certificar` en una copia con MariaDB 10.11.
- **Exención de IVA (preexistente).** `xmlRequest`, `xmlResponse` y `fechaYHoraCertificacion` nunca se asignan, por lo que se escribe la cadena `'null'` en esos campos.
- **Fixtures sintéticos.** Las pruebas de `InfileClient`/`CertificacionFel` usan respuestas JSON inventadas, sobre todo la anulación (`anulacionExitosaEsCertificada`). Reemplazarlas por respuestas reales anonimizadas (Tarea 0, pasos 2–3, a cargo del usuario).
- **Migración probada solo en MariaDB 12.2.** Producción es 10.11: probar el script allí (en una copia) antes de aplicarlo.
- **Charset.** Antes de migrar, revisar acentos en `Descripcion`, `InformacionAdicional` y `JsonResponse`: si ya hay doble codificación (UTF-8 guardado en `latin1`), la conversión a `utf8mb4` la duplicaría. Correr el script con cliente `--default-character-set=utf8mb4`.
- **Consultas de diagnóstico (Tarea 0).** `docs/sql/diagnostico-fel-infile.sql` está sin correr en producción: falta saber si ya hay DTE sin registro o duplicados, y cuántas anulaciones quedaron sin reflejar desde 2026-09-17.
- **PDF.** Decisión del usuario (2026-12-08): el PDF se sobrescribe al descargar con éxito y, si falla, solo se informa. La estrategia de descarga/reintento posterior (volver a obtenerlo con el UUID) se diseña después. Hoy un PDF caído deja la ruta vacía.
- **Sin conciliación automática.** Los `INDETERMINADA` se resuelven a mano. **[PENDIENTE]** averiguar si Infile ofrece consulta de estado por identificador. Una pantalla de conciliación requiere una fila nueva en `opcion_menu` (fuera de alcance).
- **Pendientes menores del ledger** (conviene revisar):
  - Una anulación guarda en `Monto` el `MontoDocumento` de la partida, que puede ser el monto sin IVA (solo informativo).
  - `FacturaVentaAnularForm`: el NPE con `ArchivoNombre` NULL quedó corregido (se omite la descarga con el WARNING de PDF, y `InfileClient.descargarPdf` devuelve `null` si falta ruta o UUID); el cierre sigue siendo silencioso si la fila no tiene UUID.
  - `IntentoFel` no valida que `estadoCertificado` sea `INGRESADO` o `ANULADO`; `Saldo`/`Creditos` no se recortan.
  - Una respuesta incompleta puede guardar serie `''` o número 0 (lo cubre `validarDte`).
  - Si falla `getGeneratedKeys` o el guardado de una `RECHAZADA`, la fila queda `ENVIANDO` (se resuelve con (a), (d) y (e) del SQL).
  - El log `SEVERE` de un fallo de guardado incluye el `xml_certificado` en base64.
  - `cambiarEstatusToken` traga su propio error dentro de la transacción (un token podría quedar sin consumir); si falla `marcarContabilizado`, el WARNING puede quedar tapado por el aviso de éxito.
  - Temporales `pdf-*.tmp` huérfanos si la JVM muere durante una descarga.
  - Queda sin tocar el resto del SQL concatenado de esas pantallas (pasar a `PreparedStatement` es trabajo aparte).

---

## Análisis original (2026-12-04)

Fecha del análisis: 2026-12-04 (describe el comportamiento anterior a los cambios). Rama `Jose_abril` (con cambios sin confirmar en `PagosCuotasInfileView`).
Objetivo de este documento: describir cómo funciona hoy la certificación con Infile y **por qué no queda nada guardado cuando algo falla**. No propone cambios; eso va en `plan.md`.

## 1. Piezas

| Pieza | Archivo | Papel |
|---|---|---|
| Cliente HTTP | `extras/infile/InfileClient.java` | Arma el XML del DTE, lo envía a Infile y expone la respuesta con getters (`getResultado`, `getUUID`, `getSerie`, …). |
| Clasificador | `extras/infile/CertificacionResultado.java` | Distingue `CERTIFICADA`, `RECHAZADA`, `LOCAL` (no se llegó a enviar) e `INDETERMINADA` (se envió y no se sabe). **Solo lo usa la API REST.** |
| Pago de cuotas | `extras/PagosCuotasInfileView.java` | FACT o RDON desde cuotas. |
| Factura de venta | `ventas/FacturaVentaInfileForm.java` | FACT. |
| Nota de crédito | `ventas/NotaCreditoVentaInfileForm.java` | NCRE. |
| Exención de IVA | `ventas/ExencionIvaInfileForm.java` | CIVA. |
| Anulación | `ventas/FacturaVentaAnularForm.java` | Anulación de DTE. |
| API Pago/Factura | `api/PagoFacturaService.java`, `PagoFacturaBackend.java`, `PagoFacturaStore.java` | Ya sigue el patrón correcto (ver §5). |

La URL de Infile está fija en `InfileClient.URL` (`certificador.feel.com.gt`). Si el DTE es de prueba o real lo deciden las credenciales del `Emisor` (de la sesión); el módulo no distingue ambientes.

## 2. Tabla `certificado_fel_infile`

No tiene script `*_setup.sql` en el repo. Definición en producción (2026-12-04):

```sql
CREATE TABLE `certificado_fel_infile` (
  `Id` int(11) NOT NULL AUTO_INCREMENT,
  `Fecha` datetime NOT NULL,
  `Origen` varchar(64) DEFAULT NULL,
  `Descripcion` varchar(64) DEFAULT NULL,
  `Saldo` varchar(50) DEFAULT NULL,
  `Creditos` varchar(100) DEFAULT NULL,
  `AlertasInfile` tinyint(1) DEFAULT NULL,
  `AlertasSat` tinyint(1) DEFAULT NULL,
  `InformacionAdicional` text DEFAULT NULL,
  `UUID` char(36) NOT NULL,
  `Serie` varchar(50) DEFAULT NULL,
  `Numero` bigint(20) DEFAULT NULL,
  `JsonResponse` mediumtext DEFAULT NULL,
  `FechaCreacion` timestamp NULL DEFAULT current_timestamp(),
  `CodigoPartida` varchar(15) DEFAULT NULL,
  `IdEmpresa` int(11) DEFAULT NULL,
  `Estado` varchar(16) DEFAULT NULL,
  PRIMARY KEY (`Id`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
```

Lo que importa para los fallos:

- **Solo guarda éxitos.** `UUID NOT NULL` y los únicos `Estado` que se usan son `INGRESADO` y `ANULADO`. No hay dónde registrar un rechazo o un intento con resultado desconocido.
- **No guarda el XML enviado** ni el identificador mandado a Infile (salvo que coincida con `CodigoPartida`).
- **`Descripcion varchar(64)`**: producción usa `STRICT_TRANS_TABLES` (confirmado el 2026-12-04), así que una descripción de más de 64 caracteres **hace fallar el INSERT**; no se trunca.
- **`latin1`**: caracteres fuera de latin1 en la respuesta (por ejemplo comillas tipográficas o emoji en nombres) pueden fallar o guardarse como `?`.
- **Sin índices** en `UUID`, `CodigoPartida` ni `IdEmpresa`: nada impide duplicados y las búsquedas recorren toda la tabla.
- **Quién la lee:** en Java solo la escriben los formularios y la API (`PagoFacturaBackend.java:323` cuenta filas por `IdEmpresa` + `UUID` para no duplicar un DTE ya registrado). No la leen vistas, rutinas, triggers ni reportes externos (confirmado el 2026-12-04).

## 3. Flujo común en los formularios Vaadin

```
1. Reservar CodigoPartida (nextCodigoPartida)  ← se usa como "identificador" en Infile
2. InfileClient.generarXxx(...)  → boolean
3. Si false: Notification + log, return        ← nada se guarda
4. Si true:  bajar PDF, insertar cuenta corriente, partidas, certificado_fel_infile
```

### 3.1 `InfileClient` convierte cualquier fallo en `false`

`InfileClient.generarDocumento` (`InfileClient.java:136-233`):

- `catch (Exception ex)` en la línea 223 atrapa todo, hace `printStackTrace` y devuelve `false`.
- Desde la línea 195 (`envioIniciado = true`) un fallo puede ocurrir **después** de que Infile recibió el XML: timeout de lectura (30 s), conexión cortada, respuesta que no es JSON (un HTML 502, por ejemplo) o `getErrorStream()` nulo (NPE en la línea 205). En esos casos Infile pudo haber certificado el DTE, pero el formulario recibe `false` y lo trata como "no certificado".
- La línea 205 lee la respuesta sin charset (`new InputStreamReader(responseStream)`), es decir con el charset por defecto de la JVM. En Windows eso daña los acentos.
- `conn` es un campo de la instancia. En `generarAnulacion` (líneas 458 y 527) una variable local con el mismo nombre lo tapa: el `finally` desconecta el campo y no la conexión que se usó.
- `obtenerDTEPdf` (líneas 533-627) llama a `Notification.show`, lo que ata el cliente HTTP a Vaadin. Además no cierra `inputStream` ni `fos` (fuga de descriptores) y, si hay `ConnectException` a mitad de la descarga, devuelve el archivo incompleto como si estuviera bien.
- `generarDocumentoBaseDetallado` sí usa `CertificacionResultado`, pero ningún formulario lo llama.

### 3.2 Por formulario

| Flujo | Si Infile rechaza | Si hay error de red después de enviar | Si falla algo después de certificar |
|---|---|---|---|
| **Pago de cuotas** (`PagosCuotasInfileView.java:400-430`, `930-995`) | Aviso "No se pudo certificar", sin registro. | Se trata como rechazo. Cada clic llama a `reservarCodigosPartida()` (línea 416), así que **el reintento usa otro identificador** y puede crear un segundo DTE. | **PDF:** si `obtenerDTEPdf` devuelve `null` se lanza la excepción **antes** de abrir la transacción (líneas 935-939): DTE certificado y nada guardado. **BD:** `certificado_fel_infile` se inserta dentro de la misma transacción que partidas y cuotas (línea 962). Si una falla, el `rollback` borra también el registro del DTE. En ambos casos solo queda un aviso en pantalla con el UUID. |
| **Factura de venta** (`FacturaVentaInfileForm.java:825-850`, `1010-1445`) | Aviso + log con `getDescripcionErrores()`, sin registro. | Igual que arriba. El código de partida se reserva dentro de `datosValidos()` (línea 955), una vez por intento. | Sin transacción: cada INSERT se confirma solo. Si falla la cuenta corriente se ignora y sigue (línea ~1065). Si fallan las partidas, se notifica y **de todas formas** inserta el certificado (línea 1403). El INSERT del certificado concatena valores: un `'` en `getRespuesta()`, `getDescripcion()` o `getInformacionAdicional()` rompe el SQL. |
| **Nota de crédito** (`NotaCreditoVentaInfileForm.java:793-825`, `987-1185`) | Aviso "Error datos FEL!" + log INFO, sin registro. | Igual. | Mismo patrón que la factura: sin transacción, errores de cuenta corriente y partidas tragados, SQL concatenado. Usa `getFechaHoraCertificacion()` como `Fecha`; los otros flujos usan `getFechaHoraEmision()`. Si esa fecha es `null`, el INSERT puede fallar (`Fecha NOT NULL`). |
| **Exención de IVA** (`ExencionIvaInfileForm.java:980-1060`, `808-945`) | Aviso + log, sin registro. | Igual. | `insertarDocumentoElectronico` se llama **después** del INSERT de la exención y dentro del mismo `try` (línea 917). Si la exención falla, el CIVA certificado no se registra. SQL concatenado. |
| **Anulación** (`FacturaVentaAnularForm.java:205-360`) | Aviso + log, sin registro. | Igual: con un timeout la anulación puede haberse aplicado en la SAT y en SOPDI la factura sigue vigente. | SQL concatenado. El registro se guarda con `Estado='ANULADO'` y luego se actualizan la partida y la cuota en pasos separados, sin transacción. |

## 4. Escenarios de fallo identificados

| # | Escenario | Qué pasa hoy | Riesgo |
|---|---|---|---|
| F1 | Infile rechaza (errores de validación) | Sin registro; la respuesta solo queda en el log de Tomcat. | Sin trazabilidad: no se puede ver qué se intentó, cuándo ni quién. |
| F2 | Error de red o timeout **antes** de enviar | `false`; se trata como rechazo. | Bajo: no hubo DTE. |
| F3 | Error de red, timeout, respuesta no JSON o NPE **después** de enviar | `false`; se trata como rechazo. | **Alto:** el DTE puede existir en la SAT sin registro local; un reintento con otro identificador lo duplica. |
| F4 | Certificado, pero falla la descarga del PDF | Pago de cuotas: no guarda nada. Los demás formularios siguen. | **Alto** en cuotas. |
| F5 | Certificado, pero falla un INSERT contable | Cuotas: rollback que borra el certificado. Demás: estado parcial. | **Alto:** DTE sin registro o contabilidad incompleta. |
| F6 | Certificado, pero el INSERT del certificado falla (comilla, longitud, charset, fecha nula) | Sin registro del DTE. | **Alto.** |
| F7 | Anulación con resultado incierto | Igual que F3. | Alto: factura anulada en la SAT y vigente en SOPDI. |
| F8 | Anulación **exitosa** | El INSERT usa `infileClient.getFechaHoraEmision()`, pero ese campo solo se llena en `generarDocumento`, nunca en `generarAnulacion`. Con el cliente recién creado (`FacturaVentaAnularForm.java:70`) vale `null`, y `Fechas.getFechaYYYYMMDDHHMMSS(null)` lanza NPE (`calendar.setTime(null)`). El `catch` externo muestra "ERROR AL CERTIFICAR ANULACION…": no se registra el certificado y no se actualizan ni la partida ni la cuota. | **Alto:** en la SAT la factura queda anulada y en SOPDI sigue vigente. **Confirmado (2026-12-04):** es una regresión del commit `35795a3` (2026-09-17), que cambió `getFechaHoraCertificacion()` por `getFechaHoraEmision()` en el INSERT de la anulación. Producción tiene 13 filas `ANULADO` y la última es del 2026-07-23. Toda anulación hecha desde que se desplegó ese commit está anulada en la SAT y no en SOPDI (ver diagnóstico d del plan). **Corregido en código el 2026-12-08** (vuelve a usar `getFechaHoraCertificacion()`); falta desplegar. Si esa fecha no se puede leer, el NPE sigue siendo posible (igual que F9); la Tarea 4 del plan lo elimina. |
| F9 | Nota de crédito con fecha de certificación ilegible | `getFechaHoraCertificacion()` devuelve `null` y se produce el mismo NPE. | Medio. |

## 5. Lo que ya está bien: la API Pago/Factura

`PagoFacturaService` ya resuelve estos problemas y sirve de modelo:

- Registra la operación **antes** de enviar (`PREPARADA` y después `ENVIANDO`) en `api_pago_factura_operacion`, con historial en `api_pago_factura_evento` (`resources/api_pago_factura_setup.sql`).
- Clasifica la respuesta con `CertificacionResultado` y guarda `CERTIFICADA`, `RECHAZADA`, `INVALIDA` o `INDETERMINADA` junto con la respuesta.
- Si encuentra una operación que quedó en `ENVIANDO`, la marca `INDETERMINADA`; no la reenvía.
- Para reintentar un `INDETERMINADA` hace falta una resolución administrativa explícita (`REINTENTO_AUTORIZADO`) o confirmar el DTE por conciliación (`validarDte`).
- Las escrituras contables y el estado `COMPLETADA` se confirman en una sola transacción.

## 6. Pruebas existentes

Ninguna cubre `InfileClient`, `CertificacionResultado` ni los formularios. `PagoFacturaRegressionTest` cubre la API.

## 7. Pendientes de este análisis

- Resuelto: `sql_mode` incluye `STRICT_TRANS_TABLES`.
- Resuelto: nada fuera de Java lee `certificado_fel_infile`.
- Parcial: según el usuario, Infile exige un `identificador` nuevo en cada envío y probablemente rechaza uno repetido. Por eso reintentar con el mismo identificador no sirve para resolver un resultado incierto. **[PENDIENTE]** Confirmarlo con la documentación de Infile.
- **[PENDIENTE]** Si producción ya tiene DTE sin registro o duplicados. Se revisa con las consultas de diagnóstico del plan.
