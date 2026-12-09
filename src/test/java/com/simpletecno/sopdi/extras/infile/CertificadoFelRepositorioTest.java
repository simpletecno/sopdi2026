package com.simpletecno.sopdi.extras.infile;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.Date;
import java.util.UUID;

import static org.junit.Assert.*;

public class CertificadoFelRepositorioTest {

    private static final String JSON_OK_UUID = "3f2b8c1e-5d4a-4e7b-9a60-1c2d3e4f5a6b";
    private Connection cnx;

    @Before
    public void crear() throws Exception {
        cnx = DriverManager.getConnection("jdbc:h2:mem:fel" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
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
    public void cerrar() throws Exception {
        cnx.close();
    }

    private static String fixture() throws Exception {
        return new String(Files.readAllBytes(Paths.get("src/test/resources/infile/fact-certificada.json")), StandardCharsets.UTF_8);
    }

    private static InfileClient cliente(String json, int http, Date emision) throws Exception {
        Emisor e = new Emisor();
        e.setNit("1234567");
        InfileClient c = new InfileClient(e, "http://127.0.0.1:1/fel");
        c.cargarRespuesta(json, http);
        if (emision != null) {
            Field f = InfileClient.class.getDeclaredField("fechaHoraEmision");
            f.setAccessible(true);
            f.set(c, emision);
        }
        return c;
    }

    private static IntentoFel intento(String empresa, String estado, String monto) {
        return new IntentoFel(empresa, "FACTURA_VENTA", "FACT", "P0001", "1234", new BigDecimal(monto), null, 7, estado);
    }

    private static final String RECHAZO = "{\"resultado\":false,\"origen\":\"Certificador\",\"descripcion\":\"Error\","
            + "\"cantidad_errores\":1,\"descripcion_errores\":[\"NIT invalido\"],\"uuid\":\"\"}";

    private ResultSet fila(Statement st, long id) throws Exception {
        ResultSet rs = st.executeQuery("SELECT * FROM certificado_fel_infile WHERE Id=" + id);
        assertTrue(rs.next());
        return rs;
    }

    private long contar() throws Exception {
        try (Statement st = cnx.createStatement(); ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM certificado_fel_infile")) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private long enviarYResolver(IntentoFel i, String json, int http, CertificacionResultado.Tipo tipo, Date emision) throws Exception {
        long id = CertificadoFelRepositorio.registrarEnvio(cnx, i);
        InfileClient c = cliente(json, http, emision);
        CertificadoFelRepositorio.registrarResultado(cnx, id, i, new CertificacionResultado(tipo, json), c);
        return id;
    }

    @Test
    public void envioYCertificacionDejanUnaSolaFila() throws Exception {
        IntentoFel i = intento("1", "INGRESADO", "112.00");
        long id = CertificadoFelRepositorio.registrarEnvio(cnx, i);
        try (Statement st = cnx.createStatement(); ResultSet rs = fila(st, id)) {
            assertEquals("ENVIANDO", rs.getString("Estado"));
            assertEquals("P0001", rs.getString("CodigoPartida"));
            assertNull(rs.getTimestamp("FechaCertificacion"));
        }
        String json = fixture();
        CertificadoFelRepositorio.registrarResultado(cnx, id, i,
                new CertificacionResultado(CertificacionResultado.Tipo.CERTIFICADA, json), cliente(json, 200, new Date()));
        assertEquals(1, contar());
        try (Statement st = cnx.createStatement(); ResultSet rs = fila(st, id)) {
            assertEquals("INGRESADO", rs.getString("Estado"));
            assertEquals(JSON_OK_UUID, rs.getString("UUID"));
            assertEquals("ABC123", rs.getString("Serie"));
            assertEquals(482L, rs.getLong("Numero"));
            assertEquals(200, rs.getInt("HttpStatus"));
            assertNull(rs.getTimestamp("ContabilizadoEn"));
        }
    }

    @Test
    public void rechazoQuedaSinUuid() throws Exception {
        long id = enviarYResolver(intento("1", "INGRESADO", "112.00"), RECHAZO, 200, CertificacionResultado.Tipo.RECHAZADA, null);
        try (Statement st = cnx.createStatement(); ResultSet rs = fila(st, id)) {
            assertEquals("RECHAZADA", rs.getString("Estado"));
            assertNull(rs.getString("UUID"));
            assertNull(rs.getString("Serie"));
            assertNotNull(rs.getString("JsonResponse"));
        }
    }

    @Test
    public void anulacionQuedaComoAnulado() throws Exception {
        long id = enviarYResolver(intento("1", "ANULADO", "112.00"), fixture(), 200, CertificacionResultado.Tipo.CERTIFICADA, null);
        try (Statement st = cnx.createStatement(); ResultSet rs = fila(st, id)) {
            assertEquals("ANULADO", rs.getString("Estado"));
        }
    }

    @Test
    public void guardaTextosConComillasYLargos() throws Exception {
        StringBuilder sb = new StringBuilder("O'Brien Número ");
        while (sb.length() < 300) {
            sb.append("x");
        }
        String largo = sb.toString();
        String json = "{\"resultado\":false,\"origen\":\"" + "o".repeat(100) + "\",\"descripcion\":\"" + largo + "\"}";
        long id = enviarYResolver(intento("1", "INGRESADO", "112.00"), json, 200, CertificacionResultado.Tipo.INDETERMINADA, null);
        try (Statement st = cnx.createStatement(); ResultSet rs = fila(st, id)) {
            assertEquals(largo.substring(0, 255), rs.getString("Descripcion"));
            assertEquals(255, rs.getString("Descripcion").length());
            assertEquals(64, rs.getString("Origen").length());
            assertEquals("INDETERMINADA", rs.getString("Estado"));
        }
    }

    @Test
    public void guardaAmbasFechas() throws Exception {
        Date emision = new Date(1_700_000_000_000L);
        String json = fixture();
        long id = enviarYResolver(intento("1", "INGRESADO", "112.00"), json, 200, CertificacionResultado.Tipo.CERTIFICADA, emision);
        try (Statement st = cnx.createStatement(); ResultSet rs = fila(st, id)) {
            assertEquals(emision.getTime(), rs.getTimestamp("FechaEmision").getTime());
            assertEquals(java.time.OffsetDateTime.parse("2026-11-18T12:00:00-06:00").toInstant().toEpochMilli(),
                    rs.getTimestamp("FechaCertificacion").getTime());
        }
    }

    @Test
    public void rechazoSinFechaCertificacion() throws Exception {
        Date emision = new Date(1_700_000_000_000L);
        long id = enviarYResolver(intento("1", "INGRESADO", "112.00"), RECHAZO, 200, CertificacionResultado.Tipo.RECHAZADA, emision);
        try (Statement st = cnx.createStatement(); ResultSet rs = fila(st, id)) {
            assertNull(rs.getTimestamp("FechaCertificacion"));
            assertNotNull(rs.getTimestamp("FechaEmision"));
        }
    }

    @Test
    public void fechaCertificacionIlegibleNoRompe() throws Exception {
        String json = fixture().replace("2026-11-18T12:00:00-06:00", "ayer por la tarde");
        long id = enviarYResolver(intento("1", "INGRESADO", "112.00"), json, 200, CertificacionResultado.Tipo.CERTIFICADA, null);
        try (Statement st = cnx.createStatement(); ResultSet rs = fila(st, id)) {
            assertNull(rs.getTimestamp("FechaCertificacion"));
            assertNull(rs.getTimestamp("FechaEmision"));
            assertEquals("INGRESADO", rs.getString("Estado"));
        }
    }

    @Test
    public void indeterminadaBloqueaMismoDocumento() throws Exception {
        enviarYResolver(intento("1", "INGRESADO", "112.00"), "no es json", 0, CertificacionResultado.Tipo.INDETERMINADA, null);
        assertEquals("P0001", CertificadoFelRepositorio.bloqueante(cnx, intento("1", "INGRESADO", "112.00")));
    }

    @Test
    public void enviandoTambienBloquea() throws Exception {
        CertificadoFelRepositorio.registrarEnvio(cnx, intento("1", "INGRESADO", "112.00"));
        assertEquals("P0001", CertificadoFelRepositorio.bloqueante(cnx, intento("1", "INGRESADO", "112.0")));
    }

    @Test
    public void bloqueoNoAplicaAOtroMontoNiOtraEmpresa() throws Exception {
        enviarYResolver(intento("1", "INGRESADO", "112.00"), "no es json", 0, CertificacionResultado.Tipo.INDETERMINADA, null);
        assertNull(CertificadoFelRepositorio.bloqueante(cnx, intento("1", "INGRESADO", "113.00")));
        assertNull(CertificadoFelRepositorio.bloqueante(cnx, intento("2", "INGRESADO", "112.00")));
    }

    @Test
    public void rechazadaNoBloquea() throws Exception {
        enviarYResolver(intento("1", "INGRESADO", "112.00"), RECHAZO, 200, CertificacionResultado.Tipo.RECHAZADA, null);
        assertNull(CertificadoFelRepositorio.bloqueante(cnx, intento("1", "INGRESADO", "112.00")));
    }

    @Test
    public void marcarContabilizadoIgnoraRechazos() throws Exception {
        long rech = enviarYResolver(intento("1", "INGRESADO", "112.00"), RECHAZO, 200, CertificacionResultado.Tipo.RECHAZADA, null);
        long ok = enviarYResolver(intento("1", "INGRESADO", "50.00"), fixture(), 200, CertificacionResultado.Tipo.CERTIFICADA, null);
        CertificadoFelRepositorio.marcarContabilizado(cnx, rech);
        CertificadoFelRepositorio.marcarContabilizado(cnx, ok);
        try (Statement st = cnx.createStatement()) {
            try (ResultSet rs = fila(st, rech)) {
                assertNull(rs.getTimestamp("ContabilizadoEn"));
            }
            try (ResultSet rs = fila(st, ok)) {
                assertNotNull(rs.getTimestamp("ContabilizadoEn"));
            }
        }
    }

    @Test
    public void resultadoDeFilaInexistenteLanzaExcepcion() throws Exception {
        IntentoFel i = intento("1", "INGRESADO", "112.00");
        try {
            CertificadoFelRepositorio.registrarResultado(cnx, 999, i,
                    new CertificacionResultado(CertificacionResultado.Tipo.LOCAL, null), cliente(RECHAZO, 0, null));
            fail();
        } catch (java.sql.SQLException ex) {
            assertTrue(ex.getMessage().contains("999"));
        }
    }

    @Test
    public void ingresadoSinContabilizarBloquea() throws Exception {
        enviarYResolver(intento("1", "INGRESADO", "112.00"), fixture(), 200, CertificacionResultado.Tipo.CERTIFICADA, null);
        assertEquals("P0001", CertificadoFelRepositorio.bloqueante(cnx, intento("1", "INGRESADO", "112.00")));
        // Lo mismo para una anulacion certificada sin contabilizar.
        enviarYResolver(intento("1", "ANULADO", "50.00"), fixture(), 200, CertificacionResultado.Tipo.CERTIFICADA, null);
        assertEquals("P0001", CertificadoFelRepositorio.bloqueante(cnx, intento("1", "ANULADO", "50.00")));
    }

    @Test
    public void ingresadoContabilizadoNoBloquea() throws Exception {
        long id = enviarYResolver(intento("1", "INGRESADO", "112.00"), fixture(), 200, CertificacionResultado.Tipo.CERTIFICADA, null);
        CertificadoFelRepositorio.marcarContabilizado(cnx, id);
        assertNull(CertificadoFelRepositorio.bloqueante(cnx, intento("1", "INGRESADO", "112.00")));
    }

    @Test
    public void filaHistoricaSinPantallaNoBloquea() throws Exception {
        try (Statement st = cnx.createStatement()) {
            st.execute("INSERT INTO certificado_fel_infile (Estado, CodigoPartida, IdEmpresa, Pantalla, TipoDocumento,"
                    + " NitReceptor, Monto, UuidReferencia, UUID)"
                    + " VALUES ('INGRESADO', 'P0001', 1, NULL, 'FACT', '1234', 112.00, NULL, '" + JSON_OK_UUID + "')");
        }
        assertNull(CertificadoFelRepositorio.bloqueante(cnx, intento("1", "INGRESADO", "112.00")));
    }
}
