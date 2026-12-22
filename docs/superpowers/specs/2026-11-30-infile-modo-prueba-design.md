# Modo de prueba y simulado para INFILE (POST /pagoyfactura)

Fecha: 2026-11-30. Estado: **aprobado** (tabla secundaria `api_fel_prueba`).

## Intención

Un cliente externo ya implementado debe validar de punta a punta `POST /pagoyfactura` contra un SOPDI local (red local, base local), **sin emitir documentos ante la SAT**. Las credenciales demo de INFILE disponibles vencieron; se esperan credenciales de prueba nuevas (otro NIT emisor) para dos empresas.

## Objetivos

- **SIMULADO**: el flujo completo funciona sin ninguna comunicación con INFILE (ni certificación ni PDF), respondiendo como si las credenciales fueran válidas.
- **PRUEBA**: certificar contra INFILE con credenciales y NIT de prueba, sin tocar las credenciales reales de la empresa.
- Cambiar de modo sin recompilar, por empresa, desde la base de datos.

## No objetivos

- No se cubren las pantallas Vaadin que usan `InfileClient`; solo el flujo del API.
- No se agrega pantalla de administración; el modo se maneja por SQL.
- No se modifica `contabilidad_empresa` ni se reutiliza `PruebaOProduccion` (la usa el archivo de planilla IGSS).

## Anti-objetivos

- Que producción deje de certificar por un cambio desplegado: sin tabla o sin fila para la empresa → `REAL`.
- Que un error de base de datos se interprete como "modo REAL" en silencio.
- Credenciales en el código o en git.
- Que una operación preparada como SIMULADO/PRUEBA termine enviándose con otro modo.

## Enfoques considerados

| Enfoque | Resultado |
| --- | --- |
| Tabla secundaria `api_fel_prueba` (una fila por empresa en prueba) + script local de datos | **Elegido.** No toca `contabilidad_empresa`; producción no necesita la tabla; volver a REAL = borrar la fila; ampliable (afiliación, frases). |
| Columnas nuevas en `contabilidad_empresa` | Descartado: altera una tabla central leída con `SELECT *` en muchos lugares. |
| Clase Java con map IdEmpresa → credenciales | Descartado: credenciales en git y en los `.class` desplegados; se activaría también en producción; renovar exige recompilar. |
| Parámetro de Tomcat `-Dsopdi.fel.simulado` | Descartado por preferencia del usuario de manejarlo en BD. |
| Reutilizar `PruebaOProduccion` | Descartado: afecta el archivo IGSS. |

## Diseño

### 1. Script de esquema (se versiona): `src/main/resources/api_fel_prueba_setup.sql`

Solo se ejecuta en ambientes locales o de prueba. **No** se ejecuta en producción.

```sql
-- Configuración de pruebas FEL del API. Solo para ambientes locales/de prueba.
-- Sin fila para la empresa = modo REAL (comportamiento actual).
CREATE TABLE IF NOT EXISTS api_fel_prueba (
    IdEmpresa     INT          NOT NULL PRIMARY KEY,
    Modo          VARCHAR(10)  NOT NULL DEFAULT 'SIMULADO'  COMMENT 'SIMULADO o PRUEBA',
    Nit           VARCHAR(16)  NULL COMMENT 'NIT emisor de prueba (modo PRUEBA)',
    UsuarioApi    VARCHAR(64)  NULL,
    LlaveApi      VARCHAR(64)  NULL,
    UsuarioFirma  VARCHAR(64)  NULL,
    LlaveFirma    VARCHAR(64)  NULL,
    Actualizado   TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
```

### 2. Plantilla de datos (se versiona solo con marcadores): `src/main/resources/api_fel_prueba_datos.sql.example`

El usuario la copia **fuera del repositorio**, llena los valores de los PDF y la ejecuta en su base local.

