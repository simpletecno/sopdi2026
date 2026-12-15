package com.simpletecno.sopdi.extras.infile;

import com.sun.net.httpserver.HttpServer;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

public class CertificacionFelTest {

    private static final String JSON_OK_UUID = "3f2b8c1e-5d4a-4e7b-9a60-1c2d3e4f5a6b";
    private static final String RECHAZO = "{\"resultado\":false,\"origen\":\"Certificador\",\"descripcion\":\"Error\","
            + "\"cantidad_errores\":1,\"descripcion_errores\":[\"NIT invalido\"],\"uuid\":\"\"}";

    private HttpServer server;
    private final AtomicInteger peticiones = new AtomicInteger();
    private volatile int codigo = 200;
    private volatile byte[] cuerpo = new byte[0];
    private volatile boolean sinResponder = false;
    private Connection cnx;

    @Before
    public void arrancar() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        server.createContext("/", ex -> {
            peticiones.incrementAndGet();
            try (InputStream in = ex.getRequestBody()) {
                in.transferTo(new ByteArrayOutputStream());
            }
            if (sinResponder) {
                try {
                    Thread.sleep(800);
                } catch (InterruptedException ignored) {
                }
                ex.close();
                return;
            }
            ex.sendResponseHeaders(codigo, cuerpo.length == 0 ? -1 : cuerpo.length);
            if (cuerpo.length > 0) {
                ex.getResponseBody().write(cuerpo);
            }
            ex.close();
        });
        server.start();

        cnx = DriverManager.getConnection("jdbc:h2:mem:certfel" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        try (Statement st = cnx.createStatement()) {
            st.execute("CREATE TABLE certificado_fel_infile("
                    + "Id INT AUTO_INCREMENT PRIMARY KEY,"
                    + "FechaCertificacion DATETIME NULL,"
                    + "Origen VARCHAR(64),Descripcion VARCHAR(255),Saldo VARCHAR(50),Creditos VARCHAR(100),"
                    + "AlertasInfile TINYINT,AlertasSat TINYINT,InformacionAdicional TEXT,"
                    + "UUID CHAR(36) NULL,Serie VARCHAR(50),Numero BIGINT,JsonResponse TEXT,"
                    + "FechaCreacion TIMESTAMP DEFAULT CURRENT_TIMESTAMP,CodigoPartida VARCHAR(15),IdEmpresa INT,"
                    + "Estado VARCHAR(24),FechaEmision DATETIME NULL,Pantalla VARCHAR(40),TipoDocumento VARCHAR(10),"
                    + "NitReceptor VARCHAR(20),Monto DECIMAL(14,2),UuidReferencia CHAR(36),IdUsuario INT,"
                    + "HttpStatus INT,XmlEnviado TEXT,Error TEXT,Actualizado DATETIME DEFAULT CURRENT_TIMESTAMP,"
                    + "ContabilizadoEn DATETIME NULL,ResueltoPor INT,MotivoResolucion VARCHAR(500))");
        }
    }

    @After
    public void detener() throws Exception {
        server.stop(0);
        cnx.close();
    }

    private InfileClient cliente() {
        Emisor emisor = new Emisor();
        emisor.setNit("1234567");
        emisor.setNombre("Emisor de prueba");
        emisor.setCorreo("emisor@example.com");
        emisor.setAfiliacionIVA("GEN");
        emisor.setNombreComercial("Comercial de prueba");
        emisor.setTipoPersoneria("1");
        emisor.setUsuarioApi("usuario-api");
        emisor.setLlaveApi("llave-api");
        emisor.setUsuarioFirma("usuario-firma");
        emisor.setLlaveFirma("llave-firma");
        emisor.setDireccion(new Direccion("Ciudad", "01001", "Guatemala", "Guatemala", "GT"));
        return new InfileClient(emisor, "http://127.0.0.1:" + server.getAddress().getPort() + "/fel");
    }

    private InfileClient cliente(String url) {
        Emisor emisor = new Emisor();
        emisor.setNit("1234567");
        emisor.setUsuarioApi("usuario-api");
        emisor.setLlaveApi("llave-api");
        emisor.setUsuarioFirma("usuario-firma");
        emisor.setLlaveFirma("llave-firma");
        emisor.setDireccion(new Direccion("Ciudad", "01001", "Guatemala", "Guatemala", "GT"));
        return new InfileClient(emisor, url);
    }

    private static String fixture() throws IOException {
        return new String(Files.readAllBytes(Paths.get("src/test/resources/infile/fact-certificada.json")), StandardCharsets.UTF_8);
    }

    private void responde(int cod, String texto) {
        codigo = cod;
        cuerpo = texto.getBytes(StandardCharsets.UTF_8);
    }

