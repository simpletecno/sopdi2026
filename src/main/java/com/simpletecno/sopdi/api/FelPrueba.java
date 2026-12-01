package com.simpletecno.sopdi.api;

import com.itextpdf.text.Document;
import com.itextpdf.text.Font;
import com.itextpdf.text.Paragraph;
import com.itextpdf.text.pdf.PdfWriter;
import com.simpletecno.sopdi.extras.infile.CertificacionResultado;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.sql.*;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Modo de certificación FEL del API por empresa, configurado en la tabla
 * opcional api_fel_prueba (ver api_fel_prueba_setup.sql). Sin tabla o sin
 * fila para la empresa se usa REAL, el comportamiento de producción.
 */
public final class FelPrueba {
    private static final Logger LOG = Logger.getLogger(FelPrueba.class.getName());
    private static final String TABLA = "api_fel_prueba";

    public enum Modo { REAL, PRUEBA, SIMULADO }

    public static final class Configuracion {
        public static final Configuracion REAL = new Configuracion(Modo.REAL, "", "", "", "", "");

        public final Modo modo;
        public final String nit;
        public final String usuarioApi;
        public final String llaveApi;
        public final String usuarioFirma;
        public final String llaveFirma;

        Configuracion(Modo modo, String nit, String usuarioApi, String llaveApi, String usuarioFirma, String llaveFirma) {
            this.modo = modo;
            this.nit = nit;
            this.usuarioApi = usuarioApi;
            this.llaveApi = llaveApi;
            this.usuarioFirma = usuarioFirma;
            this.llaveFirma = llaveFirma;
        }

        /** Para PRUEBA exige NIT y las cuatro credenciales; indica el primer campo vacío. */
        public void exigirCompleta() {
            String[][] campos = {{"Nit", nit}, {"UsuarioApi", usuarioApi}, {"LlaveApi", llaveApi},
                    {"UsuarioFirma", usuarioFirma}, {"LlaveFirma", llaveFirma}};
            for (String[] campo : campos) {
                if (campo[1].isBlank()) {
                    throw new IllegalArgumentException("Configuración FEL de prueba incompleta: " + campo[0]);
                }
            }
        }
    }

    private FelPrueba() {
    }

    /**
     * Resuelve el modo de la empresa. Los errores SQL se propagan: una falla de
     * la base nunca se interpreta como REAL.
     */
    public static Configuracion leer(Connection conexion, long idEmpresa) throws SQLException {
        if (!existeTabla(conexion)) {
            return Configuracion.REAL;
        }
        try (PreparedStatement sentencia = conexion.prepareStatement(
                "SELECT Modo,Nit,UsuarioApi,LlaveApi,UsuarioFirma,LlaveFirma FROM " + TABLA + " WHERE IdEmpresa=?")) {
            sentencia.setLong(1, idEmpresa);
            try (ResultSet fila = sentencia.executeQuery()) {
                if (!fila.next()) {
                    return Configuracion.REAL;
                }
                String valor = texto(fila.getString("Modo")).toUpperCase(Locale.ROOT);
                Modo modo;
                if ("PRUEBA".equals(valor)) {
                    modo = Modo.PRUEBA;
                } else if ("SIMULADO".equals(valor)) {
                    modo = Modo.SIMULADO;
                } else {
                    throw new IllegalArgumentException("Configuración FEL de prueba inválida: Modo");
                }
                return new Configuracion(modo, texto(fila.getString("Nit")), texto(fila.getString("UsuarioApi")),
                        texto(fila.getString("LlaveApi")), texto(fila.getString("UsuarioFirma")), texto(fila.getString("LlaveFirma")));
            }
        }
    }

    private static boolean existeTabla(Connection conexion) throws SQLException {
        DatabaseMetaData metadatos = conexion.getMetaData();
        // MariaDB guarda el nombre en minúsculas; H2 (pruebas) en mayúsculas.
        for (String nombre : new String[]{TABLA, TABLA.toUpperCase(Locale.ROOT)}) {
            try (ResultSet tablas = metadatos.getTables(conexion.getCatalog(), null, nombre, new String[]{"TABLE"})) {
                if (tablas.next()) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String texto(String valor) {
        return valor == null ? "" : valor.trim();
    }

    /** Certificación inventada que satisface CertificacionResultado.validarDte. No se comunica con INFILE. */
    public static CertificacionResultado certificadoSimulado(String codigoPartida) {
        JSONObject respuesta = new JSONObject()
                .put("resultado", true)
                .put("uuid", UUID.randomUUID().toString())
                .put("serie", "SIMULADO")
                .put("numero", Long.parseLong(codigoPartida))
                .put("fecha", OffsetDateTime.now(ZoneId.of("America/Guatemala")).toString())
                .put("origen", "SIMULADO")
                .put("descripcion", "Certificación simulada; sin validez fiscal");
        return new CertificacionResultado(CertificacionResultado.Tipo.CERTIFICADA, respuesta.toString());
    }

    /** PDF de una página, en Base64 estándar, marcado como simulado. Null si no se pudo generar. */
    public static String pdfSimulado(String codigoPartida, String uuid, String cliente, BigDecimal monto) {
        try (ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            Document documento = new Document();
            PdfWriter.getInstance(documento, salida);
            documento.open();
            documento.add(new Paragraph("SIMULADO – SIN VALIDEZ FISCAL", new Font(Font.FontFamily.HELVETICA, 18, Font.BOLD)));
            documento.add(new Paragraph("Documento generado en modo SIMULADO; no fue certificado ante INFILE ni la SAT."));
            documento.add(new Paragraph("Código de partida: " + codigoPartida));
            documento.add(new Paragraph("UUID: " + uuid));
            documento.add(new Paragraph("Cliente: " + cliente));
            documento.add(new Paragraph("Monto: Q " + (monto == null ? "" : monto.toPlainString())));
            documento.close();
            return Base64.getEncoder().encodeToString(salida.toByteArray());
        } catch (Exception excepcion) {
            LOG.log(Level.WARNING, "No se pudo generar el PDF simulado", excepcion);
            return null;
        }
    }
}
