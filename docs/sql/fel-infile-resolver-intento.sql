-- Resolver a mano envios a Infile que quedaron sin resolver (tabla certificado_fel_infile).
-- Plan: docs/infile/plan.md, Tarea 14. Estado y pruebas: docs/infile/estado-actual.md.
--
-- COMO USAR
--   * Correr en la base de la empresa afectada (sopdi o la de sopdi_fundamex), con el cliente `mysql`/`mariadb`.
--   * Donde dice :IdEmpresa, :Id, :Uuid, etc. REEMPLAZAR por el valor real antes de ejecutar
--     (no son parametros: el cliente de linea de comandos no los sustituye).
--   * Todas las consultas filtran por IdEmpresa e Id. Los UPDATE llevan AND Estado IN (...): no pueden
--     tocar una fila ya resuelta (INGRESADO, ANULADO o RESUELTO_NO_EMITIDO).
--   * ANTES de resolver una fila hay que VERIFICAR EN INFILE (portal o consulta de la SAT) si el DTE
--     se emitio: buscar por NIT receptor, monto y fecha de la fila (a), o por el identificador
--     (= CodigoPartida de la fila). Un reenvio sin verificar puede duplicar el DTE.
--   * Un envio ENVIANDO/INDETERMINADA BLOQUEA nuevos envios del mismo documento
--     (misma empresa + TipoDocumento + NitReceptor + Monto + UuidReferencia) hasta resolverlo.
--     Tambien bloquea un certificado de pantalla sin contabilizar (lista (b)) hasta marcarlo
--     contabilizado; esto bloquea incluso un documento distinto con la misma llave (costo aceptado).

-- ---------------------------------------------------------------------
-- (a) Envios sin resolver: INDETERMINADA, y ENVIANDO de mas de 10 minutos.
-- Un ENVIANDO reciente es un envio en curso; no tocarlo. Uno de mas de 10 minutos es huerfano
-- (se cayo el servidor) o su resultado no se pudo guardar (ver (e)).
-- Si JsonResponse trae uuid/serie/numero, el DTE se emitio: ver (c).
-- ---------------------------------------------------------------------
SELECT Id, IdEmpresa, Estado, Pantalla, TipoDocumento, CodigoPartida AS identificador, NitReceptor, Monto,
       UuidReferencia, IdUsuario, HttpStatus, FechaCreacion, Actualizado, Error, JsonResponse
FROM certificado_fel_infile
WHERE IdEmpresa = :IdEmpresa
  AND ( Estado = 'INDETERMINADA'
        OR (Estado = 'ENVIANDO' AND FechaCreacion < NOW() - INTERVAL 10 MINUTE) )
ORDER BY FechaCreacion;

-- Una fila concreta, con el XML enviado (para comparar con lo que muestra Infile):
-- SELECT * FROM certificado_fel_infile WHERE IdEmpresa = :IdEmpresa AND Id = :Id;

-- ---------------------------------------------------------------------
-- (b) Certificados sin contabilidad: el DTE existe pero la contabilidad no se confirmo.
-- Solo flujo nuevo (Pantalla IS NOT NULL); lo historico y la API no aparecen.
-- Cada fila requiere revisar a mano la contabilidad de su CodigoPartida (contabilidad_partida,
-- proveedor_cuentacorriente, cuotas) y completarla; despues se marca (ver el UPDATE comentado).
-- ---------------------------------------------------------------------
SELECT Id, IdEmpresa, Estado, Pantalla, TipoDocumento, CodigoPartida, UUID, Serie, Numero, NitReceptor,
       Monto, UuidReferencia, IdUsuario, FechaCertificacion, FechaCreacion
FROM certificado_fel_infile
WHERE IdEmpresa = :IdEmpresa
  AND Estado IN ('INGRESADO','ANULADO')
  AND ContabilizadoEn IS NULL
  AND Pantalla IS NOT NULL
ORDER BY FechaCreacion;

-- Cuando la contabilidad ya se completo a mano:
-- UPDATE certificado_fel_infile
--    SET ContabilizadoEn = NOW()
--  WHERE IdEmpresa = :IdEmpresa AND Id = :Id
--    AND Estado IN ('INGRESADO','ANULADO') AND ContabilizadoEn IS NULL;

-- ---------------------------------------------------------------------
-- (c) RESOLVER COMO EMITIDO: se verifico en Infile que el DTE SI se emitio.
-- La MISMA fila pasa a INGRESADO (o ANULADO si es una anulacion, TipoDocumento = 'ANUL')
-- con los datos reales de Infile. Reemplazar los valores entre < >.
-- ContabilizadoEn queda NULL a proposito: la fila saldra en (b) hasta completar la contabilidad.
-- Para una anulacion (TipoDocumento = 'ANUL') el UUID es el del documento ANULADO, el mismo que
-- UuidReferencia.
-- NO resolver una fila ENVIANDO de menos de 10 minutos: es un envio en curso.
-- ---------------------------------------------------------------------
UPDATE certificado_fel_infile
   SET Estado = CASE WHEN TipoDocumento = 'ANUL' THEN 'ANULADO' ELSE 'INGRESADO' END,
       UUID = '<uuid de Infile, 36 caracteres>',
       Serie = '<serie>',
       Numero = <numero>,
       FechaCertificacion = '<yyyy-mm-dd hh:mm:ss, hora de Guatemala>',
       ResueltoPor = :IdUsuarioQueResuelve,
       MotivoResolucion = '<como se verifico en Infile y que se decidio; sin comillas simples>'
 WHERE IdEmpresa = :IdEmpresa
   AND Id = :Id
   AND Estado IN ('ENVIANDO','INDETERMINADA');
-- Esperado: 1 fila afectada. 0 = la fila ya estaba resuelta o el Id/IdEmpresa no coinciden; no insistir.
-- Despues: revisar la fila en (b) y completar la contabilidad.

-- ---------------------------------------------------------------------
-- (d) RESOLVER COMO NO EMITIDO: se verifico en Infile que el DTE NO se emitio.
-- La fila pasa a RESUELTO_NO_EMITIDO y deja de bloquear; se puede volver a enviar el documento.
-- NO resolver una fila ENVIANDO de menos de 10 minutos: es un envio en curso.
-- ---------------------------------------------------------------------
UPDATE certificado_fel_infile
   SET Estado = 'RESUELTO_NO_EMITIDO',
       ResueltoPor = :IdUsuarioQueResuelve,
       MotivoResolucion = '<como se verifico en Infile que no se emitio; sin comillas simples>'
 WHERE IdEmpresa = :IdEmpresa
   AND Id = :Id
   AND Estado IN ('ENVIANDO','INDETERMINADA');
-- Esperado: 1 fila afectada.

-- ---------------------------------------------------------------------
-- (e) Filas que quedaron ENVIANDO porque fallo el guardado del resultado
-- (BD caida justo despues de certificar, o fallo al registrar un RECHAZADA/NO_ENVIADA).
-- Se ven en (a) como ENVIANDO de mas de 10 minutos. Pantalla avisa en ese caso
-- ("Documento certificado ... resolver a mano") y el log SEVERE de Tomcat trae UUID, serie,
-- numero y la respuesta completa de Infile.
--   * Si el log o Infile muestran que SI se emitio  -> (c) con esos datos.
--   * Si fue rechazado o no se envio                -> (d).
-- No hace falta otra consulta: (a), (c) y (d) cubren estas filas.
-- ---------------------------------------------------------------------
