CREATE TABLE IF NOT EXISTS orden_compra_detalle_plu LIKE orden_compra_detalle;

START TRANSACTION;

INSERT INTO orden_compra_detalle_plu
    (IdOrdenCompra, IDCC, IDEX, NoCuenta, Descripcion, PluPrv, PluPrvDes,
     IdProject, IdArea, Cantidad, Precio, Total, CreadoFechaYHora, CreadoUsuario)
SELECT detalle.IdOrdenCompra, detalle.IDCC, detalle.IDEX, detalle.NoCuenta,
       detalle.Descripcion, detalle.PluPrv, detalle.PluPrvDes,
       detalle.IdProject, detalle.IdArea, detalle.Cantidad, detalle.Precio,
       detalle.Total, detalle.CreadoFechaYHora, detalle.CreadoUsuario
FROM orden_compra_detalle detalle
INNER JOIN orden_compra orden ON orden.Id = detalle.IdOrdenCompra
LEFT JOIN orden_compra_detalle_plu historico ON historico.IdOrdenCompra = detalle.IdOrdenCompra
WHERE orden.IdTipoOrdenCompra = 2
  AND historico.Id IS NULL;

COMMIT;
