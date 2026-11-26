package com.simpletecno.sopdi.utilerias;

import com.vaadin.data.util.IndexedContainer;
import com.vaadin.data.util.filter.SimpleStringFilter;
import com.vaadin.ui.ComboBox;
import com.vaadin.ui.Grid;
import com.vaadin.ui.TextField;
import com.vaadin.ui.themes.ValoTheme;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.InetAddress;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.text.DecimalFormat;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Clase Utileria, contiene varios metodos utiles para el programa, como la
 * obtencion de fechas en formatos especiales.
 *
 * @author (jaguirre )
 */
public class Utileria {

    /** Mismo objeto que {@link Numeros#numberFormatMoney}. Código nuevo: usar Numeros. */
    public static DecimalFormat numberFormatMoney = Numeros.numberFormatMoney;
    /** Mismo objeto que {@link Numeros#numberFormatEntero}. Código nuevo: usar Numeros. */
    public static DecimalFormat numberFormatEntero = Numeros.numberFormatEntero;
    /** Mismo objeto que {@link Numeros#numberFormatSimple}. Código nuevo: usar Numeros. */
    public static DecimalFormat numberFormatSimple = Numeros.numberFormatSimple;

    // Zona horaria explícita para evitar corrimientos de día
    private static final ZoneId ZONE_GT = ZoneId.of("America/Guatemala");
    private static final DateTimeFormatter FMT_BASICO = DateTimeFormatter.BASIC_ISO_DATE; // "YYYYMMDD"


    private String referencia = "";

    private static final Map<Integer, String> codigosPostales = new HashMap<>();

    static {
        codigosPostales.put(1, "01001");
        codigosPostales.put(2, "01002");
        codigosPostales.put(3, "01003");
        codigosPostales.put(4, "01004");
        codigosPostales.put(5, "01005");
        codigosPostales.put(6, "01006");
        codigosPostales.put(7, "01007");
        codigosPostales.put(8, "01008");
        codigosPostales.put(9, "01009");
        codigosPostales.put(10, "01010");
        codigosPostales.put(11, "01011");
        codigosPostales.put(12, "01012");
        codigosPostales.put(13, "01013");
        codigosPostales.put(14, "01014");
        codigosPostales.put(15, "01015");
        codigosPostales.put(16, "01016");
        codigosPostales.put(17, "01017");
        codigosPostales.put(18, "01018");
        codigosPostales.put(19, "01019");
        codigosPostales.put(21, "01021");
    }

    /**
     * Obtiene el código postal correspondiente a una dirección de Guatemala.
     *
     * @param direccion Cadena de texto que representa la dirección (ej. "Zona 16 Santa Rosita").
     * @return Código postal correspondiente a la zona detectada o un mensaje de error si no se encuentra.
     */
    public static String obtenerCodigoPostal(String direccion) {
        direccion = direccion.toLowerCase();

        // Regex para capturar "zona 16", "z 16", "zona16", "z16"
        Pattern pattern = Pattern.compile("\\b(?:zona|z)\\s*([0-9]{1,2})\\b", Pattern.CASE_INSENSITIVE);

        Matcher matcher = pattern.matcher(direccion);

        if (matcher.find()) {
            try {
                int zona = Integer.parseInt(matcher.group(1));
                if (codigosPostales.containsKey(zona)) {
                    return codigosPostales.get(zona);
                }
            } catch (NumberFormatException e) {
                return "01001";
            }
        }

        return "01001";
    }

    @Override
    public boolean equals(Object o) {
        if (o == null || getClass() != o.getClass()) return false;
        Utileria utileria = (Utileria) o;
        return Objects.equals(referencia, utileria.referencia);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(referencia);
    }

    /**
     *
     */
    public Utileria() {

        java.util.GregorianCalendar today = new java.util.GregorianCalendar();
        int x = new Double(Math.random() * 999).intValue();

        referencia = String.valueOf(today.get(java.util.GregorianCalendar.YEAR)).substring(2);
        referencia += String.format("%03d", today.get(java.util.GregorianCalendar.DAY_OF_YEAR));
        referencia += String.format("%02d", today.get(java.util.GregorianCalendar.HOUR_OF_DAY));
        referencia += String.format("%02d", today.get(java.util.GregorianCalendar.MINUTE));
        referencia += String.format("%03d", x);
    }

