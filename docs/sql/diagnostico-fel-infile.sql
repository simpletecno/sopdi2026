-- Diagnostico FEL Infile (solo lectura). Tarea 0 del plan docs/infile/plan.md.
-- Correr en las DOS bases (sopdi y la de sopdi_fundamex) ANTES de la migracion:
-- usa el esquema actual de certificado_fel_infile (columna Fecha, UUID NOT NULL).
-- Todas son SELECT; no modifican datos. Anotar los conteos en docs/infile/estado-actual.md §7.
-- Nota: contabilidad_partida tiene varias filas (lineas) por CodigoPartida; por eso se agrupa.

-- ---------------------------------------------------------------------------
-- (a) UUID repetido en certificado_fel_infile.
-- Busca el mismo UUID registrado mas de una vez para la misma empresa y estado.
-- Esperado: 0 filas. Si salen filas, el mismo DTE se guardo dos veces
-- (doble clic, reintento o API + pantalla); revisar CodigoPartida de cada Id.
-- ---------------------------------------------------------------------------
SELECT IdEmpresa, UUID, Estado, COUNT(*) AS Veces,
       MIN(Id) AS PrimerId, MAX(Id) AS UltimoId
FROM certificado_fel_infile
WHERE UUID IS NOT NULL AND UUID <> ''  -- tras la migracion, rechazos e intentos no emitidos tienen UUID NULL
GROUP BY IdEmpresa, UUID, Estado
HAVING COUNT(*) > 1
ORDER BY IdEmpresa, Veces DESC;

-- ---------------------------------------------------------------------------
-- (b) DTE certificado sin contabilidad: filas INGRESADO cuyo CodigoPartida
-- no existe en contabilidad_partida (de la misma empresa).
-- Esperado: 0 filas. Cada fila es un documento que Infile/SAT tiene como emitido
-- pero que SOPDI no contabilizo (F5): hay que contabilizarlo o conciliarlo a mano.
-- Las filas con CodigoPartida NULL tambien aparecen (no se pudo enlazar).
-- ---------------------------------------------------------------------------
SELECT c.Id, c.IdEmpresa, c.CodigoPartida, c.UUID, c.Serie, c.Numero,
       c.Origen, c.Descripcion, c.Fecha, c.FechaCreacion
FROM certificado_fel_infile c
WHERE c.Estado = 'INGRESADO'
  AND NOT EXISTS (
      SELECT 1
      FROM contabilidad_partida p
      WHERE p.IdEmpresa = c.IdEmpresa
        AND p.CodigoPartida = c.CodigoPartida
  )
ORDER BY c.IdEmpresa, c.Id;

-- ---------------------------------------------------------------------------
-- (c) Contabilidad sin certificado: partidas de FACTURA VENTA, RECIBO CONTABLE VENTA
-- y NOTA DE CREDITO VENTA con UUID no vacio que no tienen fila INGRESADO en
-- certificado_fel_infile para la misma empresa + UUID.
-- Esperado: 0 filas. Cada fila es una partida con UUID que no tiene respaldo en
-- la tabla de certificados. Las facturas ingresadas a mano (FEL desmarcado) llevan
-- UUID escrito por el usuario y pueden aparecer aqui legitimamente: revisar caso por caso.
-- ---------------------------------------------------------------------------
SELECT p.IdEmpresa, p.CodigoPartida, p.TipoDocumento, p.SerieDocumento,
       p.NumeroDocumento, p.UUID, p.Estatus, MIN(p.Fecha) AS Fecha
FROM contabilidad_partida p
WHERE p.TipoDocumento IN ('FACTURA VENTA', 'RECIBO CONTABLE VENTA', 'NOTA DE CREDITO VENTA')
  AND p.UUID IS NOT NULL
  AND TRIM(p.UUID) <> ''
  AND NOT EXISTS (
      SELECT 1
      FROM certificado_fel_infile c
      WHERE c.IdEmpresa = p.IdEmpresa
        AND c.UUID = p.UUID
        AND c.Estado = 'INGRESADO'
  )
