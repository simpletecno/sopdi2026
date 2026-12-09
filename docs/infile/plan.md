# Certificación FEL Infile: guardar siempre el resultado — plan de implementación

> **Para agentes:** sub-skill requerida: `superpowers:subagent-driven-development` (recomendada) o `superpowers:executing-plans`. Los pasos usan casillas (`- [ ]`).

**Objetivo:** que cada envío a Infile deje registro en SOPDI, salga bien, mal o con resultado desconocido, y que un DTE certificado no se pierda porque después falló el PDF o la contabilidad.

**Arquitectura:** `certificado_fel_infile` pasa a ser el **único registro** de envíos a Infile. Cada envío crea su fila **antes** de enviar (`Estado='ENVIANDO'`) y esa misma fila se actualiza con el resultado clasificado por `CertificacionResultado`. Si Infile certifica, el estado es `INGRESADO` o `ANULADO`, igual que hoy. Si no, queda `RECHAZADA`, `INDETERMINADA` o `NO_ENVIADA`. Un servicio, `CertificacionFel`, concentra la secuencia bloqueo → registro → envío → resultado, y lo usan las cinco pantallas. El PDF y la contabilidad pasan a ser pasos posteriores que pueden fallar sin borrar el registro. Es el modelo de la API Pago/Factura.

**Tecnología:** Java 11, Vaadin 7.7, MariaDB por JDBC, JUnit 4 + H2 (`MODE=MySQL`), `com.sun.net.httpserver` del JDK para simular Infile (no es una dependencia nueva).

**Spec:** `docs/infile/estado-actual.md` (escenarios F1–F9).

## Restricciones globales

- Java 11: nada de `switch` expresión, text blocks, records ni `Stream.toList()`. Vaadin 7: nada de APIs de Vaadin 8+.
- Sin dependencias nuevas en `pom.xml`. No tocar `web.xml`, `context.xml`, `.properties` ni `.mvn/jvm.config`.
- Cambios mínimos en el código viejo: se respeta su estilo local y no se reformatea ni se limpian imports fuera de lo que se toca.
- Código nuevo según la skill `convenciones-sopdi`: `PreparedStatement` + try-with-resources, filtrar por `IdEmpresa`, `java.util.logging` con la excepción, `Transaccion.ejecutar`.
- `CodigoPartida`/`nextCodigoPartida` no cambian.
- Después de cada tarea: `mvn -o compile` y `mvn -o test`, y se informa el resultado real. `UtileriaCaracterizacionTest` y `PagoFacturaRegressionTest` tienen que seguir pasando.
- **Sin commits ni despliegues** salvo que el usuario los pida en ese momento. Cada tarea termina en un *checkpoint* de revisión.
- El DDL se aplica en **las dos** bases (`sopdi` y la de `sopdi_fundamex`) en la misma ventana en que se despliegan las clases de la Fase 2: el renombre `Fecha` → `FechaCertificacion` rompe las escrituras viejas.
- La Fase 2 se despliega completa (Tareas 4–10A) o no se despliega: una pantalla sin migrar seguiría escribiendo en `Fecha`.
- Infile exige un identificador nuevo por envío. Un intento con resultado incierto **no se reintenta automáticamente**: se bloquea hasta que alguien lo resuelva.
- Las credenciales del `Emisor` nunca se registran en logs ni en la tabla. Las cabeceras HTTP no se guardan; el XML del DTE sí, porque no las contiene.
- **Toda consulta de "documentos válidos" sobre `certificado_fel_infile` filtra `Estado IN ('INGRESADO','ANULADO')`.** Se documenta en `CLAUDE.md` (Tarea 14).

## Decisiones de diseño

| Tema | Decisión | Motivo |
|---|---|---|
| Dónde guardar los intentos | En `certificado_fel_infile`, ampliada: una fila por envío, que se actualiza. | Decisión del usuario (2026-12-07): un solo registro, sin datos repetidos. Nada fuera de SOPDI la lee, y la API solo cuenta filas por `IdEmpresa + UUID`, que en un fallo es `NULL`. |
| Significado de `Estado` | `INGRESADO` y `ANULADO` significan lo mismo que hoy. Se agregan `ENVIANDO`, `NO_ENVIADA`, `RECHAZADA`, `INDETERMINADA` y `RESUELTO_NO_EMITIDO`. | Las filas actuales y las de la API no cambian. |
| Contabilidad pendiente | Columna `ContabilizadoEn`. Pendiente = `Estado IN ('INGRESADO','ANULADO') AND ContabilizadoEn IS NULL AND Pantalla IS NOT NULL`. | `Pantalla IS NOT NULL` limita la consulta al flujo nuevo. Las filas históricas reciben `ContabilizadoEn = FechaCreacion` en la migración. La API escribe el certificado y la contabilidad juntos, así que no aplica. |
| Fechas | **`Fecha` se renombra a `FechaCertificacion`** y admite NULL (vacía si no se certificó). Columna nueva `FechaEmision` (la `FechaHoraEmision` enviada en el DTE; en una anulación, la `FechaHoraAnulacion`). La migración reescribe `FechaCertificacion` de las filas existentes desde `JsonResponse.fecha`; si el JSON no se puede leer, queda NULL. El valor viejo queda solo en el respaldo. | Decisión del usuario (2026-12-08): no necesita el valor histórico de `Fecha`. Hoy `Fecha` mezcla significados: emisión en Factura y Cuotas desde `35795a3` (2026-09-17), certificación en lo demás. Recalcularla desde el JSON la deja con un solo significado. **Consecuencia:** el renombre rompe toda escritura que use `Fecha`, así que DDL y clases se despliegan juntos (ver "Orden de despliegue"). |
| Textos largos y charset | `Descripcion` a 255; `Descripcion`, `InformacionAdicional`, `JsonResponse`, `XmlEnviado` y `Error` en `utf8mb4`. El código recorta `Origen` a 64 y `Descripcion` a 255. | Con `STRICT_TRANS_TABLES`, hoy una descripción larga rompe el INSERT (F6). |
| Qué bloquea un envío | Una fila `ENVIANDO` o `INDETERMINADA` con la misma empresa + `TipoDocumento` + `NitReceptor` + `Monto` + `UuidReferencia`. | Evita duplicar el DTE (F3/F7) sin necesitar el mismo identificador. |
| Cómo se resuelve un bloqueo | A mano, con `docs/sql/fel-infile-resolver-intento.sql`. Si se emitió, **la misma fila** pasa a `INGRESADO` con UUID, serie y número. Si no, pasa a `RESUELTO_NO_EMITIDO`. | No hace falta otra fila. Una pantalla de conciliación requiere una opción de menú nueva y queda fuera de alcance. |
| PDF | Se intenta descargar y, si falla, solo se avisa. | Se puede volver a obtener con el UUID (F4). |
| Contabilidad | Después del registro y en su propia transacción. Si termina bien → `ContabilizadoEn = NOW()`. | F5. |

