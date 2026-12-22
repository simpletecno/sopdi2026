# Modo PRUEBA / SIMULADO para INFILE — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Permitir que `POST /pagoyfactura` funcione por empresa en modo `SIMULADO` (sin ninguna comunicación con INFILE) o `PRUEBA` (credenciales y NIT de prueba), configurado en la tabla secundaria `api_fel_prueba`.

**Architecture:** Una clase nueva `FelPrueba` resuelve el modo de una empresa (tabla ausente o sin fila → REAL) y fabrica la certificación y el PDF simulados. `PagoFacturaBackend` congela el modo en el snapshot al preparar y lo consulta al certificar y al obtener el PDF. `Operacion.publico()` antepone el prefijo del modo al mensaje.

**Tech Stack:** Java 11, JDBC (MariaDB / H2 en pruebas), org.json, iText 5.5, JUnit 4.13.2.

**Spec:** `docs/superpowers/specs/2026-11-30-infile-modo-prueba-design.md`

## Global Constraints

- Java 11: sin switch-expresión, text blocks, records ni `instanceof` con patrón.
- No agregar dependencias a `pom.xml`. No tocar `web.xml`, `context.xml` ni `contabilidad_empresa`.
- Sin tabla `api_fel_prueba` o sin fila para la empresa → comportamiento REAL idéntico al actual.
- Un error SQL al resolver el modo se propaga; nunca se convierte en REAL.
- Ninguna credencial en código, scripts versionados, logs ni snapshot.
- Valores exactos: modos `REAL`, `PRUEBA`, `SIMULADO`; serie simulada `SIMULADO`; `origen` `SIMULADO`; prefijos de mensaje `[SIMULADO] ` y `[PRUEBA] `; clave de snapshot `modoFel`.
- Mensajes 400: `Configuración FEL de prueba inválida: Modo` y `Configuración FEL de prueba incompleta: <Campo>` (Campo ∈ Nit, UsuarioApi, LlaveApi, UsuarioFirma, LlaveFirma).
- **No hacer commit** (regla del repo: solo si el usuario lo pide). Donde el flujo diría "Commit", reportar los archivos cambiados.
- Compilar tras cada tarea: `mvn -o compile`. Pruebas: `mvn -o test -Dtest=PagoFacturaRegressionTest`; si hay MariaDB local: agregar `-Dsopdi.test.mariadb.base=jdbc:mariadb://127.0.0.1:3306/`.

## Review Focus

1. Empresa con fila `PRUEBA` pero credenciales vacías → 400 sin consumir folio (no un 500 ni una llamada a INFILE con credenciales reales). Prueba en Task 3.
2. Operación preparada como SIMULADO y luego la fila borrada (vuelta a REAL) → la operación sigue SIMULADO al reanudar/reintentar (modo congelado). Prueba en Task 3.
3. `Modo` con espacios o minúsculas (`' simulado'`) → se acepta como SIMULADO. Prueba en Task 1.
4. Operaciones antiguas sin `modoFel` en el snapshot → REAL, mensaje sin prefijo. Prueba en Task 2.
5. Repetir el POST de una operación SIMULADO completada → 200 con PDF simulado, sin red. Prueba en Task 3.

---

### Task 1: `FelPrueba` — resolución de modo y artefactos simulados, más scripts SQL

**Files:**
- Create: `src/main/java/com/simpletecno/sopdi/api/FelPrueba.java`
- Create: `src/main/resources/api_fel_prueba_setup.sql` (contenido exacto: sección 1 del spec)
- Create: `src/main/resources/api_fel_prueba_datos.sql.example` (contenido exacto: sección 2 del spec)
- Test: `src/test/java/com/simpletecno/sopdi/api/FelPruebaTest.java`