```sql
-- NO subir a git con valores reales. Ejecutar solo en la base local.
INSERT INTO api_fel_prueba (IdEmpresa, Modo, Nit, UsuarioApi, LlaveApi, UsuarioFirma, LlaveFirma)
VALUES (<ID_EMPRESA_1>, 'SIMULADO', '<NIT>', '<USUARIO_API>', '<LLAVE_API>', '<USUARIO_FIRMA>', '<LLAVE_FIRMA>')
ON DUPLICATE KEY UPDATE Modo=VALUES(Modo), Nit=VALUES(Nit), UsuarioApi=VALUES(UsuarioApi),
  LlaveApi=VALUES(LlaveApi), UsuarioFirma=VALUES(UsuarioFirma), LlaveFirma=VALUES(LlaveFirma);
-- Repetir para <ID_EMPRESA_2>.
-- Volver a REAL: DELETE FROM api_fel_prueba WHERE IdEmpresa = <ID>;
```

### 3. Resolución del modo

- Al preparar, se consulta `information_schema.tables` para saber si existe `api_fel_prueba` en `DATABASE()`.
  - No existe → `REAL`.
  - Existe → `SELECT` por `IdEmpresa`. Sin fila → `REAL`. Con fila → su `Modo` (trim, mayúsculas).
  - `Modo` distinto de `SIMULADO`/`PRUEBA` → 400 "Configuración FEL de prueba inválida: Modo", sin consumir folio.
  - Cualquier otro error SQL se propaga (500), nunca se convierte en `REAL`.
- El modo se guarda en el snapshot como `modoFel` y queda congelado para la operación.

### 4. Comportamiento por modo (`PagoFacturaBackend` / `PagoFacturaService`)

- `REAL`: igual que hoy.
- `PRUEBA`:
  - `preparar` exige `Nit` y las cuatro credenciales de la fila (400 si falta alguna). El NIT emisor del snapshot es el `Nit` de prueba. No exige las credenciales reales de `contabilidad_empresa`.
  - `certificar` carga las credenciales vigentes de `api_fel_prueba` (no las de `contabilidad_empresa`) y usa el endpoint normal de INFILE.
- `SIMULADO`:
  - `preparar` no exige credenciales.
  - `certificar` no abre conexión con INFILE. Devuelve CERTIFICADA con JSON que pasa `CertificacionResultado.validarDte`: `resultado=true`, UUID aleatorio, `serie="SIMULADO"`, `numero` = codigoPartida como número, `fecha` = ahora en America/Guatemala (ISO con offset), `origen="SIMULADO"`.
  - PDF: se genera con iText un PDF de una página "SIMULADO – SIN VALIDEZ FISCAL" con codigoPartida, UUID, cliente y monto; no se llama a `report.feel.com.gt`.
- `mensaje` de la respuesta lleva el prefijo `[SIMULADO] ` o `[PRUEBA] ` cuando corresponde.
- Contabilización, idempotencia, estados y escrituras: sin cambios en todos los modos.

### 5. Pruebas (`PagoFacturaRegressionTest`)

- Sin tabla `api_fel_prueba` → comportamiento REAL actual (las pruebas existentes siguen pasando).
- Tabla sin fila para la empresa → REAL.
- SIMULADO: completa la operación, escribe las tres tablas, no hay llamada remota de certificación ni de PDF; PDF simulado empieza con `%PDF-`; mensaje con prefijo.
- PRUEBA con credenciales incompletas → 400 sin consumir folio.
- Modo inválido → 400 sin consumir folio.

### 6. Documentación

Agregar a `docs/api-contabilidad.md` una sección corta sobre los modos y cómo activarlos.

## Riesgo pendiente (solo modo PRUEBA)

El NIT de prueba está registrado en INFILE con su propia afiliación IVA, establecimiento y frases obligatorias. El XML toma las frases de `producto_venta_frases` de la empresa real; si no coinciden, INFILE rechazará. **[PENDIENTE]** verificar con las credenciales nuevas; si hace falta, se agregan columnas a `api_fel_prueba`. No afecta al modo SIMULADO.

## Decisiones del implementador

- Estructura interna (métodos auxiliares, cómo el PDF simulado recibe los datos de la operación).
- Texto exacto del PDF simulado.
