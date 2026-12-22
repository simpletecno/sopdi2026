package com.simpletecno.sopdi.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.simpletecno.sopdi.api.model.PagoYFactura;
import com.simpletecno.sopdi.extras.infile.*;
import org.json.*;
import org.junit.*;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

import static org.junit.Assert.*;

/**
 * Certificador simulado; nunca lee conexiones de SOPDI ni llama a INFILE.
 */
public class PagoFacturaRegressionTest {
    private static final ObjectMapper JSON = new ObjectMapper();

    private static PagoYFactura pago() throws Exception {
        return JSON.readValue("{\"idEmpresa\":1,\"idProveedor\":\"007\",\"monto\":112,\"fecha\":\"2026-11-18\",\"numeroComprobante\":\"COMP-1\",\"idTransaction\":\"tx-1\",\"cuotas\":[{\"concepto\":\"Mantenimiento\",\"monto\":112,\"correlativoProducto\":1,\"idTransactionItem\":\"item-1\"}]}", PagoYFactura.class);
    }

    private static JSONObject certificado(String codigo) {
        return new JSONObject().put("resultado", true).put("uuid", UUID.nameUUIDFromBytes(codigo.getBytes(StandardCharsets.UTF_8)).toString())
                .put("serie", "ABC123").put("numero", 482).put("fecha", "2026-11-18T12:00:00-06:00");
    }

    private static void falla(Class<? extends Throwable> clase, Checked accion) throws Exception {
        try {
            accion.run();
            fail("Debió fallar con " + clase.getSimpleName());
        } catch (Throwable excepcion) {
            if (!clase.isInstance(excepcion)) {
                throw excepcion;
            }
        }
    }

    private interface Checked {
        void run() throws Exception;
    }

    @Test
    public void fechasMontosYNormalizacion() throws Exception {
        PagoYFactura solicitud = pago();
        assertEquals("007", solicitud.getIdProveedor());
        assertEquals("7", JSON.readValue("{\"idProveedor\":7}", PagoYFactura.class).getIdProveedor());
        falla(Exception.class, () -> JSON.readValue("{\"idProveedor\":true}", PagoYFactura.class));
        falla(Exception.class, () -> JSON.readValue("{\"idProveedor\":7.5}", PagoYFactura.class));
        assertEquals("1234K", PagoFacturaValidacion.nit(" 1234-k "));
        String antes = PagoFacturaValidacion.canonico(PagoFacturaValidacion.solicitud(solicitud));
        solicitud.setMonto(new BigDecimal("112.00"));
        assertEquals(antes, PagoFacturaValidacion.canonico(PagoFacturaValidacion.solicitud(solicitud)));
        for (String fecha : Arrays.asList("2026-02-29", "2026-11-31", "2026-11-18 extra", "2026-1-01")) {
            solicitud.setFecha(fecha);
            falla(IllegalArgumentException.class, () -> PagoFacturaValidacion.solicitud(solicitud));
        }
        PagoYFactura invalido = pago();
        invalido.setMonto(new BigDecimal("112.001"));
        falla(IllegalArgumentException.class, () -> PagoFacturaValidacion.solicitud(invalido));
    }

    @Test
    public void cuotasInvalidasNoSeOmiten() throws Exception {
        for (String monto : Arrays.asList("0", "-1", "111")) {
            PagoYFactura solicitud = pago();
            solicitud.getCuotas().get(0).setMonto(new BigDecimal(monto));
            falla(IllegalArgumentException.class, () -> PagoFacturaValidacion.solicitud(solicitud));
        }
        PagoYFactura solicitud = pago();
        solicitud.getCuotas().add(null);
        falla(IllegalArgumentException.class, () -> PagoFacturaValidacion.solicitud(solicitud));
        PagoYFactura duplicado = pago();
        duplicado.getCuotas().add(duplicado.getCuotas().get(0));
        falla(IllegalArgumentException.class, () -> PagoFacturaValidacion.solicitud(duplicado));
    }

    @Test
    public void redondeoPorLineaYExentos() {
        assertEquals(new BigDecimal("100.00"), CalculoFiscal.base(new BigDecimal("112.00"), false));
        assertEquals(new BigDecimal("12.00"), CalculoFiscal.iva(new BigDecimal("112.00"), false));
        assertEquals(new BigDecimal("0.03"), CalculoFiscal.iva(new BigDecimal("0.05"), false).multiply(new BigDecimal("3")));
        assertEquals(new BigDecimal("112.00"), CalculoFiscal.base(new BigDecimal("112.00"), true));
        assertEquals(new BigDecimal("0.00"), CalculoFiscal.iva(new BigDecimal("112.00"), true));
    }

    @Test
    public void transporteNoEsRechazoFiscal() {
        assertEquals(CertificacionResultado.Tipo.INDETERMINADA, CertificacionResultado.analizar(null, 0, true).tipo);
        assertEquals(CertificacionResultado.Tipo.INDETERMINADA, CertificacionResultado.analizar("<html>error</html>", 502, true).tipo);
        assertEquals(CertificacionResultado.Tipo.LOCAL, CertificacionResultado.analizar(null, 0, false).tipo);
        assertEquals(CertificacionResultado.Tipo.INDETERMINADA, CertificacionResultado.analizar("{\"resultado\":true}", 200, true).tipo);
        assertEquals(CertificacionResultado.Tipo.RECHAZADA, CertificacionResultado.analizar("{\"resultado\":false,\"cantidad_errores\":1,\"descripcion_errores\":[{}]}", 200, true).tipo);
        assertEquals(CertificacionResultado.Tipo.CERTIFICADA, CertificacionResultado.analizar(certificado("1").toString(), 200, true).tipo);
    }

    @Test
    public void mensajeLlevaPrefijoDelModo() {
        PagoFacturaStore.Operacion operacion = new PagoFacturaStore.Operacion();
        operacion.estado = "PREPARADA";
        operacion.mensaje = "Preparada para certificar";
        operacion.snapshot = new JSONObject().put("modoFel", "SIMULADO");
        assertEquals("[SIMULADO] Preparada para certificar", operacion.publico().get("mensaje"));
        operacion.snapshot = new JSONObject().put("modoFel", "PRUEBA");
        assertEquals("[PRUEBA] Preparada para certificar", operacion.publico().get("mensaje"));
        operacion.snapshot = new JSONObject().put("modoFel", "REAL");
        assertEquals("Preparada para certificar", operacion.publico().get("mensaje"));
        operacion.snapshot = new JSONObject();
        assertEquals("Preparada para certificar", operacion.publico().get("mensaje"));
        operacion.snapshot = null;
        assertEquals("Preparada para certificar", operacion.publico().get("mensaje"));
    }