**Interfaces:**
- Produces:
  - `public final class FelPrueba` con `public enum Modo { REAL, PRUEBA, SIMULADO }`.
  - `public static final class Configuracion { public final Modo modo; public final String nit, usuarioApi, llaveApi, usuarioFirma, llaveFirma; }` (strings recortados, `""` si NULL). `Configuracion.REAL` constante con modo REAL y strings vacíos.
  - `public static Configuracion leer(Connection conexion, long idEmpresa) throws SQLException` — existencia de la tabla con `conexion.getMetaData().getTables(conexion.getCatalog(), null, nombre, new String[]{"TABLE"})` probando `api_fel_prueba` y `API_FEL_PRUEBA` (H2 usa mayúsculas); ausente → `Configuracion.REAL`. Luego `SELECT Modo,Nit,UsuarioApi,LlaveApi,UsuarioFirma,LlaveFirma FROM api_fel_prueba WHERE IdEmpresa=?`; sin fila → REAL; `Modo` se normaliza con `trim().toUpperCase(Locale.ROOT)`; valor distinto de PRUEBA/SIMULADO → `IllegalArgumentException("Configuración FEL de prueba inválida: Modo")`.
  - `public void exigirCompleta()` en `Configuracion` — para PRUEBA lanza `IllegalArgumentException("Configuración FEL de prueba incompleta: " + campo)` por el primer campo vacío en el orden Nit, UsuarioApi, LlaveApi, UsuarioFirma, LlaveFirma.
  - `public static CertificacionResultado certificadoSimulado(String codigoPartida)` — tipo CERTIFICADA; JSON `{"resultado":true,"uuid":<UUID.randomUUID()>,"serie":"SIMULADO","numero":Long.parseLong(codigoPartida),"fecha":<OffsetDateTime.now(ZoneId.of("America/Guatemala")).toString()>,"origen":"SIMULADO","descripcion":"Certificación simulada; sin validez fiscal"}`.
  - `public static String pdfSimulado(String codigoPartida, String uuid, String cliente, BigDecimal monto)` — Base64 estándar de un PDF iText (`com.itextpdf.text.Document` + `PdfWriter` a `ByteArrayOutputStream`) con título `SIMULADO – SIN VALIDEZ FISCAL` y líneas codigoPartida, UUID, cliente, monto. Devuelve `null` si iText lanza excepción.

- [ ] **Step 1: Escribir `FelPruebaTest` (H2 en memoria, `jdbc:h2:mem:felprueba<uuid>;MODE=MySQL`)**

```java
@Test public void sinTablaEsReal()              // leer(...) → modo REAL
@Test public void sinFilaEsReal()               // CREATE TABLE con DDL del setup (quitando ENGINE/CHARSET y ON UPDATE si H2 lo rechaza) → REAL
@Test public void modoSeNormaliza()             // fila Modo=' simulado' → SIMULADO
@Test public void modoInvalidoEs400()           // Modo='OTRO' → IllegalArgumentException, mensaje "Configuración FEL de prueba inválida: Modo"
@Test public void pruebaIncompletaIndicaCampo() // PRUEBA con Nit y UsuarioApi llenos, LlaveApi NULL → exigirCompleta() mensaje "Configuración FEL de prueba incompleta: LlaveApi"
@Test public void certificadoSimuladoEsValido() // r.tipo == CERTIFICADA; CertificacionResultado.validarDte(new JSONObject(r.respuesta)) no lanza; serie "SIMULADO"; numero == 1202611180001L para codigo "1202611180001"
@Test public void pdfSimuladoEsPdf()            // Base64.getDecoder().decode(pdfSimulado(...)) empieza con "%PDF-"
```

- [ ] **Step 2: Ejecutar `mvn -o test -Dtest=FelPruebaTest`** — esperado: falla de compilación (`FelPrueba` no existe).
- [ ] **Step 3: Implementar `FelPrueba` y crear los dos scripts SQL** con el contenido del spec.
- [ ] **Step 4: Ejecutar `mvn -o test -Dtest=FelPruebaTest`** — esperado: 7 pruebas OK.
- [ ] **Step 5: Reportar archivos creados (sin commit).**

---

### Task 2: Prefijo de mensaje por modo en `Operacion.publico()` y PDF con operación en el servicio