    private static IntentoFel intento(String identificador) {
        return new IntentoFel("1", "FACTURA_VENTA", "FACT", identificador, "CF", new BigDecimal("112.00"), null, 7, "INGRESADO");
    }

    /** Lo que haria una pantalla: su llamada generar*. */
    private static boolean factura(InfileClient c) {
        Producto p = new Producto("Servicio", 112.0, 1, "", "S");
        p.agregarFrase(1, 1);
        List<Producto> productos = new ArrayList<>();
        productos.add(p);
        Receptor r = new Receptor("CF", "Consumidor Final", "", new Direccion("Ciudad", "01001", "Guatemala", "Guatemala", "GT"));
        return c.generarDocumentoBase(r, "id-1", productos, "FACT", "", new Date(), "GTQ", 1.0);
    }

    private String estadoFila(long id) throws Exception {
        try (Statement st = cnx.createStatement();
             ResultSet rs = st.executeQuery("SELECT Estado FROM certificado_fel_infile WHERE Id=" + id)) {
            assertTrue(rs.next());
            return rs.getString(1);
        }
    }

    private long contarFilas() throws Exception {
        try (Statement st = cnx.createStatement(); ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM certificado_fel_infile")) {
            rs.next();
            return rs.getLong(1);
        }
    }

    @Test
    public void certificadaDejaFilaIngresado() throws Exception {
        responde(200, fixture());
        CertificacionFel.Resultado r = CertificacionFel.certificar(cnx, intento("P0001"), cliente(), CertificacionFelTest::factura);
        assertEquals(CertificacionFel.Estado.CERTIFICADA, r.estado);
        assertTrue(r.registrado);
        assertEquals(JSON_OK_UUID, r.uuid);
        assertTrue(r.idRegistro > 0);
        assertNull(r.identificadorBloqueante);
        assertEquals("INGRESADO", estadoFila(r.idRegistro));
        try (Statement st = cnx.createStatement();
             ResultSet rs = st.executeQuery("SELECT UUID, Serie, Numero FROM certificado_fel_infile WHERE Id=" + r.idRegistro)) {
            assertTrue(rs.next());
            assertEquals(JSON_OK_UUID, rs.getString(1));
            assertEquals("ABC123", rs.getString(2));
            assertEquals(482L, rs.getLong(3));
        }
        assertEquals(1, peticiones.get());
    }

    @Test
    public void rechazadaDejaFilaRechazada() throws Exception {
        responde(200, RECHAZO);
        CertificacionFel.Resultado r = CertificacionFel.certificar(cnx, intento("P0001"), cliente(), CertificacionFelTest::factura);
        assertEquals(CertificacionFel.Estado.RECHAZADA, r.estado);
        assertTrue(r.registrado);
        assertNull(r.uuid);
        assertEquals("RECHAZADA", estadoFila(r.idRegistro));
    }

    @Test
    public void timeoutQuedaIndeterminadaYBloqueaElSiguiente() throws Exception {
        sinResponder = true;
        InfileClient c = cliente();
        c.readTimeoutMs = 200;
        CertificacionFel.Resultado r1 = CertificacionFel.certificar(cnx, intento("P0001"), c, CertificacionFelTest::factura);
        assertEquals(CertificacionFel.Estado.INDETERMINADA, r1.estado);
        assertTrue(r1.registrado);
        assertNull(r1.uuid);
        assertEquals("INDETERMINADA", estadoFila(r1.idRegistro));

        CertificacionFel.Resultado r2 = CertificacionFel.certificar(cnx, intento("P0002"), cliente(), CertificacionFelTest::factura);
        assertEquals(CertificacionFel.Estado.BLOQUEADA, r2.estado);
        assertEquals(0L, r2.idRegistro);
        assertEquals("P0001", r2.identificadorBloqueante);
        assertEquals(1, peticiones.get());
        assertEquals(1, contarFilas());
    }

    @Test
    public void respuestaExitosaIncompletaQuedaIndeterminada() throws Exception {
        responde(200, "{\"resultado\":true}");
        CertificacionFel.Resultado r = CertificacionFel.certificar(cnx, intento("P0001"), cliente(), CertificacionFelTest::factura);
        assertEquals(CertificacionFel.Estado.INDETERMINADA, r.estado);
        assertNull(r.uuid);
        assertEquals("INDETERMINADA", estadoFila(r.idRegistro));
    }