    @Test
    public void empresaIncorrectaYValidacionNoConsumenFolio() throws Exception {
        try (Fixture escenario = new Fixture()) {
            assertEquals(403, escenario.service.enviar(pago(), "key", 2L).http);
            PagoYFactura solicitud = pago();
            solicitud.setMonto(new BigDecimal("113"));
            assertEquals(400, escenario.service.enviar(solicitud, "key", 1L).http);
            assertEquals(0, escenario.count("api_pago_factura_operacion"));
            assertEquals(0, escenario.backend.calls.get());
            assertEquals(0, escenario.folio());
        }
    }

    @Test
    public void duplicadoRecuperaResultadoSinRecertificar() throws Exception {
        try (Fixture escenario = new Fixture()) {
            PagoFacturaService.Respuesta respuesta = escenario.service.enviar(pago(), "key", 1L);
            assertEquals(200, respuesta.http);
            assertEquals("COMPLETADA", respuesta.datos.get("estado"));
            assertFalse(respuesta.datos.containsKey("pdfBase64"));
            assertEquals(respuesta.datos, escenario.nuevo().enviar(pago(), "key", 1L).datos);
            assertEquals(1, escenario.backend.calls.get());
            assertEquals(1, escenario.folio());
            assertEquals(1, escenario.count("certificado_fel_infile"));
            assertEquals(404, escenario.service.consultar(2, (String) respuesta.datos.get("idOperacion"), null).http);
            assertEquals(respuesta.datos, escenario.service.consultar(1, null, "tx-1").datos);
        }
    }

    @Test
    public void referenciasReutilizadasConOtrosDatosSonConflicto() throws Exception {
        try (Fixture escenario = new Fixture()) {
            assertEquals(200, escenario.service.enviar(pago(), "key", 1L).http);
            assertEquals(409, escenario.service.enviar(pago(), "otra-key", 1L).http);
            PagoYFactura solicitud = pago();
            solicitud.setNumeroComprobante("OTRO");
            assertEquals(409, escenario.service.enviar(solicitud, "key", 1L).http);
            assertEquals(1, escenario.backend.calls.get());
        }
    }

    @Test
    public void claveYTransaccionNoPuedenMezclarDosOperaciones() throws Exception {
        try (Fixture escenario = new Fixture()) {
            assertEquals(200, escenario.service.enviar(pago(), "key-1", 1L).http);
            PagoYFactura solicitud = pago();
            solicitud.setIdTransaction("tx-2");
            assertEquals(200, escenario.service.enviar(solicitud, "key-2", 1L).http);
            assertEquals(409, escenario.service.enviar(pago(), "key-2", 1L).http);
        }
    }

    @Test
    public void concurrenciaCertificaUnaVez() throws Exception {
        try (Fixture escenario = new Fixture()) {
            escenario.backend.inicio = new CountDownLatch(1);
            escenario.backend.fin = new CountDownLatch(1);
            ExecutorService pool = Executors.newFixedThreadPool(2);
            try {
                Future<PagoFacturaService.Respuesta> primerEnvio = pool.submit(() -> escenario.service.enviar(pago(), "key", 1L));
                assertTrue(escenario.backend.inicio.await(10, TimeUnit.SECONDS));
                PagoFacturaService.Respuesta segundoEnvio = escenario.nuevo().enviar(pago(), "key", 1L);
                assertEquals(202, segundoEnvio.http);
                assertEquals("ENVIANDO", segundoEnvio.datos.get("estado"));
                escenario.backend.fin.countDown();
                assertEquals(200, primerEnvio.get(10, TimeUnit.SECONDS).http);
                assertEquals(1, escenario.backend.calls.get());
                assertEquals(1, escenario.folio());
            } finally {
                escenario.backend.fin.countDown();
                pool.shutdownNow();
            }
        }
    }

    @Test
    public void falloEnCadaEscrituraHaceRollbackYReanudaSinCertificar() throws Exception {
        for (int paso = 1; paso <= 3; paso++) {
            try (Fixture escenario = new Fixture()) {
                escenario.backend.failAfter = paso;
                PagoFacturaService.Respuesta respuesta = escenario.service.enviar(pago(), "key", 1L);
                assertEquals(202, respuesta.http);
                assertEquals("CERTIFICADA", respuesta.datos.get("estado"));
                assertEquals(0, escenario.count("proveedor_cuentacorriente"));
                assertEquals(0, escenario.count("contabilidad_partida"));
                assertEquals(0, escenario.count("certificado_fel_infile"));
                escenario.backend.failAfter = 0;
                assertEquals(200, escenario.nuevo().enviar(pago(), "key", 1L).http);
                assertEquals(1, escenario.backend.calls.get());
            }
        }
    }

    @Test
    public void timeoutBloqueaYAdministradorAutorizaIntentoExplicito() throws Exception {
        try (Fixture escenario = new Fixture()) {
            escenario.backend.tipo = CertificacionResultado.Tipo.INDETERMINADA;
            PagoFacturaService.Respuesta respuesta = escenario.service.enviar(pago(), "key", 1L);
            assertEquals(202, respuesta.http);
            assertEquals("INDETERMINADA", respuesta.datos.get("estado"));
            assertEquals(202, escenario.nuevo().enviar(pago(), "key", 1L).http);
            assertEquals(1, escenario.backend.calls.get());
            String id = (String) respuesta.datos.get("idOperacion");
            PagoFacturaStore.Operacion operacion = escenario.service.store.obtener(1, id);
            falla(SecurityException.class, () -> escenario.service.resolver(1, id, operacion.version, "NO_EMISION", "motivo", "caso INFILE 123", "8", "OPERADOR"));
            falla(IllegalArgumentException.class, () -> escenario.service.resolver(1, id, operacion.version, "NO_EMISION", "motivo", "", "8", "ADMINISTRADOR"));
            escenario.service.resolver(1, id, operacion.version, "NO_EMISION", "INFILE confirma no emisión", "caso INFILE 123", "8", "ADMINISTRADOR");
            assertEquals(1, escenario.backend.calls.get());
            assertEquals("REINTENTO_AUTORIZADO", escenario.service.store.obtener(1, id).estado);
            falla(IllegalArgumentException.class, () -> escenario.service.resolver(1, id, operacion.version, "NO_EMISION", "motivo", "evidencia", "8", "ADMINISTRADOR"));
            escenario.backend.tipo = CertificacionResultado.Tipo.CERTIFICADA;
            assertEquals(200, escenario.service.enviar(pago(), "key", 1L).http);
            assertEquals(2, escenario.backend.calls.get());
            assertEquals(1, escenario.folio());
            assertTrue(escenario.service.store.eventos(1, id).toString().contains("caso INFILE 123"));
        }
    }

