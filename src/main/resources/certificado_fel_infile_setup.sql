-- certificado_fel_infile: registro unico de envios a Infile (FEL).
--
-- CUANDO Y COMO APLICAR
--   * Correr con el cliente de linea de comandos `mysql`/`mariadb` (se detiene en el primer error),
--     NO con un cliente grafico que siga despues de un error. Usar
--       mariadb --default-character-set=utf8mb4 ...
--     (los COMMENT llevan acentos). Este archivo debe seguir guardado en UTF-8.
--   * VENTANA: fuera de horario, con los usuarios de FEL fuera del sistema (sin facturacion).
--     NADIE puede certificar (pantallas ni API) entre la migracion y la recarga de las clases nuevas:
--       - clases viejas + tabla migrada: la pantalla certifica en Infile y luego falla con
--         "Unknown column 'Fecha'": el DTE queda en la SAT sin nada en SOPDI;
--       - clases nuevas + tabla sin migrar: las pantallas fallan antes de enviar (nada se certifica),
--         pero la API certifica y luego falla su INSERT.
--   * Orden, sin pausas entre los pasos 3 y 4:
--       1) Respaldo de la tabla en LAS DOS bases (`sopdi` y la de `sopdi_fundamex`):
--            CREATE TABLE certificado_fel_infile_bak_20261207 AS SELECT * FROM certificado_fel_infile;
--       2) Paso previo (solo lectura) en las dos bases: los SELECT y el SHOW CREATE TABLE del
--          inicio de la Parte 2. Revisar quedarian_null y fecha_no_parseable, y comparar los
--          conteos por Estado y la definicion de la tabla entre las dos bases antes de seguir.
--       3) Migrar LAS DOS bases, una por una (ALTER + los dos UPDATE de la Parte 2).
--       4) INMEDIATAMENTE desplegar las clases (`mvn compile` + `deploy-classes`), que recarga
--          `sopdi` y `sopdi_fundamex` juntas. La Fase 2 va completa (las cinco pantallas y la API).
--          OJO: `deploy-classes` copia TODO target/classes, asi que cualquier otro cambio sin
--          commit del arbol de trabajo (p. ej. compras/OrdenCompraForm, OrdenCompraParcial) se
--          despliega tambien. Confirmar con `git status` antes de desplegar.
--       5) Verificacion: repetir el SELECT de revision no aplica (ya no existe Fecha); verificar con
--            SELECT COUNT(*) total, SUM(FechaCertificacion IS NULL) sin_fecha,
--                   SUM(ContabilizadoEn IS NULL) sin_contabilizar FROM certificado_fel_infile;
--            SHOW FULL COLUMNS FROM certificado_fel_infile;
--   * La Parte 2 se corre UNA SOLA VEZ por base. Los UPDATE solo tocan filas con Pantalla IS NULL
--     (historicas), asi que un reintento accidental no pisa filas del flujo nuevo. La Parte 1 es
--     IF NOT EXISTS y no hace nada en una base que ya tiene la tabla.
--   * Instalacion nueva: correr Parte 1 y luego Parte 2.

-- =====================================================================
-- PARTE 1. Definicion ACTUAL en produccion (referencia / instalaciones nuevas)
-- =====================================================================
CREATE TABLE IF NOT EXISTS `certificado_fel_infile` (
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

-- =====================================================================
-- PARTE 2. Migracion (CORRER UNA SOLA VEZ por base)
-- =====================================================================
-- Paso previo (solo lectura): cuantas filas quedarian con FechaCertificacion en NULL.
-- Revisar el resultado antes de seguir.
SELECT COUNT(*) AS total,
       SUM(NOT JSON_VALID(JsonResponse) OR JSON_VALUE(JsonResponse, '$.fecha') IS NULL) AS quedarian_null,
       SUM(JSON_VALUE(JsonResponse,'$.fecha') IS NOT NULL AND STR_TO_DATE(LEFT(JSON_VALUE(JsonResponse,'$.fecha'),19),'%Y-%m-%dT%H:%i:%s') IS NULL) AS fecha_no_parseable
FROM certificado_fel_infile;
SELECT Estado, COUNT(*) FROM certificado_fel_infile GROUP BY Estado;
-- Comparar entre las dos bases (deben coincidir salvo AUTO_INCREMENT):
SHOW CREATE TABLE certificado_fel_infile;

-- Paso de migracion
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
 WHERE Estado IN ('INGRESADO','ANULADO') AND ContabilizadoEn IS NULL AND Pantalla IS NULL;

-- La antigua "Fecha" mezclaba emisión y certificación: se recalcula desde la respuesta guardada.
-- "fecha" viene como 2026-07-23T11:40:50-06:00 (hora de Guatemala); se toma la parte local.
-- Si el JSON no se puede leer, queda NULL (el valor viejo está en el respaldo).
-- UPDATE IGNORE + REGEXP: con STRICT_TRANS_TABLES un "fecha" con formato raro hace fallar
-- STR_TO_DATE (error 1411) y abortaria el UPDATE; asi esas filas quedan NULL.
UPDATE IGNORE certificado_fel_infile
   SET FechaCertificacion = CASE WHEN JSON_VALID(JsonResponse)
        AND JSON_VALUE(JsonResponse, '$.fecha') REGEXP '^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}'
        THEN STR_TO_DATE(LEFT(JSON_VALUE(JsonResponse, '$.fecha'), 19), '%Y-%m-%dT%H:%i:%s')
        ELSE NULL END
 WHERE Pantalla IS NULL;

-- =====================================================================
-- PARTE 3. Valores de Estado y regla de "documentos validos"
-- =====================================================================
--   ENVIANDO             envio en curso (bloquea un segundo envio igual)
--   NO_ENVIADA           fallo local antes de enviar; no hubo DTE
--   RECHAZADA            Infile/SAT rechazo el DTE; no hubo DTE
--   INDETERMINADA        resultado incierto (timeout, respuesta ilegible); bloquea hasta resolver a mano
--   INGRESADO            DTE certificado
--   ANULADO              anulacion certificada
--   RESUELTO_NO_EMITIDO  un envio ENVIANDO/INDETERMINADA que se verifico a mano y no se emitio
--
-- REGLA: documentos validos = Estado IN ('INGRESADO','ANULADO').
-- Toda consulta de "documentos validos" sobre esta tabla debe filtrar asi.
-- Contabilidad pendiente = Estado IN ('INGRESADO','ANULADO') AND ContabilizadoEn IS NULL
--                          AND Pantalla IS NOT NULL.
-- Un envio ENVIANDO/INDETERMINADA o con contabilidad pendiente bloquea un nuevo envio con la misma
-- empresa + TipoDocumento + NitReceptor + Monto + UuidReferencia (CertificadoFelRepositorio.bloqueante).

-- =====================================================================
-- REVERSION (NO se ejecuta por defecto; solo si hay que volver a las clases anteriores)
-- =====================================================================
-- UPDATE certificado_fel_infile SET FechaCertificacion = COALESCE(FechaCertificacion, FechaEmision, FechaCreacion);
-- ALTER TABLE certificado_fel_infile CHANGE FechaCertificacion Fecha datetime NOT NULL;
-- -- Las demás columnas nuevas pueden quedarse: las clases anteriores no las usan.
