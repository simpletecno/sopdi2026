package com.simpletecno.sopdi.compras;

import org.junit.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

public class OrdenCompraParcialTest {

    @Test
    public void calculaLosSaldosPorRubroYRecuperaElDetalleGuardado() throws SQLException {
        String base = System.getProperty("sopdi.test.mariadb.base");
        assumeTrue(base != null && !base.isEmpty());
        String esquema = "test_compra_parcial_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection admin = DriverManager.getConnection(base, "root", "");
             Statement administracion = admin.createStatement()) {
            administracion.execute("CREATE DATABASE " + esquema);
            try (Connection connection = DriverManager.getConnection(base + esquema, "root", "");
                 Statement sql = connection.createStatement()) {
                sql.execute("SET SESSION sql_mode = 'ONLY_FULL_GROUP_BY,STRICT_TRANS_TABLES'");
                crearEsquema(sql);
                cargarPresupuesto(sql);

                List<OrdenCompraParcial.Renglon> nueva = OrdenCompraParcial.cargar(connection, "1", "10", "QUETZALES", "");
                OrdenCompraParcial.Renglon parcial = cuenta(nueva, "PARCIAL").get(0);
                decimal("6", parcial.unidadesPendientes);
                decimal("600", parcial.importePendiente);
                decimal("0", parcial.cantidad);
                decimal("100", parcial.precio);
                decimal("0", parcial.total);
                assertNull(parcial.idDetalle);

                OrdenCompraParcial.Renglon sinAplicaciones = cuenta(nueva, "SIN_APLICAR").get(0);
                decimal("5", sinAplicaciones.unidadesPendientes);
                decimal("500", sinAplicaciones.importePendiente);
                assertTrue(cuenta(nueva, "AGOTADO").isEmpty());

                List<OrdenCompraParcial.Renglon> areas = cuenta(nueva, "AREAS");
                assertEquals(2, areas.size());
                assertTrue(areas.get(0).muestraSaldo);
                assertFalse(areas.get(1).muestraSaldo);
                decimal("6", areas.get(0).unidadesPendientes);
                decimal("550", areas.get(0).importePendiente);

                OrdenCompraParcial.Renglon mixta = cuenta(nueva, "MIXTA").get(0);
                decimal("6", mixta.unidadesPendientes);
                decimal("600", mixta.importePendiente);
                OrdenCompraParcial.Renglon sinCantidad = cuenta(nueva, "SIN_CANTIDAD_DIC").get(0);
                assertNull(sinCantidad.unidadesPendientes);
                decimal("200", sinCantidad.importePendiente);
                OrdenCompraParcial.Renglon sinUnidades = cuenta(nueva, "SIN_UNIDADES").get(0);
                assertNull(sinUnidades.unidadesPendientes);
                decimal("175", sinUnidades.importePendiente);

                List<OrdenCompraParcial.Renglon> abierta = OrdenCompraParcial.cargar(connection, "1", "10", "QUETZALES", "42");
                verificarGuardado(abierta);
                List<OrdenCompraParcial.Renglon> areasAlEditar = cuenta(abierta, "AREAS");
                assertEquals(2, areasAlEditar.size());
                assertEquals("4", areasAlEditar.get(0).idDetalle);
                assertTrue(areasAlEditar.get(0).muestraSaldo);
                assertNull(areasAlEditar.get(1).idDetalle);
                assertFalse(areasAlEditar.get(1).muestraSaldo);

                sql.execute("INSERT INTO DocumentosContablesAplicados VALUES (1,10,11,'CC','EX','PARCIAL','QUETZALES',6,600)");
                List<OrdenCompraParcial.Renglon> agotada = OrdenCompraParcial.cargar(connection, "1", "10", "QUETZALES", "42");
                verificarGuardado(agotada);
                decimal("0", cuenta(agotada, "PARCIAL").get(0).importePendiente);
                decimal("0", cuenta(agotada, "AGOTADO").get(0).importePendiente);
                OrdenCompraParcial.Renglon historico = cuenta(agotada, "HISTORICO").get(0);
                assertNull(historico.importePendiente);
                assertNull(historico.unidadesPendientes);
                assertTrue(cuenta(OrdenCompraParcial.cargar(connection, "1", "10", "QUETZALES", ""), "PARCIAL").isEmpty());
            } finally {
                administracion.execute("DROP DATABASE " + esquema);
            }
        }
    }

    private static void verificarGuardado(List<OrdenCompraParcial.Renglon> renglones) {
        List<OrdenCompraParcial.Renglon> detalle = cuenta(renglones, "PARCIAL");
        assertEquals(1, detalle.size());
        OrdenCompraParcial.Renglon guardado = detalle.get(0);
        assertEquals("1", guardado.idDetalle);
        assertEquals("Detalle guardado", guardado.descripcion);
        decimal("2", guardado.cantidad);
        decimal("87.125", guardado.precio);
        decimal("173.14", guardado.total);
        assertNull(cuenta(renglones, "SIN_APLICAR").get(0).idDetalle);
    }

    private static List<OrdenCompraParcial.Renglon> cuenta(List<OrdenCompraParcial.Renglon> renglones, String cuenta) {
        return renglones.stream().filter(renglon -> cuenta.equals(renglon.cuenta)).collect(Collectors.toList());
    }

    private static void decimal(String esperado, BigDecimal actual) {
        assertNotNull("Se esperaba " + esperado, actual);
        assertEquals(new BigDecimal(esperado).stripTrailingZeros(), actual.stripTrailingZeros());
    }

    private static void crearEsquema(Statement sql) throws SQLException {
        String clave = "IdEmpresa INT, IdProveedor INT, IdProject INT, IDCC VARCHAR(20), IDEX VARCHAR(20), "
                + "NoCuenta VARCHAR(20), Moneda VARCHAR(20), ";
        sql.execute("CREATE TABLE DetalleItemsCostos (" + clave
                + "IdArea INT, Descripcion VARCHAR(80), Cantidad DECIMAL(18,4), Unidad VARCHAR(20), Total DECIMAL(18,2), Tipo VARCHAR(10))");
        sql.execute("CREATE TABLE DocumentosContablesAplicados (" + clave + "Unidades DECIMAL(18,4), Total DECIMAL(18,2))");
        sql.execute("CREATE TABLE orden_compra (Id INT, IdEmpresa INT, IdProveedor INT, Moneda VARCHAR(20), IdTipoOrdenCompra INT)");
        sql.execute("CREATE TABLE orden_compra_detalle (Id INT, IdOrdenCompra INT, IdProject INT, IDCC VARCHAR(20), IDEX VARCHAR(20), "
                + "NoCuenta VARCHAR(20), IdArea INT, Descripcion VARCHAR(80), Cantidad DECIMAL(18,4), Precio DECIMAL(18,4), Total DECIMAL(18,2))");
        sql.execute("CREATE TABLE project (Id INT, Numero INT, Estatus VARCHAR(10))");
        sql.execute("CREATE TABLE project_tarea (IdProject INT, Idex VARCHAR(20), Descripcion VARCHAR(100))");
    }

    private static void cargarPresupuesto(Statement sql) throws SQLException {
        sql.execute("INSERT INTO project VALUES (1,11,'ACTIVO'), (2,12,'INACTIVO')");
        sql.execute("INSERT INTO project_tarea VALUES (1,'EX','Tarea'), (1,'EX','Tarea repetida')");
        sql.execute("INSERT INTO DetalleItemsCostos VALUES "
                + "(1,10,11,'CC','EX','PARCIAL','QUETZALES',1,'Presupuesto',8,NULL,800,'INTINI'),"
                + "(1,10,11,'CC','EX','PARCIAL','QUETZALES',1,'Presupuesto',2,' ',200,'DOCA'),"
                + "(1,10,11,'CC','EX','PARCIAL','QUETZALES',1,'Presupuesto',7,'UND',700,'OTRO'),"
                + "(1,10,11,'CC','EX','SIN_APLICAR','QUETZALES',1,'Presupuesto',5,'UND',500,'INTINI'),"
                + "(1,10,11,'CC','EX','AGOTADO','QUETZALES',1,'Presupuesto',2,'UND',200,'INTINI'),"
                + "(1,10,11,'CC','EX','AREAS','QUETZALES',1,'Presupuesto',4,'UND',400,'INTINI'),"
                + "(1,10,11,'CC','EX','AREAS','QUETZALES',2,'Presupuesto',6,'UND',600,'INTINI'),"
                + "(1,10,11,'CC','EX','MIXTA','QUETZALES',1,'Presupuesto',8,'UND',800,'INTINI'),"
                + "(1,10,11,'CC','EX','MIXTA','QUETZALES',2,'Presupuesto',2,'M2',200,'INTINI'),"
                + "(1,10,11,'CC','EX','SIN_CANTIDAD_DIC','QUETZALES',1,'Presupuesto',1,'UND',100,'INTINI'),"
                + "(1,10,11,'CC','EX','SIN_CANTIDAD_DIC','QUETZALES',1,'Presupuesto',NULL,'UND',100,'DOCA'),"
                + "(1,10,11,'CC','EX','SIN_UNIDADES','QUETZALES',1,'Presupuesto',2,'UND',200,'INTINI')");
        sql.execute("INSERT INTO DocumentosContablesAplicados VALUES "
                + "(1,10,11,'CC','EX','PARCIAL','QUETZALES',1,100),(1,10,11,'CC','EX','PARCIAL','QUETZALES',3,300),"
                + "(1,10,12,'CC','EX','PARCIAL','QUETZALES',100,10000),(1,10,11,'CC','EX','PARCIAL','DOLARES',100,10000),"
                + "(2,10,11,'CC','EX','PARCIAL','QUETZALES',100,10000),(1,20,11,'CC','EX','PARCIAL','QUETZALES',100,10000),"
                + "(1,10,11,'OTRO','EX','PARCIAL','QUETZALES',100,10000),(1,10,11,'CC','OTRO','PARCIAL','QUETZALES',100,10000),"
                + "(1,10,11,'CC','EX','OTRO','QUETZALES',100,10000),(1,10,11,'CC','EX','AGOTADO','QUETZALES',2,200),"
                + "(1,10,11,'CC','EX','AREAS','QUETZALES',4,450),(1,10,11,'CC','EX','MIXTA','QUETZALES',4,400),"
                + "(1,10,11,'CC','EX','SIN_UNIDADES','QUETZALES',NULL,25)");
        sql.execute("INSERT INTO orden_compra VALUES (42,1,10,'QUETZALES',2)");
        sql.execute("INSERT INTO orden_compra_detalle VALUES "
                + "(1,42,11,'CC','EX','PARCIAL',1,'Detalle guardado',2,87.125,173.14),"
                + "(2,42,11,'CC','EX','AGOTADO',1,'Agotado guardado',2,100,200),"
                + "(3,42,12,'CC','EX','HISTORICO',1,'Histórico sin presupuesto',3,50,150),"
                + "(4,42,11,'CC','EX','AREAS',2,'Área guardada',1,100,100)");
    }
}