## Puntos a revisar con cuidado

1. **Respuesta HTTP 200 con `resultado:true` pero sin `uuid`, `serie` o `fecha` válidos** → `INDETERMINADA` (bloquea), nunca `INGRESADO`. Prueba: `CertificacionFelTest.respuestaExitosaIncompletaQuedaIndeterminada`.
2. **Doble clic o dos usuarios a la vez** → el segundo envío encuentra la fila `ENVIANDO` y se bloquea. En las pantallas, el botón se deshabilita mientras procesa. Prueba: `CertificacionFelTest.envioEnCursoBloqueaSegundoEnvio`.
3. **La BD falla al guardar el resultado de un DTE ya certificado** → la fila queda en `ENVIANDO`, y por eso bloquea y se puede resolver. Log `SEVERE` con UUID, serie, número y respuesta completa, y aviso al usuario con el UUID. Prueba: `CertificacionFelTest.fallaAlGuardarResultadoConservaUuid`.
4. **Textos con `'`, acentos o de más de 64 caracteres** → se guardan sin romper el UPDATE. Prueba: `CertificadoFelRepositorioTest.guardaTextosConComillasYLargos`.
5. **La conexión de sesión llega con `autoCommit=false`** → el servicio falla con un mensaje claro **antes** de enviar a Infile. Prueba: `CertificacionFelTest.conexionSinAutocommitNoEnvia`.

---

## Fase 0 — Diagnóstico de datos (no toca código)

### Tarea 0: Consultas de diagnóstico

**Archivos:**
- Crear: `docs/sql/diagnostico-fel-infile.sql`

- [ ] **Paso 1:** Escribir consultas de solo lectura, cada una con un comentario de qué buscar:
  - a) UUID repetido: `GROUP BY IdEmpresa, UUID, Estado HAVING COUNT(*) > 1`.
  - b) Filas `INGRESADO` cuyo `CodigoPartida` no existe en `contabilidad_partida` (DTE sin contabilidad).
  - c) Partidas de `FACTURA VENTA`, `RECIBO CONTABLE VENTA` y `NOTA DE CREDITO VENTA` con `UUID` no vacío sin fila `INGRESADO` (contabilidad sin certificado).
  - d) Anulaciones perdidas por F8: facturas de venta certificadas desde el 2026-09-17 sin fila `ANULADO`, para cruzar con el listado de anuladas de Infile/SAT (la consulta ya se le pasó al usuario el 2026-12-04).
  - e) `MAX(CHAR_LENGTH(Descripcion))` y `MAX(CHAR_LENGTH(Origen))`.
- [ ] **Paso 2:** El usuario corre el script en las dos bases y comparte los conteos. Los resultados se anotan en `estado-actual.md` §7.
- [ ] **Paso 3:** El usuario extrae de `JsonResponse` un ejemplo **anonimizado** de cada caso: FACT, NCRE y CIVA certificadas y una anulación (las 13 filas `ANULADO` sirven). Se guardan en `src/test/resources/infile/` como `fact-certificada.json`, `ncre-certificada.json`, `civa-certificada.json` y `anulacion-certificada.json`. Si algún rechazo quedó en el log de Tomcat, se guarda como `rechazo.json`. Mientras no estén, las pruebas usan un JSON sintético como `certificado()` de `PagoFacturaRegressionTest`; solo `anulacionExitosaEsCertificada` necesita el ejemplo real.
- [ ] **Checkpoint:** revisar con el usuario. Si (b), (c) o (d) devuelven filas, se agrega aparte una tarea de corrección de datos.

## Fase 1 — Cliente Infile confiable (sin DDL; se puede desplegar sola)

### Tarea 1: `InfileClient` informa qué pasó en cada envío

**Archivos:**
- Modificar: `src/main/java/com/simpletecno/sopdi/extras/infile/InfileClient.java`
- Crear: `src/test/java/com/simpletecno/sopdi/extras/infile/InfileClientTest.java`

