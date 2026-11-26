# SOPDI — guía para Claude

ERP web (contabilidad, compras, tesorería, ventas, inventario, RRHH, operativo) sobre Vaadin 7 + Tomcat.

## Stack

| Tema | Valor | Fuente |
|---|---|---|
| Java | **11** (`maven.compiler.source/target = 11`). JDK local: Amazon Corretto 11.0.25 | `pom.xml` |
| Build | **Maven** (≥ 3.6; local 3.9.9). Sin wrapper `mvnw`. Empaquetado `war`, artefacto `sopdi-4.0` | `pom.xml` |
| JVM de Maven | `--add-opens java.base/sun.net.www.protocol.file=ALL-UNNAMED` | `.mvn/jvm.config` |
| UI | Vaadin **7.7** (BOM 7.7.35, `vaadin-server` fijado en 7.7.5), tema Valo, add-ons: confirmdialog, numberfield, messagebox, easyuploads, multifileupload, tableexport, vaadin-icons, charts | `pom.xml` |
| API REST | Jersey 2.36 (JAX-RS) + Jackson 2.15 + Swagger/OpenAPI 2.2, en `/api/*`; recursos registrados en `api/ApiApplication.java` | `web.xml`, `ApiApplication.java` |
| Base de datos | MariaDB/MySQL por JDBC directo (`DriverManager`, driver `org.mariadb.jdbc.Driver`). Sin ORM ni pool | `MyDatabaseProvider.java` |
| Configuración | `<env-entry>` de `web.xml` leídas por JNDI (`java:comp/env/...`) en `configuracion/EnvironmentVars.java`: DB_URL, DB_USERNAME, DB_PASSWORD, SMTP_*, DTE_PATH, MODO, EMAIL_ACTIVO… | `web.xml` |
| Otros | iText 5.5 (PDF), Apache POI 3.15 (Excel), MPXJ, javax.mail, org.json, Lombok 1.18.30, slf4j-log4j12, JAX-WS (clientes SOAP de Banguat y Guatefacturas, generados con `wsimport`) | `pom.xml` |
| Pruebas | JUnit 4.13.2 + H2 2.2 (scope test) | `pom.xml` |
| Servlet API | 3.0.1 (`provided`) | `pom.xml` |
| Tomcat | Producción: **9.0.98**. Local: 8.5.100 (`apache-tomcat-8.5.100/`, `.smarttomcat/`), distinta de producción | usuario |

## Comandos

```bash
mvn compile                 # compilar (genera también los clientes JAX-WS en generate-sources)
mvn -o compile              # lo mismo, sin red (los WSDL de Guatefacturas son URLs remotas)
mvn test                    # pruebas; las que necesitan MariaDB se omiten si no se pasa la propiedad
mvn test -Dsopdi.test.mariadb.base=jdbc:mariadb://127.0.0.1:3306/   # incluye pruebas contra MariaDB local (usuario root sin clave, crea esquemas temporales)
mvn -DskipTests package     # WAR en target/sopdi-4.0.war
```

Estado verificado el 2026-11-26: `mvn -o test` → BUILD OK, 26 pruebas, 0 fallos, 7 omitidas (sin MariaDB).

Pruebas existentes: `src/test/java/.../api/PagoFacturaRegressionTest`, `compras/OrdenCompraParcialTest`, `tesoreria/NumeracionChequesRegressionTest`.

### Despliegue en Tomcat

- **Solo clases** (forma habitual): `mvn compile` y luego `deploy-classes.bat` (Windows) o `deploy-classes.sh` (Git Bash). Copia `target/classes` por SSH/SCP a **dos** apps del servidor, `sopdi` y `sopdi_fundamex` (`/opt/tomcat/webapps/<app>/WEB-INF/classes`), y hace `touch` de su `web.xml` para que Tomcat recargue. `--check` valida sin conectarse.
  - Cada script es de un desarrollador distinto y usa su propio usuario SSH, a propósito: `deploy-classes.sh` es el original (lo usa otro desarrollador) y `deploy-classes.bat` es el del usuario de este repo. No unificarlos ni cambiar el usuario de ninguno.
- **WAR completo**: se ha hecho alguna vez por SSH con comandos. **[PENDIENTE]** El procedimiento exacto no está documentado; no improvisarlo.
- **Nunca ejecutar un despliegue sin que el usuario lo pida explícitamente en ese momento.** Afecta producción de dos empresas.

