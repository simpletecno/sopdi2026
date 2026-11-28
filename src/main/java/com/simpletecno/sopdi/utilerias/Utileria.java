package com.simpletecno.sopdi.utilerias;

import com.vaadin.data.util.IndexedContainer;
import com.vaadin.ui.Grid;

import java.math.BigDecimal;
import java.net.InetAddress;
import java.sql.Connection;
import java.sql.SQLException;
import java.text.DecimalFormat;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Clase Utileria, contiene varios metodos utiles para el programa.
 *
 * <p>El código por tema vive ahora en clases propias y aquí solo quedan métodos que
 * delegan en ellas, para no romper a quienes ya usan Utileria. Código nuevo debe usar
 * directamente: {@link Fechas}, {@link Numeros}, {@link CodigoPartida}, {@link FiltrosGrid}.</p>
 *
 * <p>Lo propio de Utileria: referencia/autorización de instancia, rellenaString,
 * escribirLog, código postal, UUID, IP local y limpieza de caracteres.</p>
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

    // ---------- Códigos de partida: código nuevo debe usar CodigoPartida directamente ----------

    /** Ver {@link CodigoPartida#consultarCorrelativoActual}. */
    public static int consultarCorrelativoActual(Connection conn, String idEmpresa, Date fecha, int tipo) {
        return CodigoPartida.consultarCorrelativoActual(conn, idEmpresa, fecha, tipo);
    }

    /** Ver {@link CodigoPartida#resetearCorrelativo}. */
    public static void resetearCorrelativo(Connection conn, String idEmpresa, Date fecha, int tipo)
            throws SQLException {
        CodigoPartida.resetearCorrelativo(conn, idEmpresa, fecha, tipo);
    }

    /** Ver {@link CodigoPartida#nextCodigoPartida}. */
    public static String nextCodigoPartida(Connection conn, String idEmpresa, Date fecha, int tipo) {
        return CodigoPartida.nextCodigoPartida(conn, idEmpresa, fecha, tipo);
    }

    /** Ver {@link CodigoPartida#nextCodigosPartida}. */
    public static String[] nextCodigosPartida(Connection conn, String idEmpresa, Date fecha, int tipo, int cantidad) {
        return CodigoPartida.nextCodigosPartida(conn, idEmpresa, fecha, tipo, cantidad);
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