**Files:**
- Modify: `src/main/java/com/simpletecno/sopdi/api/PagoFacturaStore.java:65-82` (`publico()`)
- Modify: `src/main/java/com/simpletecno/sopdi/api/PagoFacturaService.java:16-32` (interfaz `Backend`) y `:286-295` (`respuesta`)
- Test: `src/test/java/com/simpletecno/sopdi/api/PagoFacturaRegressionTest.java`

**Interfaces:**
- Consumes: nada de Task 1.
- Produces:
  - `publico()`: `mensaje` = `"[" + modo + "] " + mensaje` cuando `snapshot.optString("modoFel", "REAL")` es `PRUEBA` o `SIMULADO`; sin cambio si `snapshot` es null o no tiene `modoFel`.
  - En `Backend`: `default String pdf(PagoFacturaStore.Operacion operacion, String uuid) { return pdf(uuid); }`. `PagoFacturaService.respuesta` llama a esta sobrecarga en lugar de `pdf(String)`.

- [ ] **Step 1: Agregar pruebas a `PagoFacturaRegressionTest`**

```java
@Test public void mensajeLlevaPrefijoDelModo()
// Operacion o = new Operacion(); o.estado="PREPARADA"; o.mensaje="Preparada para certificar";
// o.snapshot = new JSONObject().put("modoFel","SIMULADO") → publico().get("mensaje") == "[SIMULADO] Preparada para certificar"
// o.snapshot = new JSONObject() → "Preparada para certificar"   (Review Focus 4)
// o.snapshot = null → "Preparada para certificar"
```

- [ ] **Step 2: Ejecutar `mvn -o test -Dtest=PagoFacturaRegressionTest`** — esperado: la nueva prueba falla (sin prefijo).
- [ ] **Step 3: Implementar el prefijo en `publico()` y la sobrecarga `pdf(Operacion, String)`.**
- [ ] **Step 4: Ejecutar `mvn -o test -Dtest=PagoFacturaRegressionTest`** — esperado: todas OK (las existentes siguen pasando; `duplicadoRecuperaResultadoSinRecertificar` sigue sin `pdfBase64` porque `FakeBackend` usa el default).
- [ ] **Step 5: Reportar archivos cambiados (sin commit).**

---

### Task 3: Modo en `PagoFacturaBackend` (preparar, certificar, pdf)

**Files:**
- Modify: `src/main/java/com/simpletecno/sopdi/api/PagoFacturaBackend.java` (`preparar` ~L168-223, `certificar` ~L281-314, nueva sobrescritura `pdf(Operacion, String)`)
- Modify: `src/test/java/com/simpletecno/sopdi/api/PagoFacturaRegressionTest.java` (`FakeBackend`, nuevas pruebas MariaDB)

**Interfaces:**
- Consumes: `FelPrueba.leer`, `Configuracion.exigirCompleta`, `FelPrueba.certificadoSimulado`, `FelPrueba.pdfSimulado` (Task 1); `Backend.pdf(Operacion, String)` (Task 2).
- Produces (comportamiento):
  - `preparar`: tras leer `datosEmpresa`, `Configuracion prueba = FelPrueba.leer(conexion, id)`. La verificación existente de las cuatro columnas `Infile*` de `contabilidad_empresa` se aplica **solo** en REAL (la de `Nit` y `Empresa` siempre). PRUEBA → `prueba.exigirCompleta()` y el `nit` del `emisor` del snapshot se reemplaza por `prueba.nit`. Snapshot: `.put("modoFel", prueba.modo.name())`.
  - `certificar`: `modoFel = datosFiscales.optString("modoFel", "REAL")`. SIMULADO → `return FelPrueba.certificadoSimulado(codigo)` antes de abrir cualquier conexión. PRUEBA → credenciales de `FelPrueba.leer(DbHelper.getConnection(), idEmpresa)`; si el modo ya no es PRUEBA o están incompletas → `new CertificacionResultado(Tipo.LOCAL, null)`. REAL → sin cambios.
  - `pdf(Operacion operacion, String uuid)`: si `operacion.snapshot.optString("modoFel")` es SIMULADO → `FelPrueba.pdfSimulado(operacion.codigo, uuid, snapshot.cliente.nombre, snapshot.monto)`; si no → `pdf(uuid)`.
  - `FakeBackend` (test): cuando `real` es true, `certificar` delega en `delegate.certificar` **solo** si `modoFel` es SIMULADO (nunca red), y `pdf(Operacion, String)` delega en `delegate`.