**[PENDIENTE] Widgetset:** `web.xml` apunta a `com.simpletecno.sopdi.AppWidgetSet`, pero en `src/main/resources` solo existe `com/simpletecno/SopdiWidgetSet.gwt.xml` y el `vaadin-maven-plugin` tiene `<skip>true</skip>`. Hace años que no se compila y nadie recuerda el procedimiento. Por eso, no agregar add-ons de Vaadin con parte cliente (widgets GWT) ni tocar el widgetset o el `vaadin-maven-plugin` sin acordarlo antes.

## Estructura

```
src/main/java/com/simpletecno/sopdi/
  SopdiUI.java            UI principal Vaadin, login, menú y Navigator (también define SopdiUIServlet con @WebServlet "/*")
  MyDatabaseProvider.java conexión JDBC por sesión
  api/                    API REST Jersey (resource/, model/, filtro ApiKeyFilter, PagoFactura*)
  compras/ contabilidad/ tesoreria/ ventas/ inventario/ recursoshumanos/ operativo/ calendario/
                          módulos de negocio (Views, Forms/Windows, PDFs)
  configuracion/          catálogos y EnvironmentVars
  seguridad/              SessionInformation, usuarios, control de acceso
  utilerias/              Utileria, Transaccion, correo, helpers
  extras/infile/          certificación FEL (Infile)
src/main/java/banguat/    cliente SOAP de tipo de cambio Banguat (generado; no editar a mano)
src/main/java/com/simpletecno/components/calendar/  componente de calendario
src/main/resources/       scripts *_setup.sql de tablas nuevas, widgetset .gwt.xml
src/main/webapp/          WEB-INF/web.xml, META-INF/context.xml, VAADIN/ (temas, echarts), img/, swagger-ui.html
src/wsdl/, src/jax-ws-catalog.xml   WSDL locales para wsimport
src/test/java/            pruebas JUnit
docs/                     análisis y notas funcionales (docs/sql: consultas de diagnóstico)
```

Carpetas que no son código fuente: `target/`, `apache-tomcat-8.5.100/` (Tomcat local), `src/main/webapp/projectfiles/` y `pdfreceipts/` (archivos de usuario, en `.gitignore`), `graphify-out/`.

## Clases centrales

- **`utilerias/Utileria`**: caja de herramientas compartida por casi todo el sistema (~190 archivos). Desde 2026-11-26 su código está dividido por tema y `Utileria` solo **delega** (mismas firmas, nadie tuvo que cambiar):
  - `utilerias/Fechas`: formatos y cálculos de fechas (todo `static`).
  - `utilerias/Numeros`: `format`, `formatSimple`, `round` y los `DecimalFormat` compartidos.
  - `utilerias/CodigoPartida`: `nextCodigoPartida`, `nextCodigosPartida` y correlativos (`folio_codigo_partida`). Crítico contablemente: no tocar sin pruebas.
  - `utilerias/FiltrosGrid`: filtros de cabecera para `Grid`.
  - Queda propio de `Utileria`: referencia/autorización de instancia, `rellenaString`, `escribirLog`, código postal, UUID, IP local.
  - **Código nuevo** llama directo a `Fechas`/`Numeros`/`CodigoPartida`/`FiltrosGrid`. El código viejo se migra solo cuando se toca ese archivo por otra razón; no hacer migraciones masivas.
  - **No cambiar el comportamiento** de un método movido sin revisar todos sus usos: hay ~45 métodos de fechas casi duplicados con diferencias sutiles. `UtileriaCaracterizacionTest` fija el comportamiento actual y debe seguir pasando.
- **`SopdiUI`**: expone `sessionInformation` (empresa, usuario, tipo de cambio) y `databaseProvider` a todas las pantallas.
- **`configuracion/CuentasContablesDefault`**: cuentas contables por defecto de la empresa, cargadas al iniciar sesión.
- **Órdenes de compra** (`compras/OrdenCompra*`, `TipoOrdenCompra`, `OrdenCompraParcial`, `OrdenCompraDetallePlu`): desarrollo **en curso, no terminado**. Hay piezas todavía poco conectadas (por ejemplo `ESTIMACION`, `COMPRA_PARCIAL`, `CONSTRUCTORA`); revisar caso por caso antes de asumir que algo sobra o falta.

## Convenciones observadas

Para **código nuevo**, seguir la skill `convenciones-sopdi` (`.claude/skills/convenciones-sopdi/`). En resumen:
- Nombres de negocio en español; sufijos de componentes `Cbx`, `Txt`, `Btn`, `Dt`, `Container`, `Grid`, `*_PROPERTY`.
- Clases `XxxView` (opción de menú, implementa `View`), `XxxForm`/`XxxWindow` (ventanas), `XxxPDF` (reportes iText), `XxxService` o clase por funcionalidad para el SQL.
- `PreparedStatement` + try-with-resources, filtrar siempre por `IdEmpresa`; transacciones con `utilerias/Transaccion.ejecutar`.
- `java.util.logging` (`LOG.log(Level.SEVERE, ..., ex)`) + `Notification` al usuario.
- `ConfirmDialog` para eliminar/anular/contabilizar.