    @Test
    public void conciliacionPositivaCompletaSinVolverACertificar() throws Exception {
        try (Fixture escenario = new Fixture()) {
            escenario.backend.tipo = CertificacionResultado.Tipo.INDETERMINADA;
            PagoFacturaService.Respuesta respuesta = escenario.service.enviar(pago(), "key", 1L);
            String id = (String) respuesta.datos.get("idOperacion");
            PagoFacturaStore.Operacion operacion = escenario.service.store.obtener(1, id);
            escenario.service.resolver(1, id, operacion.version, "DTE_CONFIRMADO", "DTE verificado", certificado(operacion.codigo).put("total", 112).toString(), "8", "ADMINISTRADOR");
            assertEquals("COMPLETADA", escenario.service.store.obtener(1, id).estado);
            assertEquals(1, escenario.backend.calls.get());
            assertEquals(200, escenario.service.enviar(pago(), "key", 1L).http);
        }
    }

    @Test
    public void envioInterrumpidoSinCandadoRequiereRevision() throws Exception {
        try (Fixture escenario = new Fixture()) {
            escenario.backend.tipo = CertificacionResultado.Tipo.INDETERMINADA;
            String id = (String) escenario.service.enviar(pago(), "key", 1L).datos.get("idOperacion");
            escenario.store.transaccion(conexion -> {
                PagoFacturaStore.Operacion operacion = escenario.store.obtener(conexion, 1, id, true);
                escenario.store.estado(conexion, operacion, "ENVIANDO", "interrumpido", null, "SISTEMA", "simula reinicio", null);
                return null;
            });
            assertEquals("INDETERMINADA", escenario.nuevo().enviar(pago(), "key", 1L).datos.get("estado"));
            assertEquals(1, escenario.backend.calls.get());
        }
    }

    @Test
    public void sinClaveSigueSiendoCompatible() throws Exception {
        try (Fixture escenario = new Fixture()) {
            PagoYFactura solicitud = pago();
            solicitud.setIdTransaction(null);
            assertEquals(200, escenario.service.enviar(solicitud, null, 1L).http);
            assertEquals(200, escenario.service.enviar(solicitud, null, 1L).http);
            assertEquals(2, escenario.backend.calls.get());
        }
    }

    @Test
    public void rechazoExplicitoSeConservaSinReenvio() throws Exception {
        try (Fixture escenario = new Fixture()) {
            escenario.backend.tipo = CertificacionResultado.Tipo.RECHAZADA;
            assertEquals(422, escenario.service.enviar(pago(), "key", 1L).http);
            assertEquals(422, escenario.nuevo().enviar(pago(), "key", 1L).http);
            assertEquals(1, escenario.backend.calls.get());
            assertEquals(0, escenario.count("contabilidad_partida"));
        }
    }

    @Test
    public void clienteFiscalAisladoYNitExactoEnMariaDb() throws Exception {
        try (Fixture escenario = new Fixture()) {
            Assume.assumeTrue(escenario.maria);
            escenario.configurar();
            try (Connection conexion = escenario.abrir()) {
                assertEquals("Cliente A", PagoFacturaBackend.cliente(conexion, 1, "007").getString("nombre"));
                assertEquals("Cliente B", PagoFacturaBackend.cliente(conexion, 2, "007").getString("nombre"));
                falla(IllegalArgumentException.class, () -> PagoFacturaBackend.cliente(conexion, 1, "7"));
                escenario.sql("INSERT INTO proveedor_empresa VALUES(1,'008','008','123-4','Otro','','Ciudad',1,0)");
                escenario.sql("INSERT INTO proveedor_empresa VALUES(1,'009','009','12345','Distinto','','Ciudad',1,0)");
                assertEquals(2, PagoFacturaBackend.clientes(conexion, 1, " 1234 ", 1, 50).size());
                assertEquals(1, PagoFacturaBackend.clientes(conexion, 1, "1234", 1, 1).size());
                escenario.sql("UPDATE proveedor_empresa SET Inhabilitado=1 WHERE IdEmpresa=1 AND IDProveedor='007'");
                falla(IllegalArgumentException.class, () -> PagoFacturaBackend.cliente(conexion, 1, "007"));
            }
        }
    }

    @Test
    public void configuracionYCuentasAntesDeCertificarEnMariaDb() throws Exception {
        try (Fixture escenario = new Fixture()) {
            Assume.assumeTrue(escenario.maria);
            escenario.configurar();
            PagoFacturaBackend adaptador = new PagoFacturaBackend();
            try (Connection conexion = escenario.abrir()) {
                adaptador.verificarEsquema(conexion);
                JSONObject datosFiscales = adaptador.preparar(conexion, PagoFacturaValidacion.solicitud(pago()));
                assertFalse(datosFiscales.toString().contains("usuarioApi"));
                assertFalse(datosFiscales.toString().contains("llaveApi"));
                assertEquals(new BigDecimal("12.00"), datosFiscales.getBigDecimal("iva"));
                PagoYFactura solicitud = pago();
                solicitud.setNit("OTRO");
                falla(IllegalArgumentException.class, () -> adaptador.preparar(conexion, PagoFacturaValidacion.solicitud(solicitud)));
                escenario.sql("UPDATE contabilidad_nomenclatura_empresa SET Estatus='INHABILITADA' WHERE IdNomenclatura='300'");
                falla(IllegalArgumentException.class, () -> adaptador.preparar(conexion, PagoFacturaValidacion.solicitud(pago())));
            }
        }
    }