    public Utileria(int inicial) {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();
        int x = new Double(Math.random() * inicial).intValue();

        referencia = String.valueOf(today.get(java.util.GregorianCalendar.YEAR)).substring(2);
        referencia += String.format("%03d", today.get(java.util.GregorianCalendar.DAY_OF_YEAR));
        referencia += String.format("%02d", today.get(java.util.GregorianCalendar.HOUR_OF_DAY));
        referencia += String.format("%02d", today.get(java.util.GregorianCalendar.MINUTE));
        referencia += String.format("%03d", x);
    }

    // ---------- Números: código nuevo debe usar Numeros directamente ----------

    /** Ver {@link Numeros#format(Double)}. */
    public static String format(Double numero) {
        return Numeros.format(numero);
    }

    /** Ver {@link Numeros#format(BigDecimal)}. */
    public static String format(BigDecimal numero) {
        return Numeros.format(numero);
    }

    /** Ver {@link Numeros#formatSimple(Double)}. */
    public static String formatSimple(Double numero) {
        return Numeros.formatSimple(numero);
    }

    /** Ver {@link Numeros#round(Number)}. */
    public static Double round(Number n) {
        return Numeros.round(n);
    }

    /** Ver {@link Numeros#round(Number, int)}. */
    public static double round(Number n, int scale) {
        return Numeros.round(n, scale);
    }


    /**
     * Get the value of referencia
     *
     * @return the value of referencia
     */
    public String getReferencia() {
        return referencia;
    }

    public String getAutorizacion() {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();

        String autorizacion = String.valueOf(today.get(java.util.GregorianCalendar.YEAR)).substring(3, 4);
        autorizacion += rellenaString(String.valueOf(today.get(java.util.GregorianCalendar.DAY_OF_YEAR)), '0', 3, 1);
        autorizacion += String.valueOf(today.get(java.util.GregorianCalendar.HOUR_OF_DAY));
        autorizacion += String.valueOf(today.get(java.util.GregorianCalendar.MINUTE));

        return autorizacion;
    }

    /** Ver {@link Fechas#getFecha}. */
    public String getFecha() {
        return Fechas.getFecha();
    }

    /** Ver {@link Fechas#getStaticFecha}. */
    public static String getStaticFecha() {
        return Fechas.getStaticFecha();
    }

    /** Ver {@link Fechas#getStaticFecha}. */
    public static String getStaticFecha(Date dateToConvert) {
        return Fechas.getStaticFecha(dateToConvert);
    }

    /** Ver {@link Fechas#getStaticMes}. */
    public static String getStaticMes(Date dateToConvert) {
        return Fechas.getStaticMes(dateToConvert);
    }

    /** Ver {@link Fechas#getStaticAno}. */
    public static String getStaticAno(Date dateToConvert) {
        return Fechas.getStaticAno(dateToConvert);
    }

    /** Ver {@link Fechas#getStaticUltimoDiaDelMes}. */
    public static int getStaticUltimoDiaDelMes(Date dateToConvert) {
        return Fechas.getStaticUltimoDiaDelMes(dateToConvert);
    }


    /** Ver {@link Fechas#getFecha}. */
    public String getFecha(Date dateToConvert) {
        return Fechas.getFecha(dateToConvert);
    }

    /** Ver {@link Fechas#getFecha_mmddyyy}. */
    public String getFecha_mmddyyy() {
        return Fechas.getFecha_mmddyyy();
    }

    /** Ver {@link Fechas#getFechaYYYYMMDD}. */
    public String getFechaYYYYMMDD(Date dateToConvert) {
        return Fechas.getFechaYYYYMMDD(dateToConvert);
    }