- [ ] **Step 1: Agregar pruebas MariaDB (`Assume.assumeTrue(escenario.maria)`, `escenario.configurar()`, `escenario.backend.real = true`), creando `api_fel_prueba` desde `src/main/resources/api_fel_prueba_setup.sql`**

```java
@Test public void simuladoCompletaSinInfileEnMariaDb()
// INSERT api_fel_prueba (IdEmpresa,Modo) VALUES (1,'SIMULADO'); UPDATE contabilidad_empresa SET InfileUsuarioApi='' (prueba que no se exigen)
// r = service.enviar(pago(),"key",1L): http 200; estado COMPLETADA; serie "SIMULADO"; mensaje empieza "[SIMULADO] ";
// pdfBase64 decodifica a bytes que empiezan "%PDF-"; count(contabilidad_partida)==3; count(certificado_fel_infile)==1
// repetir enviar(pago(),"key",1L): 200 y mismo uuid (Review Focus 5)

@Test public void pruebaIncompletaNoConsumeFolioEnMariaDb()
// INSERT api_fel_prueba (IdEmpresa,Modo,Nit) VALUES (1,'PRUEBA','92000')
// enviar → 400, error "Configuración FEL de prueba incompleta: UsuarioApi"; count(api_pago_factura_operacion)==0; folio()==0  (Review Focus 1)

@Test public void modoInvalidoEs400EnMariaDb()
// Modo='OTRO' → 400 "Configuración FEL de prueba inválida: Modo"; sin operación ni folio

@Test public void modoQuedaCongeladoEnLaOperacionEnMariaDb()
// SIMULADO; preparar vía adaptador.preparar(...) → snapshot.modoFel == "SIMULADO";
// DELETE FROM api_fel_prueba; adaptador.certificar(snapshot, "1202611180001").tipo == CERTIFICADA y serie "SIMULADO"  (Review Focus 2)

@Test public void pruebaUsaNitDePruebaEnMariaDb()
// PRUEBA con los cinco campos llenos (valores ficticios) → snapshot.emisor.nit == Nit de la fila; snapshot no contiene las llaves
```

- [ ] **Step 2: Ejecutar con MariaDB local** — `mvn -o test -Dtest=PagoFacturaRegressionTest -Dsopdi.test.mariadb.base=jdbc:mariadb://127.0.0.1:3306/` — esperado: las nuevas fallan. Sin MariaDB local, se omiten: decirlo en el reporte y no darlas por verificadas.
- [ ] **Step 3: Implementar los cambios en `PagoFacturaBackend` y `FakeBackend`.**
- [ ] **Step 4: Ejecutar `mvn -o test`** (y con MariaDB si está disponible) — esperado: BUILD OK, 0 fallos; reportar cuántas omitidas.
- [ ] **Step 5: Reportar archivos cambiados (sin commit).**

---

### Task 4: Documentación y grafo

**Files:**
- Modify: `docs/api-contabilidad.md` (nueva subsección 7.7 "Modos REAL, PRUEBA y SIMULADO")

- [ ] **Step 1: Escribir 7.7:** qué hace cada modo, que se activa con una fila en `api_fel_prueba` (scripts `api_fel_prueba_setup.sql` y la plantilla `.example` copiada fuera del repo), que el modo se congela por operación, el prefijo del mensaje, serie `SIMULADO`, PDF simulado, y el riesgo pendiente de frases/afiliación del NIT de prueba. Indicar que en producción no debe crearse la tabla.
- [ ] **Step 2: Ejecutar `mvn -o compile` y `GRAPHIFY_OUT="$PWD/graphify-out" graphify update src/main/java/com/simpletecno/sopdi`** — esperado: BUILD SUCCESS y grafo actualizado.
- [ ] **Step 3: Reportar resultado final (sin commit).**