    @Test
    public void simuladoCompletaSinInfileEnMariaDb() throws Exception {
        try (Fixture escenario = new Fixture()) {
            Assume.assumeTrue(escenario.maria);
            escenario.configurar();
            escenario.crearFelPrueba();
            escenario.sql("INSERT INTO api_fel_prueba (IdEmpresa, Modo) VALUES (1, 'SIMULADO')");
            // SIMULADO no exige las credenciales reales de la empresa.
            escenario.sql("UPDATE contabilidad_empresa SET InfileUsuarioApi=''");
            escenario.backend.real = true;
            PagoFacturaService.Respuesta respuesta = escenario.service.enviar(pago(), "key", 1L);
            assertEquals(200, respuesta.http);
            assertEquals("COMPLETADA", respuesta.datos.get("estado"));
            assertEquals("SIMULADO", respuesta.datos.get("serie"));
            assertTrue(((String) respuesta.datos.get("mensaje")).startsWith("[SIMULADO] "));
            byte[] pdf = Base64.getDecoder().decode((String) respuesta.datos.get("pdfBase64"));
            assertEquals("%PDF-", new String(pdf, 0, 5, StandardCharsets.ISO_8859_1));
            assertEquals(3, escenario.count("contabilidad_partida"));
            assertEquals(1, escenario.count("certificado_fel_infile"));
            PagoFacturaService.Respuesta repetida = escenario.nuevo().enviar(pago(), "key", 1L);
            assertEquals(200, repetida.http);
            assertEquals(respuesta.datos.get("uuid"), repetida.datos.get("uuid"));
            assertTrue(repetida.datos.containsKey("pdfBase64"));
            assertEquals(1, escenario.count("certificado_fel_infile"));
        }
    }

    @Test
    public void pruebaIncompletaNoConsumeFolioEnMariaDb() throws Exception {
        try (Fixture escenario = new Fixture()) {
            Assume.assumeTrue(escenario.maria);
            escenario.configurar();
            escenario.crearFelPrueba();
            escenario.sql("INSERT INTO api_fel_prueba (IdEmpresa, Modo, Nit) VALUES (1, 'PRUEBA', '92000')");
            escenario.backend.real = true;
            PagoFacturaService.Respuesta respuesta = escenario.service.enviar(pago(), "key", 1L);
            assertEquals(400, respuesta.http);
            assertEquals("Configuración FEL de prueba incompleta: UsuarioApi", respuesta.datos.get("error"));
            assertEquals(0, escenario.count("api_pago_factura_operacion"));
            assertEquals(0, escenario.folio());
        }
    }

    @Test
    public void modoInvalidoEs400EnMariaDb() throws Exception {
        try (Fixture escenario = new Fixture()) {
            Assume.assumeTrue(escenario.maria);
            escenario.configurar();
            escenario.crearFelPrueba();
            escenario.sql("INSERT INTO api_fel_prueba (IdEmpresa, Modo) VALUES (1, 'OTRO')");
            escenario.backend.real = true;
            PagoFacturaService.Respuesta respuesta = escenario.service.enviar(pago(), "key", 1L);
            assertEquals(400, respuesta.http);
            assertEquals("Configuración FEL de prueba inválida: Modo", respuesta.datos.get("error"));
            assertEquals(0, escenario.count("api_pago_factura_operacion"));
            assertEquals(0, escenario.folio());
        }
    }

    @Test
    public void modoQuedaCongeladoEnLaOperacionEnMariaDb() throws Exception {
        try (Fixture escenario = new Fixture()) {
            Assume.assumeTrue(escenario.maria);
            escenario.configurar();
            escenario.crearFelPrueba();
            escenario.sql("INSERT INTO api_fel_prueba (IdEmpresa, Modo) VALUES (1, 'SIMULADO')");
            PagoFacturaBackend adaptador = new PagoFacturaBackend();
            JSONObject datosFiscales;
            try (Connection conexion = escenario.abrir()) {
                datosFiscales = adaptador.preparar(conexion, PagoFacturaValidacion.solicitud(pago()));
            }
            assertEquals("SIMULADO", datosFiscales.getString("modoFel"));
            escenario.sql("DELETE FROM api_fel_prueba");
            CertificacionResultado resultado = adaptador.certificar(datosFiscales, "1202611180001");
            assertEquals(CertificacionResultado.Tipo.CERTIFICADA, resultado.tipo);
            assertEquals("SIMULADO", new JSONObject(resultado.respuesta).getString("serie"));
        }
    }

    @Test
    public void pruebaUsaNitDePruebaEnMariaDb() throws Exception {
        try (Fixture escenario = new Fixture()) {
            Assume.assumeTrue(escenario.maria);
            escenario.configurar();
            escenario.crearFelPrueba();
            escenario.sql("INSERT INTO api_fel_prueba (IdEmpresa, Modo, Nit, UsuarioApi, LlaveApi, UsuarioFirma, LlaveFirma)"
                    + " VALUES (1, 'PRUEBA', '920000001', 'usuario-ficticio', 'llave-ficticia', 'firma-ficticia', 'llavefirma-ficticia')");
            // PRUEBA no exige las credenciales reales de la empresa.
            escenario.sql("UPDATE contabilidad_empresa SET InfileLlaveApi=''");
            try (Connection conexion = escenario.abrir()) {
                JSONObject datosFiscales = new PagoFacturaBackend().preparar(conexion, PagoFacturaValidacion.solicitud(pago()));
                assertEquals("PRUEBA", datosFiscales.getString("modoFel"));
                assertEquals("920000001", datosFiscales.getJSONObject("emisor").getString("nit"));
                assertFalse(datosFiscales.toString().contains("ficticia"));
                assertFalse(datosFiscales.toString().contains("usuario-ficticio"));
            }
        }
    }

    @Test
    public void snapshotContabilizaDecimalesYConservaProductoEnMariaDb() throws Exception {
        try (Fixture escenario = new Fixture()) {
            Assume.assumeTrue(escenario.maria);
            escenario.configurar();
            PagoFacturaBackend adaptador = new PagoFacturaBackend();
            escenario.backend.real = true;
            assertEquals(200, escenario.service.enviar(pago(), "key", 1L).http);
            assertEquals(3, escenario.count("contabilidad_partida"));
            try (Connection conexion = escenario.abrir(); Statement sentencia = conexion.createStatement(); ResultSet filas = sentencia.executeQuery("SELECT SUM(Debe),SUM(Haber),MAX(IdProducto) FROM contabilidad_partida")) {
                assertTrue(filas.next());
                assertEquals(0, filas.getBigDecimal(1).compareTo(filas.getBigDecimal(2)));
                assertEquals(55, filas.getInt(3));
            }
        }
    }