**Interfaces:**
- Produce:
  - `InfileClient(Emisor emisor, String url)`: constructor package-private para pruebas. El constructor público delega con `URL`.
  - `public CertificacionResultado getUltimoResultado()`: `CertificacionResultado.analizar(respuesta, ultimoHttp, envioIniciado)` del último `generar*`, **anulación incluida**.
  - `public String getUltimoXml()`: el XML enviado (`null` si no se llegó a armar).
  - `public String getUltimoError()`: `clase: mensaje` de la excepción atrapada, o `null`.
  - `void cargarRespuesta(String json, int http)`: package-private, para pruebas. Llena `respuesta`, `ultimoHttp`, `envioIniciado=true` y `jsonRespuesta`.
- Los métodos `boolean` actuales mantienen su firma y su resultado.

- [ ] **Paso 1: Pruebas que fallan.** Con un `HttpServer` del JDK en `127.0.0.1:0` que responde según el caso:
  - `certificacionExitosaEsCertificada`: 200 + `fact-certificada.json` → `generarDocumentoBase(...)` devuelve `true`, tipo `CERTIFICADA`, `getUltimoXml()` contiene `<dte:GTDocumento`.
  - `rechazoExplicitoEsRechazada`: 200 + `{"resultado":false,"uuid":"","cantidad_errores":1,"descripcion_errores":[{"mensaje_error":"NIT inválido"}]}` → `RECHAZADA`, `getDescripcionErrores()` con 1 elemento.
  - `timeoutDespuesDeEnviarEsIndeterminada`: el servidor lee el cuerpo y no responde; el read timeout es de 200 ms → `INDETERMINADA`, `getUltimoError()` contiene `SocketTimeoutException`.
  - `respuestaHtml502EsIndeterminada`: 502 + `<html>Bad Gateway</html>` → `INDETERMINADA`, sin excepción hacia afuera.
  - `errorSinCuerpoNoLanzaNpe`: 500 sin cuerpo → `INDETERMINADA`, `getUltimoError()` **no** contiene `NullPointerException`.
  - `acentosSeLeenEnUtf8`: 200 + `{"resultado":false,"descripcion":"Número inválido",...}` → `getDescripcion()` igual a `"Número inválido"`.
  - `sinProductosEsNoEnviado`: lista vacía → tipo `LOCAL` y el servidor no recibió ninguna petición.
  - `anulacionExitosaEsCertificada`: 200 + `anulacion-certificada.json` → `generarAnulacion(...)` `true`, tipo `CERTIFICADA`.
- [ ] **Paso 2:** `mvn -o test -Dtest=InfileClientTest` → fallan.
- [ ] **Paso 3: Implementación:**
  - El read timeout queda en un campo; 30 000 por defecto y package-private para la prueba.
  - Charset `UTF_8` en las dos lecturas de respuesta.
  - Si `getErrorStream()` es `null`, la respuesta es la cadena vacía.
  - En `generarAnulacion`: quitar el `HttpURLConnection` local que tapa al campo; inicializar `envioIniciado`, `ultimoHttp`, `respuesta` y `jsonRespuesta`; `envioIniciado=true` justo antes de `getOutputStream()`; guardar `ultimoXml`.
  - `generarAnulacion` asigna `fechaHoraEmision = fechaHoraAnulacion`, para que `getFechaHoraEmision()` tenga valor también en anulaciones.
  - Si `JSONObject` falla al leer la respuesta, `respuesta` conserva el texto crudo.
  - Reemplazar `System.out`/`printStackTrace` de esos dos métodos por `LOG.log(Level.SEVERE, ..., ex)` **sin** el XML ni las cabeceras.
  - **[PENDIENTE]** Si `anulacion-certificada.json` no trae `serie`/`numero`, `validarDte` la marcaría `INDETERMINADA`. En ese caso se agrega `CertificacionResultado.validarAnulacion(JSONObject)` (resultado `true` + UUID válido + fecha) y `analizar` recibe el tipo de operación. Se decide con el ejemplo real.
- [ ] **Paso 4:** `mvn -o test` → todo pasa.
- [ ] **Checkpoint.**

### Tarea 2: Descarga de PDF sin UI y sin archivos a medias

**Archivos:**
- Modificar: `src/main/java/com/simpletecno/sopdi/extras/infile/InfileClient.java:533-627`
- Prueba: `InfileClientTest.java`

**Interfaces:**
- Produce: `public static File descargarPdf(String uuid, String rutaDestino)`. No usa Vaadin. Devuelve `null` ante cualquier fallo y borra el archivo parcial. Cierra los streams con try-with-resources. Para la prueba: `descargarPdf(String uuid, String rutaDestino, String urlBase)` package-private.
- `obtenerDTEPdf(String)` y `obtenerDTEPdf(String, String)` se comportan igual que hoy, avisos incluidos, porque los usa `FacturaVentaView` (líneas 349 y 1377). Pasan a delegar en `descargarPdf`.

- [ ] **Paso 1: Pruebas:**
  - `pdfValidoSeGuarda`: `application/pdf` + 10 bytes → el archivo existe y tiene 10 bytes.
  - `contenidoNoPdfDevuelveNull`: `text/html` → `null` y el archivo no existe.
  - `cortePorMitadBorraArchivo`: `Content-Length: 1000`, envía 10 bytes y cierra → `null` y el archivo no existe.
- [ ] **Pasos 2–4:** confirmar que fallan, implementar (una descarga corta se detecta comparando los bytes recibidos con `getContentLengthLong()` cuando es mayor que 0) y `mvn -o test` → pasa.
- [ ] **Checkpoint.**

## Fase 2 — Registro único de envíos (requiere DDL)

### Tarea 3: Ampliar `certificado_fel_infile`

**Archivos:**
- Crear: `src/main/resources/certificado_fel_infile_setup.sql` (la tabla no tenía script)

