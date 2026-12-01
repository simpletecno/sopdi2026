package com.simpletecno.sopdi.api;

import com.simpletecno.sopdi.extras.infile.CertificacionResultado;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.Base64;
import java.util.UUID;

import static org.junit.Assert.*;

public class FelPruebaTest {
    private Connection conexion;

    @Before
    public void abrir() throws Exception {
        conexion = DriverManager.getConnection("jdbc:h2:mem:felprueba" + UUID.randomUUID().toString().replace("-", "") + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
    }

    @After
    public void cerrar() throws Exception {
        try (Statement sentencia = conexion.createStatement()) {
            sentencia.execute("DROP ALL OBJECTS");
        }
        conexion.close();
    }

    private void sql(String sql) throws Exception {
        try (Statement sentencia = conexion.createStatement()) {
            sentencia.execute(sql);
        }
    }

    private void crearTabla() throws Exception {
        String ddl = Files.readString(Paths.get("src/main/resources/api_fel_prueba_setup.sql"));
        ddl = ddl.substring(ddl.indexOf("CREATE TABLE"));
        ddl = ddl.substring(0, ddl.indexOf(';'))
                .replace("ON UPDATE CURRENT_TIMESTAMP", "")
                .replace("ENGINE=InnoDB DEFAULT CHARSET=utf8mb4", "");
        sql(ddl);
    }

    @Test
    public void sinTablaEsReal() throws Exception {
        assertEquals(FelPrueba.Modo.REAL, FelPrueba.leer(conexion, 1).modo);
    }

    @Test
    public void sinFilaEsReal() throws Exception {
        crearTabla();
        sql("INSERT INTO api_fel_prueba (IdEmpresa, Modo) VALUES (2, 'SIMULADO')");
        assertEquals(FelPrueba.Modo.REAL, FelPrueba.leer(conexion, 1).modo);
    }

    @Test
    public void modoSeNormaliza() throws Exception {
        crearTabla();
        sql("INSERT INTO api_fel_prueba (IdEmpresa, Modo) VALUES (1, ' simulado')");
        assertEquals(FelPrueba.Modo.SIMULADO, FelPrueba.leer(conexion, 1).modo);
    }

    @Test
    public void modoInvalidoEs400() throws Exception {
        crearTabla();
        sql("INSERT INTO api_fel_prueba (IdEmpresa, Modo) VALUES (1, 'OTRO')");
        try {
            FelPrueba.leer(conexion, 1);
            fail("Debió rechazar el modo");
        } catch (IllegalArgumentException excepcion) {
            assertEquals("Configuración FEL de prueba inválida: Modo", excepcion.getMessage());
        }
    }

    @Test
    public void pruebaIncompletaIndicaCampo() throws Exception {
        crearTabla();
        sql("INSERT INTO api_fel_prueba (IdEmpresa, Modo, Nit, UsuarioApi) VALUES (1, 'PRUEBA', '92000', 'usuario')");
        FelPrueba.Configuracion configuracion = FelPrueba.leer(conexion, 1);
        assertEquals(FelPrueba.Modo.PRUEBA, configuracion.modo);
        try {
            configuracion.exigirCompleta();
            fail("Debió exigir LlaveApi");
        } catch (IllegalArgumentException excepcion) {
            assertEquals("Configuración FEL de prueba incompleta: LlaveApi", excepcion.getMessage());
        }
    }

    @Test
    public void certificadoSimuladoEsValido() {
        CertificacionResultado resultado = FelPrueba.certificadoSimulado("1202611180001");
        assertEquals(CertificacionResultado.Tipo.CERTIFICADA, resultado.tipo);
        JSONObject json = new JSONObject(resultado.respuesta);
        CertificacionResultado.validarDte(json);
        assertEquals("SIMULADO", json.getString("serie"));
        assertEquals("SIMULADO", json.getString("origen"));
        assertEquals(1202611180001L, json.getLong("numero"));
    }

    @Test
    public void pdfSimuladoEsPdf() {
        String pdf = FelPrueba.pdfSimulado("1202611180001", UUID.randomUUID().toString(), "Cliente A", new BigDecimal("112.00"));
        assertNotNull(pdf);
        byte[] bytes = Base64.getDecoder().decode(pdf);
        assertTrue(new String(bytes, 0, 5, StandardCharsets.ISO_8859_1).equals("%PDF-"));
    }
}