    @Test
    public void productoSinCuotasDebeSerInequivocoEnMariaDb() throws Exception {
        try (Fixture escenario = new Fixture()) {
            Assume.assumeTrue(escenario.maria);
            escenario.configurar();
            PagoFacturaBackend adaptador = new PagoFacturaBackend();
            PagoYFactura solicitud = pago();
            solicitud.setCuotas(null);
            try (Connection conexion = escenario.abrir()) {
                assertEquals(1, adaptador.preparar(conexion, PagoFacturaValidacion.solicitud(solicitud)).getJSONArray("lineas").length());
                escenario.sql("INSERT INTO producto_venta_empresa VALUES(2,56,1,'300','S',0,'OTRO')");
                falla(IllegalArgumentException.class, () -> adaptador.preparar(conexion, PagoFacturaValidacion.solicitud(solicitud)));
            }
        }
    }

    @Test
    public void cuotaIdentificaElProductoPorCorrelativo() throws Exception {
        PagoYFactura solicitud = pago();
        assertEquals(1, PagoFacturaValidacion.solicitud(solicitud).getJSONArray("cuotas").getJSONObject(0).getInt("correlativoProducto"));
        PagoYFactura.Cuota cuota = solicitud.getCuotas().get(0);
        cuota.setCorrelativoProducto(null);
        falla(IllegalArgumentException.class, () -> PagoFacturaValidacion.solicitud(solicitud));
        cuota.setCorrelativoProducto(0);
        falla(IllegalArgumentException.class, () -> PagoFacturaValidacion.solicitud(solicitud));
        cuota.setCorrelativoProducto(1);
        cuota.setIdNomenclatura("300");
        try {
            PagoFacturaValidacion.solicitud(solicitud);
            fail("idNomenclatura ya no se admite");
        } catch (IllegalArgumentException excepcion) {
            assertTrue(excepcion.getMessage().contains("correlativoProducto"));
        }
        PagoYFactura texto = JSON.readValue("{\"cuotas\":[{\"correlativoProducto\":\"2\"}]}", PagoYFactura.class);
        assertEquals(Integer.valueOf(2), texto.getCuotas().get(0).getCorrelativoProducto());
    }

    @Test
    public void descripcionDeLineaAnteponeElNombreDelProducto() {
        assertEquals("MORA - Rechazo por mora", PagoFacturaBackend.descripcionLinea("MORA", "Rechazo por mora"));
        assertEquals("MORA - Rechazo por mora", PagoFacturaBackend.descripcionLinea("  MORA ", "Rechazo por mora"));
        assertEquals("Rechazo por mora", PagoFacturaBackend.descripcionLinea(null, "Rechazo por mora"));
        assertEquals("Rechazo por mora", PagoFacturaBackend.descripcionLinea(" ", "Rechazo por mora"));
    }

    @Test
    public void correlativoEligeEntreProductosDeLaMismaCuentaEnMariaDb() throws Exception {
        try (Fixture escenario = new Fixture()) {
            Assume.assumeTrue(escenario.maria);
            escenario.configurar();
            // Varios productos en la misma cuenta, como los mantenimientos mensuales.
            escenario.sql("INSERT INTO producto_venta_empresa VALUES(2,56,1,'300','S',0,'CUOTA EXTRA')");
            escenario.sql("INSERT INTO producto_venta_frases VALUES(2,1,1)");
            PagoFacturaBackend adaptador = new PagoFacturaBackend();
            PagoYFactura solicitud = pago();
            solicitud.getCuotas().get(0).setCorrelativoProducto(2);
            try (Connection conexion = escenario.abrir()) {
                JSONObject linea = adaptador.preparar(conexion, PagoFacturaValidacion.solicitud(solicitud)).getJSONArray("lineas").getJSONObject(0);
                assertEquals(56, linea.getInt("idProducto"));
                assertEquals("300", linea.getString("idNomenclatura"));
                assertEquals("CUOTA EXTRA", linea.getString("nombreProducto"));
                solicitud.getCuotas().get(0).setCorrelativoProducto(99);
                falla(IllegalArgumentException.class, () -> adaptador.preparar(conexion, PagoFacturaValidacion.solicitud(solicitud)));
            }
        }
    }

    @Test
    public void reclamacionesSimultaneasNoConsumenFoliosAdicionales() throws Exception {
        try (Fixture escenario = new Fixture()) {
            ExecutorService pool = Executors.newFixedThreadPool(4);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<PagoFacturaService.Respuesta>> results = new ArrayList<>();
            try {
                for (int i = 0; i < 4; i++) {
                    results.add(pool.submit(() -> {
                        start.await();
                        return escenario.nuevo().enviar(pago(), "key", 1L);
                    }));
                }
                start.countDown();
                Set<Object> ids = new HashSet<>();
                for (Future<PagoFacturaService.Respuesta> future : results) {
                    PagoFacturaService.Respuesta respuesta = future.get(15, TimeUnit.SECONDS);
                    assertTrue("HTTP " + respuesta.http + " " + respuesta.datos, respuesta.http == 200 || respuesta.http == 202);
                    ids.add(respuesta.datos.get("idOperacion"));
                }
                assertEquals(1, ids.size());
                assertEquals(1, escenario.backend.calls.get());
                assertEquals(1, escenario.folio());
                assertEquals(1, escenario.count("api_pago_factura_operacion"));
            } finally {
                pool.shutdownNow();
            }
        }
    }

    @Test
    public void evidenciaDebeCoincidirYNoAdmitirEntidadesExternas() throws Exception {
        JSONObject datosFiscales = new JSONObject().put("emisor", new JSONObject().put("nit", "1234"))
                .put("cliente", new JSONObject().put("nit", "5678")).put("tipoFel", "FACT").put("monto", 112);
        JSONObject respuesta = certificado("prueba");
        String xml = "<d:Documento xmlns:d='urn:prueba'><d:Emisor NITEmisor='1234'/><d:Receptor IDReceptor='5678'/>"
                + "<d:DatosGenerales CodigoMoneda='GTQ' Tipo='FACT'/><d:GranTotal>112.00</d:GranTotal>"
                + "<d:NumeroAutorizacion Serie='ABC123' Numero='482'>" + respuesta.getString("uuid") + "</d:NumeroAutorizacion></d:Documento>";
        respuesta.put("xml_certificado", Base64.getEncoder().encodeToString(xml.getBytes(StandardCharsets.UTF_8)));
        new PagoFacturaBackend().verificarEvidencia(datosFiscales, respuesta);
        respuesta.put("xml_certificado", Base64.getEncoder().encodeToString(xml.replace("112.00", "113.00").getBytes(StandardCharsets.UTF_8)));
        falla(IllegalArgumentException.class, () -> new PagoFacturaBackend().verificarEvidencia(datosFiscales, respuesta));
        String hostil = "<!DOCTYPE x [<!ENTITY ex SYSTEM 'file:///inexistente'>]>" + xml;
        respuesta.put("xml_certificado", Base64.getEncoder().encodeToString(hostil.getBytes(StandardCharsets.UTF_8)));
        falla(Exception.class, () -> new PagoFacturaBackend().verificarEvidencia(datosFiscales, respuesta));
    }

