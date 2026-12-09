package com.simpletecno.sopdi.extras.infile;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.Date;

/**
 * Acceso JDBC a certificado_fel_infile: una fila por envio, creada como ENVIANDO y actualizada con el resultado.
 */
public final class CertificadoFelRepositorio {

    private CertificadoFelRepositorio() {
    }

    /**
     * CodigoPartida de un envio del mismo documento que impide reenviarlo, o null si no hay: ENVIANDO/INDETERMINADA,
     * o certificado (INGRESADO/ANULADO) desde una pantalla y todavia sin contabilizar. Este ultimo caso tambien
     * bloquea un documento distinto con la misma empresa, tipo, NIT, monto y referencia hasta que se resuelva la
     * contabilidad pendiente (costo aceptado). Las filas sin Pantalla (historicas o de la API) no bloquean.
     */
    public static String bloqueante(Connection cnx, IntentoFel i) throws SQLException {
        // Comparacion NULL-segura (equivale a <=>), portable a H2 de las pruebas.
        String sql = "SELECT CodigoPartida FROM certificado_fel_infile"
                + " WHERE IdEmpresa = ? AND (Estado IN ('ENVIANDO','INDETERMINADA')"
                + " OR (Estado IN ('INGRESADO','ANULADO') AND ContabilizadoEn IS NULL AND Pantalla IS NOT NULL))"
                + " AND TipoDocumento = ?"
                + " AND NitReceptor " + (i.nitReceptor == null ? "IS NULL" : "= ?") + " AND Monto = ?"
                + " AND UuidReferencia " + (i.uuidReferencia == null ? "IS NULL" : "= ?") + " LIMIT 1";
        try (PreparedStatement ps = cnx.prepareStatement(sql)) {
            int n = 1;
            ps.setString(n++, i.idEmpresa);
            ps.setString(n++, i.tipoDocumento);
            if (i.nitReceptor != null) {
                ps.setString(n++, i.nitReceptor);
            }
            ps.setBigDecimal(n++, monto(i.monto));
            if (i.uuidReferencia != null) {
                ps.setString(n++, i.uuidReferencia);
            }
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    /** Inserta la fila ENVIANDO y devuelve su Id. */
    public static long registrarEnvio(Connection cnx, IntentoFel i) throws SQLException {
        String sql = "INSERT INTO certificado_fel_infile (FechaCertificacion, Estado, CodigoPartida, IdEmpresa,"
                + " Pantalla, TipoDocumento, NitReceptor, Monto, UuidReferencia, IdUsuario)"
                + " VALUES (NULL, 'ENVIANDO', ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = cnx.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, i.identificador);
            ps.setString(2, i.idEmpresa);
            ps.setString(3, i.pantalla);
            ps.setString(4, i.tipoDocumento);
            ps.setString(5, i.nitReceptor);
            ps.setBigDecimal(6, monto(i.monto));
            ps.setString(7, i.uuidReferencia);
            ps.setInt(8, i.idUsuario);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    return rs.getLong(1);
                }
            }
        }
        throw new SQLException("No se obtuvo el Id del registro FEL");
    }

    /** Guarda el resultado del envio en la misma fila. */
    public static void registrarResultado(Connection cnx, long id, IntentoFel i, CertificacionResultado r,
                                          InfileClient c) throws SQLException {
        boolean certificada = r.tipo == CertificacionResultado.Tipo.CERTIFICADA;
        String estado;
        switch (r.tipo) {
            case CERTIFICADA:
                estado = i.estadoCertificado;
                break;
            case RECHAZADA:
                estado = "RECHAZADA";
                break;
            case INDETERMINADA:
                estado = "INDETERMINADA";
                break;
            default:
                estado = "NO_ENVIADA";
        }
        String uuid = certificada ? c.getUUID() : null;
        if (uuid != null && uuid.isEmpty()) {
            uuid = null;
        }
        String sql = "UPDATE certificado_fel_infile SET Estado = ?, HttpStatus = ?, JsonResponse = ?, XmlEnviado = ?,"
                + " Error = ?, Origen = ?, Descripcion = ?, Saldo = ?, Creditos = ?, AlertasInfile = ?, AlertasSat = ?,"
                + " InformacionAdicional = ?, FechaEmision = ?, UUID = ?, Serie = ?, Numero = ?, FechaCertificacion = ?"
                + " WHERE Id = ? AND IdEmpresa = ?";
        try (PreparedStatement ps = cnx.prepareStatement(sql)) {
            ps.setString(1, estado);
            int http = c.getUltimoHttp();
            if (http == 0) {
                ps.setNull(2, Types.INTEGER);
            } else {
                ps.setInt(2, http);
            }
            ps.setString(3, r.respuesta);
            ps.setString(4, c.getUltimoXml());
            ps.setString(5, c.getUltimoError());
            ps.setString(6, recortar(c.getOrigen(), 64));
            ps.setString(7, recortar(c.getDescripcion(), 255));
            ps.setString(8, c.getSaldo());
            ps.setString(9, c.getCreditos());
            ps.setInt(10, c.getAlertasInfile() ? 1 : 0);
            ps.setInt(11, c.getAlertasSAT() ? 1 : 0);
            ps.setString(12, c.getInformacionAdicional());
            ps.setTimestamp(13, timestamp(c.getFechaHoraEmision()));
            ps.setString(14, uuid);
            ps.setString(15, certificada ? c.getSerie() : null);
            if (certificada) {
                ps.setLong(16, c.getNumero());
            } else {
                ps.setNull(16, Types.BIGINT);
            }
            ps.setTimestamp(17, certificada ? timestamp(c.getFechaHoraCertificacion()) : null);
            ps.setLong(18, id);
            ps.setString(19, i.idEmpresa);
            if (ps.executeUpdate() == 0) {
                throw new SQLException("Registro FEL " + id + " no encontrado");
            }
        }
    }

    /** ContabilizadoEn = NOW() solo para documentos validos (INGRESADO/ANULADO). */
    public static void marcarContabilizado(Connection cnx, long id) throws SQLException {
        String sql = "UPDATE certificado_fel_infile SET ContabilizadoEn = NOW()"
                + " WHERE Id = ? AND Estado IN ('INGRESADO','ANULADO')";
        try (PreparedStatement ps = cnx.prepareStatement(sql)) {
            ps.setLong(1, id);
            ps.executeUpdate();
        }
    }

    private static BigDecimal monto(BigDecimal m) {
        return m == null ? null : m.setScale(2, java.math.RoundingMode.HALF_UP);
    }

    private static Timestamp timestamp(Date d) {
        return d == null ? null : new Timestamp(d.getTime());
    }

    private static String recortar(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max);
    }
}