    @Test
    public void envioEnCursoBloqueaSegundoEnvio() throws Exception {
        try (Statement st = cnx.createStatement()) {
            st.execute("INSERT INTO certificado_fel_infile (Estado, CodigoPartida, IdEmpresa, Pantalla, TipoDocumento,"
                    + " NitReceptor, Monto, UuidReferencia, IdUsuario)"
                    + " VALUES ('ENVIANDO', 'P0001', 1, 'FACTURA_VENTA', 'FACT', 'CF', 112.00, NULL, 7)");
        }
        responde(200, fixture());
        CertificacionFel.Resultado r = CertificacionFel.certificar(cnx, intento("P0002"), cliente(), CertificacionFelTest::factura);
        assertEquals(CertificacionFel.Estado.BLOQUEADA, r.estado);
        assertEquals("P0001", r.identificadorBloqueante);
        assertEquals(0L, r.idRegistro);
        assertEquals(0, peticiones.get());
        assertEquals(1, contarFilas());
    }

    @Test
    public void fallaAlGuardarResultadoConservaUuid() throws Exception {
        try (Statement st = cnx.createStatement()) {
            st.execute("ALTER TABLE certificado_fel_infile ADD CONSTRAINT sin_ingresado CHECK (Estado <> 'INGRESADO')");
        }
        responde(200, fixture());
        CertificacionFel.Resultado r = CertificacionFel.certificar(cnx, intento("P0001"), cliente(), CertificacionFelTest::factura);
        assertEquals(CertificacionFel.Estado.CERTIFICADA, r.estado);
        assertFalse(r.registrado);
        assertEquals(JSON_OK_UUID, r.uuid);
        assertTrue(r.idRegistro > 0);
        assertEquals("ENVIANDO", estadoFila(r.idRegistro));
    }

    @Test
    public void clienteReutilizadoSeRechazaSinEnviar() throws Exception {
        responde(200, fixture());
        InfileClient c = cliente();
        CertificacionFel.Resultado r = CertificacionFel.certificar(cnx, intento("P0001"), c, CertificacionFelTest::factura);
        assertEquals(CertificacionFel.Estado.CERTIFICADA, r.estado);
        assertEquals(1, peticiones.get());
        // Otro documento (otro monto) con el mismo cliente; el tipo no soportado no reiniciaria su estado.
        IntentoFel otro = new IntentoFel("1", "FACTURA_VENTA", "FACT", "P0002", "CF", new BigDecimal("50.00"), null, 7, "INGRESADO");
        try {
            CertificacionFel.certificar(cnx, otro, c, cl -> cl.generarDocumentoBase(null, "id-2", null, "NCRE", "", new Date(), "GTQ", 1.0));
            fail("Debio lanzar IllegalStateException");
        } catch (IllegalStateException ex) {
            assertEquals("El InfileClient ya fue usado; cree uno nuevo por cada certificación", ex.getMessage());
        }
        assertEquals(1, peticiones.get());
        assertEquals(1, contarFilas());
    }

    @Test
    public void tipoNoSoportadoConClienteNuevoQuedaNoEnviada() throws Exception {
        responde(200, fixture());
        CertificacionFel.Resultado r = CertificacionFel.certificar(cnx, intento("P0001"), cliente(),
                cl -> cl.generarDocumentoBase(null, "id-1", null, "NCRE", "", new Date(), "GTQ", 1.0));
        assertEquals(CertificacionFel.Estado.NO_ENVIADA, r.estado);
        assertTrue(r.registrado);
        assertNull(r.uuid);
        assertEquals(0, peticiones.get());
        assertEquals("NO_ENVIADA", estadoFila(r.idRegistro));
    }

    @Test
    public void conexionSinAutocommitNoEnvia() throws Exception {
        responde(200, fixture());
        cnx.setAutoCommit(false);
        try {
            CertificacionFel.certificar(cnx, intento("P0001"), cliente(), CertificacionFelTest::factura);
            fail("Debio lanzar IllegalStateException");
        } catch (IllegalStateException ex) {
            assertEquals("La conexión tiene una transacción abierta; no se envía a Infile", ex.getMessage());
        }
        assertEquals(0, peticiones.get());
        cnx.setAutoCommit(true);
        assertEquals(0, contarFilas());
    }

    @Test
    public void conexionRechazadaQuedaNoEnviadaYNoBloquea() throws Exception {
        CertificacionFel.Resultado r1 = CertificacionFel.certificar(cnx, intento("P0001"),
                cliente(InfileClientTest.urlSinServidor()), CertificacionFelTest::factura);
        assertEquals(CertificacionFel.Estado.NO_ENVIADA, r1.estado);
        assertTrue(r1.registrado);
        assertEquals("NO_ENVIADA", estadoFila(r1.idRegistro));

        responde(200, fixture());
        CertificacionFel.Resultado r2 = CertificacionFel.certificar(cnx, intento("P0002"), cliente(), CertificacionFelTest::factura);
        assertEquals(CertificacionFel.Estado.CERTIFICADA, r2.estado);
        assertEquals(1, peticiones.get());
    }
}