    @Test
    public void documentoHistoricoNoSeDuplicaEnMariaDb() throws Exception {
        try (Fixture escenario = new Fixture()) {
            Assume.assumeTrue(escenario.maria);
            escenario.configurar();
            escenario.backend.real = true;
            escenario.backend.tipo = CertificacionResultado.Tipo.INDETERMINADA;
            String id = (String) escenario.service.enviar(pago(), "key", 1L).datos.get("idOperacion");
            PagoFacturaStore.Operacion operacion = escenario.store.obtener(1, id);
            JSONObject respuesta = certificado(operacion.codigo);
            escenario.sql("INSERT INTO certificado_fel_infile(IdEmpresa,UUID) VALUES(1,'" + respuesta.getString("uuid") + "')");
            escenario.store.transaccion(conexion -> {
                PagoFacturaStore.Operacion actual = escenario.store.obtener(conexion, 1, id, true);
                escenario.store.estado(conexion, actual, "CERTIFICADA", "simula DTE histórico", respuesta.toString(), "SISTEMA", "evidencia", null);
                return null;
            });
            assertEquals(202, escenario.service.enviar(pago(), "key", 1L).http);
            assertEquals(0, escenario.count("proveedor_cuentacorriente"));
            assertEquals(0, escenario.count("contabilidad_partida"));
            assertEquals(1, escenario.count("certificado_fel_infile"));
            assertEquals(1, escenario.backend.calls.get());
        }
    }

    @Test
    public void preflightImpideMotoresNoTransaccionalesEIndicesIncorrectos() throws Exception {
        try (Fixture escenario = new Fixture()) {
            Assume.assumeTrue(escenario.maria);
            PagoFacturaBackend adaptador = new PagoFacturaBackend();
            try (Connection conexion = escenario.abrir()) {
                adaptador.verificarEsquema(conexion);
                escenario.sql("ALTER TABLE api_pago_factura_operacion DROP INDEX uq_api_pago_clave");
                falla(SQLException.class, () -> adaptador.verificarEsquema(conexion));
                escenario.sql("ALTER TABLE api_pago_factura_operacion ADD UNIQUE INDEX uq_api_pago_clave(IdEmpresa,ClaveHash)");
                escenario.sql("ALTER TABLE contabilidad_partida ENGINE=MyISAM");
                falla(SQLException.class, () -> adaptador.verificarEsquema(conexion));
                String script = Files.readString(Paths.get("src/main/resources/api_pago_factura_setup.sql"));
                String proc = script.substring(script.indexOf("CREATE PROCEDURE"), script.indexOf("END//") + 3);
                escenario.sql(proc);
                falla(SQLException.class, () -> escenario.sql("CALL sopdi_preflight_pago_factura()"));
            }
        }
    }

    @Test
    public void xmlComparteCalculosYEscapaDatosConOtraLocalidad() throws Exception {
        Locale anterior = Locale.getDefault();
        try {
            Locale.setDefault(Locale.FRANCE);
            Emisor emisor = new Emisor("1234", "Emisor & hijos", "test@example.invalid", new Direccion("Ciudad <Centro>", "01001", "Guatemala", "Guatemala", "GT"), "GEN", "1", "Ejemplo", "x", "x", "x", "x", "J");
            InfileClient infile = new InfileClient(emisor);
            Receptor receptor = new Receptor("5678", "Cliente & compañía", "", new Direccion("Ciudad", "01001", "Guatemala", "Guatemala", "GT"));
            Producto producto = new Producto("Cuota & servicio", new BigDecimal("112"), 3, "Detalle <1>", "S");
            java.lang.reflect.Method m = InfileClient.class.getDeclaredMethod("generarXML", Receptor.class, String.class, String.class, String.class, String.class, String.class, java.util.Date.class, java.util.Date.class, String.class, Double.class, List.class, String.class, Map.class);
            m.setAccessible(true);
            String xml = (String) m.invoke(infile, receptor, "FACT", "", "", "", "", java.sql.Date.valueOf("2026-11-18"), java.sql.Date.valueOf("2026-11-18"), "GTQ", 1.0, Collections.singletonList(producto), "", Collections.emptyMap());
            assertTrue(xml.contains("Emisor &amp; hijos"));
            assertTrue(xml.contains("Cuota &amp; servicio"));
            assertTrue(xml.contains("<dte:GranTotal>336.00</dte:GranTotal>"));
            assertTrue(xml.contains("TotalMontoImpuesto=\"36.00\""));
        } finally {
            Locale.setDefault(anterior);
        }
    }

    // El simulador cuenta los envíos y permite detenerlos o provocar fallos de escritura.
    static final class FakeBackend implements PagoFacturaService.Backend {
        final AtomicInteger calls = new AtomicInteger();
        final Fixture fixture;
        final PagoFacturaBackend delegate = new PagoFacturaBackend();
        volatile CertificacionResultado.Tipo tipo = CertificacionResultado.Tipo.CERTIFICADA;
        volatile CountDownLatch inicio, fin;
        volatile int failAfter;
        boolean real;

        FakeBackend(Fixture fixture) {
            this.fixture = fixture;
        }

        public JSONObject preparar(Connection conexion, JSONObject datosFiscales) throws Exception {
            return real ? delegate.preparar(conexion, datosFiscales) : new JSONObject(datosFiscales.toString());
        }

        public String folio(Connection conexion, JSONObject datosFiscales) throws Exception {
            if (fixture.maria) {
                return delegate.folio(conexion, datosFiscales);
            }
            try (Statement sentencia = conexion.createStatement()) {
                sentencia.executeUpdate("UPDATE folio_codigo_partida SET Valor=Valor+1 WHERE IdEmpresa=1");
                try (ResultSet respuesta = sentencia.executeQuery("SELECT Valor FROM folio_codigo_partida WHERE IdEmpresa=1")) {
                    respuesta.next();
                    return "1202611180" + respuesta.getInt(1);
                }
            }
        }