GROUP BY p.IdEmpresa, p.CodigoPartida, p.TipoDocumento, p.SerieDocumento,
         p.NumeroDocumento, p.UUID, p.Estatus
ORDER BY p.IdEmpresa, MIN(p.Fecha), p.CodigoPartida;

-- ---------------------------------------------------------------------------
-- (d) Anulaciones perdidas por F8: facturas de venta con UUID, desde 2026-09-17,
-- sin fila ANULADO en certificado_fel_infile (misma empresa + UUID).
-- NO es una lista de errores: incluye todas las facturas vigentes. Una persona debe
-- cruzar esta lista contra el listado de documentos anulados de Infile/SAT; las que
-- alli aparezcan anuladas y aqui no tengan fila ANULADO son anulaciones perdidas.
-- ---------------------------------------------------------------------------
SELECT p.IdEmpresa, p.CodigoPartida, p.TipoDocumento, p.SerieDocumento,
       p.NumeroDocumento, p.UUID, p.Estatus, MIN(p.Fecha) AS Fecha
FROM contabilidad_partida p
WHERE p.TipoDocumento IN ('FACTURA VENTA', 'RECIBO CONTABLE VENTA')
  AND p.UUID IS NOT NULL
  AND TRIM(p.UUID) <> ''
  AND p.Fecha >= '2026-09-17'
  AND NOT EXISTS (
      SELECT 1
      FROM certificado_fel_infile c
      WHERE c.IdEmpresa = p.IdEmpresa
        AND c.UUID = p.UUID
        AND c.Estado = 'ANULADO'
  )
GROUP BY p.IdEmpresa, p.CodigoPartida, p.TipoDocumento, p.SerieDocumento,
         p.NumeroDocumento, p.UUID, p.Estatus
ORDER BY p.IdEmpresa, MIN(p.Fecha), p.CodigoPartida;

-- (d2) Variante de (d): solo las que SOPDI ya marco como anuladas
-- (contabilidad_partida.Estatus = 'ANULADO', como lo escribe FacturaVentaAnularForm)
-- pero no tienen fila ANULADO en certificado_fel_infile.
-- Esperado: 0 filas. Si salen, la partida se anulo en SOPDI sin registrar el
-- certificado de anulacion (o se anulo sin pasar por Infile): revisar contra Infile/SAT.
SELECT p.IdEmpresa, p.CodigoPartida, p.TipoDocumento, p.SerieDocumento,
       p.NumeroDocumento, p.UUID, p.Estatus, MIN(p.Fecha) AS Fecha
FROM contabilidad_partida p
WHERE p.TipoDocumento IN ('FACTURA VENTA', 'RECIBO CONTABLE VENTA')
  AND p.UUID IS NOT NULL
  AND TRIM(p.UUID) <> ''
  AND p.Fecha >= '2026-09-17'
  AND p.Estatus = 'ANULADO'
  AND NOT EXISTS (
      SELECT 1
      FROM certificado_fel_infile c
      WHERE c.IdEmpresa = p.IdEmpresa
        AND c.UUID = p.UUID
        AND c.Estado = 'ANULADO'
  )
GROUP BY p.IdEmpresa, p.CodigoPartida, p.TipoDocumento, p.SerieDocumento,
         p.NumeroDocumento, p.UUID, p.Estatus
ORDER BY p.IdEmpresa, MIN(p.Fecha), p.CodigoPartida;

-- ---------------------------------------------------------------------------
-- (e) Longitudes maximas actuales de Descripcion (limite hoy 64) y Origen (limite 64),
-- por empresa. Sirve para dimensionar el cambio de Descripcion a 255 y el recorte de
-- Origen a 64. Si el maximo de Descripcion ya es 64, hay valores al limite del campo.
-- ---------------------------------------------------------------------------
SELECT IdEmpresa,
       COUNT(*) AS Filas,
       MAX(CHAR_LENGTH(Descripcion)) AS MaxDescripcion,
       MAX(CHAR_LENGTH(Origen)) AS MaxOrigen
FROM certificado_fel_infile
GROUP BY IdEmpresa
ORDER BY IdEmpresa;