- [ ] **Paso 1:** El script tiene tres partes con comentarios:
  1. El `CREATE TABLE IF NOT EXISTS certificado_fel_infile` actual (de `estado-actual.md` §2), como referencia y para instalaciones nuevas.
  2. Migración (**correr una sola vez**):

```sql
ALTER TABLE certificado_fel_infile
  COMMENT = 'Registro único de envíos a Infile (FEL): una fila por envío, certificado o no. Documentos válidos = Estado IN (''INGRESADO'',''ANULADO'').',

  -- Columnas existentes: mismo tipo, solo se agrega descripción (y los cambios indicados)
  MODIFY Id int(11) NOT NULL AUTO_INCREMENT
    COMMENT 'Llave de la fila; un envío = una fila',
  CHANGE Fecha FechaCertificacion datetime DEFAULT NULL
    COMMENT 'Fecha y hora en que Infile certificó (campo "fecha" de la respuesta). NULL si no se certificó',
  MODIFY Origen varchar(64) DEFAULT NULL
    COMMENT 'Respuesta Infile: campo "origen"',
  MODIFY Descripcion varchar(255) CHARACTER SET utf8mb4 DEFAULT NULL
    COMMENT 'Respuesta Infile: campo "descripcion" (recortado a 255)',
  MODIFY Saldo varchar(50) DEFAULT NULL
    COMMENT 'Respuesta Infile: control_emision.Saldo (saldo del contrato con Infile)',
  MODIFY Creditos varchar(100) DEFAULT NULL
    COMMENT 'Respuesta Infile: control_emision.Creditos',
  MODIFY AlertasInfile tinyint(1) DEFAULT NULL
    COMMENT 'Respuesta Infile: alertas_infile (1 = Infile reportó alertas)',
  MODIFY AlertasSat tinyint(1) DEFAULT NULL
    COMMENT 'Respuesta Infile: alertas_sat (1 = la SAT reportó alertas)',
  MODIFY InformacionAdicional text CHARACTER SET utf8mb4 DEFAULT NULL
    COMMENT 'Respuesta Infile: informacion_adicional',
  MODIFY UUID char(36) DEFAULT NULL
    COMMENT 'Número de autorización SAT del DTE certificado (en anulación: el del documento anulado). NULL si no se certificó',
  MODIFY Serie varchar(50) DEFAULT NULL
    COMMENT 'Serie del DTE asignada por Infile (NULL si no se certificó)',
  MODIFY Numero bigint(20) DEFAULT NULL
    COMMENT 'Número del DTE asignado por Infile (NULL si no se certificó)',
  MODIFY JsonResponse mediumtext CHARACTER SET utf8mb4 DEFAULT NULL
    COMMENT 'Respuesta completa de Infile tal como llegó (también en rechazos)',
  MODIFY FechaCreacion timestamp NULL DEFAULT current_timestamp()
    COMMENT 'Cuándo se creó la fila (= inicio del envío en filas nuevas)',
  MODIFY CodigoPartida varchar(15) DEFAULT NULL
    COMMENT 'Código de partida de SOPDI; también es el "identificador" enviado a Infile',
  MODIFY IdEmpresa int(11) DEFAULT NULL
    COMMENT 'Empresa emisora (contabilidad_empresa.IdEmpresa)',
  MODIFY Estado varchar(24) DEFAULT NULL
    COMMENT 'ENVIANDO, NO_ENVIADA, RECHAZADA, INDETERMINADA, INGRESADO (certificado), ANULADO (anulación certificada), RESUELTO_NO_EMITIDO',

  -- Columnas nuevas
  ADD COLUMN FechaEmision datetime DEFAULT NULL
    COMMENT 'FechaHoraEmision enviada en el DTE (en anulación: FechaHoraAnulacion). NULL en filas anteriores a 2026-12',
  ADD COLUMN Pantalla varchar(40) DEFAULT NULL
    COMMENT 'Origen en SOPDI: PAGOS_CUOTAS, FACTURA_VENTA, NOTA_CREDITO, EXENCION_IVA, ANULACION. NULL = fila histórica o de la API',
  ADD COLUMN TipoDocumento varchar(10) DEFAULT NULL
    COMMENT 'FACT, RDON, NCRE, CIVA o ANUL',
  ADD COLUMN NitReceptor varchar(20) DEFAULT NULL
    COMMENT 'NIT del receptor enviado; se usa para detectar reenvíos del mismo documento',
  ADD COLUMN Monto decimal(14,2) DEFAULT NULL
    COMMENT 'Gran total del documento enviado; se usa para detectar reenvíos',
  ADD COLUMN UuidReferencia char(36) DEFAULT NULL
    COMMENT 'UUID del documento base (NCRE, CIVA) o del documento a anular (ANUL)',
  ADD COLUMN IdUsuario int(11) DEFAULT NULL
    COMMENT 'Usuario de SOPDI que hizo el envío',
  ADD COLUMN HttpStatus int(11) DEFAULT NULL
    COMMENT 'Código HTTP que devolvió Infile; NULL si no hubo respuesta',
  ADD COLUMN XmlEnviado mediumtext CHARACTER SET utf8mb4 DEFAULT NULL
    COMMENT 'XML del DTE enviado (sin credenciales)',
  ADD COLUMN Error text CHARACTER SET utf8mb4 DEFAULT NULL
    COMMENT 'Excepción local del envío (timeout, red, respuesta ilegible)',
  ADD COLUMN Actualizado datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
    COMMENT 'Último cambio de la fila',
  ADD COLUMN ContabilizadoEn datetime DEFAULT NULL
    COMMENT 'Cuándo terminó la contabilidad del documento. NULL con Estado INGRESADO/ANULADO = contabilidad pendiente',
  ADD COLUMN ResueltoPor int(11) DEFAULT NULL
    COMMENT 'Usuario que resolvió a mano un envío INDETERMINADA',
  ADD COLUMN MotivoResolucion varchar(500) CHARACTER SET utf8mb4 DEFAULT NULL
    COMMENT 'Cómo se verificó en Infile y qué se decidió',

  ADD KEY idx_cert_fel_uuid (IdEmpresa, UUID),
  ADD KEY idx_cert_fel_codigo (IdEmpresa, CodigoPartida),
  ADD KEY idx_cert_fel_bloqueo (IdEmpresa, Estado, TipoDocumento, NitReceptor);

-- Lo histórico ya está contabilizado: no debe aparecer como pendiente.
UPDATE certificado_fel_infile
   SET ContabilizadoEn = FechaCreacion
 WHERE Estado IN ('INGRESADO','ANULADO') AND ContabilizadoEn IS NULL;

-- La antigua "Fecha" mezclaba emisión y certificación: se recalcula desde la respuesta guardada.
-- "fecha" viene como 2026-07-23T11:40:50-06:00 (hora de Guatemala); se toma la parte local.
-- Si el JSON no se puede leer, queda NULL (el valor viejo está en el respaldo).
UPDATE certificado_fel_infile
   SET FechaCertificacion = CASE WHEN JSON_VALID(JsonResponse)
        THEN STR_TO_DATE(LEFT(JSON_VALUE(JsonResponse, '$.fecha'), 19), '%Y-%m-%dT%H:%i:%s')
        ELSE NULL END;
```

  Antes de la migración, contar cuántas filas quedarían en NULL (para que el usuario decida si sigue):

