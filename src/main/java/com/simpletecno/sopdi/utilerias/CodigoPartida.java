package com.simpletecno.sopdi.utilerias;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;

/**
 * Correlativos y códigos de partida contable (tabla {@code folio_codigo_partida}).
 * Movido sin cambios desde {@link Utileria}; los métodos de {@link Utileria}
 * con el mismo nombre delegan aquí.
 */
public final class CodigoPartida {

    // Zona horaria explícita para evitar corrimientos de día
    private static final ZoneId ZONE_GT = ZoneId.of("America/Guatemala");
    private static final DateTimeFormatter FMT_BASICO = DateTimeFormatter.BASIC_ISO_DATE; // "YYYYMMDD"

    private CodigoPartida() {
    }

    /**
     * Genera el siguiente {@code codigoPartida} de forma atómica para la tupla
     * ({@code idEmpresa}, {@code fecha}, {@code tipo}).
     *
     * <p><b>Formato del código</b>:
     * <pre>{idEmpresa}{YYYYMMDD}{tipo}{correlativo(3 dígitos)}</pre>
     * Ejemplo: {@code 12 20250908 0 001} → {@code 1220250908001}
     * </p>
     *
     * <p><b>Importante</b>:
     * usa la <b>misma Connection</b> para el {@code UPDATE ... LAST_INSERT_ID(...)}
     * y para el {@code SELECT LAST_INSERT_ID()} o el valor no será el esperado.</p>
     *
     * @param conn      Conexión JDBC abierta (no se cierra dentro del método).
     * @param idEmpresa Identificador numérico de la empresa.
     * @param fecha     Fecha tipo Date.
     * @param tipo      Tipo numérico de 1 dígito (rango esperado: 0..9).
     * @return Código generado con el formato indicado.
     * @throws IllegalArgumentException si la fecha no tiene un formato válido o {@code tipo} no está en 0..9.
     * @throws RuntimeException         si ocurre un error SQL o si el correlativo excede 999.
     */
    /**
     * Devuelve el valor actual del correlativo para (empresa, fecha, tipo) SIN incrementarlo.
     * Retorna 0 si no existe todavía la fila (nunca se ha usado hoy).
     */
    public static int consultarCorrelativoActual(Connection conn, String idEmpresa, Date fecha, int tipo) {
        LocalDate ld = (fecha instanceof java.sql.Date)
                ? ((java.sql.Date) fecha).toLocalDate()
                : fecha.toInstant().atZone(ZONE_GT).toLocalDate();
        String fecha8 = ld.format(FMT_BASICO);
        String sql = "SELECT COALESCE(MAX(Valor),0) FROM folio_codigo_partida"
                + " WHERE IdEmpresa=? AND Fecha=? AND Tipo=?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, idEmpresa);
            ps.setString(2, fecha8);
            ps.setInt(3, tipo);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        } catch (SQLException e) {
            return 0;
        }
    }

    /**
     * Elimina el registro del correlativo para (empresa, fecha, tipo),
     * de modo que el próximo {@link #nextCodigoPartida} empiece desde 001.
     * Llamar SOLO desde herramientas administrativas o cuando se detecta overflow.
     */
    public static void resetearCorrelativo(Connection conn, String idEmpresa, Date fecha, int tipo)
            throws SQLException {
        LocalDate ld = (fecha instanceof java.sql.Date)
                ? ((java.sql.Date) fecha).toLocalDate()
                : fecha.toInstant().atZone(ZONE_GT).toLocalDate();
        String fecha8 = ld.format(FMT_BASICO);
        try (PreparedStatement ps = conn.prepareStatement(
                "DELETE FROM folio_codigo_partida WHERE IdEmpresa=? AND Fecha=? AND Tipo=?")) {
            ps.setString(1, idEmpresa);
            ps.setString(2, fecha8);
            ps.setInt(3, tipo);
            ps.executeUpdate();
        }
    }

    public static String nextCodigoPartida(Connection conn, String idEmpresa, Date fecha, int tipo) {
        if (fecha == null) throw new IllegalArgumentException("fecha null");
        validarTipoUnDigito(tipo);

        // Convertimos Date -> LocalDate -> "YYYYMMDD" (para el código y para la tabla CHAR(8))
        LocalDate ld;

        if (fecha instanceof java.sql.Date) {
            ld = ((java.sql.Date) fecha).toLocalDate();
        } else {
            ld = fecha.toInstant()
                    .atZone(ZONE_GT)
                    .toLocalDate();
        }

        String fecha8 = ld.format(FMT_BASICO);

        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO folio_codigo_partida (IdEmpresa, Fecha, Tipo, Valor) " +
                        "VALUES (?, ?, ?, LAST_INSERT_ID(1)) " +
                        "ON DUPLICATE KEY UPDATE Valor = LAST_INSERT_ID(Valor + 1)");
             PreparedStatement ps2 = conn.prepareStatement("SELECT LAST_INSERT_ID()")) {

            ps.setString(1, idEmpresa);
            ps.setString(2, fecha8);
            ps.setInt(3, tipo);
            ps.executeUpdate();

            int corr;
            try (ResultSet rs = ps2.executeQuery()) {
                if (!rs.next()) throw new SQLException("LAST_INSERT_ID() vacío");
                corr = rs.getInt(1);
            }
            if (corr > 999) {
                throw new IllegalStateException("Correlativo excede 999 (empresa=" + idEmpresa +
                        ", fecha=" + fecha8 + ", tipo=" + tipo + ", corr=" + corr + " )");
            }

            return idEmpresa + fecha8 + tipo + String.format("%03d", corr);

        } catch (SQLException e) {
            throw new RuntimeException("Error SQL generando codigoPartida", e);
        }
    }

    /**
     * Reserva de forma atómica {@code cantidad} correlativos consecutivos para la tupla
     * ({@code idEmpresa}, {@code fecha}, {@code tipo}) y devuelve el arreglo de
     * {@code codigoPartida} ya formateados.
     *
     * <p>Útil cuando necesitas varios códigos seguidos (por ejemplo, Anticipo y Cuota).
     * Internamente, hace un incremento en bloque ({@code Valor += cantidad}) y devuelve
     * los códigos resultantes en orden ascendente.</p>
     *
     * <p><b>Formato del código</b>:
     * <pre>{idEmpresa}{YYYYMMDD}{tipo}{correlativo(3 dígitos)}</pre>
     * </p>
     *
     * <p><b>Notas</b>:
     * <ul>
     *   <li>Debe existir la tabla de folios indicada en la documentación de la clase.</li>
     *   <li>Se requiere usar la <b>misma Connection</b> para el {@code UPDATE ... LAST_INSERT_ID(...)}
     *       y el {@code SELECT LAST_INSERT_ID()}.</li>
     *   <li>Si el último correlativo supera 999 se lanza excepción (el formato actual contempla 3 dígitos).</li>
     * </ul>
     * </p>
     *
     * @param conn      Conexión JDBC abierta (no se cierra dentro del método).
     * @param idEmpresa Identificador numérico de la empresa.
     * @param fecha     Fecha tipo Date.
     * @param tipo      Tipo numérico de 1 dígito (rango esperado: 0..9).
     * @param cantidad  Cantidad de códigos a reservar (mayor o igual que 1).
     * @return Arreglo con {@code cantidad} códigos en orden ascendente.
     * @throws IllegalArgumentException si la fecha/tipo no son válidos o {@code cantidad} &lt; 1.
     * @throws RuntimeException         si ocurre un error SQL o si el correlativo excede 999.
     *                                  dc
     */
    public static String[] nextCodigosPartida(Connection conn, String idEmpresa, Date fecha, int tipo, int cantidad) {
        if (fecha == null) throw new IllegalArgumentException("fecha null");
        if (cantidad <= 0) throw new IllegalArgumentException("cantidad debe ser > 0");
        validarTipoUnDigito(tipo);

        LocalDate ld;

        if (fecha instanceof java.sql.Date) {
            ld = ((java.sql.Date) fecha).toLocalDate();
        } else {
            ld = fecha.toInstant()
                    .atZone(ZONE_GT)
                    .toLocalDate();
        }

        String fecha8 = ld.format(FMT_BASICO);

        try (PreparedStatement psEnsure = conn.prepareStatement(
                "INSERT INTO folio_codigo_partida (IdEmpresa, Fecha, Tipo, Valor) " +
                        "VALUES (?, ?, ?, 1) " +
                        "ON DUPLICATE KEY UPDATE Valor = LAST_INSERT_ID(Valor + 1)");
             PreparedStatement psBump = conn.prepareStatement(
                     "UPDATE folio_codigo_partida SET Valor = LAST_INSERT_ID(Valor + ?) WHERE IdEmpresa=? AND Fecha=? AND Tipo=?");
             PreparedStatement psGet = conn.prepareStatement("SELECT LAST_INSERT_ID()")) {

            // Crea la fila si no existe
            psEnsure.setString(1, idEmpresa);
            psEnsure.setString(2, fecha8);          // <-- Si tu columna es DATE: usa psEnsure.setDate(2, java.sql.Date.valueOf(ld));
            psEnsure.setInt(3, tipo);
            psEnsure.executeUpdate();

            // Incremento atómico por 'cantidad'
            psBump.setInt(1, cantidad);
            psBump.setString(2, idEmpresa);
            psBump.setString(3, fecha8);            // <-- Si tu columna es DATE: usa psBump.setDate(3, java.sql.Date.valueOf(ld));
            psBump.setInt(4, tipo);
            psBump.executeUpdate();

            int ultimo;
            try (ResultSet rs = psGet.executeQuery()) {
                rs.next();
                ultimo = rs.getInt(1);
            }

            if (ultimo > 999) {
                throw new IllegalStateException("Correlativo excede 999 (empresa=" + idEmpresa +
                        ", fecha=" + fecha8 + ", tipo=" + tipo + ")");
            }

            String prefijo = idEmpresa + fecha8 + tipo;
            String[] codigos = new String[cantidad];
            for (int i = 0; i < cantidad; i++) {
                int corr = ultimo - (cantidad - 1 - i);
                codigos[i] = prefijo + String.format("%03d", corr);
            }
            return codigos;

        } catch (SQLException e) {
            throw new RuntimeException("Error SQL generando códigos", e);
        }
    }
    // ---------- Helpers ----------

    /**
     * En tu formato actual 'tipo' es 1 dígito (0..9).
     */
    private static void validarTipoUnDigito(int tipo) {
        if (tipo < 0 || tipo > 9) {
            throw new IllegalArgumentException("Tipo debe ser un dígito 0..9. Valor=" + tipo);
        }
    }
}
