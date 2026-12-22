# API de contabilidad SOPDI contrato de integración y comportamiento actual

Fecha de revisión: 18 de noviembre de 2026. Validado contra el código el 30 de noviembre de 2026.  
Formato: Markdown en UTF-8.  
Referencia Git: el flujo FEL descrito se confirmó en el commit `2d83337` (26 de noviembre de 2026); la referencia original `9c7f832` es anterior y no contiene ese código.  
Versión declarada en OpenAPI: `1.1.0`. Versión del proyecto Maven: `4.0`.

Esta revisión incorpora empresa/receptor validados, idempotencia y conciliación administrativa. Véase la [guía para KOMCLIK y soporte](integracion-komclik-idempotencia-conciliacion.md). El código se probó con INFILE simulado y bases aisladas; no se aplicó la migración ni se certificó en un ambiente de negocio.

Los motivos de los cambios, los flujos revisados y los resultados de las pruebas están en el [resumen de la integración](resumen-cambios-api-contabilidad.md).

## Índice

1. [Propósito y criterios de lectura](#1-proposito-y-criterios-de-lectura)
2. [Arquitectura y acceso HTTP](#2-arquitectura-y-acceso-http)
3. [Claves y autenticación](#3-claves-y-autenticacion)
4. [Inventario de operaciones](#4-inventario-de-operaciones)
5. [Contrato de proveedores](#5-contrato-de-proveedores)
6. [Contrato de partidas contables](#6-contrato-de-partidas-contables)
7. [Contrato de pago y factura FEL](#7-contrato-de-pago-y-factura-fel)
8. [Proceso interno de pago y factura](#8-proceso-interno-de-pago-y-factura)
9. [Persistencia y relaciones](#9-persistencia-y-relaciones)
10. [Errores y compatibilidad transversal](#10-errores-y-compatibilidad-transversal)
11. [Ejemplos de consumo](#11-ejemplos-de-consumo)
12. [Matriz de comparación con el consumidor](#12-matriz-de-comparacion-con-el-consumidor)
13. [Escenarios de verificación](#13-escenarios-de-verificacion)
14. [Fuentes y límites de la revisión](#14-fuentes-y-limites-de-la-revision)

<a id="1-proposito-y-criterios-de-lectura"></a>
## 1. Propósito y criterios de lectura

Este documento explica cómo funciona el API REST de contabilidad de SOPDI y establece una referencia para comparar su contrato con la implementación de un sistema consumidor. Incluye administración de claves, proveedores, partidas contables y certificación de facturas con INFILE.

La conclusión principal para una integración es que los recursos comparten autenticación, pero **no comparten todas las reglas de empresa, validación, actualización y respuesta**. El consumidor debe analizar cada operación individualmente. Tampoco debe interpretar el nombre de una operación o su descripción Swagger como garantía de todas las acciones que sugiere.

La documentación se obtuvo mediante inspección del código local. El directorio contiene cambios respecto de la referencia Git, incluidos archivos de configuración; por eso el hash identifica el punto de referencia y no una instantánea exacta de todo lo revisado. No se verificó qué versión está desplegada ni se consultaron datos reales.

Se utilizan tres niveles de afirmación:

| Nivel | Significado |
| --- | --- |
| Implementado | La condición, transformación o consulta aparece expresamente en el código revisado. |
| Consecuencia del código | Resultado deducible de la secuencia de llamadas o de los valores asignados; no se presenta como una prueba en producción. |
| Por verificar en ejecución | Depende del contenedor, Jackson, JDBC, esquema instalado, configuración, INFILE o datos no inspeccionados. |

Las restricciones de longitud, unicidad, nulabilidad y referencias que no estén declaradas en el recurso no deben darse por inexistentes: podrían estar en la base de datos. En sentido inverso, una anotación Swagger `required` no demuestra que exista una validación equivalente en Java.

Los ejemplos usan identificadores, nombres y valores ficticios. Los cuerpos de éxito presuponen que las escrituras y las restricciones de la base de datos permiten la operación. Este documento no acredita compatibilidad con un consumidor cuyo código no se ha revisado.

<a id="2-arquitectura-y-acceso-http"></a>
## 2. Arquitectura y acceso HTTP

### 2.1 Componentes y recorrido de una solicitud

`ApiKeysForm` es una ventana Vaadin para administrar credenciales. No es un endpoint HTTP de negocio. La API se configura por separado:

~~~text
Sistema consumidor
  -> servlet JerseyAPI bajo /api/*
  -> ApiKeyFilter
       -> api_key mediante una conexión JDBC
       -> propiedad interna apiKeyIdEmpresa
  -> recurso REST
       -> modelo Java deserializado desde JSON
       -> nueva conexión JDBC para la operación
       -> consultas e inserciones
       -> para pagoyfactura: certificación INFILE y descarga PDF
  -> respuesta HTTP y serialización JSON
~~~

`ApiApplication` registra expresamente `ProveedorResource`, `ContabilidadPartidaResource`, `PagoYFacturaResource`, `ClienteResource`, `JacksonFeature`, `ApiKeyFilter` y `OpenApiResource`. La presencia de otras clases contables en SOPDI no las convierte en servicios REST ni demuestra que estos recursos ejecuten las reglas de la interfaz Vaadin.

`DbHelper.getConnection()` carga el controlador MariaDB y utiliza `DriverManager.getConnection`. Las variables `DB_URL`, `DB_USERNAME` y `DB_PASSWORD` se resuelven mediante `EnvironmentVars` desde el contexto JNDI `java:comp/env`. No se muestra un pool de conexiones específico de la API en este helper.

La validación de clave y la operación de negocio abren conexiones separadas. No hay una transacción compartida entre ambas fases.

Fuentes: [configuración REST](../src/main/java/com/simpletecno/sopdi/api/ApiApplication.java), [mapeo del servlet](../src/main/webapp/WEB-INF/web.xml#L51), [conexiones](../src/main/java/com/simpletecno/sopdi/api/DbHelper.java#L17) y [variables de entorno](../src/main/java/com/simpletecno/sopdi/configuracion/EnvironmentVars.java).

### 2.2 Construcción de la URL

La estructura es:

~~~text
URL_APLICACION = esquema://host[:puerto][/contexto]
URL_API       = URL_APLICACION + /api
~~~

Ejemplo ilustrativo:

~~~text
URL_APLICACION = https://sopdi.example.invalid/sopdi
URL_API       = https://sopdi.example.invalid/sopdi/api
~~~

El prefijo `/api/*` está establecido en `web.xml`. El contexto real depende del despliegue; no se debe fijar el dominio, puerto o contexto a partir del nombre del repositorio.

Los recursos de negocio declaran `application/json` para entrada y salida. Para solicitudes con cuerpo se recomienda enviar `Content-Type: application/json` y `Accept: application/json`. El PDF de FEL viaja como texto Base64 dentro de JSON, no como el cuerpo binario de la respuesta.

### 2.3 Swagger y OpenAPI

| Dirección relativa a URL_APLICACION | Uso | Autenticación en el filtro |
| --- | --- | --- |
| `/swagger-ui.html` | Interfaz web Swagger | Archivo estático fuera del mapeo REST |
| `/api/openapi.json` | Especificación OpenAPI JSON | Excluida expresamente |
| `/api/openapi.yaml` | Especificación OpenAPI YAML | Excluida expresamente |

La exclusión compara la ruta relativa exactamente con `openapi.json` y `openapi.yaml`. No se debe extrapolar a otras rutas o variantes.

La página Swagger construye la URL de especificación como `window.location.origin + "/sopdi/api/openapi.json"`. Ese contexto está fijado a `/sopdi`; desplegar con otro contexto requiere revisar esta página aunque el servlet REST funcione. La página carga recursos desde un CDN y utiliza `persistAuthorization: true`.

OpenAPI declara el esquema `ApiKeyAuth`, tipo `apiKey`, ubicación `header`, nombre `X-API-Key`. Sus descripciones y esquemas son útiles para descubrir el API, pero no enumeran todas las validaciones ni todas las diferencias entre lectura y escritura. La descripción general dice: "API REST para proveedores, clientes por empresa, partidas y operaciones FEL trazables".

Fuentes: [configuración OpenAPI](../src/main/java/com/simpletecno/sopdi/api/ApiApplication.java), [Swagger UI](../src/main/webapp/swagger-ui.html) y [exclusión de autenticación](../src/main/java/com/simpletecno/sopdi/api/ApiKeyFilter.java#L38).

### 2.4 Convenciones JSON

Los modelos aplican `@JsonInclude(NON_NULL)`: sus propiedades Java con valor `null` se omiten al serializar. Una cadena vacía, un cero o un booleano `false` no son nulos y pueden aparecer.

| Tipo Java | Representación JSON prevista | Observación |
| --- | --- | --- |
| `String` | string | Incluye fechas, códigos y números de documento definidos como texto. |
| `Long` | number entero o propiedad ausente | En Java admite null. Verificar precisión en consumidores JavaScript. |
| `Integer` | number entero o propiedad ausente | Usado en número de cuota y código de resultado. |
| `Double` | number | Se mantiene en partidas; FEL utiliza BigDecimal con escala máxima de dos decimales. |
| `boolean` | true o false | Primitivo; su valor inicial es false. |
| `List<Cuota>` | array | Puede recibirse ausente, vacío o con objetos cuota. |

Los nombres JSON se derivan de los getters y setters de los modelos registrados con Jackson. Los ejemplos de este documento usan sus nombres camelCase, como `idEmpresa`, `codigoCC` y `esAgenteRetenedorISR`. Los mensajes de error que dicen `IdEmpresa` o `Monto` no cambian el nombre JSON a PascalCase.

FEL incorpora un deserializador específico de idProveedor que acepta código textual o entero heredado. BigDecimal mantiene importes decimales exactos. El ObjectMapper del adaptador se utiliza para snapshots internos; no establece una política global de campos desconocidos ni alias PascalCase para las solicitudes HTTP. Las otras rutas conservan su serialización previa.

<a id="3-claves-y-autenticacion"></a>
## 3. Claves y autenticación

### 3.1 Entrada administrativa y permisos

La edición de una empresa contable agrega la pestaña **API Keys** únicamente cuando el perfil de sesión es exactamente `ADMINISTRADOR`. El botón **Administrar API Keys** abre `ApiKeysForm` con el identificador y nombre de la empresa. Si la empresa aún tiene identificador `"0"`, se pide guardarla primero.

La ventana verifica otra vez el perfil. Si falla la comprobación, presenta acceso restringido y no construye la administración normal. La autenticación REST no usa ese perfil: una vez obtenida una clave válida, el filtro no exige iniciar sesión Vaadin ni comprobar el perfil del usuario consumidor.

Fuentes: [pestaña y botón](../src/main/java/com/simpletecno/sopdi/configuracion/EmpresasContablesForm.java#L373) y [guardia de la ventana](../src/main/java/com/simpletecno/sopdi/api/ApiKeysForm.java#L77).

### 3.2 Esquema esperado de api_key

La ventana intenta crear la tabla si no existe y agregar columnas faltantes en instalaciones anteriores.

| Columna | Definición de la creación actual | Uso |
| --- | --- | --- |
| `IdApiKey` | INT, AUTO_INCREMENT, PRIMARY KEY | Identificador administrativo. |
| `IdEmpresa` | INT NULL | Empresa asociada; NULL significa clave global en el filtro. |
| `Nombre` | VARCHAR(255) NULL | Nombre o descripción visible. |
| `KeyValue` | VARCHAR(255) NOT NULL | Se compara directamente con el header. |
| `Activo` | TINYINT(1) NOT NULL DEFAULT 1 | Debe ser exactamente 1 para autenticar. |
| `FechaCreacion` | TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP | Fecha de creación. |
| `FechaVencimiento` | DATE NULL | NULL significa sin vencimiento. |

La creación define unicidad de `KeyValue` e índice por `IdEmpresa`. La rutina de adaptación únicamente comprueba algunas columnas; no acredita que todos los índices y restricciones de una tabla preexistente queden idénticos al esquema nuevo. Los fallos de DDL se registran y no interrumpen explícitamente el constructor de la ventana.

El script `api_key_setup.sql` describe otro esquema: usa `Id`, `Descripcion` y `CreadoEn`, y no declara empresa ni vencimiento. La ventana no renombra ni copia esos datos: intenta agregar columnas nuevas. En particular, agregar `IdApiKey AUTO_INCREMENT PRIMARY KEY` puede fallar si la tabla ya tiene la clave primaria autoincremental del script. Ejecutar solo el script no asegura compatibilidad con el filtro actual, que consulta `IdEmpresa` y `FechaVencimiento`.

El script incluye una credencial fija de ejemplo de desarrollo; su valor no se reproduce aquí ni debe utilizarse como credencial de integración. La migración efectiva de instalaciones antiguas debe verificarse aparte.

Fuentes: [creación y adaptación](../src/main/java/com/simpletecno/sopdi/api/ApiKeysForm.java#L270) y [script inicial](../src/main/resources/api_key_setup.sql).

### 3.3 Operaciones de la ventana

| Acción | Comportamiento implementado |
| --- | --- |
| Nueva | Exige nombre no vacío tras trim, genera clave, la inserta activa y la muestra. |
| Permanente | Es el valor inicial del formulario; guarda FechaVencimiento como NULL. |
| Con vencimiento | Exige seleccionar una fecha; no se observa rechazo de una fecha pasada. |
| Editar | Cambia nombre y vencimiento; conserva el valor de la clave. |
| Activar o desactivar | Alterna Activo entre 1 y 0 para el registro seleccionado. |
| Copiar clave | Consulta el valor completo y lo muestra en un campo de solo lectura para copia manual. |
| Eliminar | Ejecuta DELETE del registro seleccionado; no se observa confirmación adicional en ese método. |
| Listar | Muestra solo claves de la empresa, por IdApiKey descendente y con valor enmascarado. |

La ventana limita sus lecturas y cambios por `IdEmpresa`; las claves globales no forman parte de su listado ordinario por empresa. No se identificó en esta interfaz una opción para crear una clave global.

La generación usa 32 bytes de `SecureRandom`, codificados con Base64 URL sin padding y prefijo `sk_`. Eso produce 43 caracteres codificados más el prefijo, para un total de 46 caracteres. El filtro no exige ese prefijo ni longitud: acepta el valor coincidente almacenado.

El listado muestra los primeros siete caracteres, una elipsis y los últimos cuatro cuando la clave tiene más de doce caracteres; para valores cortos muestra puntos. El enmascaramiento es visual. La clave completa se guarda en `KeyValue` y se puede recuperar desde la ventana; no se aplica un hash en estas rutas.

Fuentes: [guardar](../src/main/java/com/simpletecno/sopdi/api/ApiKeysForm.java#L365), [estado y eliminación](../src/main/java/com/simpletecno/sopdi/api/ApiKeysForm.java#L455), [recuperar valor](../src/main/java/com/simpletecno/sopdi/api/ApiKeysForm.java#L497) y [generación y máscara](../src/main/java/com/simpletecno/sopdi/api/ApiKeysForm.java#L555).

### 3.4 Validación por solicitud

El consumidor envía:

~~~http
X-API-Key: CLAVE_DE_LA_INTEGRACION
~~~

El filtro consulta una fila que cumpla simultáneamente:

~~~sql
SELECT IdEmpresa
FROM api_key
WHERE KeyValue = ?
  AND Activo = 1
  AND (FechaVencimiento IS NULL OR FechaVencimiento >= CURDATE())
~~~

No recorta el valor del header antes de compararlo. `isBlank()` detecta su ausencia o contenido en blanco. La sensibilidad a mayúsculas de la comparación de valores depende también de la colación de la base de datos, no de una comparación criptográfica Java.

La clave sigue vigente durante su fecha de vencimiento según `CURDATE()` del servidor de base de datos. No se evalúa una hora de expiración. El día siguiente deja de satisfacer la consulta. Una clave activa puede estar vencida; activación y vigencia son condiciones independientes.

| Condición | HTTP | Cuerpo |
| --- | --- | --- |
| Header ausente o en blanco | 401 | `{"error":"Falta el header X-API-Key"}` |
| Sin coincidencia activa y vigente | 401 | `{"error":"API Key inválida, inactiva o vencida"}` |
| Excepción al consultar la clave | 401 | Mismo mensaje de clave inválida; se registra el fallo en servidor. |
| Clave válida | Continúa | Se expone IdEmpresa como propiedad interna apiKeyIdEmpresa. |

La propiedad interna es un `Long` o null. No es un parámetro que deba enviar el consumidor. No hay caché de validación en este filtro: vuelve a consultar la base de datos por solicitud. Un cambio administrativo afectará las validaciones posteriores, sin implicar cancelación de operaciones ya iniciadas.

Fuente: [ApiKeyFilter completo](../src/main/java/com/simpletecno/sopdi/api/ApiKeyFilter.java#L33).

### 3.5 Alcance real por empresa

**Autenticar la clave no garantiza por sí mismo aislamiento por empresa.** Cada recurso debe consumir la propiedad expuesta por el filtro.

| Recurso y acción | Clave con empresa | Clave global |
| --- | --- | --- |
| Listar partidas | Fuerza idEmpresa a la empresa de la clave, ignorando el filtro recibido. | Usa idEmpresa si se envía; sin él no limita empresa. |
| Consultar partida por ID | Devuelve 404 si la fila corresponde a otra empresa. | Consulta por ID sin restricción de empresa. |
| Crear partida | Sobrescribe idEmpresa del cuerpo con la empresa de la clave. | Usa el valor del cuerpo, incluso null en el binding. |
| Actualizar partida | Agrega AND IdEmpresa = ? al UPDATE. | Actualiza por IdPartida sin restricción de empresa. |
| Proveedores, todas las operaciones | No consulta la empresa resuelta; opera sobre proveedor. | Mismo comportamiento. |
| Pago y factura | Compara idEmpresa con la clave; discrepancia produce 403. | Exige idEmpresa explícito. |
| Clientes y operaciones FEL | Limita por empresa de la clave; un filtro distinto produce 403. | Exige idEmpresa explícito. |

El aislamiento continúa dependiendo del recurso. Partidas conserva sus reglas de alcance o 404; FEL, clientes y operaciones comprueban la empresa y responden 403 ante discrepancias. El CRUD de proveedores permanece global y no debe interpretarse como listado de clientes exclusivo de una empresa.

Fuentes: [partidas](../src/main/java/com/simpletecno/sopdi/api/resource/ContabilidadPartidaResource.java#L53), [proveedores](../src/main/java/com/simpletecno/sopdi/api/resource/ProveedorResource.java#L28) y [pago y factura](../src/main/java/com/simpletecno/sopdi/api/resource/PagoYFacturaResource.java).

<a id="4-inventario-de-operaciones"></a>
## 4. Inventario de operaciones

Todas las rutas de negocio se expresan respecto de `URL_API` y requieren clave válida.

| ID de referencia documental | Método | Ruta | Éxito explícito | Acción |
| --- | --- | --- | --- | --- |
| PROV-LIST | GET | `/proveedores` | 200, array | Listar y buscar. |
| PROV-GET | GET | `/proveedores/{id}` | 200, objeto | Consultar por ID. |
| PROV-POST | POST | `/proveedores` | 201, objeto | Crear proveedor. |
| PROV-PUT | PUT | `/proveedores/{id}` | 200, objeto | Actualizar conjunto fijo de campos. |
| PROV-DELETE | DELETE | `/proveedores/{id}` | 204, sin cuerpo | Eliminar físicamente. |
| PART-LIST | GET | `/contabilidad-partidas` | 200, array | Listar filas contables. |
| PART-GET | GET | `/contabilidad-partidas/{id}` | 200, objeto | Consultar una fila por IdPartida. |
| PART-POST | POST | `/contabilidad-partidas` | 201, objeto | Insertar una fila contable. |
| PART-PUT | PUT | `/contabilidad-partidas/{id}` | 200, objeto | Actualizar nueve campos de una fila. |
| FEL-POST | POST | `/pagoyfactura` | 200 completada; 202 pendiente | Certificar o recuperar la operación existente. |
| CLIENT-LIST | GET | `/clientes` | 200, array | Buscar fichas empresariales por NIT exacto. |
| FEL-GET | GET | `/pagoyfactura/operaciones/{id}` | 200, objeto | Consultar metadatos por operación. |
| FEL-REF | GET | `/pagoyfactura/operaciones` | 200, objeto | Consultar por idTransaction exacto y empresa. |

Estos identificadores documentales sirven para referenciar escenarios; no son valores de `operationId` acreditados del OpenAPI. Se agregan los dos endpoints documentales GET `/openapi.json` y GET `/openapi.yaml`, excluidos de autenticación.

No se implementan DELETE de partidas, PATCH, rutas REST de anulación/NC, búsqueda por numeroComprobante ni descarga dedicada de PDF. La consulta de conciliación se realiza por idOperacion o idTransaction. La administración de claves y la resolución de operaciones son interfaces Vaadin, no rutas REST de aprobación.

<a id="5-contrato-de-proveedores"></a>
## 5. Contrato de proveedores

### 5.1 Modelo y reglas por campo

El recurso opera sobre la tabla `proveedor`, cuya clave consultada es `Id`. El modelo tiene 28 propiedades. No contiene `idEmpresa`.

En la tabla siguiente, **texto** significa Java `String` y JSON string; **booleano** significa Java `boolean` y JSON true/false; **entero largo** significa Java `Long` y JSON number entero. En POST los textos opcionales null se convierten en cadena vacía al escribir. En PUT sucede lo mismo para todos los textos incluidos en el UPDATE. Los booleanos omitidos quedan en false.

| Propiedad JSON | Tipo | POST | PUT | GET y particularidades |
| --- | --- | --- | --- | --- |
| `id` | entero largo | No entra en INSERT; se asigna la clave generada si JDBC la entrega. | Se establece con el ID de la ruta en la respuesta. | Lee Id. |
| `codigo` | texto | Se escribe; null se convierte en "". | No se actualiza. | Lee Codigo. |
| `codigoAnterior` | texto | Se escribe. | Se reemplaza. | Lee CodigoAnterior. |
| `nit` | texto | Se escribe, sin validación explícita de formato. | Se reemplaza. | Lee Nit. |
| `tipoPersona` | texto | Se escribe, sin catálogo validado por el recurso. | Se reemplaza. | Lee TipoPersona. |
| `regimen` | texto | Se escribe. | Se reemplaza. | Lee Regimen. |
| `genero` | texto | Se escribe. | Se reemplaza. | Lee Genero. |
| `nombre` | texto | Obligatorio no nulo y no blanco. | Se reemplaza sin repetir esa validación. | Lee Nombre. |
| `primerNombre` | texto | Se escribe. | Se reemplaza. | Lee PrimerNombre. |
| `segundoNombre` | texto | Se escribe. | Se reemplaza. | Lee SegundoNombre. |
| `primerApellido` | texto | Se escribe. | Se reemplaza. | Lee PrimerApellido. |
| `segundoApellido` | texto | Se escribe. | Se reemplaza. | Lee SegundoApellido. |
| `apellidoCasada` | texto | Se escribe. | Se reemplaza. | Lee ApellidoCasada. |
| `nacionalidad` | texto | Se escribe. | Se reemplaza. | Lee Nacionalidad. |
| `dpi` | texto | Se escribe; no se debe convertir a número por su significado. | Se reemplaza. | Lee Dpi. |
| `direccion` | texto | Se escribe. | Se reemplaza. | Lee Direccion. |
| `telefono` | texto | Se escribe. | Se reemplaza. | Lee Telefono. |
| `telefonoEmergencia` | texto | Se escribe. | Se reemplaza. | Lee TelefonoEmergencia. |
| `email` | texto | Se escribe sin validación explícita de correo. | Se reemplaza. | Lee Email. |
| `esProveedor` | booleano | true escribe 1; false escribe 0. | Se reemplaza. | true solo cuando getInt devuelve 1. |
| `esCliente` | booleano | true escribe 1; false escribe 0. | Se reemplaza. | Mismo criterio. |
| `esBanco` | booleano | true escribe 1; false escribe 0. | Se reemplaza. | Mismo criterio. |
| `esAgenteRetenedorISR` | booleano | Se escribe como 1/0. | Se reemplaza. | Lee EsAgenteRetenedorISR. |
| `esAgenteRetenedorIVA` | booleano | Se escribe como 1/0. | Se reemplaza. | Lee EsAgenteRetenedorIVA. |
| `esInstitucionFiscal` | booleano | Se escribe como 1/0. | Se reemplaza. | Lee EsInstitucionFiscal. |
| `esInstitucionSeguroSocial` | booleano | Se escribe como 1/0. | Se reemplaza. | Lee EsInstitucionSeguroSocial. |
| `esSujetoRetencionDefinitivaISR` | booleano | Se escribe como 1/0. | No se actualiza. | El mapeo no lee su columna: permanece false. |
| `inhabilitado` | booleano | Se escribe como 1/0. | Se reemplaza. | Lee Inhabilitado. |

La ausencia de un booleano en un PUT no significa conservar su valor. El recurso construye un objeto nuevo y escribe false en los booleanos actualizables que no fueron enviados.

El caso de `esSujetoRetencionDefinitivaISR` exige atención: un POST puede devolver true porque devuelve el objeto recibido, pero un GET posterior devuelve false al no asignarlo en `mapRow`. El documento no interpreta ese GET como evidencia de que la base de datos almacenó false.

Los textos nulos leídos con `getString` se omiten de la respuesta por NON_NULL. Los valores SQL NULL leídos con `getInt` y comparados con 1 dan false, sin conservar la distinción entre NULL y cero.

Fuentes: [modelo Proveedor](../src/main/java/com/simpletecno/sopdi/api/model/Proveedor.java#L6), [mapeo de lectura](../src/main/java/com/simpletecno/sopdi/api/resource/ProveedorResource.java#L229), [binding POST](../src/main/java/com/simpletecno/sopdi/api/resource/ProveedorResource.java#L261) y [binding PUT](../src/main/java/com/simpletecno/sopdi/api/resource/ProveedorResource.java#L291).

### 5.2 GET /proveedores

**Entrada:** no tiene cuerpo. Los parámetros de consulta son:

| Parámetro | Tipo Java | Predeterminado | Comportamiento |
| --- | --- | --- | --- |
| `buscar` | String | null | Si no es null ni blanco, filtra Nombre LIKE o Nit LIKE. |
| `pagina` | int | 1 | Menor que 1 se normaliza a 1. |
| `tamano` | int | 50 | Entre 1 y 500 inclusive; cualquier valor fuera del rango se reemplaza por 50. |

La búsqueda usa `"%" + buscar + "%"` como parámetro SQL. No hace trim del texto ni escapa los comodines LIKE `%` y `_`. Aunque los parámetros se enlazan con PreparedStatement, esos caracteres conservan su significado de búsqueda. La colación determina sensibilidad a mayúsculas y acentos.

Ordena por `Nombre`, y aplica `LIMIT tamano OFFSET (pagina - 1) * tamano`. No se agrega un segundo criterio de desempate.

**Respuesta 200:** array de objetos Proveedor, sin envoltura, conteo, número de páginas ni enlaces. Si no hay coincidencias devuelve `[]`. El consumidor puede continuar solicitando páginas; con modificaciones concurrentes y nombres repetidos no se garantiza una instantánea estable.

**Errores explícitos:** 500 ante excepciones capturadas; además, 401 del filtro. Un parámetro que no pueda convertirse a int se resuelve por JAX-RS antes del método; no tiene cuerpo de error propio definido aquí.

Ejemplo de ruta: `/proveedores?buscar=Ejemplo&pagina=1&tamano=50`.

Fuente: [listar proveedores](../src/main/java/com/simpletecno/sopdi/api/resource/ProveedorResource.java#L46).

### 5.3 GET /proveedores/{id}

`id` se convierte a Java long y consulta `SELECT * FROM proveedor WHERE Id = ?`. No se exige que sea positivo en el método ni se valida pertenencia a una empresa.

| Resultado | HTTP | Cuerpo |
| --- | --- | --- |
| Fila encontrada | 200 | Objeto Proveedor construido por mapRow. |
| Sin fila | 404 | `{"error":"Proveedor no encontrado"}` |
| Excepción capturada | 500 | Objeto de error construido por el recurso. |

Fuente: [consulta por ID](../src/main/java/com/simpletecno/sopdi/api/resource/ProveedorResource.java#L97).

### 5.4 POST /proveedores

Acepta un objeto Proveedor. La única validación de contenido explícita es que el cuerpo exista y `nombre` no sea null ni blanco. Un nombre rodeado de espacios que contenga caracteres no blancos pasa la validación y no se recorta antes de escribir.

La entrada mínima que supera esta validación de Java es:

~~~json
{
  "nombre": "Cliente de ejemplo"
}
~~~

Eso no garantiza inserción en cualquier esquema: el resto de textos se escribe como cadenas vacías y los booleanos como false. No se genera automáticamente un código comercial, no se busca un NIT duplicado desde el recurso y no se inserta una relación en `proveedor_empresa`.

**Persistencia:** un INSERT de 27 columnas de `proveedor`. `id` no se incluye. Si se obtiene una clave generada, se asigna al objeto recibido.

**Respuesta 201:** el mismo objeto, con el ID generado cuando está disponible. No se agrega explícitamente header `Location` ni se relee el registro. Los textos que llegaron null pueden estar ausentes en la respuesta aunque se hayan escrito como "" en la tabla.

**Respuesta 400:** `{"error":"El campo nombre es obligatorio"}`. Restricciones SQL o errores de conexión capturados producen 500; no se traduce una posible duplicidad a 409.

Fuente: [crear proveedor](../src/main/java/com/simpletecno/sopdi/api/resource/ProveedorResource.java#L128).

### 5.5 PUT /proveedores/{id}

Actualiza por `Id` todas las propiedades marcadas como reemplazables en la tabla de campos. Son 25 columnas: 17 textos y 8 booleanos. `codigo` y `esSujetoRetencionDefinitivaISR` quedan fuera del UPDATE.

**No es una actualización parcial.** Por ejemplo:

~~~json
{
  "email": "nuevo@example.invalid"
}
~~~

Si el UPDATE tiene éxito, además del correo se escribirán "" en los otros textos actualizables y false en sus ocho booleanos. No se preserva `nombre` ni se repite la validación que lo exige en POST. La base de datos podría rechazar determinados valores y causar 500.

**Respuesta 200:** devuelve el objeto recibido con `id` de la ruta. Si se envía `codigo`, el cuerpo de respuesta puede mostrar ese nuevo valor aunque no se haya escrito. Lo mismo sucede con el indicador de retención definitiva.

**Respuesta 404:** se devuelve cuando `executeUpdate()` informa cero filas; el mensaje es `{"error":"Proveedor no encontrado"}`. La correspondencia entre filas coincidentes y filas realmente cambiadas depende de JDBC; un PUT idéntico debe verificarse en el entorno real.

El cuerpo null no tiene validación explícita: una excepción al obtener sus propiedades puede terminar en la ruta de error interno, en lugar de un 400 de negocio.

Fuente: [actualizar proveedor](../src/main/java/com/simpletecno/sopdi/api/resource/ProveedorResource.java#L173).

### 5.6 DELETE /proveedores/{id}

Ejecuta `DELETE FROM proveedor WHERE Id = ?`. Es eliminación física, no cambio del indicador `inhabilitado`.

Devuelve 204 sin cuerpo cuando JDBC informa una fila eliminada; 404 con `{"error":"Proveedor no encontrado"}` cuando informa cero; 500 si captura una excepción, por ejemplo una restricción referencial del esquema.

El recurso no borra explícitamente relaciones, cuentas corrientes o partidas. Cualquier bloqueo, cascada o efecto adicional depende del esquema instalado. Repetir un DELETE exitoso normalmente encuentra la fila ausente y obtiene 404, no otro 204.

Fuente: [eliminar proveedor](../src/main/java/com/simpletecno/sopdi/api/resource/ProveedorResource.java#L210).

<a id="6-contrato-de-partidas-contables"></a>
## 6. Contrato de partidas contables

### 6.1 Qué representa el recurso

La ruta opera directamente con filas de `contabilidad_partida`. `idPartida` identifica una fila; `codigoPartida` puede agrupar varias filas de una partida contable. Un POST inserta una fila y un PUT actualiza una fila: no reciben un encabezado con un array completo de débitos y créditos.

No se observa en este CRUD una comprobación de cuadre, construcción automática de contrapartidas, conversión cambiaria ni ejecución del servicio contable usado por otras pantallas. Los nombres de propiedades tampoco permiten enviar campos no presentes en el modelo, como `idProveedor`, `tipoCambio`, `uuid` o el contenido binario de un archivo, con una garantía de procesamiento.

### 6.2 Modelo y reglas por campo

El modelo declara 23 propiedades. En esta tabla, `String` corresponde a JSON string, `Long` a JSON number entero y `Double` a JSON number.

| Propiedad JSON | Tipo Java | POST y valor escrito si falta | PUT | GET |
| --- | --- | --- | --- | --- |
| `idPartida` | Long | No se inserta; se asigna clave generada si existe. | Se asigna el ID de ruta a la respuesta. | Lee IdPartida. |
| `codigoPartida` | String | Obligatorio, no blanco. | Se ignora. | Lee CodigoPartida. |
| `fecha` | String | null se enlaza como null; sin validación de formato en Java. | Se ignora. | SQL Date se convierte a yyyy-MM-dd; null se omite. |
| `serieDocumento` | String | "". | Se ignora. | Lee SerieDocumento. |
| `numeroDocumento` | String | "". | Se ignora. | Texto, aunque contenga solo dígitos. |
| `tipoDocumento` | String | "". | Se ignora. | Lee TipoDocumento. |
| `monedaDocumento` | String | "". | Se ignora. | No se traduce su valor. |
| `debe` | Double | 0.0. | Se reemplaza; null pasa a 0.0. | getDouble, incluyendo cero para SQL NULL. |
| `haber` | Double | 0.0. | Se reemplaza; null pasa a 0.0. | Igual criterio. |
| `debeQuetzales` | Double | 0.0. | Se reemplaza; null pasa a 0.0. | Igual criterio. |
| `haberQuetzales` | Double | 0.0. | Se reemplaza; null pasa a 0.0. | Igual criterio. |
| `codigoCC` | String | "". | Se ignora. | Lee CodigoCC. |
| `idNomenclatura` | Long | SQL NULL. | Se ignora. | getLong, incluyendo cero para SQL NULL. |
| `idEmpresa` | Long | Empresa de la clave si está asociada; de lo contrario cuerpo o SQL NULL. | No cambia la empresa; el alcance usa la clave. | getLong, incluyendo cero para SQL NULL. |
| `nombreProveedor` | String | "". | Se reemplaza; null pasa a "". | Lee NombreProveedor. |
| `estatus` | String | INGRESADO solo si llega null; "" se conserva como "". | Se reemplaza; null pasa a "". | Lee Estatus. |
| `idLiquidacion` | Long | 0. | Se ignora. | getLong, incluyendo cero para SQL NULL. |
| `referencia` | String | "". | Se reemplaza; null pasa a "". | Lee Referencia. |
| `montoDocumento` | Double | 0.0. | Se ignora. | getDouble, incluyendo cero para SQL NULL. |
| `montoAutorizadoPagar` | Double | 0.0. | Se reemplaza; null pasa a 0.0. | Igual criterio. |
| `montoAplicarAnticipo` | Double | 0.0. | Se reemplaza; null pasa a 0.0. | Igual criterio. |
| `archivoNombre` | String | No se inserta. | Se ignora. | Lee ArchivoNombre. |
| `archivoTipo` | String | No se inserta. | Se ignora. | Lee ArchivoTipo. |

Los valores predeterminados de esta tabla se aplican al PreparedStatement. Salvo ID generado y empresa forzada, el POST no actualiza las propiedades Java para reflejar esos valores antes de responder. Por ejemplo, omitir `estatus` puede guardar INGRESADO y devolver un cuerpo sin `estatus`.

El GET no usa `wasNull()` tras lecturas numéricas, de modo que devuelve cero cuando JDBC lee SQL NULL con `getLong` o `getDouble`. Se pierde esa distinción en el JSON.

Los campos `archivoNombre` y `archivoTipo` son legibles, pero incluirlos en POST o PUT no los persiste por estas consultas. Pueden reaparecer en la respuesta de escritura porque se devuelve el objeto recibido.

Fuentes: [modelo ContabilidadPartida](../src/main/java/com/simpletecno/sopdi/api/model/ContabilidadPartida.java#L6), [mapRow](../src/main/java/com/simpletecno/sopdi/api/resource/ContabilidadPartidaResource.java#L268) y [binding INSERT](../src/main/java/com/simpletecno/sopdi/api/resource/ContabilidadPartidaResource.java#L299).

### 6.3 GET /contabilidad-partidas

| Parámetro | Tipo Java | Regla implementada |
| --- | --- | --- |
| `idEmpresa` | Long | Opcional con clave global; se sobrescribe con la empresa de una clave asociada. |
| `estatus` | String | Si no es blanco, igualdad SQL con el valor convertido a mayúsculas. |
| `fechaDesde` | String | Si no es blanco, Fecha >= valor; límite inclusivo. |
| `fechaHasta` | String | Si no es blanco, Fecha <= valor; límite inclusivo. |
| `codigoCC` | String | Si no es blanco, igualdad SQL; no es búsqueda parcial. |
| `pagina` | int | 1 predeterminado; menores que 1 pasan a 1. |
| `tamano` | int | 50 predeterminado; rango 1..500; fuera de rango pasa a 50. |

Los filtros de fecha se enlazan como texto; el método no valida calendario ni compara que desde sea menor o igual a hasta. La conversión o aceptación efectiva depende de MariaDB y su configuración.

`estatus` no se recorta. `"ingresado"` se transforma a `"INGRESADO"`; un valor con espacios externos mantiene esos espacios. La descripción enumera INGRESADO, REVISADO y ANULADO, pero no existe aquí una validación de pertenencia a ese conjunto.

Los filtros se combinan con AND. Ordena por `Fecha DESC, IdPartida DESC` y aplica LIMIT/OFFSET. El offset es una multiplicación de int, sin control de desbordamiento para páginas extremas.

**Respuesta 200:** array de filas, sin metadatos; `[]` si no hay resultados. **Errores explícitos:** 500 ante excepción y 401 del filtro. Un rango invertido no tiene un 400 propio.

Fuente: [listar partidas](../src/main/java/com/simpletecno/sopdi/api/resource/ContabilidadPartidaResource.java#L53).

### 6.4 GET /contabilidad-partidas/{id}

Consulta por `IdPartida`, no por `CodigoPartida`. Tras mapear la fila, si la clave tiene empresa y no coincide con `cp.idEmpresa`, responde exactamente como si no existiera:

~~~json
{
  "error": "Partida no encontrada"
}
~~~

La fila accesible produce 200 con un objeto; fila ausente o fuera de empresa produce 404; excepción capturada produce 500. El método no agrupa otras líneas de la misma partida ni incluye archivos binarios.

Fuente: [obtener partida](../src/main/java/com/simpletecno/sopdi/api/resource/ContabilidadPartidaResource.java#L134).

### 6.5 POST /contabilidad-partidas

La única validación de contenido explícita exige cuerpo no null y `codigoPartida` no null ni blanco. La entrada mínima para superarla es:

~~~json
{
  "codigoPartida": "101202611180001"
}
~~~

No es una receta suficiente para cualquier base de datos. El INSERT puede depender de columnas obligatorias, claves y convenciones no validadas en Java.

Después de esa comprobación, si la clave pertenece a una empresa, el recurso sobrescribe `idEmpresa` en el objeto recibido. Esto ocurre incluso si el consumidor envió otra empresa. Con clave global no se exige una empresa no nula desde el método.

Se insertan 20 columnas, con los valores indicados en el diccionario. No se genera `codigoPartida` aquí; la responsabilidad de enviarlo es del consumidor. No se valida unicidad de código, estado permitido, monto positivo, que solo un lado tenga importe o que el conjunto de líneas cuadre.

**Respuesta 201:** el objeto recibido, con ID generado si JDBC lo proporciona y empresa forzada cuando corresponde. No se relee el registro y no se agrega Location explícitamente.

**Respuesta 400:** `{"error":"El campo codigoPartida es obligatorio"}`. **Respuesta 500:** excepción capturada, incluidas posibles restricciones SQL. No hay 409 de duplicidad construido por el recurso.

Fuente: [crear partida](../src/main/java/com/simpletecno/sopdi/api/resource/ContabilidadPartidaResource.java#L173).

### 6.6 PUT /contabilidad-partidas/{id}

La descripción Swagger dice que solo permite estatus y montos de autorización o anticipo. El SQL modifica realmente estos nueve campos:

| Campo | Si falta o llega null |
| --- | --- |
| `estatus` | "" |
| `montoAutorizadoPagar` | 0.0 |
| `montoAplicarAnticipo` | 0.0 |
| `referencia` | "" |
| `nombreProveedor` | "" |
| `debe` | 0.0 |
| `haber` | 0.0 |
| `debeQuetzales` | 0.0 |
| `haberQuetzales` | 0.0 |

No conserva campos omitidos dentro de ese conjunto. Un consumidor que envíe únicamente:

~~~json
{
  "estatus": "REVISADO"
}
~~~

solicita, por el binding actual, poner los seis montos de la tabla en cero y los otros dos textos en "". El cambio puede alterar importes contables aunque el consumidor solo pretendiera cambiar el estado.

Las demás propiedades del modelo no se escriben. `idEmpresa` del cuerpo tampoco mueve la fila a otra empresa: si la clave tiene empresa, esta se usa únicamente como condición del UPDATE.

**Respuesta 200:** objeto recibido con `idPartida` de la ruta. Puede contener valores de campos ignorados y omitir valores que fueron reemplazados por cero o vacío en la base de datos.

**Respuesta 404:** `executeUpdate()` informa cero; incluye fila fuera de empresa. Devuelve `{"error":"Partida no encontrada"}`. El caso de un UPDATE idéntico está sujeto a la semántica de conteo del driver.

No se valida cuerpo null, estatus permitido, transición de estado, cuadre ni importes. Las excepciones dentro del bloque se envían a la ruta 500, con las limitaciones del formador de errores descritas más adelante.

Fuente: [actualizar partida y SQL real](../src/main/java/com/simpletecno/sopdi/api/resource/ContabilidadPartidaResource.java#L223).

<a id="7-contrato-de-pago-y-factura-fel"></a>
## 7. Contrato de pago y factura FEL

### 7.1 Finalidad y alcance efectivo

POST /pagoyfactura certifica un DTE y registra cuenta corriente, líneas de factura y certificado. Continúa siendo síncrono y no crea una partida independiente de banco/caja ni aplica cuotas. La empresa se compara con la API key. El receptor se obtiene de proveedor_empresa por empresa e IDProveedor.

Se incorpora Idempotency-Key, generado y guardado por el consumidor antes de enviar. La clave es opcional para conservar compatibilidad; la integración nueva debe usarla. idTransaction permite consultar por referencia externa tras perder una respuesta. La [guía de idempotencia y conciliación](integracion-komclik-idempotencia-conciliacion.md) explica responsabilidades y ejemplos.

### 7.2 Modelo del cuerpo

| Propiedad | Tipo JSON | Uso |
| --- | --- | --- |
| idEmpresa | entero positivo | Obligatorio; una clave de empresa distinta produce 403. |
| idProveedor | string o entero heredado | Obligatorio; coincide exactamente con IDProveedor dentro de la empresa. Los códigos textuales conservan ceros iniciales. |
| nit | string opcional | Si se proporciona, debe coincidir con el receptor de BD; no actualiza la ficha. |
| numeroComprobante | string opcional | Se conserva en la operación; no deduplica. Sin cuotas también se usa como comentario del producto. |
| idTransaction | string opcional, hasta 128 caracteres | Referencia única de la certificación por empresa. No es necesariamente el identificador de un pago que pueda generar varios recibos. |
| monto | number decimal positivo | Hasta dos decimales significativos; debe coincidir con la suma del detalle. |
| fecha | string YYYY-MM-DD | Fecha estricta y válida de calendario. |
| cuotas | array opcional | Líneas del DTE, sin elementos nulos. Ausente o vacío requiere una configuración de producto elegible inequívoca. |

No se cambian nombres camelCase ni se incorporan alias PascalCase. Se valida la solicitud antes de reservar folio o llamar al certificador.

### 7.3 Modelo de cuota

| Propiedad | Tipo | Uso |
| --- | --- | --- |
| idCuota | entero opcional | Se conserva en la solicitud; no consulta ni liquida una cuota interna. |
| numeroCuota | entero opcional | Se conserva; no cambia el orden recibido. |
| idTransactionItem | string opcional, hasta 128 caracteres | Referencia externa del detalle; no se admiten duplicados en la solicitud. |
| concepto | string opcional | Descripción; null se normaliza como Cuota. En el DTE la línea se imprime como `NombreProducto - concepto` (solo el concepto si el producto no tiene nombre). |
| monto | number positivo | Hasta dos decimales; cero, negativo o null provocan 400. No se omiten líneas. |
| correlativoProducto | entero positivo | Obligatorio con cuotas. Es `CorrelativoProducto` de `producto_venta_empresa` (con `IdEmpresa` de la solicitud y `Especial=0`); acepta número o texto numérico. El producto define la cuenta (`IdNomenclatura`, que debe estar habilitada en `contabilidad_nomenclatura_empresa`), las frases FEL, si es bien o servicio y el `IdProducto` guardado en la partida. Varios productos pueden compartir cuenta: cada correlativo identifica uno solo. |
| idNomenclatura | — | **Ya no se admite** (desde 2026-12-17). Si se envía, la solicitud se rechaza con 400 y el mensaje pide `correlativoProducto`. |

Cada línea conserva juntos concepto, monto, producto y su cuenta. No se reutilizan índices de una lista filtrada para obtener la cuenta de otra línea.

### 7.4 Validaciones y errores 400

Se rechazan solicitudes sin empresa/receptor válidos, fechas no estrictas, montos no positivos o con exceso de decimales, diferencias entre total y detalle, referencias vacías o demasiado largas y referencias de detalle repetidas.

La ficha fiscal debe estar habilitada y marcada como cliente, con NIT y nombre. También deben existir credenciales FEL completas, cuentas habilitadas, configuración única de productos y frases compatibles. Una configuración ausente o ambigua no se sustituye con datos de otra empresa ni con el primer resultado.

### 7.5 Modelo de respuesta

| Propiedad | Tipo | Significado |
| --- | --- | --- |
| codigo | entero | 1 únicamente en COMPLETADA; 0 en los demás estados. |
| idOperacion | string UUID | Identificador local para consulta. |
| estado | string | Estado del procesamiento, descrito en 8.9. |
| codigoPartida | string | Folio reservado una sola vez e identificador enviado a INFILE. |
| idTransaction | string opcional | Referencia externa recibida. |
| uuid | string | Autorización del DTE, disponible cuando la certificación está confirmada. |
| serie | string | Serie recibida, sin asteriscos. |
| numero | entero Long | Número del DTE; no equivale a preimpreso. |
| mensaje | string | Descripción del estado. |
| pdfBase64 | string opcional | PDF estándar Base64, sin prefijo data URI; solo se intenta obtener en un POST completado. |

Una certificación confirmada requiere resultado true, UUID válido, serie no vacía, número positivo representable como Long y fecha de certificación interpretable. Una respuesta incompleta no se presenta como certificación confirmada.

### 7.5.1 GET /clientes

Sirve para encontrar el `idProveedor` que exige el POST. Consulta `proveedor_empresa`, no el maestro `proveedor`.

| Parámetro | Regla implementada |
| --- | --- |
| `idEmpresa` | Igual que las consultas FEL: opcional con clave de empresa (otra empresa produce 403); obligatorio y positivo con clave global (400). |
| `nit` | Obligatorio. Se normaliza con trim, sin guiones y en mayúsculas, y se compara por igualdad exacta contra el NIT de la ficha normalizado igual. |
| `pagina` | 1 predeterminado. Menor que 1 produce **400**; no se normaliza como en los CRUD. |
| `tamano` | 50 predeterminado. Fuera de 1..500 produce **400**; no se reemplaza por 50. |

Solo devuelve fichas con `EsCliente=1` e `Inhabilitado=0`, ordenadas por `IDProveedor`. **Respuesta 200:** array, sin metadatos, de objetos con `idEmpresa`, `idProveedor`, `codigo`, `nit`, `nombre`, `email` y `direccion` (`nit`, `nombre`, `email` y `direccion` llegan como "" si son NULL). Varias coincidencias no son un error: el consumidor debe elegir, no tomar la primera. Errores: 400, 401, 403 y 500 con `{"error": "..."}`; el 500 usa un mensaje genérico.

Fuentes: [ClienteResource](../src/main/java/com/simpletecno/sopdi/api/resource/ClienteResource.java) y [consulta](../src/main/java/com/simpletecno/sopdi/api/PagoFacturaBackend.java#L145).

### 7.5.2 Consultas de operación

GET /pagoyfactura/operaciones/{id}?idEmpresa=… y GET /pagoyfactura/operaciones?idTransaction=…&idEmpresa=… devuelven metadatos, sin certificar, contabilizar ni descargar el PDF. Sus HTTP 200 indican consulta exitosa, no finalización: revisar estado. Una clave por empresa permite omitir idEmpresa; una clave global lo exige.

### 7.6 PDF y códigos HTTP

| HTTP | Uso FEL |
| --- | --- |
| 200 en POST | COMPLETADA, con PDF opcional. |
| 202 | En curso, contabilización pendiente o resultado indeterminado. |
| 400 | Validación local fallida. |
| 401 | Autenticación fallida. |
| 403 | Empresa no autorizada por la clave. |
| 404 | Consulta de operación inexistente dentro de la empresa. |
| 409 | Clave/referencia reutilizada con otra clave, operación o datos. |
| 422 | Rechazo explícito con respuesta válida del certificador. |
| 500 | Fallo de preparación o persistencia; consultar por referencia antes de reenviar. |

Un fallo de red, respuesta no JSON, respuesta incompleta o error remoto no concluyente produce un estado indeterminado, no un rechazo fiscal supuesto. Se conserva la evidencia disponible.

El PDF se descarga por UUID desde INFILE con límites de conexión/lectura de 15/30 segundos. Se admite Content-Type application/pdf con parámetros, se comprueba la cabecera %PDF- y se limita la descarga a 20 MiB. Un fallo no invalida la operación completada. No se guarda Base64 como URL ni se recertifica para recuperar el PDF; todavía no existe una ruta dedicada de recuperación.

### 7.7 Modos REAL, PRUEBA y SIMULADO

El modo de certificación se configura por empresa en la tabla opcional `api_fel_prueba` (script `src/main/resources/api_fel_prueba_setup.sql`). **En producción esa tabla no debe crearse.** Sin tabla, o sin fila para la empresa, el modo es REAL y el comportamiento es el descrito en el resto de esta sección.

| Modo | Comportamiento |
| --- | --- |
| REAL | Certifica con las credenciales `Infile*` de `contabilidad_empresa`. |
| PRUEBA | Certifica contra el mismo endpoint de INFILE con `Nit`, `UsuarioApi`, `LlaveApi`, `UsuarioFirma` y `LlaveFirma` de la fila; el NIT emisor del XML es el de prueba. Si falta alguno: 400 `Configuración FEL de prueba incompleta: <Campo>`, sin consumir folio. |
| SIMULADO | No se comunica con INFILE. Devuelve una certificación inventada (UUID aleatorio, serie `SIMULADO`, número igual a `codigoPartida`, `origen` SIMULADO) y un PDF generado localmente con la leyenda "SIMULADO – SIN VALIDEZ FISCAL". No exige credenciales. |

En todos los modos se ejecutan las mismas validaciones, idempotencia, estados y escrituras contables (`proveedor_cuentacorriente`, `contabilidad_partida`, `certificado_fel_infile`). En PRUEBA y SIMULADO el campo `mensaje` de la respuesta y de las consultas lleva el prefijo `[PRUEBA] ` o `[SIMULADO] `.

Un `Modo` distinto de PRUEBA o SIMULADO (se ignoran espacios y mayúsculas) produce 400 `Configuración FEL de prueba inválida: Modo`. Un error de base de datos al leer la tabla no se interpreta como REAL: produce 500.

El modo se guarda en el snapshot (`modoFel`) al preparar la operación y no cambia después: una operación SIMULADO nunca se envía a INFILE aunque luego se borre su fila. Si una operación PRUEBA se reintenta y su fila ya no está en PRUEBA o está incompleta, la operación queda INVALIDA sin enviar nada.

Los datos se cargan con la plantilla `src/main/resources/api_fel_prueba_datos.sql.example`, copiada **fuera del repositorio**. Volver a REAL: `DELETE FROM api_fel_prueba WHERE IdEmpresa = <ID>`.

**[PENDIENTE] Modo PRUEBA:** el NIT de prueba está registrado en INFILE con su propia afiliación IVA, establecimiento y frases obligatorias, pero el XML toma las frases de `producto_venta_frases` de la empresa real. Si no coinciden, INFILE rechazará. Verificar con credenciales vigentes.

<a id="8-proceso-interno-de-pago-y-factura"></a>
## 8. Proceso interno de pago y factura

### 8.1 Secuencia completa y puntos de efecto

~~~text
Autenticar clave y comprobar empresa
  -> normalizar solicitud y referencias
  -> recuperar operación existente y comparar contenido
  -> para una operación nueva: validar receptor, productos y cuentas
  -> transacción corta: reservar folio, guardar operación y evento
  -> adquirir bloqueo exclusivo de operación
  -> registrar ENVIANDO
  -> certificar fuera de una transacción de negocio
  -> guardar respuesta/evidencia y estado
  -> si hay DTE confirmado:
       transacción: cuenta corriente + partidas + certificado + COMPLETADA
  -> intentar PDF opcional y responder
~~~

Una repetición completada recupera los datos fiscales existentes. Una operación CERTIFICADA reanuda únicamente las escrituras locales. Una INDETERMINADA permanece bloqueada hasta resolución administrativa.

### 8.2 Empresa y receptor

La empresa se obtiene de contabilidad_empresa y se compara con la API key. Régimen EXENTA, recortado y sin distinguir mayúsculas, determina RDON/RECIBO CONTABLE VENTA; los demás casos usan FACT/FACTURA VENTA.

La ficha se consulta en proveedor_empresa con IdEmpresa e IDProveedor exacto, exigiendo EsCliente=1 e Inhabilitado=0. Una coincidencia duplicada se rechaza. El NIT, nombre, dirección y correo proceden de esa ficha; se elimina el guion del NIT al enviar al certificador.

La relación visible en ProveedorEmpresaView copia proveedor.Codigo hacia proveedor_empresa.Codigo e IdProveedor. No demuestra equivalencia con proveedor.Id ni asociación automática desde el CRUD REST del maestro.

### 8.3 Cuentas predeterminadas y nomenclatura

Clientes e IvaPorPagar proceden de cuentas_contables_default. Las cuentas utilizadas deben estar HABILITADA en contabilidad_nomenclatura_empresa para esa empresa.

Cada cuota requiere un producto no especial inequívoco de producto_venta_empresa para su nomenclatura. La configuración conserva el IdProducto real. Sin cuotas solo se permite un producto elegible inequívoco en la empresa; si hay varios, devolver 400 y exigir detalle.

### 8.4 Código de partida

Se conserva Utileria.nextCodigoPartida y su formato:

~~~text
IdEmpresa + YYYYMMDD + tipo de un dígito + correlativo de tres dígitos
~~~

El tipo continúa siendo 0. El límite es 999 por empresa/fecha/tipo. La reserva usa la misma conexión y transacción que crea la operación; un fallo de creación revierte la reserva. La fecha se convierte desde LocalDate mediante java.sql.Date.

El código se reserva una sola vez por operación y se reutiliza incluso tras una autorización administrativa de reintento. Un nuevo header o número de comprobante no sustituye su identidad.

### 8.5 Productos y frases FEL

El snapshot conserva concepto, importe, nomenclatura, IdProducto, tipo B/S y frases de cada línea. Se rechazan configuraciones ambiguas o contradictorias y mapas de frases incompatibles entre productos.

También conserva datos del emisor y receptor, fecha, tipo documental y cuentas. No contiene usuarios ni llaves FEL. Al enviar se cargan las credenciales vigentes del emisor; los datos fiscales y contables de la operación permanecen congelados.

### 8.6 Total y detalle

Los montos utilizan BigDecimal y escala monetaria de dos decimales. Se exige igualdad exacta entre la cabecera y la suma del detalle, sin tolerancia que permita facturar otro total.

Cuotas nulas o no positivas se rechazan antes de reservar un folio. El orden del detalle forma parte del contenido de la operación; no hay filtrado silencioso ni desalineación de nomenclaturas.

### 8.7 Certificación, moneda e importes

Se conservan GTQ, tipo de cambio 1 y los tipos FACT/RDON. No se añade moneda al request ni se configura un porcentaje de IVA desde el consumidor.

CalculoFiscal comparte entre XML y contabilidad la base e IVA por línea, con HALF_UP a dos decimales. En FACT gravada la base es total/1.12 y el impuesto es total menos base. Frase 4 y RDON producen importes exentos para este flujo. La suma de impuestos contables procede de las líneas, no de otra factorización de la cabecera.

La generación XML usa separador decimal independiente de la localidad y escapa los textos fiscales. La contabilidad debe cuadrar exactamente; una diferencia provoca rollback local, sin otra certificación.

### 8.8 Registros creados

Se conservan proveedor_cuentacorriente, contabilidad_partida y certificado_fel_infile. El asiento sigue siendo clientes contra ingresos e IVA; no hay una partida de banco/caja ni aplicación de cuotas.

Las tres escrituras y el estado COMPLETADA se confirman en una sola transacción. Si falla cualquiera, la operación queda CERTIFICADA con evidencia conservada para reanudarla.

Si el UUID ya tiene filas de partidas o certificado de un flujo histórico, no se duplican. Se requiere revisar el documento existente; no se reparan automáticamente escrituras parciales anteriores a esta entrega.

### 8.9 Atomicidad, fallos parciales y reintentos

| Estado | Significado |
| --- | --- |
| PREPARADA | Validación y reserva confirmadas; aún no se inició el envío. |
| ENVIANDO | Envío activo o interrumpido pendiente de revisión. |
| CERTIFICADA | Resultado válido guardado; falta completar la transacción local. |
| COMPLETADA | DTE y escrituras locales confirmados. |
| RECHAZADA | Rechazo explícito conservado; no se reenvía automáticamente. |
| INVALIDA | Fallo local anterior al envío. |
| INDETERMINADA | No se conoce el resultado remoto; recertificación bloqueada. |
| REINTENTO_AUTORIZADO | Un administrador registró no emisión confirmada; permite un POST explícito con la misma identidad. |

La unicidad por empresa/clave y empresa/idTransaction, los bloqueos JDBC de operación y el control de versión coordinan solicitudes concurrentes y resoluciones administrativas. Se verifican motores InnoDB e índices únicos antes de nuevos envíos y finalización local.

Una transacción SQL no deshace una certificación remota. La pérdida de respuesta o un reinicio durante el envío pueden exigir conciliación. No existe liberación por antigüedad ni se presume una garantía no acreditada de INFILE.

La ventana Operaciones API se abre desde la empresa, junto a la administración de claves, y exige perfil ADMINISTRADOR. Permite registrar DTE confirmado con JSON/XML de evidencia, autorizar reintento solo tras confirmación de no emisión y reanudar contabilidad. Guarda usuario, fecha, motivo y evidencia; no permite actuar durante un envío activo ni sobre una versión desactualizada. No se publica una ruta REST de resolución.

Una búsqueda sin resultados no acredita no emisión. La comparación local del XML con la operación no valida criptográficamente su firma; el administrador debe verificar el resultado y autenticidad con INFILE.

Fuentes: [coordinación](../src/main/java/com/simpletecno/sopdi/api/PagoFacturaService.java), [persistencia](../src/main/java/com/simpletecno/sopdi/api/PagoFacturaStore.java), [adaptador](../src/main/java/com/simpletecno/sopdi/api/PagoFacturaBackend.java) y [guía operativa](integracion-komclik-idempotencia-conciliacion.md).


<a id="9-persistencia-y-relaciones"></a>
## 9. Persistencia y relaciones

### 9.1 Tablas utilizadas por los recursos

Esta tabla expresa accesos visibles desde el API y sus helpers revisados. No declara claves foráneas ni vistas que no se hayan inspeccionado.

| Tabla o entidad SQL | Lecturas | Escrituras |
| --- | --- | --- |
| `api_key` | Autenticación y administración. | Creación, alteración de columnas y CRUD desde ventana administrativa. |
| `proveedor` | Listado y consulta del recurso proveedores. | INSERT, UPDATE y DELETE del mismo recurso. |
| `contabilidad_partida` | Listado y consulta de partidas. | INSERT de una fila, UPDATE de nueve columnas y líneas generadas por FEL. |
| `contabilidad_empresa` | Configuración de empresa para FEL. | Ninguna en los recursos revisados. |
| `proveedor_empresa` | Datos de cliente para FEL por empresa e IDProveedor; búsqueda por NIT de GET /clientes. | Ninguna en el recurso FEL ni en /clientes. |
| `contabilidad_nomenclatura_empresa` | FEL comprueba que cada cuenta usada (Clientes, IVA si hay impuesto y la de cada línea) esté HABILITADA en la empresa. | Ninguna en los recursos revisados. |
| `cuentas_contables_default` | Clientes e IvaPorPagar por empresa. | Ninguna en los recursos revisados. |
| `folio_codigo_partida` | Recuperación del correlativo en la misma conexión. | Reserva o incremento del folio mediante Utileria. |
| `producto_venta_empresa` | Tipo FEL y configuración por empresa y nomenclatura. | Ninguna en los recursos revisados. |
| `producto_venta_frases` | Frases y escenarios unidos por CorrelativoProducto. | Ninguna en los recursos revisados. |
| `proveedor_cuentacorriente` | No se consulta desde este flujo antes de insertar. | Una fila documental por ejecución que llegue a esa etapa. |
| `certificado_fel_infile` | Comprueba UUID antes de contabilizar para no duplicar documentos históricos. | Registro del resultado de certificación dentro de la transacción final. |
| `api_pago_factura_operacion` | Recuperación por identidad, referencia y empresa; control de versión. | Solicitud, snapshot, folio, resultado y estados persistentes. |
| `api_pago_factura_evento` | Auditoría administrativa dentro de la empresa. | Historial de intentos, transiciones, usuario, motivo y evidencia. |

### 9.2 Identificadores que no deben confundirse

| Identificador | Significado en esta implementación |
| --- | --- |
| `proveedor.id` | Clave Id de la tabla proveedor, usada en su CRUD. |
| `PagoYFactura.idProveedor` | Busca IDProveedor exacto junto con IdEmpresa en proveedor_empresa. La interfaz de asociación lo carga desde proveedor.Codigo, no desde proveedor.Id. |
| `idPartida` | Identificador de una fila contable. |
| `codigoPartida` | Código textual de agrupación; se proporciona en el CRUD y se genera en FEL. |
| `codigoCC` | Campo textual de cuenta corriente en partidas; FEL lo iguala a codigoPartida. |
| `numeroComprobante` | Dato persistido en la operación, sin unicidad ni deduplicación por sí solo. |
| `idCuota` | Se conserva en la solicitud; no aplica ni actualiza una cuota interna. |
| `idNomenclatura` | Long en el CRUD de partidas; en FEL se obtiene del producto indicado por `correlativoProducto` (la Cuota ya no lo recibe). |
| `uuid` | Identificador de autorización FEL entregado por INFILE. |
| `numero` de respuesta FEL | Número del DTE como Long; distinto de numeroDocumento string en el modelo de partidas. |

La existencia de un proveedor creado mediante POST no demuestra por sí sola que FEL pueda encontrarlo en proveedor_empresa. La consulta usada por FEL y el INSERT usado por proveedores no son sobre la misma entidad SQL. La asociación observada en ProveedorEmpresaView requiere una acción explícita por empresa y utiliza Codigo. Deben comprobarse el esquema y los datos instalados antes de integrar.

### 9.3 Lectura posterior y eco de escritura

Los POST y PUT de proveedores y partidas devuelven el objeto que recibieron, con cambios puntuales de ID o empresa. No reconstruyen el objeto desde el registro persistido.

Esto afecta tres comparaciones habituales:

1. **Campo omitido:** puede faltar en la respuesta aunque el binding lo haya escrito como vacío, cero o INGRESADO.
2. **Campo ignorado por el SQL:** puede aparecer con el valor enviado aunque la base de datos no lo haya cambiado.
3. **Campo modificado por una regla de base de datos:** su valor final no se refleja necesariamente en ese cuerpo de escritura.

Para evaluar persistencia, una prueba debe consultar después el recurso o la base de datos de pruebas. Incluso un GET posterior tiene límites: el campo de retención definitiva de proveedores no se mapea y los números SQL NULL de partidas se convierten en ceros.

Fuentes: [escrituras de proveedor](../src/main/java/com/simpletecno/sopdi/api/resource/ProveedorResource.java#L128), [escrituras de partida](../src/main/java/com/simpletecno/sopdi/api/resource/ContabilidadPartidaResource.java#L173) y [flujo FEL](../src/main/java/com/simpletecno/sopdi/api/resource/PagoYFacturaResource.java).

<a id="10-errores-y-compatibilidad-transversal"></a>
## 10. Errores y compatibilidad transversal

### 10.1 Códigos de estado

Los CRUD de proveedores y partidas conservan 200/201/204/400/401/404/500. FEL y sus consultas incorporan 202, 403 y 409; el 422 se reserva a rechazo remoto explícito. Véase 7.6.

El código HTTP y codigo del cuerpo son niveles distintos. En una consulta HTTP 200 puede devolver una operación todavía INDETERMINADA. codigo=1 corresponde exclusivamente a COMPLETADA.

### 10.2 Construcción de errores JSON

Las rutas nuevas/FEL usan mapas serializados por Jackson para errores y resultados; no concatenan mensajes de excepciones SQL en el JSON público. Los detalles de preparación se registran sin payload ni credenciales.

El filtro y los CRUD anteriores conservan sus errores con propiedad error y, en algunos casos, concatenación de cadenas. En proveedores y partidas, el 500 se arma como `{"error":"<mensaje de la excepción>"}` reemplazando solo comillas dobles por simples: no escapa barras invertidas ni saltos de línea (el cuerpo puede no ser JSON válido), expone el mensaje SQL al consumidor y, si la excepción no tiene mensaje, el propio formador falla y la respuesta la construye el contenedor. Los errores del contenedor/proxy y los fallos de deserialización pueden tener otra forma. El consumidor debe tolerar cuerpos no JSON, contenido inesperado y 204 sin cuerpo.

Un 500 posterior al envío no prueba ausencia de efectos. Conservar la misma identidad y consultar por idTransaction.

### 10.3 Validación y deserialización

FEL exige fecha estricta, montos positivos de hasta dos decimales, total coherente y configuración de empresa/cliente/productos/cuentas. idProveedor utiliza un deserializador que acepta únicamente string o entero; booleanos y fracciones se rechazan.

No se añade una política global para campos desconocidos, alias de mayúsculas ni errores del framework. Las demás rutas mantienen sus validaciones específicas; no se extrapolan automáticamente las reglas nuevas a los CRUD.

### 10.4 Dinero, fechas y concurrencia

FEL usa BigDecimal y el mismo cálculo por línea para XML y contabilidad. El CRUD de partidas conserva sus Double y fechas de texto. La fecha de certificación confirmada se conserva como timestamp de America/Guatemala en el flujo nuevo.

Las operaciones FEL tienen versión, unicidad y bloqueo de procesamiento. Los PUT de proveedores/partidas continúan sin ETag/If-Match ni control de actualización concurrente; leer antes de escribir no evita una sobrescritura.

### 10.5 Despliegue y navegador

Se requiere ejecutar explícitamente api_pago_factura_setup.sql y verificar tablas e índices. No se ejecuta DDL desde la ventana de operaciones.

No se añade CORS, límite de tasa, un timeout global ni política general de tamaño del request. El PDF descargado se limita a 20 MiB. Verificar CORS del despliegue para X-API-Key e Idempotency-Key si un navegador consume desde otro origen. Evitar publicar claves empresariales en clientes sin un diseño de autorización adecuado.

URL, JNDI, permisos SQL, contexto, esquema y configuración desplegada siguen pendientes de verificación en el ambiente real.


<a id="11-ejemplos-de-consumo"></a>
## 11. Ejemplos de consumo

Los siguientes comandos son ejemplos para PowerShell con `curl.exe`; no se ejecutaron. Sustituir URL, IDs y credencial por los del entorno de pruebas. Los archivos JSON mencionados son nombres ilustrativos para preparar el cuerpo; este manual no entrega ni crea esos archivos auxiliares.

### 11.1 Configuración y consultas

~~~powershell
$ApiBase = 'https://sopdi.example.invalid/sopdi/api'
$ApiKey = $env:SOPDI_API_KEY

curl.exe -i -H "X-API-Key: $ApiKey" -H "Accept: application/json" "$ApiBase/proveedores?buscar=Ejemplo&pagina=1&tamano=50"
curl.exe -i -H "X-API-Key: $ApiKey" -H "Accept: application/json" "$ApiBase/proveedores/4523"

curl.exe -i -H "X-API-Key: $ApiKey" -H "Accept: application/json" "$ApiBase/contabilidad-partidas?idEmpresa=101&estatus=INGRESADO&fechaDesde=2026-11-01&fechaHasta=2026-11-30&pagina=1&tamano=50"
curl.exe -i -H "X-API-Key: $ApiKey" -H "Accept: application/json" "$ApiBase/contabilidad-partidas/9001"

curl.exe -i "$ApiBase/openapi.json"
curl.exe -i "$ApiBase/openapi.yaml"
~~~

Si la clave está asociada a otra empresa, el filtro idEmpresa del listado de partidas no cambia su alcance. La página vacía se representa con:

~~~json
[]
~~~

Ejemplo completo de un objeto proveedor leído, con datos ficticios:

~~~json
{
  "id": 4523,
  "codigo": "CLI-4523",
  "codigoAnterior": "",
  "nit": "12345678-9",
  "tipoPersona": "JURIDICA",
  "regimen": "GENERAL",
  "genero": "",
  "nombre": "Cliente de ejemplo",
  "primerNombre": "",
  "segundoNombre": "",
  "primerApellido": "",
  "segundoApellido": "",
  "apellidoCasada": "",
  "nacionalidad": "GUATEMALTECA",
  "dpi": "",
  "direccion": "Dirección de ejemplo",
  "telefono": "55550000",
  "telefonoEmergencia": "",
  "email": "cliente@example.invalid",
  "esProveedor": false,
  "esCliente": true,
  "esBanco": false,
  "esAgenteRetenedorISR": false,
  "esAgenteRetenedorIVA": false,
  "esInstitucionFiscal": false,
  "esInstitucionSeguroSocial": false,
  "esSujetoRetencionDefinitivaISR": false,
  "inhabilitado": false
}
~~~

Los textos de tipoPersona, regimen y nacionalidad son ejemplos, no catálogos validados por el recurso.

### 11.2 Crear, actualizar y eliminar proveedor

Guardar en `proveedor-crear.json`:

~~~json
{
  "codigo": "CLI-PRUEBA-01",
  "nombre": "Cliente de integración",
  "nit": "12345678-9",
  "direccion": "Dirección de prueba",
  "email": "integracion@example.invalid",
  "esCliente": true,
  "esProveedor": false,
  "inhabilitado": false
}
~~~

~~~powershell
curl.exe -i -X POST -H "X-API-Key: $ApiKey" -H "Content-Type: application/json" -H "Accept: application/json" --data-binary "@proveedor-crear.json" "$ApiBase/proveedores"
~~~

El éxito es 201 con un objeto, no 200 con `codigo: 1`. Para un PUT que conserve datos existentes se debe preparar `proveedor-actualizar.json` con los 25 campos actualizables y sus valores deseados; no basta enviar el correo. El ejemplo completo del apartado anterior sirve como base, recordando que codigo y esSujetoRetencionDefinitivaISR se ignoran en el UPDATE.

~~~powershell
curl.exe -i -X PUT -H "X-API-Key: $ApiKey" -H "Content-Type: application/json" -H "Accept: application/json" --data-binary "@proveedor-actualizar.json" "$ApiBase/proveedores/4523"
curl.exe -i -X DELETE -H "X-API-Key: $ApiKey" "$ApiBase/proveedores/4523"
~~~

El DELETE elimina físicamente y en éxito no devuelve cuerpo. La secuencia de ejemplos no autoriza su ejecución contra datos reales.

### 11.3 Crear y consultar una fila contable

Guardar en `partida-crear.json`:

~~~json
{
  "codigoPartida": "101202611180001",
  "fecha": "2026-11-18",
  "serieDocumento": "A",
  "numeroDocumento": "482",
  "tipoDocumento": "FACTURA VENTA",
  "monedaDocumento": "QUETZALES",
  "debe": 112.0,
  "haber": 0.0,
  "debeQuetzales": 112.0,
  "haberQuetzales": 0.0,
  "codigoCC": "101202611180001",
  "idNomenclatura": 1001,
  "idEmpresa": 101,
  "nombreProveedor": "Cliente de ejemplo",
  "estatus": "INGRESADO",
  "idLiquidacion": 0,
  "referencia": "Documento de prueba",
  "montoDocumento": 112.0,
  "montoAutorizadoPagar": 0.0,
  "montoAplicarAnticipo": 0.0
}
~~~

~~~powershell
curl.exe -i -X POST -H "X-API-Key: $ApiKey" -H "Content-Type: application/json" -H "Accept: application/json" --data-binary "@partida-crear.json" "$ApiBase/contabilidad-partidas"
~~~

Este ejemplo inserta una sola fila DEBE; no representa una partida completa balanceada. La nomenclatura numérica 1001 es ficticia y no debe suponerse intercambiable con un código textual del catálogo.

Un GET podría devolver los mismos valores, más `idPartida` y los metadatos de archivo presentes en la tabla. Ejemplo de esos campos adicionales:

~~~json
{
  "idPartida": 9001,
  "archivoNombre": "",
  "archivoTipo": ""
}
~~~

El bloque anterior es un fragmento ilustrativo de propiedades adicionales, no la respuesta completa esperada.

### 11.4 Actualizar una fila contable conservando importes

Guardar en `partida-actualizar.json` los nueve campos del UPDATE:

~~~json
{
  "estatus": "REVISADO",
  "montoAutorizadoPagar": 0.0,
  "montoAplicarAnticipo": 0.0,
  "referencia": "Documento de prueba",
  "nombreProveedor": "Cliente de ejemplo",
  "debe": 112.0,
  "haber": 0.0,
  "debeQuetzales": 112.0,
  "haberQuetzales": 0.0
}
~~~

~~~powershell
curl.exe -i -X PUT -H "X-API-Key: $ApiKey" -H "Content-Type: application/json" -H "Accept: application/json" --data-binary "@partida-actualizar.json" "$ApiBase/contabilidad-partidas/9001"
~~~

La respuesta 200 contiene ese objeto más idPartida. No incluye automáticamente codigoPartida, fecha u otros valores existentes que no se enviaron.

### 11.5 Solicitar pago y factura

Generar y guardar Idempotency-Key antes del primer envío; reutilizarla junto con el mismo cuerpo. El ejemplo usa datos ficticios y requiere configuración real de empresa, receptor y producto.

~~~json
{
  "idEmpresa": 101,
  "idProveedor": "004523",
  "idTransaction": "recibo-ejemplo-482",
  "numeroComprobante": "COMP-PRUEBA-482",
  "monto": 112.00,
  "fecha": "2026-11-18",
  "cuotas": [
    {
      "idTransactionItem": "detalle-ejemplo-1",
      "concepto": "Servicio de ejemplo",
      "monto": 112.00,
      "correlativoProducto": 64
    }
  ]
}
~~~

El valor de `correlativoProducto` es ficticio; debe ser el `CorrelativoProducto` de un producto de venta de la empresa.

Guardar ese cuerpo en pago-factura.json. ApiBase y ApiKey representan la configuración del entorno; IdempotencyKey debe haberse guardado en el consumidor.

~~~powershell
curl.exe -i -X POST -H "X-API-Key: $ApiKey" -H "Idempotency-Key: $IdempotencyKey" -H "Content-Type: application/json" -H "Accept: application/json" --data-binary "@pago-factura.json" "$ApiBase/pagoyfactura"
~~~

~~~json
{
  "codigo": 1,
  "idOperacion": "11111111-2222-4333-8444-555555555555",
  "estado": "COMPLETADA",
  "codigoPartida": "101202611180001",
  "idTransaction": "recibo-ejemplo-482",
  "uuid": "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee",
  "serie": "A1B2C3D4",
  "numero": 482,
  "mensaje": "Factura certificada y contabilizada exitosamente"
}
~~~

La respuesta puede incluir pdfBase64, pero no es obligatorio. Sin cuotas se requiere un producto elegible inequívoco; la cabecera mínima no garantiza configuración suficiente. Si se envía nit debe coincidir con la ficha y no la modifica.

Consultar por referencia tras una pérdida de respuesta:

~~~powershell
curl.exe -i -H "X-API-Key: $ApiKey" "$ApiBase/pagoyfactura/operaciones?idEmpresa=101&idTransaction=recibo-ejemplo-482"
~~~

Una consulta HTTP 200 exige revisar estado. Véase la [guía de integración](integracion-komclik-idempotencia-conciliacion.md).

### 11.6 Decodificar el PDF

Suponiendo que se guardó únicamente el cuerpo de una respuesta real en `respuesta-fel.json`:

~~~powershell
$respuesta = Get-Content -LiteralPath 'respuesta-fel.json' -Raw -Encoding UTF8 | ConvertFrom-Json
if ($respuesta.codigo -ne 1) {
    throw 'La respuesta no indica éxito FEL'
}
if ([string]::IsNullOrWhiteSpace($respuesta.pdfBase64)) {
    throw 'La respuesta indica éxito pero no incluye PDF'
}
$bytesPdf = [Convert]::FromBase64String($respuesta.pdfBase64)
[IO.File]::WriteAllBytes((Join-Path (Get-Location) 'factura-ejemplo.pdf'), $bytesPdf)
~~~

El consumidor puede validar que los bytes sean un PDF según sus requisitos. La comprobación MIME del servidor de descarga no es una validación estructural completa del archivo. No se debe anteponer ni eliminar caracteres arbitrarios del Base64 estándar.

### 11.7 Ejemplos de error

Clave ausente, HTTP 401:

~~~json
{
  "error": "Falta el header X-API-Key"
}
~~~

Proveedor sin nombre, HTTP 400:

~~~json
{
  "error": "El campo nombre es obligatorio"
}
~~~

Partida no disponible dentro del alcance, HTTP 404:

~~~json
{
  "error": "Partida no encontrada"
}
~~~

FEL con monto no positivo, HTTP 400:

~~~json
{
  "error": "Los montos deben ser positivos"
}
~~~

FEL con rechazo explícito conservado, HTTP 422:

~~~json
{
  "idOperacion": "11111111-2222-4333-8444-555555555555",
  "estado": "RECHAZADA",
  "codigoPartida": "101202611180002",
  "codigo": 0,
  "mensaje": "Rechazo explícito del certificador"
}
~~~

Las respuestas de operación siempre traen `idOperacion`, `estado`, `codigoPartida`, `codigo` y `mensaje`; `idTransaction` si se envió; `uuid`, `serie` y `numero` solo en CERTIFICADA o COMPLETADA.

<a id="12-matriz-de-comparacion-con-el-consumidor"></a>
## 12. Matriz de comparación con el consumidor

No se revisó ni implementó el cliente Symfony. Esta matriz describe el servidor y lo que debe acordarse con KOMCLIK.

| Tema | Servidor actual | Comprobación o acuerdo |
| --- | --- | --- |
| URL y acceso | Contexto variable + /api; X-API-Key. | Confirmar instancia SOPDI/KomclikConta y aprovisionamiento por cluster. |
| Empresa | FEL rechaza discrepancias con 403; claves globales requieren empresa explícita. | Configurar mapeo autorizado; no suponer aislamiento del CRUD global de proveedores. |
| Cliente | /clientes busca NIT exacto en fichas empresariales habilitadas. | Elegir idProveedor correcto; no usar proveedor.Id ni primer resultado. |
| Datos fiscales | Se leen de la ficha empresarial; nit recibido se compara. | Actualizar ficha antes del envío. |
| JSON | camelCase; idProveedor textual o entero heredado. | Conservar ceros iniciales y tipos; sin alias PascalCase asumidos. |
| Importes | Total igual al detalle; BigDecimal y cuotas positivas. | Construir desde el recibo y detalle aplicado, no desde saldos aún no aplicados. |
| Referencias | idTransaction/idTransactionItem y comprobante persistidos. | Definir identidades por certificación y guardar el vínculo en receipt. |
| Idempotencia | Clave generada por consumidor y deduplicada por empresa. | Ajustar la propuesta que atribuía emisión de clave a SOPDI. |
| Reintentos | Se recupera resultado o contabilidad; indeterminados quedan bloqueados. | Consultar estado, conservar identidad y coordinar conciliación con soporte. |
| PDF | Base64 opcional en POST completado; consultas sin descarga. | Acordar almacenamiento/URL y recuperación sin recertificar. |
| Contabilidad | Factura/cuenta por cobrar, sin cobro bancario/caja. | Definir cuenta receptora, medio y aplicación antes de ampliar. |
| Moneda y fiscal | GTQ y FACT/RDON; importes por línea compartidos con XML. | USD, catálogo anterior, frases y reglas fiscales requieren validación de negocio. |
| Errores | 202 pendiente, 409 conflicto, 422 rechazo explícito; framework puede diferir. | No equiparar codigo 0 o HTTP 202 con rechazo definitivo. |
| Operaciones posteriores | Soporte interno de anulación/NC, sin rutas REST nuevas. | Resolver anulación/NC, históricos y correo antes de retirar el canal anterior. |
| CRUD anteriores | Se mantienen reglas de PUT, paginación y eco de escritura. | No atribuirles las garantías transaccionales del flujo FEL. |

La ampliación no acredita cumplimiento completo de F2-07 ni autoriza retirar el canal anterior.


<a id="13-escenarios-de-verificacion"></a>
## 13. Escenarios de verificación

### 13.1 Autenticación y alcance

Comprobar ausencia/invalidez de X-API-Key en el contenedor, empresas discordantes, claves globales, receptor de otra empresa, ficha inhabilitada/no cliente y consultas sin filtración entre empresas.

### 13.2 CRUD y serialización

Los CRUD anteriores conservan los escenarios de lectura/escritura descritos en 5 y 6. Para FEL comprobar idProveedor textual con ceros iniciales y entero heredado, rechazo de booleanos/fracciones, fechas estrictas, precisión decimal y normalización del contenido para deduplicación.

### 13.3 FEL y fallos parciales

La suite PagoFacturaRegressionTest utiliza un certificador simulado y conexiones propias de prueba. Verifica:

- Cuotas nulas/no positivas, total distinto, referencias repetidas y empresa incorrecta sin consumir folio.
- Identidad del receptor y NIT exacto; cuentas/productos habilitados y configuración inequívoca sin cuotas.
- Dos solicitudes concurrentes y cuatro reclamaciones simultáneas: una operación, un folio y un envío.
- Reutilización conflictiva de claves/referencias, recuperación tras perder respuesta y compatibilidad sin clave.
- Fallo tras cada una de las tres escrituras, rollback y reanudación sin volver a certificar.
- Indeterminados, rechazo explícito, interrupción del proceso, permisos, evidencia y control de versión administrativo.
- Correspondencia de XML de evidencia y rechazo de entidades externas.
- Índices únicos y motores transaccionales; DTE histórico sin duplicación.
- XML con localidad distinta, escape de datos y cálculo compartido por línea/cantidad.

Ejecutar con las dependencias de prueba declaradas, sin modificar temas Vaadin:

~~~text
mvn -o compiler:compile compiler:testCompile surefire:test -Dtest=PagoFacturaRegressionTest
~~~

Para MariaDB usar una instancia temporal aislada, sin conexiones JNDI de SOPDI, y una URL base explícita de 127.0.0.1 con puerto:

~~~text
mvn -o compiler:compile compiler:testCompile surefire:test -Dsopdi.test.mariadb.base=jdbc:mariadb://127.0.0.1:33318/
~~~

La propiedad solo admite localhost con puerto y sin esquema. La suite usa root sin contraseña únicamente contra esa instancia de prueba y crea/elimina sus propios esquemas sopdi_api_test_*. No apuntar a un servidor de aplicación.

Verificación local realizada: 24 casos FEL en MariaDB temporal, sin fallos ni omitidos; la suite completa añadió la regresión de numeración de cheques, también satisfactoria. No se llamó a INFILE.

Continúan pendientes una prueba HTTP del contenedor desplegado, comprobación visual de la ventana en el entorno operativo, PDF real, certificación fiscal en ambiente controlado y el cliente consumidor.


<a id="14-fuentes-y-limites-de-la-revision"></a>
## 14. Fuentes y límites de la revisión

### 14.1 Fuentes

- [Registro REST y OpenAPI](../src/main/java/com/simpletecno/sopdi/api/ApiApplication.java).
- [Autenticación](../src/main/java/com/simpletecno/sopdi/api/ApiKeyFilter.java).
- [Validación y normalización FEL](../src/main/java/com/simpletecno/sopdi/api/PagoFacturaValidacion.java).
- [Coordinación](../src/main/java/com/simpletecno/sopdi/api/PagoFacturaService.java), [persistencia](../src/main/java/com/simpletecno/sopdi/api/PagoFacturaStore.java) y [adaptador JDBC/INFILE](../src/main/java/com/simpletecno/sopdi/api/PagoFacturaBackend.java).
- [Rutas FEL](../src/main/java/com/simpletecno/sopdi/api/resource/PagoYFacturaResource.java) y [clientes](../src/main/java/com/simpletecno/sopdi/api/resource/ClienteResource.java).
- [Asociación de proveedores](../src/main/java/com/simpletecno/sopdi/configuracion/ProveedorEmpresaView.java).
- [Conciliación administrativa](../src/main/java/com/simpletecno/sopdi/api/ApiOperacionesForm.java).
- [Cálculo fiscal](../src/main/java/com/simpletecno/sopdi/extras/infile/CalculoFiscal.java), [cliente INFILE](../src/main/java/com/simpletecno/sopdi/extras/infile/InfileClient.java) y [clasificación de respuesta](../src/main/java/com/simpletecno/sopdi/extras/infile/CertificacionResultado.java).
- [SQL de instalación](../src/main/resources/api_pago_factura_setup.sql) y [pruebas](../src/test/java/com/simpletecno/sopdi/api/PagoFacturaRegressionTest.java).
- [Guía para KOMCLIK y soporte](integracion-komclik-idempotencia-conciliacion.md).

### 14.2 Dependencias

Se mantienen Jersey/JAX-RS, Jackson, MariaDB JDBC y Vaadin del proyecto. Se utilizan JUnit 4.13.2 y H2 2.2.224 ya declarados para pruebas. No se añadió una dependencia productiva para esta entrega.

### 14.3 Límites

Se inspeccionó y compiló el código local y se ejecutaron pruebas aisladas con INFILE simulado. No se consultó la base configurada de SOPDI ni se aplicó la migración a un ambiente de negocio. Tampoco se verificó el host desplegado ni se certificaron documentos reales.

El esquema efectivo, los datos históricos, la configuración fiscal y las capacidades remotas de consulta/deduplicación deben verificarse antes de integrar. La idempotencia local no se presenta como una garantía remota de emisión exactamente una vez ante fallos del certificador.
