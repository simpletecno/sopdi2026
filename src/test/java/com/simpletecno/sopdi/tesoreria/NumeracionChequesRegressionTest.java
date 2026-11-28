package com.simpletecno.sopdi.tesoreria;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Regresiones aisladas, sin conexiones de la aplicacion ni datos de produccion.
 * Ejecutar main con las clases del proyecto y H2 2.2.224 en el classpath.
 * El adaptador solo traduce UNSIGNED y la consulta de motores de MySQL a H2.
 */
public final class NumeracionChequesRegressionTest {
    private static final AtomicInteger IDS = new AtomicInteger();
    private static int aprobadas;
    private interface Caso { void ejecutar() throws Exception; }

    @org.junit.Test
    public void regresiones() throws Exception {
        main(new String[0]);
    }

    public static void main(String[] args) throws Exception {
        Class.forName("org.h2.Driver");
        caso("fecha elegida y cambio de dia en Guatemala", () -> {
            igual("2026-10-29", NumeracionChequesService.fechaContable(
                    java.util.Date.from(Instant.parse("2026-10-30T03:00:00Z"))).toString());
            igual("2027-01-01", NumeracionChequesService.fechaContable(java.sql.Date.valueOf("2027-01-01")).toString());
            falla(IllegalArgumentException.class, () -> NumeracionChequesService.fechaContable(null));
        });
        caso("tipo de partida sin asumir longitud de empresa", () -> {
            igual(3, NumeracionChequesService.tipoPartida("1", "1202610013001"));
            igual(1, NumeracionChequesService.tipoPartida("1234", "1234202610011001"));
            falla(IllegalArgumentException.class, () -> NumeracionChequesService.tipoPartida("2", "1202610013001"));
        });
        caso("agrupacion estable y documentos que comparten cheque", () -> {
            try (Fixture f = new Fixture()) {
                Map<String, Long> a = NumeracionChequesService.cargar(f.cnx, "1", "8", false)
                        .asignar(Arrays.asList("PP|B", "PP|A", "PP|B"));
                Map<String, Long> b = NumeracionChequesService.cargar(f.cnx, "1", "8", false)
                        .asignar(Arrays.asList("PP|A", "PP|B"));
                igual(a, b);
                igual(2, a.size());
                igual(101L, a.get("PP|A"));
                igual(102L, a.get("PP|B"));
                igual(100L, f.ultimo());
            }
        });
        caso("deseleccionar fila intermedia y grupos separados por pestana", () -> {
            try (Fixture f = new Fixture()) {
                Map<String, Long> antes = NumeracionChequesService.cargar(f.cnx, "1", "8", false)
                        .asignar(Arrays.asList("PP|A", "OC|A", "LIQ|A"));
                Map<String, Long> despues = NumeracionChequesService.cargar(f.cnx, "1", "8", false)
                        .asignar(Arrays.asList("PP|A", "LIQ|A"));
                igual(3, new HashSet<>(antes.values()).size());
                igual(2, new HashSet<>(despues.values()).size());
                igual(new HashSet<>(Arrays.asList(101L, 102L)), new HashSet<>(despues.values()));
                igual(100L, f.ultimo());
            }
        });
        caso("numero anulado consumido aunque el control este atrasado", () -> {
            try (Fixture f = new Fixture()) {
                f.cheque("anulado", 104, "ANULADO");
                Map<String, Long> numeros = NumeracionChequesService.cargar(f.cnx, "1", "8", false)
                        .asignar(Arrays.asList("A"));
                igual(105L, numeros.get("A"));
            }
        });
        caso("aislamiento por cuenta y empresa", () -> {
            try (Fixture f = new Fixture()) {
                f.sql("INSERT INTO contabilidad_partida (IdEmpresa,IdNomenclatura,TipoDocumento,NumeroDocumento,CodigoPartida)"
                        + " VALUES ('2','100','CHEQUE','900','otra-empresa'),('1','200','CHEQUE','800','otro-banco')");
                igual(101L, NumeracionChequesService.cargar(f.cnx, "1", "8", false)
                        .asignar(Arrays.asList("A")).get("A"));
            }
        });
        caso("fin de chequera y siguiente rango", () -> {
            try (Fixture f = new Fixture()) {
                f.sql("UPDATE contabilidad_cuentas_bancos_chequera SET UltimoUtilizado=998");
                f.sql("INSERT INTO contabilidad_cuentas_bancos_chequera VALUES (2,'1','8',2000,2002,1999)");
                Map<String, Long> n = NumeracionChequesService.cargar(f.cnx, "1", "8", false)
                        .asignar(Arrays.asList("A", "B"));
                igual(999L, n.get("A")); igual(2000L, n.get("B"));
                falla(SQLException.class, () -> NumeracionChequesService.cargar(f.cnx, "1", "8", false)
                        .asignar(Arrays.asList("A", "B", "C", "D", "E")));
                igual(998L, f.ultimo());
            }
        });
        caso("no consumir numero sin partida y rollback de contador", () -> {
            try (Fixture f = new Fixture()) {
                falla(SQLException.class, () -> NumeracionChequesService.transaccion(f.cnx, () -> {
                    NumeracionChequesService.Lote lote = NumeracionChequesService.cargar(f.cnx, "1", "8", true);
                    lote.asignar(Arrays.asList("A")); lote.guardar(f.cnx); return null;
                }));
                igual(100L, f.ultimo()); verdadero(f.cnx.getAutoCommit());
            }
        });
        caso("guardar maximo una vez aunque las filas esten en orden inverso", () -> {
            try (Fixture f = new Fixture()) {
                NumeracionChequesService.transaccion(f.cnx, () -> {
                    NumeracionChequesService.Lote lote = NumeracionChequesService.cargar(f.cnx, "1", "8", true);
                    Map<String, Long> n = lote.asignar(Arrays.asList("C", "A", "B"));
                    f.cheque("C", n.get("C"), "PAGADO"); f.cheque("A", n.get("A"), "PAGADO");
                    f.cheque("B", n.get("B"), "PAGADO");
                    // Varias lineas del mismo cheque pertenecen a una sola partida.
                    f.cheque("B", n.get("B"), "PAGADO");
                    lote.guardar(f.cnx); return null;
                });
                igual(103L, f.ultimo());
            }
        });
        caso("rechazar dos partidas con el mismo numero", () -> {
            try (Fixture f = new Fixture()) {
                falla(SQLException.class, () -> NumeracionChequesService.transaccion(f.cnx, () -> {
                    NumeracionChequesService.Lote lote = NumeracionChequesService.cargar(f.cnx, "1", "8", true);
                    long n = lote.asignar(Arrays.asList("A")).get("A");
                    f.cheque("A", n, "PAGADO"); f.cheque("B", n, "ANULADO");
                    lote.guardar(f.cnx); return null;
                }));
                igual(0L, f.escalar("SELECT COUNT(*) FROM contabilidad_partida"));
                igual(100L, f.ultimo());
            }
        });
        caso("dos sesiones no confirman la misma propuesta", () -> {
            try (Fixture f = new Fixture()) {
                Map<String, Long> propuesta = new LinkedHashMap<>(NumeracionChequesService.cargar(
                        f.cnx, "1", "8", false).asignar(Arrays.asList("A")));
                ExecutorService pool = Executors.newFixedThreadPool(2);
                CountDownLatch inicio = new CountDownLatch(1);
                List<Future<Boolean>> resultados = new ArrayList<>();
                try {
                    for (int i = 0; i < 2; i++) {
                        final int sesion = i;
                        resultados.add(pool.submit(() -> {
                            try (Connection cnx = adaptar(DriverManager.getConnection(f.url), false, "InnoDB")) {
                                inicio.await();
                                try {
                                    return NumeracionChequesService.transaccion(cnx, () -> {
                                        NumeracionChequesService.Lote lote = NumeracionChequesService.cargar(cnx, "1", "8", true);
                                        lote.asignar(Arrays.asList("A")); lote.validarPropuesta(propuesta);
                                        try (Statement st = cnx.createStatement()) {
                                            st.executeUpdate("INSERT INTO contabilidad_partida"
                                                    + " (IdEmpresa,IdNomenclatura,TipoDocumento,NumeroDocumento,CodigoPartida)"
                                                    + " VALUES ('1','100','CHEQUE','101','sesion" + sesion + "')");
                                        }
                                        lote.guardar(cnx); return true;
                                    });
                                } catch (NumeracionChequesService.NumeracionDesactualizadaException esperada) { return false; }
                            }
                        }));
                    }
                    inicio.countDown();
                    int confirmadas = 0;
                    for (Future<Boolean> r : resultados) if (r.get(10, TimeUnit.SECONDS)) confirmadas++;
                    igual(1, confirmadas); igual(101L, f.ultimo());
                    igual(1L, f.escalar("SELECT COUNT(*) FROM contabilidad_partida"));
                } finally { pool.shutdownNow(); }
            }
        });
        caso("folios por fecha elegida, consecutivos y sincronizados con historial", () -> {
            try (Fixture f = new Fixture()) {
                f.sql("INSERT INTO contabilidad_partida (IdEmpresa,CodigoPartida) VALUES ('1','1202610013007')");
                igual("1202610013008", NumeracionChequesService.nuevaPartida(f.cnx, "1", java.sql.Date.valueOf("2026-10-01"), 3));
                igual("1202610013009", NumeracionChequesService.nuevaPartida(f.cnx, "1", java.sql.Date.valueOf("2026-10-01"), 3));
                igual("1202701013001", NumeracionChequesService.nuevaPartida(f.cnx, "1", java.sql.Date.valueOf("2027-01-01"), 3));
            }
        });
        caso("limite de folio sin reinicio ni reutilizacion", () -> {
            try (Fixture f = new Fixture()) {
                f.sql("INSERT INTO folio_codigo_partida VALUES ('1','20261001',3,999)");
                falla(IllegalStateException.class, () -> NumeracionChequesService.nuevaPartida(
                        f.cnx, "1", java.sql.Date.valueOf("2026-10-01"), 3));
                verdadero(f.escalar("SELECT Valor FROM folio_codigo_partida") >= 999);
            }
        });
        caso("reemision conserva original anulado y usa nueva fecha y numero", () -> {
            try (Fixture f = new Fixture()) {
                f.original();
                ReemisionChequeService.Resultado r = ReemisionChequeService.trasladar(f.cnx, "1", "100",
                        "1202610013001", java.sql.Date.valueOf("2026-11-05"), "9");
                igual("1202611053001", r.codigoPartida); igual(102L, r.numeroCheque);
                igual(2L, f.escalar("SELECT COUNT(*) FROM contabilidad_partida WHERE CodigoPartida='1202610013001' AND Estatus='ANULADO'"));
                igual(2L, f.escalar("SELECT COUNT(*) FROM contabilidad_partida WHERE CodigoPartida='" + r.codigoPartida
                        + "' AND Fecha=DATE '2026-11-05' AND NumeroDocumento='102'"));
                igual(102L, f.ultimo());
                falla(SQLException.class, () -> ReemisionChequeService.trasladar(f.cnx, "1", "100",
                        "1202610013001", java.sql.Date.valueOf("2026-11-06"), "9"));
            }
        });
        caso("fallo despues de clonar revierte original, reemplazo y chequera", () -> {
            try (Fixture f = new Fixture()) {
                f.original();
                Connection fallaAlAnular = adaptar(DriverManager.getConnection(f.url), true, "InnoDB");
                try {
                    falla(SQLException.class, () -> ReemisionChequeService.trasladar(fallaAlAnular, "1", "100",
                            "1202610013001", java.sql.Date.valueOf("2026-11-05"), "9"));
                    igual(2L, f.escalar("SELECT COUNT(*) FROM contabilidad_partida"));
                    igual(0L, f.escalar("SELECT COUNT(*) FROM contabilidad_partida WHERE Estatus='ANULADO'"));
                    igual(100L, f.ultimo()); verdadero(fallaAlAnular.getAutoCommit());
                } finally { fallaAlAnular.close(); }
            }
        });
        caso("motores no transaccionales fallan antes de escribir", () -> {
            try (Fixture f = new Fixture();
                    Connection cnx = adaptar(DriverManager.getConnection(f.url), false, "MyISAM")) {
                falla(SQLException.class, () -> NumeracionChequesService.validarTransacciones(cnx, "contabilidad_partida"));
                igual(0L, f.escalar("SELECT COUNT(*) FROM contabilidad_partida"));
            }
        });
        caso("rangos superpuestos no pueden emitir cheques", () -> {
            try (Fixture f = new Fixture()) {
                f.sql("INSERT INTO contabilidad_cuentas_bancos_chequera VALUES (2,'1','8',900,1200,899)");
                falla(SQLException.class, () -> NumeracionChequesService.cargar(f.cnx, "1", "8", false));
            }
        });
        caso("cuadre obligatorio, incluyendo partidas vacias y errores SQL", () -> {
            try (Fixture f = new Fixture()) {
                falla(SQLException.class, () -> NumeracionChequesService.validarCuadre(f.cnx, "1", "vacia"));
                f.original();
                NumeracionChequesService.validarCuadre(f.cnx, "1", "1202610013001");
                f.sql("UPDATE contabilidad_partida SET Debe=Debe+2 WHERE IdNomenclatura='200'");
                falla(SQLException.class, () -> NumeracionChequesService.validarCuadre(f.cnx, "1", "1202610013001"));
                f.sql("DROP TABLE contabilidad_partida");
                falla(SQLException.class, () -> NumeracionChequesService.validarCuadre(f.cnx, "1", "1202610013001"));
            }
        });
        caso("traslado conserva cuentas corrientes y referencias a documentos", () -> {
            try (Fixture f = new Fixture()) {
                f.original();
                f.sql("UPDATE contabilidad_partida SET CodigoCC='1202610013001',TipoDOCA='FACTURA',NoDOCA='F123'"
                        + " WHERE IdNomenclatura='200'");
                f.sql("UPDATE contabilidad_partida SET TipoDOCA='CHEQUE',NoDOCA='101' WHERE IdNomenclatura='100'");
                ReemisionChequeService.Resultado r = ReemisionChequeService.trasladar(f.cnx, "1", "100",
                        "1202610013001", java.sql.Date.valueOf("2026-11-05"), "9");
                igual(1L, f.escalar("SELECT COUNT(*) FROM contabilidad_partida WHERE CodigoPartida='" + r.codigoPartida
                        + "' AND IdNomenclatura='200' AND CodigoCC='1202610013001' AND NoDOCA='F123'"));
                igual(1L, f.escalar("SELECT COUNT(*) FROM contabilidad_partida WHERE CodigoPartida='" + r.codigoPartida
                        + "' AND IdNomenclatura='100' AND CodigoCC='" + r.codigoPartida + "' AND NoDOCA='102'"));
            }
        });
        System.out.println("OK: " + aprobadas + " regresiones aisladas.");
    }