```sql
SELECT COUNT(*) AS total,
       SUM(NOT JSON_VALID(JsonResponse) OR JSON_VALUE(JsonResponse, '$.fecha') IS NULL) AS quedarian_null
FROM certificado_fel_infile;
```

  Reversión (solo si hay que volver a las clases anteriores):

```sql
UPDATE certificado_fel_infile SET FechaCertificacion = COALESCE(FechaCertificacion, FechaEmision, FechaCreacion);
ALTER TABLE certificado_fel_infile CHANGE FechaCertificacion Fecha datetime NOT NULL;
-- Las demás columnas nuevas pueden quedarse: las clases anteriores no las usan.
```

  Notas:
  - Los `MODIFY` copian exactamente el tipo actual (de `estado-actual.md` §2). Los únicos cambios de tipo son `Fecha` → `FechaCertificacion` (admite NULL), `Descripcion` (64 → 255, utf8mb4), `InformacionAdicional`/`JsonResponse` (utf8mb4), `UUID` (admite NULL) y `Estado` (16 → 24, porque `RESUELTO_NO_EMITIDO` tiene 19 caracteres).
  - `FechaEmision` de las filas existentes queda NULL: no se puede saber de forma confiable desde SQL.
  - Producción usa MariaDB 10.11.15 (confirmado el 2026-12-08): `JSON_VALUE`/`JSON_VALID` disponibles. Las pruebas locales usan MariaDB, no H2, para este script.

  3. Un comentario con los valores de `Estado` y la regla "documentos válidos = `Estado IN ('INGRESADO','ANULADO')`".
- [ ] **Paso 2:** Probarlo en una MariaDB local con la tabla original y algunas filas: corre sin error, las filas existentes conservan sus datos, `FechaCertificacion` queda igual al `fecha` de su JSON y `ContabilizadoEn` queda lleno. Probar también la reversión.
- [ ] **Checkpoint: aprobación del usuario para el DDL.** El usuario lo aplica en `sopdi` y en `sopdi_fundamex`, con un respaldo de la tabla antes (`CREATE TABLE certificado_fel_infile_bak_20261207 AS SELECT * FROM certificado_fel_infile`). Sin eso no se despliega nada de las Fases 2 y 3.

### Tarea 4: `IntentoFel` y `CertificadoFelRepositorio`

**Archivos:**
- Crear: `src/main/java/com/simpletecno/sopdi/extras/infile/IntentoFel.java`
- Crear: `src/main/java/com/simpletecno/sopdi/extras/infile/CertificadoFelRepositorio.java`
- Crear: `src/test/java/com/simpletecno/sopdi/extras/infile/CertificadoFelRepositorioTest.java`

**Interfaces:**
- `IntentoFel`: datos del envío, con campos públicos finales y constructor con todos ellos: `String idEmpresa, String pantalla, String tipoDocumento, String identificador, String nitReceptor, BigDecimal monto, String uuidReferencia, int idUsuario, String estadoCertificado /* "INGRESADO" o "ANULADO" */`.
- `CertificadoFelRepositorio` (todos `static`, `throws SQLException`):
  - `String bloqueante(Connection cnx, IntentoFel i)`: `CodigoPartida` de una fila `ENVIANDO`/`INDETERMINADA` que coincide en `IdEmpresa`, `TipoDocumento`, `NitReceptor`, `Monto` y `UuidReferencia` (comparando `NULL` con `<=>`); `null` si no hay.
  - `long registrarEnvio(Connection cnx, IntentoFel i)`: `INSERT` con `FechaCertificacion=NULL`, `Estado='ENVIANDO'`, `CodigoPartida=i.identificador` y las columnas nuevas. Devuelve `Id`.
  - `void registrarResultado(Connection cnx, long id, IntentoFel i, CertificacionResultado r, InfileClient c)`: un solo `UPDATE` de la fila.
    - `Estado`: `CERTIFICADA` → `i.estadoCertificado`; `RECHAZADA` → `RECHAZADA`; `INDETERMINADA` → `INDETERMINADA`; `LOCAL` → `NO_ENVIADA`.
    - Siempre: `HttpStatus`, `JsonResponse`, `XmlEnviado`, `Error`, `Origen` (recortado a 64), `Descripcion` (recortada a 255), `Saldo`, `Creditos`, `AlertasInfile`, `AlertasSat`, `InformacionAdicional`.
    - Siempre: `FechaEmision = c.getFechaHoraEmision()` (puede ser NULL si no se llegó a armar el XML).
    - Solo si es `CERTIFICADA`: `UUID`, `Serie`, `Numero` y `FechaCertificacion = c.getFechaHoraCertificacion()`.
    - Una fecha `null` se guarda como NULL, nunca se formatea; así F8 y F9 no pueden volver a tirar NPE.
  - `void marcarContabilizado(Connection cnx, long id)`: `ContabilizadoEn=NOW()` solo si `Estado IN ('INGRESADO','ANULADO')`.

