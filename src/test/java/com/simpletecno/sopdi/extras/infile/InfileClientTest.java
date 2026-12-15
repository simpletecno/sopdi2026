package com.simpletecno.sopdi.extras.infile;

import com.sun.net.httpserver.HttpServer;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

public class InfileClientTest {

    private HttpServer server;
    private final AtomicInteger peticiones = new AtomicInteger();
    private volatile int codigo = 200;
    private volatile byte[] cuerpo = new byte[0];
    private volatile boolean sinResponder = false;
    private volatile String contentType = null;
    private volatile long longitudDeclarada = -1;
    private InfileClient cliente;
    private Emisor emisor;

    @Rule
    public TemporaryFolder carpeta = new TemporaryFolder();

    @Before
    public void arrancar() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        server.createContext("/", ex -> {
            peticiones.incrementAndGet();
            try (InputStream in = ex.getRequestBody()) {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                in.transferTo(bos);
            }
            if (sinResponder) {
                try {
                    Thread.sleep(800);
                } catch (InterruptedException ignored) {
                }
                ex.close();
                return;
            }
            if (contentType != null) {
                ex.getResponseHeaders().set("Content-Type", contentType);
            }
            if (cuerpo.length == 0) {
                ex.sendResponseHeaders(codigo, -1);
            } else {
                ex.sendResponseHeaders(codigo, longitudDeclarada >= 0 ? longitudDeclarada : cuerpo.length);
                ex.getResponseBody().write(cuerpo);
            }
            ex.close();
        });
        server.start();

        emisor = new Emisor();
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

