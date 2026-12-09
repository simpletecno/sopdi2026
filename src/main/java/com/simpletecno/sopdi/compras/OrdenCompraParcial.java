package com.simpletecno.sopdi.compras;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Carga el detalle de compra parcial y el saldo que dejan las aplicaciones contabilizadas. */
final class OrdenCompraParcial {

    private static final String CONSULTA = String.join("\n",
            // Cada cifra se convierte a DECIMAL antes de sumar: si la columna es DOUBLE, la suma
            // acumularía errores binarios (p. ej. 9.810000000000002) y dejaría saldos residuales.
            "WITH costos AS (",
            "    SELECT IdEmpresa, IdProveedor, IdProject, IDCC, IDEX, NoCuenta, Moneda,",
            "           IdArea, Descripcion, CAST(Cantidad AS DECIMAL(20,6)) AS Cantidad,",
            "           CAST(Total AS DECIMAL(20,2)) AS Total",
            "    FROM DetalleItemsCostos",
            "    WHERE IdEmpresa = ? AND IdProveedor = ? AND Moneda = ? AND Tipo IN ('INTINI', 'DOCA')",
            // Agregar DIC y DCA por separado evita multiplicar importes cuando el rubro tiene varias filas en cada tabla.
            "), presupuesto AS (",
            "    SELECT IdEmpresa, IdProveedor, IdProject, IDCC, IDEX, NoCuenta, Moneda,",
            "           SUM(Total) AS Importe,",
            // El saldo informativo se basa en las cantidades registradas por rubro.
            "           CASE WHEN COUNT(Cantidad) = COUNT(*) THEN SUM(Cantidad) END AS Unidades",
            "    FROM costos",
            "    GROUP BY IdEmpresa, IdProveedor, IdProject, IDCC, IDEX, NoCuenta, Moneda",
            "), aplicado AS (",
            "    SELECT IdEmpresa, IdProveedor, IdProject, IDCC, IDEX, NoCuenta, Moneda,",
            "           COUNT(*) AS Filas, SUM(CAST(Total AS DECIMAL(20,2))) AS Importe,",
            "           CASE WHEN COUNT(Unidades) = COUNT(*) THEN SUM(CAST(Unidades AS DECIMAL(20,6))) END AS Unidades",
            "    FROM DocumentosContablesAplicados",
            "    WHERE IdEmpresa = ? AND IdProveedor = ? AND Moneda = ?",
            "    GROUP BY IdEmpresa, IdProveedor, IdProject, IDCC, IDEX, NoCuenta, Moneda",
            // Un rubro sin filas de DCA conserva su presupuesto. Las cantidades incompletas quedan indeterminadas.
            "), saldos AS (",
            "    SELECT p.IdEmpresa, p.IdProveedor, p.IdProject, p.IDCC, p.IDEX, p.NoCuenta, p.Moneda,",
            "           p.Importe - CASE WHEN a.Filas IS NULL THEN 0 ELSE a.Importe END AS ImportePendiente,",
            "           p.Unidades - CASE WHEN a.Filas IS NULL THEN 0 ELSE a.Unidades END AS UnidadesPendientes",
            "    FROM presupuesto p LEFT JOIN aplicado a",
            "      ON a.IdEmpresa = p.IdEmpresa AND a.IdProveedor = p.IdProveedor AND a.Moneda = p.Moneda",
            "     AND a.IdProject <=> p.IdProject AND a.IDCC <=> p.IDCC AND a.IDEX <=> p.IDEX AND a.NoCuenta <=> p.NoCuenta",
            // Las cifras guardadas se recuperan incluso si el rubro se agotó o ya no está en el presupuesto.
            "), guardados AS (",
            "    SELECT d.Id AS IdDetalle, oc.IdEmpresa, oc.IdProveedor, d.IdProject, d.IDCC, d.IDEX,",
            "           d.NoCuenta, oc.Moneda, d.IdArea, d.Descripcion, CAST(d.Cantidad AS DECIMAL(20,6)) AS Cantidad,",
            "           CAST(d.Precio AS DECIMAL(20,6)) AS Precio, CAST(d.Total AS DECIMAL(20,2)) AS Total",
            "    FROM orden_compra_detalle d INNER JOIN orden_compra oc ON oc.Id = d.IdOrdenCompra",
            "    WHERE oc.Id = ? AND oc.IdEmpresa = ? AND oc.IdProveedor = ? AND oc.IdTipoOrdenCompra = ?",
            // Cada renglón nuevo permite capturar una cantidad desde cero con el precio ponderado como sugerencia.
            "), disponibles AS (",
            "    SELECT NULL AS IdDetalle, c.IdEmpresa, c.IdProveedor, c.IdProject, c.IDCC, c.IDEX,",
            "           c.NoCuenta, c.Moneda, c.IdArea, c.Descripcion, 0 AS Cantidad,",
            "           COALESCE(ROUND(SUM(c.Total) / NULLIF(SUM(c.Cantidad), 0), 2), 0) AS Precio, 0 AS Total",
            "    FROM costos c",
            "    WHERE EXISTS (SELECT 1 FROM project p INNER JOIN project_tarea t ON t.IdProject = p.Id",
            "                  WHERE p.IdEmpresa = c.IdEmpresa AND p.Numero = c.IdProject",
            "                    AND p.Estatus = 'ACTIVO' AND t.Idex = c.IDEX)",
            "      AND NOT EXISTS (SELECT 1 FROM guardados g",
            "                      WHERE g.IdEmpresa = c.IdEmpresa AND g.IdProveedor = c.IdProveedor AND g.Moneda = c.Moneda",
            "                        AND g.IdProject <=> c.IdProject AND g.IDCC <=> c.IDCC AND g.IDEX <=> c.IDEX",
            "                        AND g.NoCuenta <=> c.NoCuenta AND g.IdArea <=> c.IdArea)",
            "    GROUP BY c.IdEmpresa, c.IdProveedor, c.IdProject, c.IDCC, c.IDEX, c.NoCuenta, c.Moneda, c.IdArea, c.Descripcion",
            "), renglones AS (",
            "    SELECT * FROM guardados UNION ALL SELECT * FROM disponibles",
            ")",
            "SELECT r.IdDetalle, r.IdProject, r.IDCC, r.IDEX, r.NoCuenta, r.IdArea, r.Descripcion,",
            "       r.Cantidad, r.Precio, r.Total, s.ImportePendiente, s.UnidadesPendientes,",
            "       (SELECT MAX(t.Descripcion) FROM project p INNER JOIN project_tarea t ON t.IdProject = p.Id",
            "         WHERE p.IdEmpresa = r.IdEmpresa AND p.Numero = r.IdProject AND t.Idex = r.IDEX) AS DescripcionTarea,",
            // El saldo es del rubro y se repite en cada área; el conteo permite avisar que es compartido.
            "       COUNT(*) OVER (PARTITION BY r.IdEmpresa, r.IdProveedor, r.IdProject, r.IDCC, r.IDEX, r.NoCuenta, r.Moneda)",
            "           AS RenglonesRubro,",
            // Dentro del rubro, los renglones guardados van primero.
            "       ROW_NUMBER() OVER (PARTITION BY r.IdEmpresa, r.IdProveedor, r.IdProject, r.IDCC, r.IDEX, r.NoCuenta, r.Moneda",
            "                          ORDER BY r.IdDetalle IS NULL, r.IdArea, r.Descripcion, r.IdDetalle) AS PosicionRubro",
            "FROM renglones r LEFT JOIN saldos s",
            "  ON s.IdEmpresa = r.IdEmpresa AND s.IdProveedor = r.IdProveedor AND s.Moneda = r.Moneda",
            " AND s.IdProject <=> r.IdProject AND s.IDCC <=> r.IDCC AND s.IDEX <=> r.IDEX AND s.NoCuenta <=> r.NoCuenta",
            "WHERE r.IdDetalle IS NOT NULL OR s.ImportePendiente > 0",
            "ORDER BY r.IdProject, r.IDCC, r.IDEX, r.NoCuenta, r.Moneda, PosicionRubro");