- [ ] **Paso 1: Pruebas en H2** `MODE=MySQL`. La tabla de prueba es el `CREATE` de la Tarea 3 con las columnas nuevas, sin `ENGINE`/`CHARSET`/`ON UPDATE` (como hace `PagoFacturaRegressionTest:560`). El cliente se carga con `cargarRespuesta`.
  - `envioYCertificacionDejanUnaSolaFila`: `registrarEnvio` + `registrarResultado(CERTIFICADA)` → 1 fila, `Estado='INGRESADO'`, `UUID`, `Serie` y `Numero` iguales al JSON, `ContabilizadoEn` nulo.
  - `rechazoQuedaSinUuid`: `RECHAZADA` → `Estado='RECHAZADA'`, `UUID` nulo, `JsonResponse` no nulo.
  - `anulacionQuedaComoAnulado`: `estadoCertificado="ANULADO"` + `CERTIFICADA` → `Estado='ANULADO'`.
  - `guardaTextosConComillasYLargos`: `descripcion` de 300 caracteres con `O'Brien` y `Número` → `Descripcion` de 255 caracteres y empieza igual.
  - `guardaAmbasFechas`: certificada → `FechaEmision` = la fecha enviada y `FechaCertificacion` = la `fecha` del JSON.
  - `rechazoSinFechaCertificacion`: rechazada → `FechaCertificacion` NULL y `FechaEmision` llena.
  - `fechaCertificacionIlegibleNoRompe`: respuesta certificada con `fecha` ilegible → `FechaCertificacion` NULL, sin excepción. (En el servicio este caso queda `INDETERMINADA`, porque `validarDte` exige la fecha; aquí se prueba solo el repositorio.)
  - `indeterminadaBloqueaMismoDocumento`: fila `INDETERMINADA` (NIT `1234`, monto `112.00`) → `bloqueante` devuelve su `CodigoPartida`.
  - `bloqueoNoAplicaAOtroMontoNiOtraEmpresa`: monto `113.00` o empresa `2` → `null`.
  - `rechazadaNoBloquea`.
  - `marcarContabilizadoIgnoraRechazos`: aplicado a una `RECHAZADA`, `ContabilizadoEn` sigue nulo.
- [ ] **Pasos 2–4:** confirmar que fallan, implementar y `mvn -o test` → pasa.
- [ ] **Checkpoint.**

### Tarea 5: Servicio `CertificacionFel`

**Archivos:**
- Crear: `src/main/java/com/simpletecno/sopdi/extras/infile/CertificacionFel.java`
- Crear: `src/test/java/com/simpletecno/sopdi/extras/infile/CertificacionFelTest.java`

**Interfaces:**
- `public interface EnvioFel { boolean enviar(InfileClient cliente); }`: anidada; cada pantalla pasa su llamada `generar*`.
- `public static final class Resultado`: `public final Estado estado` con `enum Estado { CERTIFICADA, RECHAZADA, NO_ENVIADA, INDETERMINADA, BLOQUEADA }`; `public final long idRegistro` (0 si se bloqueó); `public final String identificadorBloqueante`; `public final boolean registrado`; `public final String uuid`.
- `public static Resultado certificar(Connection cnx, IntentoFel intento, InfileClient cliente, EnvioFel envio) throws SQLException`

**Algoritmo (fijo):**
1. Si `!cnx.getAutoCommit()`, lanzar `IllegalStateException("La conexión tiene una transacción abierta; no se envía a Infile")`. Esto pasa **antes** de cualquier envío.
2. `bloqueante(...)`. Si no es `null`, devolver `BLOQUEADA`.
3. `registrarEnvio(...)`. Si falla, la `SQLException` sale sin haber enviado nada.
4. `envio.enviar(cliente)`. Una `RuntimeException` se registra con `LOG` y el resultado lo decide `getUltimoResultado()`.
5. `registrarResultado(...)`.
6. Si el paso 5 lanza una excepción: `LOG.log(SEVERE, "DTE <tipo> UUID=<uuid> serie=<serie> numero=<numero> sin registrar. Respuesta: <respuesta>", ex)` y devolver el estado con `registrado=false`. No se relanza: la pantalla tiene que mostrar el UUID. La fila queda `ENVIANDO`, así que bloquea un reenvío.