        public CertificacionResultado certificar(JSONObject datosFiscales, String codigo) throws Exception {
            calls.incrementAndGet();
            // Solo SIMULADO se delega: nunca abre conexión con INFILE.
            if (real && "SIMULADO".equals(datosFiscales.optString("modoFel"))) {
                return delegate.certificar(datosFiscales, codigo);
            }
            if (inicio != null) {
                inicio.countDown();
            }
            if (fin != null && !fin.await(10, TimeUnit.SECONDS)) {
                throw new Exception("Tiempo de prueba agotado");
            }
            return new CertificacionResultado(tipo, tipo == CertificacionResultado.Tipo.CERTIFICADA ? certificado(codigo).toString() : null);
        }

        public String pdf(PagoFacturaStore.Operacion operacion, String uuid) {
            // Solo SIMULADO se delega: el PDF real se descargaría de INFILE.
            if (real && operacion.snapshot != null && "SIMULADO".equals(operacion.snapshot.optString("modoFel"))) {
                return delegate.pdf(operacion, uuid);
            }
            return null;
        }

        public void verificarEsquema(Connection conexion) throws Exception {
            if (fixture.maria) {
                delegate.verificarEsquema(conexion);
            }
        }

        public void verificarEvidencia(JSONObject datosFiscales, JSONObject respuesta) {
            if (respuesta.getBigDecimal("total").compareTo(datosFiscales.getBigDecimal("monto")) != 0) {
                throw new IllegalArgumentException("Importe distinto");
            }
        }

        public void contabilizar(Connection conexion, PagoFacturaStore.Operacion operacion) throws Exception {
            if (real) {
                delegate.contabilizar(conexion, operacion);
                return;
            }
            try (Statement sentencia = conexion.createStatement()) {
                sentencia.executeUpdate("INSERT INTO proveedor_cuentacorriente (IdEmpresa,NumeroDocumento) VALUES(1,'" + operacion.id + "')");
                if (failAfter == 1) {
                    throw new SQLException("Fallo simulado 1");
                }
                sentencia.executeUpdate("INSERT INTO contabilidad_partida (IdEmpresa,CodigoPartida) VALUES(1,'" + operacion.codigo + "')");
                if (failAfter == 2) {
                    throw new SQLException("Fallo simulado 2");
                }
                sentencia.executeUpdate("INSERT INTO certificado_fel_infile (IdEmpresa,CodigoPartida) VALUES(1,'" + operacion.codigo + "')");
                if (failAfter == 3) {
                    throw new SQLException("Fallo simulado 3");
                }
            }
        }
    }

    static final class Fixture implements AutoCloseable {
        final String schema = "sopdi_api_test_" + UUID.randomUUID().toString().replace("-", "");
        final String base = System.getProperty("sopdi.test.mariadb.base");
        // Usuario/clave de la instancia de prueba (por defecto root sin clave).
        final String usuario = System.getProperty("sopdi.test.mariadb.usuario", "root");
        final String clave = System.getProperty("sopdi.test.mariadb.clave", "");
        final boolean maria = base != null;
        final String url;
        final PagoFacturaStore store;
        final FakeBackend backend;
        final PagoFacturaService.Candados locks;
        final PagoFacturaService service;
        final Map<String, ReentrantLock> localLocks = new ConcurrentHashMap<>();

        Fixture() throws Exception {
            if (maria) {
                if (!base.matches("jdbc:mariadb://127[.]0[.]0[.]1:[0-9]+/")) {
                    throw new IllegalArgumentException("Las pruebas solo permiten una instancia local explícita sin esquema");
                }
                try (Connection conexion = DriverManager.getConnection(base, usuario, clave); Statement sentencia = conexion.createStatement()) {
                    sentencia.execute("CREATE DATABASE " + schema);
                }
                url = base + schema;
            } else {
                url = "jdbc:h2:mem:" + schema + ";MODE=MySQL;DB_CLOSE_DELAY=-1";
            }
            store = new PagoFacturaStore(this::abrir);
            crearNegocio();
            String ddl = Files.readString(Paths.get("src/main/resources/api_pago_factura_setup.sql"));
            ddl = ddl.substring(ddl.indexOf("CREATE TABLE IF NOT EXISTS api_pago_factura_operacion"));
            if (!maria) {
                ddl = ddl.replace("CHARACTER SET ascii COLLATE ascii_bin", "").replace("ENGINE=InnoDB DEFAULT CHARSET=utf8mb4", "");
            }
            for (String statement : ddl.split(";")) {
                if (!statement.isBlank()) {
                    sql(statement);
                }
            }
            backend = new FakeBackend(this);
            locks = maria ? PagoFacturaService.candadosJdbc(store) : id -> {
                ReentrantLock lock = localLocks.computeIfAbsent(id, k -> new ReentrantLock());
                boolean acquired = lock.tryLock();
                return new PagoFacturaService.Candado() {
                    public boolean adquirido() {
                        return acquired;
                    }

                    public void close() {
                        if (acquired) {
                            lock.unlock();
                        }
                    }
                };
            };
            service = nuevo();
        }

        Connection abrir() throws SQLException {
            return maria ? DriverManager.getConnection(url, usuario, clave) : DriverManager.getConnection(url);
        }

        PagoFacturaService nuevo() {
            return new PagoFacturaService(store, backend, locks);
        }

        void sql(String sql) throws Exception {
            try (Connection conexion = abrir(); Statement sentencia = conexion.createStatement()) {
                sentencia.execute(sql);
            }
        }

        void crearFelPrueba() throws Exception {
            String ddl = Files.readString(Paths.get("src/main/resources/api_fel_prueba_setup.sql"));
            sql(ddl.substring(ddl.indexOf("CREATE TABLE"), ddl.lastIndexOf(';')));
        }

        long count(String tabla) throws Exception {
            try (Connection conexion = abrir(); Statement sentencia = conexion.createStatement(); ResultSet respuesta = sentencia.executeQuery("SELECT COUNT(*) FROM " + tabla)) {
                respuesta.next();
                return respuesta.getLong(1);
            }
        }

        long folio() throws Exception {
            try (Connection conexion = abrir(); Statement sentencia = conexion.createStatement(); ResultSet respuesta = sentencia.executeQuery("SELECT Valor FROM folio_codigo_partida WHERE IdEmpresa=1")) {
                respuesta.next();
                return respuesta.getLong(1);
            }
        }