El **código existente** mezcla estilos (SQL concatenado con `Statement`, campos `stQuery`/`rsRecords`, `((SopdiUI) UI.getCurrent())`, clases anónimas, `printStackTrace`). No se normaliza salvo que se pida; al tocar un método viejo se respeta su estilo local.

## Reglas de trabajo

1. **Cambios mínimos.** Solo lo que pide la tarea: nada de refactors, renombres, reformateo ni limpieza de imports en código que no se toca.
2. **Antes de modificar una clase, buscar quién la usa**, no solo en Java:
   - Referencias Java (`graphify query`/`explain`, luego grep).
   - XML: `web.xml` (UI, servlets, `ApiApplication`), `*.gwt.xml`, `jax-ws-catalog.xml`, `pom.xml`.
   - **Reflexión y base de datos**: el menú se arma con `Class.forName(opcion_menu.Clase)` en `SopdiUI` (≈ línea 578). Los `View` se cargan **por nombre completo guardado en la tabla `opcion_menu`**: renombrar o mover de paquete un `View` rompe el menú sin error de compilación (la excepción se ignora). Revisar también los scripts `*_setup.sql` y `docs/sql`.
   - API: `ApiApplication.register(...)` y anotaciones `@Path`.
   - Cadenas con nombres de clase o de método.
3. **No tocar sin preguntar**: `web.xml`, `context.xml`, `server.xml` (y demás config de Tomcat en `apache-tomcat-8.5.100/conf` o `.smarttomcat/`), archivos `.properties`, `<env-entry>`, `.mvn/jvm.config`.
   - `web.xml` contiene credenciales: no copiar sus valores a otros archivos, logs ni mensajes.
4. **No agregar ni actualizar dependencias** (`pom.xml`) sin preguntar.
5. **Respetar Java 11.** No usar sintaxis ni APIs posteriores: `switch` como expresión (14), text blocks (15), records y `instanceof` con patrón (16), `Stream.toList()` (16), etc. `var` sí está disponible (10/11). Vaadin 7: no usar APIs de Vaadin 8+.
6. **Compilar después de cada cambio** con `mvn -o compile` (o `mvn compile` si faltan dependencias) y, si el cambio toca lógica con pruebas, `mvn -o test`. Informar el resultado real.
7. **No adivinar.** Si algo no está claro, marcarlo **[PENDIENTE]** y preguntar.
8. Nunca hacer commit, push ni despliegue sin que se pida.

## Pendientes

- Separar las comunidades grandes y poco cohesionadas que detectó graphify (UI Core y Utilerías, Ventanas JDBC Vaadin). **[PENDIENTE]** plan; no empezar sin acordarlo.
- Documentar el procedimiento de despliegue del WAR completo por SSH.
- Averiguar cómo se compila el widgetset (`AppWidgetSet` frente a `SopdiWidgetSet.gwt.xml`).
- Producción corre Tomcat 9.0.98 y local 8.5.100: al probar en local, tener presente que no es el mismo contenedor.

## graphify

This project has a knowledge graph at graphify-out/ with god nodes, community structure, and cross-file relationships.

Rules:
- When graphify-out/graph.json exists, run `graphify query "<question>"` before your first grep, search or source-file read for a codebase question, and put this rule in every subagent prompt that explores code. Read raw files only for lines the graph or an earlier read already located. Use `graphify path "<A>" "<B>"` for relationships and `graphify explain "<concept>"` for focused concepts. When the answer is under a Markdown heading, `graphify section "<heading>"` prints that section's text, so the .md need not be opened. These return a scoped subgraph, usually much smaller than GRAPH_REPORT.md or raw grep output.
- If graphify-out/wiki/index.md exists, use it for broad navigation instead of raw source browsing.
- Read graphify-out/GRAPH_REPORT.md only for broad architecture review or when query/path/explain do not surface enough context.
- After modifying code, keep the graph current (AST-only, no API cost). In this repo the graph covers `src/main/java/com/simpletecno/sopdi` but lives in the root `graphify-out/`, so run from the repo root: `GRAPHIFY_OUT="$PWD/graphify-out" graphify update src/main/java/com/simpletecno/sopdi`. Plain `graphify update` or `graphify update .` writes a second `graphify-out/` in the wrong place.
- A committed graphify-out/graph.json is rewritten whole on every build, so a large diff to it in a pull request is expected. Do not flag it as churn or suggest skipping the graph rebuild or its hooks.