    /** Ver {@link Fechas#getFechaYYYYMMDD_1}. */
    public static String getFechaYYYYMMDD_1(Date dateToConvert) {
        return Fechas.getFechaYYYYMMDD_1(dateToConvert);
    }


    /** Ver {@link Fechas#getFechaYYYYMMDDHHMMSS}. */
    public static String getFechaYYYYMMDDHHMMSS(Date dateToConvert) {
        return Fechas.getFechaYYYYMMDDHHMMSS(dateToConvert);
    }

    /** Ver {@link Fechas#getPastDate}. */
    public Date getPastDate() {
        return Fechas.getPastDate();
    }

    /** Ver {@link Fechas#getHora}. */
    public String getHora() {
        return Fechas.getHora();
    }

    /** Ver {@link Fechas#getHora_1}. */
    public static String getHora_1(Date dateToConvert) {
        return Fechas.getHora_1(dateToConvert);
    }

    /** Ver {@link Fechas#getFechaHoraFormateada}. */
    public String getFechaHoraFormateada() {
        return Fechas.getFechaHoraFormateada();
    }

    /** Ver {@link Fechas#getFechaHoraSinFormato}. */
    public String getFechaHoraSinFormato() {
        return Fechas.getFechaHoraSinFormato();
    }

    /** Ver {@link Fechas#getFechaHoraSinFormato}. */
    public String getFechaHoraSinFormato(Date laFecha) {
        return Fechas.getFechaHoraSinFormato(laFecha);
    }

    /** Ver {@link Fechas#getFechaSinFormato}. */
    public String getFechaSinFormato(Date laFecha) {
        return Fechas.getFechaSinFormato(laFecha);
    }

    /** Ver {@link Fechas#getFechaSinFormato_v2}. */
    public String getFechaSinFormato_v2(Date laFecha) {
        return Fechas.getFechaSinFormato_v2(laFecha);
    }

    /** Ver {@link Fechas#getFecha_mmyyy}. */
    public String getFecha_mmyyy(Date laFecha) {
        return Fechas.getFecha_mmyyy(laFecha);
    }

    /** Ver {@link Fechas#getPrimerDiaDelMes}. */
    public static Date getPrimerDiaDelMes() {
        return Fechas.getPrimerDiaDelMes();
    }

    /** Ver {@link Fechas#getUltimoDiaDelMes}. */
    public static Date getUltimoDiaDelMes() {
        return Fechas.getUltimoDiaDelMes();
    }

    /** Ver {@link Fechas#getPrimerDiaSemana}. */
    public static Date getPrimerDiaSemana() {
        return Fechas.getPrimerDiaSemana();
    }

    /** Ver {@link Fechas#getUltimoDiaSemana}. */
    public static Date getUltimoDiaSemana() {
        return Fechas.getUltimoDiaSemana();
    }

    /** Ver {@link Fechas#getUltimoFechaDelMes}. */
    public static Date getUltimoFechaDelMes(java.util.Date dateToConvert) {
        return Fechas.getUltimoFechaDelMes(dateToConvert);
    }

    /** Ver {@link Fechas#getFinMesDate}. */
    public static Date getFinMesDate(Date fecha) {
        return Fechas.getFinMesDate(fecha);
    }

    /** Ver {@link Fechas#getInicioMesDate}. */
    public static Date getInicioMesDate(Date fecha) {
        return Fechas.getInicioMesDate(fecha);
    }


    /** Ver {@link Fechas#getMesUltimoDia}. */
    public String getMesUltimoDia(Date dateToConvert) {
        return Fechas.getMesUltimoDia(dateToConvert);
    }

    /** Ver {@link Fechas#getUltimoDiaDelMes}. */
    public int getUltimoDiaDelMes(Date dateToConvert) {
        return Fechas.getUltimoDiaDelMes(dateToConvert);
    }

    /** Ver {@link Fechas#getPrimerDiaDelAnio}. */
    public static Date getPrimerDiaDelAnio() {
        return Fechas.getPrimerDiaDelAnio();
    }