- [ ] **Paso 1: Pruebas** (H2 + `HttpServer` de la Tarea 1):
  - `certificadaDejaFilaIngresado`.
  - `rechazadaDejaFilaRechazada`.
  - `timeoutQuedaIndeterminadaYBloqueaElSiguiente`: el primer envío da timeout → `INDETERMINADA`; un segundo `certificar` del mismo documento → `BLOQUEADA` y el servidor recibió **una sola** petición.
  - `respuestaExitosaIncompletaQuedaIndeterminada`: `{"resultado":true}` sin UUID → `INDETERMINADA`.
  - `envioEnCursoBloqueaSegundoEnvio`: insertar a mano una fila `ENVIANDO` → `BLOQUEADA`.
  - `fallaAlGuardarResultadoConservaUuid`: agregar en H2 `CHECK (Estado <> 'INGRESADO')` antes → `estado=CERTIFICADA`, `registrado=false`, `uuid` igual al del JSON, sin excepción, y la fila sigue `ENVIANDO`.
  - `conexionSinAutocommitNoEnvia`: `setAutoCommit(false)` → `IllegalStateException` y 0 peticiones al servidor.
- [ ] **Pasos 2–4:** confirmar que fallan, implementar y `mvn -o test` → pasa.
- [ ] **Checkpoint.**

### Tareas 6–10: integrar el servicio en cada pantalla

Patrón común. Cada tarea lo aplica a una pantalla y se puede revisar por separado.

1. Deshabilitar el botón al empezar y volver a habilitarlo en un `finally`.
2. Construir `IntentoFel` con el `identificador` que la pantalla ya usa (sin cambiar cómo se reserva).
3. `CertificacionFel.certificar(cnx, intento, infileClient, c -> c.generarXxx(...mismos argumentos que hoy...))`.
4. Según el estado:
   - `BLOQUEADA` → `Notification` ERROR: "Hay un envío anterior a Infile con resultado desconocido (identificador X). No reintente; avise a contabilidad para verificarlo en Infile."
   - `RECHAZADA` → ERROR con `getDescripcionErrores()`.
   - `NO_ENVIADA` → WARNING con `getUltimoError()`, o con el motivo local.
   - `INDETERMINADA` → ERROR: "No se pudo confirmar si Infile certificó el documento (identificador X). No reintente; avise a contabilidad."
   - `CERTIFICADA` con `registrado=false` → ERROR con UUID, serie y número: "Documento CERTIFICADO pero no registrado; anote estos datos y avise." **Se detiene**: no hay contabilidad sin registro.
   - `CERTIFICADA` con `registrado=true` → seguir.
5. PDF con `InfileClient.descargarPdf(getUUID(), ruta)`. Si devuelve `null`: WARNING "No se pudo descargar el PDF; se puede volver a obtener desde la lista de facturas", y seguir.
6. Contabilidad. Si termina bien → `CertificadoFelRepositorio.marcarContabilizado(cnx, idRegistro)`. Si falla → ERROR "Documento certificado y registrado (UUID X), pero la contabilidad falló; avise."
7. Eliminar el `insertarDocumentoElectronico` de esa pantalla: el registro ya existe. Antes, buscar con grep que nada más lo llame.

**Pruebas:** las pantallas Vaadin no tienen pruebas automáticas; la lógica que cambia está probada en las Tareas 4–5. Cada tarea agrega su caso a `pruebas-manuales.md` (Tarea 14) y cierra con `mvn -o compile` + `mvn -o test`.

#### Tarea 6: `PagosCuotasInfileView`
- Modificar: líneas 400-430 (botón), 700-735 (`documentoCeritficaroInfile` → usa el servicio; `pantalla="PAGOS_CUOTAS"`, tipo `RDON`/`FACT`, NIT del receptor, `monto=montoTotal`), 930-995 (`insertarPartidasTransaccional`: el PDF ya no es requisito, quitar `insertarDocumentoElectronico(conn, …)` de la línea 962 y llamar `marcarContabilizado` después del `commit`). Eliminar los `insertarDocumentoElectronico` de las líneas 914 y 1183.
- El archivo tiene cambios sin confirmar (regla de 5 días y `ORDER BY IdPartida DESC`). No se tocan esas líneas.

#### Tarea 7: `FacturaVentaInfileForm`
- Modificar: líneas 825-850 (flujo), 990-1008 (envío), 1403 y 1407-1445 (quitar el INSERT concatenado). `pantalla="FACTURA_VENTA"`, tipo `FACT`.
- Hasta la Tarea 11, `insertarPartidas` traga sus errores, así que `marcarContabilizado` se llama al volver de él. La Tarea 11 lo vuelve condicional.

#### Tarea 8: `NotaCreditoVentaInfileForm`
- Modificar: líneas 793-825, 960-985 y 1130-1185. `pantalla="NOTA_CREDITO"`, tipo `NCRE`, `uuidReferencia=UUIDDocumentoBase`.

#### Tarea 9: `ExencionIvaInfileForm`
- Modificar: líneas 980-1017 y 1018-1060; en la línea 917 quitar la llamada a `insertarDocumentoElectronico`. `pantalla="EXENCION_IVA"`, tipo `CIVA`, `uuidReferencia` = UUID de la factura origen. Corrige que el CIVA certificado se pierda si falla el INSERT de la exención.

#### Tarea 10: `FacturaVentaAnularForm`
- Modificar: líneas 205-360. `pantalla="ANULACION"`, tipo `ANUL`, `uuidReferencia` = UUID anulado, `estadoCertificado="ANULADO"`. Las dos fechas quedan en sus columnas, lo que termina de corregir F8. Las actualizaciones de partida y cuota (líneas 260-345) van en un `Transaccion.ejecutar` y, si terminan bien, `marcarContabilizado`.
- El PDF de la línea 346 pasa a `descargarPdf`; si falla, solo avisa.