        void crearNegocio() throws Exception {
            sql("CREATE TABLE folio_codigo_partida(IdEmpresa VARCHAR(20),Fecha CHAR(8),Tipo INT,Valor INT,PRIMARY KEY(IdEmpresa,Fecha,Tipo))");
            sql("INSERT INTO folio_codigo_partida VALUES('1','20261118',0,0)");
            sql("CREATE TABLE proveedor_cuentacorriente(IdEmpresa BIGINT,IdProveedor VARCHAR(50),Fecha VARCHAR(30),TipoDocumento VARCHAR(80),SerieDocumento VARCHAR(30),NumeroDocumento VARCHAR(80),MonedaDocumento VARCHAR(20),Monto DECIMAL(18,2),MontoQuetzales DECIMAL(18,2),TipoCambio DECIMAL(18,6),IdUsuarioAutorizoPago INT,CreadoFechayHora TIMESTAMP,CreadoUsuario INT)");
            sql("CREATE TABLE contabilidad_partida(IdEmpresa BIGINT,Estatus VARCHAR(30),CodigoPartida VARCHAR(64),CodigoCC VARCHAR(64),TipoDocumento VARCHAR(80),TipoVenta VARCHAR(5),Fecha VARCHAR(30),IdProveedor VARCHAR(50),NitProveedor VARCHAR(30),NombreProveedor VARCHAR(255),SerieDocumento VARCHAR(30),NumeroDocumento VARCHAR(80),IdNomenclatura VARCHAR(30),MonedaDocumento VARCHAR(20),MontoDocumento DECIMAL(18,2),Debe DECIMAL(18,2),Haber DECIMAL(18,2),DebeQuetzales DECIMAL(18,2),HaberQuetzales DECIMAL(18,2),TipoCambio DECIMAL(18,6),Saldo DECIMAL(18,2),Descripcion VARCHAR(500),Referencia VARCHAR(100),IdCentroCosto INT,CodigoCentroCosto VARCHAR(30),CreadoUsuario INT,CreadoFechaYHora TIMESTAMP,Archivo TEXT,ArchivoTipo VARCHAR(80),ArchivoPeso BIGINT,ArchivoNombre VARCHAR(255),UUID VARCHAR(40),FechaYHoraCertificacion TIMESTAMP,XmlRequest TEXT,XmlResponse TEXT,IdProducto INT)");
            sql("CREATE TABLE certificado_fel_infile(FechaCertificacion TIMESTAMP,Origen VARCHAR(100),Descripcion TEXT,Saldo VARCHAR(30),Creditos VARCHAR(30),AlertasInfile BOOLEAN,AlertasSat BOOLEAN,InformacionAdicional TEXT,UUID VARCHAR(40),Serie VARCHAR(30),Numero VARCHAR(80),JsonResponse TEXT,CodigoPartida VARCHAR(64),IdEmpresa BIGINT,Estado VARCHAR(40))");
        }

        void configurar() throws Exception {
            sql("CREATE TABLE contabilidad_empresa(IdEmpresa BIGINT PRIMARY KEY,Empresa VARCHAR(100),Nit VARCHAR(30),Regimen VARCHAR(40),CorreoContacto VARCHAR(100),DireccionFactura VARCHAR(100),CodigoPostal VARCHAR(20),NombreDepartamento VARCHAR(50),NombreMunicipio VARCHAR(50),Pais VARCHAR(5),AfiliacionIVA VARCHAR(20),NombreCorto VARCHAR(50),InfileUsuarioApi VARCHAR(50),InfileLlaveApi VARCHAR(50),InfileUsuarioFirma VARCHAR(50),InfileLlaveFirma VARCHAR(50),TipoPersoneria VARCHAR(10))");
            sql("INSERT INTO contabilidad_empresa VALUES(1,'Empresa prueba','1234','GENERAL','test@example.invalid','Ciudad','01001','Guatemala','Guatemala','GT','GEN','Prueba','falso','falso','falso','falso','J')");
            sql("CREATE TABLE proveedor_empresa(IdEmpresa BIGINT,IDProveedor VARCHAR(50),Codigo VARCHAR(50),NIT VARCHAR(30),Nombre VARCHAR(100),Email VARCHAR(100),Direccion VARCHAR(100),EsCliente TINYINT,Inhabilitado TINYINT)");
            sql("INSERT INTO proveedor_empresa VALUES(1,'007','007','123-4','Cliente A','','Ciudad',1,0),(2,'007','007','123-4','Cliente B','','Ciudad',1,0)");
            sql("CREATE TABLE cuentas_contables_default(IdEmpresa BIGINT,Clientes VARCHAR(20),IvaPorPagar VARCHAR(20))");
            sql("INSERT INTO cuentas_contables_default VALUES(1,'100','200')");
            sql("CREATE TABLE contabilidad_nomenclatura_empresa(IdEmpresa BIGINT,IdNomenclatura VARCHAR(20),Estatus VARCHAR(30))");
            sql("INSERT INTO contabilidad_nomenclatura_empresa VALUES(1,'100','HABILITADA'),(1,'200','HABILITADA'),(1,'300','HABILITADA')");
            sql("CREATE TABLE producto_venta_empresa(CorrelativoProducto INT,IdProducto INT,IdEmpresa BIGINT,IdNomenclatura VARCHAR(20),InfileTipo VARCHAR(5),Especial INT,NombreProducto VARCHAR(100))");
            sql("INSERT INTO producto_venta_empresa VALUES(1,55,1,'300','S',0,'MANTENIMIENTO')");
            sql("CREATE TABLE producto_venta_frases(CorrelativoProducto INT,Frase INT,Escenario INT)");
            sql("INSERT INTO producto_venta_frases VALUES(1,1,1)");
        }

        public void close() throws Exception {
            if (maria) {
                if (!schema.matches("sopdi_api_test_[a-f0-9]{32}")) {
                    throw new IllegalStateException("Esquema fuera de pruebas");
                }
                try (Connection conexion = DriverManager.getConnection(base, usuario, clave); Statement sentencia = conexion.createStatement()) {
                    sentencia.execute("DROP DATABASE " + schema);
                }
            } else {
                try (Connection conexion = abrir(); Statement sentencia = conexion.createStatement()) {
                    sentencia.execute("DROP ALL OBJECTS");
                }
            }
        }
    }
}