    /**
     * Retorna la ip local
     *
     * @return la ip local
     */
    public String getLocalIpAddress() {
        String ipAddress = "";
        try {
            InetAddress ownIP = InetAddress.getLocalHost();
            ipAddress = ownIP.getHostAddress();
            //System.out.println("Identificacion de NODO " + ipAddress);
        } catch (Exception e) {
            e.printStackTrace();
        }
        return ipAddress;
    }

    /**
     * Rellena una cadena con el caracter de relleno, de una longitud dada y
     * hacia la izquierda o hacia la derecha.
     *
     * @param cadena          String con la cadena original
     * @param caracterRelleno char[1] contiene el caracter de relleno
     * @param longitud        int largo del relleno o de la cadena final...
     * @param lado            int 0=izquierda, 1=derecha
     * @return String nueva cadena de caracteres.
     */
    public String rellenaString(String cadena, char caracterRelleno, int longitud, int lado) {
        String salida = cadena;

        //Si tiene la misma longitud la devuelve
        if (salida.length() == longitud) {
            return salida;
        }
        //Si es mas larga la trunca
        if (salida.length() > longitud) {
            return salida.substring(0, longitud);
        }
        //Si es menor, entonces modificamos
        if (salida.length() < longitud) {
            if (lado == 1) {
                //	Rellenar por la derecha
                for (int k = cadena.length(); k < longitud; k++) {
                    salida = salida + caracterRelleno;
                }
            } else {
                if (lado == 0) {
                    //	Rellenar por la izquierda
                    for (int k = cadena.length(); k < longitud; k++) {
                        salida = caracterRelleno + salida;
                    }
                } else {
                    return "Lado es incorrecto";
                }
            }

            return salida;
        }
        return cadena;
    }

    /**
     * Escribe en la salida standard de JAVA o Tomcat.
     *
     * @param sessionID
     * @param eFace
     * @param textoLog
     */
    public void escribirLog(String sessionID, String eFace, String textoLog) {
        String sNuevoTexto;
        byte[] buf = new byte[1024];
        Date fechaActual;
        SimpleDateFormat formatoFechaHora;
        String fechaHoraActual;

        fechaActual = new Date();
        formatoFechaHora = new SimpleDateFormat("yyyyMMdd_HHmmss");
        fechaHoraActual = formatoFechaHora.format(fechaActual);
        String nuevoTexto = fechaHoraActual + "TellerServerWS v 1.0 (" + sessionID + " " + eFace + ") [" + textoLog + "]";

        System.out.println(nuevoTexto);

        /**
         * if(sMensaje.contains("-2|ERROR") || sMensaje.contains("-1|ERROR") ||
         * sMensaje.contains("INSERT INTO")) { EnviarCorreo enviarCorreo = new
         * EnviarCorreo(sEmailSMTP, sEmailFrom, sEmailFrom, "Error en
         * SwitchTelepin", sNuevoTexto); System.out.println("EMAIL:" +
         * sEmailSMTP + " " + sEmailFrom + " " + sMensaje);
         *
         * enviarCorreo.send(); }
         *
         */
        /**
         * try {
         *
         * MulticastSocket mServer = new MulticastSocket();
         *
         * InetAddress group = InetAddress.getByName("225.4.5.6");
         *
         * DatagramPacket packet;
         *
         * buf = sNuevoTexto.getBytes(); packet = new DatagramPacket(buf,
         * buf.length, group, 4459); * mServer.send(packet);
         *
         * }
         * catch(Exception ex1) { System.out.println("ERROR (EscribirLog(()): "
         * + ex1.getMessage().trim()); } ***
         */
    }

    /**
     * Remueve caracteres especiales newline, carriage return, tab y white
     * space, de la cadena dada.
     *
     * @param toBeEscaped string to escape
     * @return String nueva cadena de carecteres sin los caracteres especiales.
     *
     *
     */
    public static String removeFormattingCharacters(final String toBeEscaped) {
        StringBuilder escapedBuffer = new StringBuilder();
        for (int i = 0; i < toBeEscaped.length(); i++) {
            if ((toBeEscaped.charAt(i) != '\n') && (toBeEscaped.charAt(i) != '\r')
                    && (toBeEscaped.charAt(i) != '\t')) {
                escapedBuffer.append(toBeEscaped.charAt(i));
            }
        }
        String s = escapedBuffer.toString().trim();
        return s;//
        // Strings.replaceSubString(s, "\"", "")
    }