        cliente = new InfileClient(emisor, "http://127.0.0.1:" + server.getAddress().getPort() + "/fel");
    }

    @After
    public void detener() {
        server.stop(0);
    }

    private static String fixture(String nombre) throws IOException {
        return new String(Files.readAllBytes(Paths.get("src/test/resources/infile/" + nombre)), StandardCharsets.UTF_8);
    }

    private void responde(int cod, String texto) {
        codigo = cod;
        cuerpo = texto.getBytes(StandardCharsets.UTF_8);
    }

    private Receptor receptor() {
        return new Receptor("CF", "Consumidor Final", "", new Direccion("Ciudad", "01001", "Guatemala", "Guatemala", "GT"));
    }

    private List<Producto> productos() {
        Producto p = new Producto("Servicio", 112.0, 1, "", "S");
        p.agregarFrase(1, 1);
        List<Producto> l = new ArrayList<>();
        l.add(p);
        return l;
    }

    private boolean enviar() {
        return cliente.generarDocumentoBase(receptor(), "id-1", productos(), "FACT", "", new Date(), "GTQ", 1.0);
    }

    @Test
    public void certificacionExitosaEsCertificada() throws IOException {
        responde(200, fixture("fact-certificada.json"));
        assertTrue(enviar());
        assertEquals(CertificacionResultado.Tipo.CERTIFICADA, cliente.getUltimoResultado().tipo);
        assertTrue(cliente.getUltimoXml().contains("<dte:GTDocumento"));
        assertNull(cliente.getUltimoError());
    }

    @Test
    public void rechazoExplicitoEsRechazada() {
        responde(200, "{\"resultado\":false,\"uuid\":\"\",\"cantidad_errores\":1,\"descripcion_errores\":[{\"mensaje_error\":\"NIT inválido\"}]}");
        assertFalse(enviar());
        assertEquals(CertificacionResultado.Tipo.RECHAZADA, cliente.getUltimoResultado().tipo);
        assertEquals(1, cliente.getDescripcionErrores().size());
    }

    @Test
    public void timeoutDespuesDeEnviarEsIndeterminada() {
        cliente.readTimeoutMs = 200;
        sinResponder = true;
        assertFalse(enviar());
        assertEquals(CertificacionResultado.Tipo.INDETERMINADA, cliente.getUltimoResultado().tipo);
        assertNotNull(cliente.getUltimoError());
        assertTrue(cliente.getUltimoError(), cliente.getUltimoError().contains("SocketTimeoutException"));
    }

    @Test
    public void respuestaHtml502EsIndeterminada() {
        responde(502, "<html>Bad Gateway</html>");
        assertFalse(enviar());
        assertEquals(CertificacionResultado.Tipo.INDETERMINADA, cliente.getUltimoResultado().tipo);
        assertEquals("<html>Bad Gateway</html>", cliente.getRespuesta());
    }

    @Test
    public void errorSinCuerpoNoLanzaNpe() {
        responde(500, "");
        assertFalse(enviar());
        assertEquals(CertificacionResultado.Tipo.INDETERMINADA, cliente.getUltimoResultado().tipo);
        String err = cliente.getUltimoError();
        assertTrue(err == null || !err.contains("NullPointerException"));
    }

    @Test
    public void acentosSeLeenEnUtf8() {
        responde(200, "{\"resultado\":false,\"descripcion\":\"Número inválido\",\"uuid\":\"\",\"cantidad_errores\":0}");
        enviar();
        assertEquals("Número inválido", cliente.getDescripcion());
    }

    @Test
    public void sinProductosEsNoEnviado() {
        responde(200, "{}");
        boolean ok = cliente.generarDocumentoBase(receptor(), "id-1", Collections.<Producto>emptyList(), "FACT", "", new Date(), "GTQ", 1.0);
        assertFalse(ok);
        assertEquals(CertificacionResultado.Tipo.LOCAL, cliente.getUltimoResultado().tipo);
        assertEquals(0, peticiones.get());
    }

    // PENDIENTE: reemplazar por respuesta real de anulación
    @Test
    public void anulacionExitosaEsCertificada() throws IOException {
        responde(200, fixture("anulacion-certificada.json"));
        Date ahora = new Date();
        assertTrue(cliente.generarAnulacion("3f2b8c1e-5d4a-4e7b-9a60-1c2d3e4f5a6b", "CF", "id-2", "Error", ahora, ahora));
        assertEquals(CertificacionResultado.Tipo.CERTIFICADA, cliente.getUltimoResultado().tipo);
        assertNotNull(cliente.getUltimoXml());
        assertEquals(ahora, cliente.getFechaHoraEmision());
    }

    private String urlPdf() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/pdf?uuid=";
    }

    @Test
    public void pdfValidoSeGuarda() throws IOException {
        contentType = "application/pdf";
        cuerpo = new byte[10];
        File destino = new File(carpeta.getRoot(), "sub/doc.pdf");
        File r = InfileClient.descargarPdf("uuid-1", destino.getPath(), urlPdf());
        assertNotNull(r);
        assertTrue(destino.exists());
        assertEquals(10, destino.length());
    }

    @Test
    public void contenidoNoPdfDevuelveNull() {
        contentType = "text/html";
        cuerpo = "<html>no</html>".getBytes(StandardCharsets.UTF_8);
        File destino = new File(carpeta.getRoot(), "doc.pdf");
        assertNull(InfileClient.descargarPdf("uuid-1", destino.getPath(), urlPdf()));
        assertFalse(destino.exists());
    }

    @Test
    public void cortePorMitadBorraArchivo() {
        contentType = "application/pdf";
        cuerpo = new byte[10];
        longitudDeclarada = 1000;
        File destino = new File(carpeta.getRoot(), "doc.pdf");
        assertNull(InfileClient.descargarPdf("uuid-1", destino.getPath(), urlPdf()));
        assertFalse(destino.exists());
    }

    @Test
    public void pdfSinRespuestaDevuelveNullPorTimeout() {
        sinResponder = true;
        File destino = new File(carpeta.getRoot(), "doc.pdf");
        assertNull(InfileClient.descargarPdf("uuid-1", destino.getPath(), urlPdf(), 200));
        assertFalse(destino.exists());
        assertEquals(0, carpeta.getRoot().list().length);
    }

    @Test
    public void fallaNoBorraPdfPrevio() throws IOException {
        File destino = carpeta.newFile("doc.pdf");
        Files.write(destino.toPath(), "OLD".getBytes(StandardCharsets.UTF_8));
        contentType = "text/html";
        cuerpo = "<html>no</html>".getBytes(StandardCharsets.UTF_8);
        assertNull(InfileClient.descargarPdf("uuid-1", destino.getPath(), urlPdf()));
        assertEquals("OLD", new String(Files.readAllBytes(destino.toPath()), StandardCharsets.UTF_8));
        assertEquals(1, carpeta.getRoot().list().length);
    }

    @Test
    public void exitoSobrescribePdfPrevio() throws IOException {
        File destino = carpeta.newFile("doc.pdf");
        Files.write(destino.toPath(), "OLD".getBytes(StandardCharsets.UTF_8));
        contentType = "application/pdf";
        cuerpo = "NUEVO-PDF".getBytes(StandardCharsets.UTF_8);
        File r = InfileClient.descargarPdf("uuid-1", destino.getPath(), urlPdf());
        assertNotNull(r);
        assertEquals("NUEVO-PDF", new String(Files.readAllBytes(r.toPath()), StandardCharsets.UTF_8));
        assertEquals(1, carpeta.getRoot().list().length);
    }

    /** URL a un puerto local donde no escucha nadie. */
    static String urlSinServidor() throws IOException {
        int puerto;
        try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            puerto = s.getLocalPort();
        }
        return "http://127.0.0.1:" + puerto + "/fel";
    }

    @Test
    public void conexionRechazadaEsNoEnviada() throws IOException {
        cliente = new InfileClient(emisor, urlSinServidor());
        assertFalse(enviar());
        assertEquals(CertificacionResultado.Tipo.LOCAL, cliente.getUltimoResultado().tipo);
        assertNotNull(cliente.getUltimoError());
    }

    @Test
    public void anulacionConConexionRechazadaEsNoEnviada() throws IOException {
        cliente = new InfileClient(emisor, urlSinServidor());
        Date ahora = new Date();
        assertFalse(cliente.generarAnulacion("3f2b8c1e-5d4a-4e7b-9a60-1c2d3e4f5a6b", "CF", "id-2", "Error", ahora, ahora));
        assertEquals(CertificacionResultado.Tipo.LOCAL, cliente.getUltimoResultado().tipo);
        assertNotNull(cliente.getUltimoError());
    }

    @Test
    public void rutaNulaDevuelveNull() {
        contentType = "application/pdf";
        cuerpo = new byte[10];
        assertNull(InfileClient.descargarPdf("uuid-1", null, urlPdf()));
        assertNull(InfileClient.descargarPdf("uuid-1", "", urlPdf()));
        assertNull(InfileClient.descargarPdf(null, new File(carpeta.getRoot(), "doc.pdf").getPath(), urlPdf()));
        assertEquals(0, peticiones.get());
    }
}