    private static void caso(String nombre, Caso caso) throws Exception {
        caso.ejecutar(); aprobadas++; System.out.println("PASS " + nombre);
    }
    private static void igual(Object esperado, Object actual) {
        if (!Objects.equals(esperado, actual)) throw new AssertionError("Esperado " + esperado + ", actual " + actual);
    }
    private static void verdadero(boolean valor) { if (!valor) throw new AssertionError("Se esperaba true"); }
    private static void falla(Class<? extends Throwable> tipo, Caso caso) throws Exception {
        try { caso.ejecutar(); } catch (Throwable ex) {
            if (tipo.isInstance(ex)) return;
            throw new AssertionError("Se esperaba " + tipo.getName(), ex);
        }
        throw new AssertionError("Se esperaba " + tipo.getName());
    }

    private static Connection adaptar(Connection real, boolean falloAnular, String motor) {
        return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(),
                new Class<?>[]{Connection.class}, (proxy, metodo, argumentos) -> {
                    if ("prepareStatement".equals(metodo.getName())) {
                        String sql = (String) argumentos[0];
                        if (falloAnular && sql.startsWith("UPDATE contabilidad_partida SET Estatus='ANULADO'")) {
                            throw new SQLException("Fallo de prueba despues del INSERT");
                        }
                        sql = sql.replace(" AS UNSIGNED", " AS BIGINT");
                        if (sql.contains("information_schema.TABLES")) sql = "SELECT '" + motor + "' WHERE ? IS NOT NULL";
                        argumentos = argumentos.clone(); argumentos[0] = sql;
                    }
                    try { return metodo.invoke(real, argumentos); }
                    catch (InvocationTargetException ex) { throw ex.getCause(); }
                });
    }

    private static final class Fixture implements AutoCloseable {
        final String url = "jdbc:h2:mem:cheques_" + IDS.incrementAndGet() + ";MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=5000";
        final Connection cnx;

        Fixture() throws Exception {
            cnx = adaptar(DriverManager.getConnection(url), false, "InnoDB");
            sql("CREATE TABLE contabilidad_cuentas_bancos (IdCuentaBanco VARCHAR(20),IdEmpresa VARCHAR(20),IdNomenclatura VARCHAR(20))");
            sql("CREATE TABLE contabilidad_cuentas_bancos_chequera (IdChequera BIGINT PRIMARY KEY,IdEmpresa VARCHAR(20),"
                    + "IdCuentaBanco VARCHAR(20),Del BIGINT,Al BIGINT,UltimoUtilizado BIGINT)");
            sql("CREATE TABLE folio_codigo_partida (IdEmpresa VARCHAR(20),Fecha CHAR(8),Tipo INT,Valor INT,PRIMARY KEY(IdEmpresa,Fecha,Tipo))");
            String campos = "IdEmpresa,Estatus,CodigoPartida,CodigoCC,Descripcion,IdProveedor,NITProveedor,NombreProveedor,NombreCheque,"
                    + "NumeroDocumento,SerieDocumento,TipoDocumento,IdNomenclatura,MonedaDocumento,IdLiquidacion,IdLiquidador,"
                    + "TipoEnganche,TipoVenta,TipoDOCA,NoDOCA,Referencia,CreadoUsuario,PagadoIva,IdOrdenCompra,IdConciliacion,"
                    + "IdCentroCosto,CodigoCentroCosto,IdProducto,EsCuota,CreadoPor";
            StringBuilder ddl = new StringBuilder("CREATE TABLE contabilidad_partida (");
            for (String campo : campos.split(",")) ddl.append(campo).append(" VARCHAR(200),");
            ddl.append("Fecha DATE,CreadoFechaYHora TIMESTAMP,FechaYHoraCreado TIMESTAMP,Año INT,");
            for (String campo : "MontoDocumento,Debe,Haber,TipoCambio,DebeQuetzales,HaberQuetzales,Saldo,MontoAutorizadoPagar,MontoAplicarAnticipo,SueldoOrdinario".split(",")) {
                ddl.append(campo).append(" DECIMAL(18,2) DEFAULT 0,");
            }
            sql(ddl.substring(0, ddl.length() - 1) + ")");
            sql("INSERT INTO contabilidad_cuentas_bancos VALUES ('8','1','100')");
            sql("INSERT INTO contabilidad_cuentas_bancos_chequera VALUES (1,'1','8',101,999,100)");
        }
        void cheque(String codigo, long numero, String estatus) throws SQLException {
            try (PreparedStatement ps = cnx.prepareStatement("INSERT INTO contabilidad_partida"
                    + " (IdEmpresa,IdNomenclatura,TipoDocumento,NumeroDocumento,CodigoPartida,Estatus) VALUES ('1','100','CHEQUE',?,?,?)")) {
                ps.setString(1, String.valueOf(numero)); ps.setString(2, codigo); ps.setString(3, estatus); ps.executeUpdate();
            }
        }
        void original() throws SQLException {
            sql("INSERT INTO contabilidad_partida (IdEmpresa,IdNomenclatura,TipoDocumento,NumeroDocumento,CodigoPartida,CodigoCC,"
                    + "Estatus,Fecha,Debe,Haber,DebeQuetzales,HaberQuetzales) VALUES"
                    + " ('1','100','CHEQUE','101','1202610013001','1202610013001','PAGADO',DATE '2026-10-01',0,50,0,50),"
                    + " ('1','200','CHEQUE','101','1202610013001','FACTURA_CC','PAGADO',DATE '2026-10-01',50,0,50,0)");
        }
        void sql(String sql) throws SQLException { try (Statement st = cnx.createStatement()) { st.executeUpdate(sql); } }
        long escalar(String sql) throws SQLException {
            try (Statement st = cnx.createStatement(); ResultSet rs = st.executeQuery(sql)) { rs.next(); return rs.getLong(1); }
        }
        long ultimo() throws SQLException { return escalar("SELECT UltimoUtilizado FROM contabilidad_cuentas_bancos_chequera WHERE IdChequera=1"); }
        public void close() throws SQLException { cnx.close(); }
    }
}