    /** Ver {@link Fechas#getFechaDDMMYYYY}. */
    public static String getFechaDDMMYYYY(Date dateToConvert) {
        return Fechas.getFechaDDMMYYYY(dateToConvert);
    }

    /** Ver {@link Fechas#getFechaDDMMYYYY_HHMM}. */
    public static String getFechaDDMMYYYY_HHMM() {
        return Fechas.getFechaDDMMYYYY_HHMM();
    }

    /** Ver {@link Fechas#getFechaDDMMYYYY_HHMM_2}. */
    public static String getFechaDDMMYYYY_HHMM_2(Date dateTime) {
        return Fechas.getFechaDDMMYYYY_HHMM_2(dateTime);
    }

    /** Ver {@link Fechas#getFechaDDMMYYYY_HHMM_SS}. */
    public static String getFechaDDMMYYYY_HHMM_SS(Date dateTime) {
        return Fechas.getFechaDDMMYYYY_HHMM_SS(dateTime);
    }

    /** Ver {@link Fechas#getFechaMMYYYY}. */
    public static String getFechaMMYYYY(Date dateTime) {
        return Fechas.getFechaMMYYYY(dateTime);
    }

    /** Ver {@link Fechas#getFechaYYYYMM}. */
    public static String getFechaYYYYMM(Date dateTime) {
        return Fechas.getFechaYYYYMM(dateTime);
    }

    /** Ver {@link Fechas#getFechaYYYY}. */
    public static String getFechaYYYY(Date dateTime) {
        return Fechas.getFechaYYYY(dateTime);
    }

    /** Ver {@link Fechas#getFechaMM}. */
    public static String getFechaMM(Date dateTime) {
        return Fechas.getFechaMM(dateTime);
    }

    /** Ver {@link Fechas#getFormatoDDMMYYYY}. */
    public static String getFormatoDDMMYYYY(String dato) {
        return Fechas.getFormatoDDMMYYYY(dato);
    }

    /** Ver {@link Fechas#getToday}. */
    public static Date getToday() {
        return Fechas.getToday();
    }

    /** Ver {@link Fechas#getTomorrow}. */
    public static Date getTomorrow() {
        return Fechas.getTomorrow();
    }

    /** Ver {@link Fechas#getTomorrow}. */
    public static Date getTomorrow(Date today) {
        return Fechas.getTomorrow(today);
    }

    /** Ver {@link Fechas#getYesterday}. */
    public static Date getYesterday(Date today) {
        return Fechas.getYesterday(today);
    }

    /** Ver {@link Fechas#esMayorIgualHoy}. */
    public static boolean esMayorIgualHoy(Date date) {
        return Fechas.esMayorIgualHoy(date);
    }

    // ---------- Filtros de Grid: código nuevo debe usar FiltrosGrid directamente ----------

    /** Ver {@link FiltrosGrid#addTextFilter}. */
    public static void addTextFilter(Grid.HeaderRow filterRow, String property, IndexedContainer container, int size) {
        FiltrosGrid.addTextFilter(filterRow, property, container, size);
    }

    /** Ver {@link FiltrosGrid#addComboFilter}. */
    public static void addComboFilter(Grid.HeaderRow filterRow, String property, IndexedContainer container) {
        FiltrosGrid.addComboFilter(filterRow, property, container);
    }

    public static String getUUID() {
        UUID uuid = UUID.randomUUID();
        return uuid.toString();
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

    public static String getUUID_2() {
        UUID uuid = UUID.randomUUID();
        return uuid.toString();
    }

    /** Ver {@link Fechas#antiguedad}. */
    public static int antiguedad(java.util.Date fechaAntes) {
        return Fechas.antiguedad(fechaAntes);
    }


}