    private OrdenCompraParcial() {
    }

    static List<Renglon> cargar(Connection connection, String empresa, String proveedor,
                                String moneda, String orden) throws SQLException {
        List<Renglon> renglones = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(CONSULTA)) {
            statement.setString(1, empresa);
            statement.setString(2, proveedor);
            statement.setString(3, moneda);
            statement.setString(4, empresa);
            statement.setString(5, proveedor);
            statement.setString(6, moneda);
            statement.setString(7, orden.isEmpty() ? null : orden);
            statement.setString(8, empresa);
            statement.setString(9, proveedor);
            statement.setString(10, TipoOrdenCompra.COMPRA_PARCIAL.getId());
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    renglones.add(new Renglon(rs));
                }
            }
        }
        return renglones;
    }

    static final class Renglon {
        final String idDetalle;
        final String proyecto;
        final String centro;
        final String idex;
        final String cuenta;
        final String area;
        final String descripcion;
        final String descripcionTarea;
        final BigDecimal cantidad;
        final BigDecimal precio;
        final BigDecimal total;
        final BigDecimal unidadesPendientes;
        final BigDecimal importePendiente;
        /** Renglones (áreas) que comparten el mismo saldo de rubro. */
        final int renglonesRubro;

        private Renglon(ResultSet rs) throws SQLException {
            idDetalle = rs.getString("IdDetalle");
            proyecto = rs.getString("IdProject");
            centro = rs.getString("IDCC");
            idex = rs.getString("IDEX");
            cuenta = rs.getString("NoCuenta");
            area = rs.getString("IdArea");
            descripcion = rs.getString("Descripcion");
            descripcionTarea = rs.getString("DescripcionTarea");
            cantidad = rs.getBigDecimal("Cantidad");
            precio = rs.getBigDecimal("Precio");
            total = rs.getBigDecimal("Total");
            unidadesPendientes = rs.getBigDecimal("UnidadesPendientes");
            importePendiente = rs.getBigDecimal("ImportePendiente");
            renglonesRubro = rs.getInt("RenglonesRubro");
        }
    }
}