#### Tarea 10A: API Pago/Factura usa `FechaCertificacion`
- Modificar: `api/PagoFacturaBackend.java:404`, la clave `"Fecha"` pasa a `"FechaCertificacion"` (mismo valor `certificacion`), y agregar `"FechaEmision"` solo si el backend ya tiene esa fecha a mano; si no, se omite. Modificar el `CREATE TABLE certificado_fel_infile` de `PagoFacturaRegressionTest.java:621`: `Fecha TIMESTAMP` pasa a `FechaCertificacion TIMESTAMP`.
- Verificación: `mvn -o test` → `PagoFacturaRegressionTest` pasa.
- Antes de editar: grep de `"Fecha"` en `api/` para confirmar que la línea 404 es la única escritura a esta tabla (las líneas 341 y 361 escriben en `contabilidad_partida` y no se tocan).

## Fase 3 — Contabilidad atómica en pantallas sin transacción

Hoy Factura, Nota de crédito y Exención hacen cada INSERT por separado y algunos errores se tragan (`estado-actual.md` §3.2).

### Tareas 11–13: contabilidad transaccional (Factura, Nota de crédito, Exención)

Para cada pantalla:
- [ ] El método contable (`insertarPartidas`; en Exención, `updatePartidaTransaccion`) pasa a `throws Exception`.
- [ ] Quitar los `catch` que tragan errores **dentro** del método y dejar que la excepción suba. El SQL se queda como está (concatenado); pasarlo a `PreparedStatement` no es parte de esta tarea.
- [ ] En la llamada: `Transaccion.ejecutar(cnx, c -> { insertarPartidas(); return null; })`. El código viejo usa `getCurrentConnection()`, que es la misma conexión, así que la transacción la cubre.
- [ ] Los avisos, el refresco de la vista, el correo de alerta y el `close()` se mueven **fuera** del trabajo transaccional.
- [ ] `marcarContabilizado` solo si la transacción terminó bien. Si falla: un solo aviso de error.
- [ ] `mvn -o compile` + `mvn -o test`, y se agrega la prueba manual. **Checkpoint** por pantalla.

## Fase 4 — Documentación, resolución manual y cierre

### Tarea 14: Consultas de operación y documentación

**Archivos:**
- Crear: `docs/sql/fel-infile-resolver-intento.sql`
- Crear: `docs/infile/pruebas-manuales.md`
- Modificar: `docs/infile/estado-actual.md` (pasa a describir el estado nuevo; F1–F9 se marcan como corregidos o no, con referencia a la tarea)
- Modificar: `CLAUDE.md`, sección de clases centrales: `CertificacionFel` y la regla "documentos válidos = `Estado IN ('INGRESADO','ANULADO')`"

- [ ] `fel-infile-resolver-intento.sql`:
  - a) filas `INDETERMINADA` y `ENVIANDO` de más de 10 minutos;
  - b) certificados sin contabilidad: `Estado IN ('INGRESADO','ANULADO') AND ContabilizadoEn IS NULL AND Pantalla IS NOT NULL`;
  - c) `UPDATE` para resolver como emitido: la misma fila pasa a `INGRESADO`/`ANULADO` con `UUID`, `Serie`, `Numero`, `ResueltoPor` y `MotivoResolucion`;
  - d) `UPDATE` a `RESUELTO_NO_EMITIDO`.

  Todos filtran por `IdEmpresa` e `Id`.
- [ ] `pruebas-manuales.md`: por pantalla, (1) certificación normal, (2) rechazo forzado (por ejemplo un NIT receptor inválido), (3) sin red: desconectar o apuntar el DNS a un host inválido, lo que da `NO_ENVIADA`, (4) doble clic, (5) PDF caído. Cada caso dice el resultado esperado en pantalla y en `certificado_fel_infile`. Como solo existe producción, los casos (1) y (5) generan DTE reales: hacerlos con un monto mínimo y anularlos después.
- [ ] Ejecutar `GRAPHIFY_OUT="$PWD/graphify-out" graphify update src/main/java/com/simpletecno/sopdi`.
- [ ] **Checkpoint final:** `mvn -o test` completo, revisión de toda la rama (`/code-review`) y el usuario decide commit y despliegue.

### Fuera de alcance (anotado para después)

- Pantalla de conciliación de envíos (requiere una fila nueva en `opcion_menu`).
- Pasar a `PreparedStatement` el resto del SQL concatenado de esas pantallas.
- Consultar a Infile el estado de un DTE para resolver solos los `INDETERMINADA`. **[PENDIENTE]** Averiguar si Infile ofrece una consulta por identificador.

## Orden de despliegue

| Paso | Qué | Requisito |
|---|---|---|
| 0 | Corrección de una línea de F8 (hecha en código el 2026-12-08) | Ninguno. |
| 1 | Fase 1 (Tareas 1–2) | Ninguno; no cambia el comportamiento visible. |
| 2 | **En la misma ventana, por empresa:** respaldo de la tabla → DDL de la Tarea 3 → despliegue de las clases de la Fase 2 (Tareas 4–10A) | Aprobación del usuario. Ventana sin facturación: entre el DDL y la recarga de Tomcat, toda escritura vieja a `Fecha` falla. `deploy-classes` copia a `sopdi` y `sopdi_fundamex` a la vez, así que el DDL va en las **dos** bases antes de correrlo. |
| 3 | Fase 3 (Tareas 11–13) | Paso 2 estable. |

Para revertir el paso 2: correr la reversión de la Tarea 3 (devuelve `FechaCertificacion` a `Fecha NOT NULL`) y desplegar las clases anteriores. Las columnas nuevas pueden quedarse, porque las clases anteriores no las usan. Las filas de envíos fallidos (sin UUID) no afectan a la API, que busca por UUID.
