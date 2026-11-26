package com.simpletecno.sopdi.utilerias;

import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.Locale;

/**
 * Formatos y cálculos de fechas. Movido sin cambios desde {@link Utileria}
 * (los métodos que allí eran de instancia aquí son static); los métodos de
 * {@link Utileria} con el mismo nombre delegan aquí.
 *
 * <p>Ojo: casi todos usan la zona horaria por defecto de la JVM.</p>
 */
public final class Fechas {

    private Fechas() {
    }

    /**
     * Retorna la fecha del sistema en formato yyyy/mm/dd
     *
     * @return la fecha del sistema en formato yyyy/mm/dd
     */
    public static String getFecha() {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();

        String fecha;
        fecha = String.format("%04d", today.get(java.util.GregorianCalendar.YEAR));
        fecha += "/";
        fecha += String.format("%02d", (today.get(java.util.GregorianCalendar.MONTH) + 1));
        fecha += "/";
        fecha += String.format("%02d", today.get(java.util.GregorianCalendar.DAY_OF_MONTH));

        return fecha;
    }

    public static String getStaticFecha() {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();

        String fecha;

        fecha = String.format("%02d", today.get(java.util.GregorianCalendar.DAY_OF_MONTH));
        fecha += "/";
        fecha += String.format("%02d", (today.get(java.util.GregorianCalendar.MONTH) + 1));
        fecha += "/";
        fecha += String.format("%04d", today.get(java.util.GregorianCalendar.YEAR));

        return fecha;
    }

    /**
     * Retorna un string dd/mm/yyyy conteniendo el valor dateToConvert enviado
     * dd/mm/yy
     *
     * @return la fecha del sistema en formato dd/mm/yy
     */
    public static String getStaticFecha(Date dateToConvert) {
        if (dateToConvert == null) return "";

        java.util.GregorianCalendar today = new java.util.GregorianCalendar();
        today.setTime(dateToConvert);

        String fecha;
        fecha = String.format("%02d", today.get(java.util.GregorianCalendar.DAY_OF_MONTH));
        fecha += "/";
        fecha += String.format("%02d", (today.get(java.util.GregorianCalendar.MONTH) + 1));
        fecha += "/";
        fecha += String.format("%04d", today.get(java.util.GregorianCalendar.YEAR));

        return fecha;
    }

    public static String getStaticMes(Date dateToConvert) {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();
        today.setTime(dateToConvert);
        return String.format("%02d", (today.get(java.util.GregorianCalendar.MONTH) + 1));
    }

    public static String getStaticAno(Date dateToConvert) {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();
        today.setTime(dateToConvert);
        return String.format("%04d", today.get(java.util.GregorianCalendar.YEAR));
    }

    public static int getStaticUltimoDiaDelMes(Date dateToConvert) {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();
        today.setTime(dateToConvert);

        return today.getActualMaximum(java.util.GregorianCalendar.DAY_OF_MONTH);
    }

    /**
     * Retorna un string dd/mm/yyyy conteniendo el valor dateToConvert enviado
     * dd/mm/yy
     *
     * @return la fecha del sistema en formato dd/mm/yy
     */
    public static String getFecha(Date dateToConvert) {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();
        today.setTime(dateToConvert);

        String fecha;
        fecha = String.format("%02d", today.get(java.util.GregorianCalendar.DAY_OF_MONTH));
        fecha += "/";
        fecha += String.format("%02d", (today.get(java.util.GregorianCalendar.MONTH) + 1));
        fecha += "/";
        fecha += String.format("%04d", today.get(java.util.GregorianCalendar.YEAR));

        return fecha;
    }

    /**
     * Retorna un string mm/dd/yyyy conteniendo el valor dateToConvert enviado
     * mm/dd/yyyy
     *
     * @return la fecha del sistema en formato mm/dd/yyyy
     */
    public static String getFecha_mmddyyy() {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();
        today.setTime(new Date());

        String fecha = "";
        fecha = String.format("%02d", (today.get(java.util.GregorianCalendar.MONTH) + 1));
        fecha += "/";
        fecha += String.format("%02d", today.get(java.util.GregorianCalendar.DAY_OF_MONTH));
        fecha += "/";
        fecha += String.format("%04d", today.get(java.util.GregorianCalendar.YEAR));

        return fecha;
    }

    /**
     * Retorna un string yyyy/mm/dd conteniendo el valor dateToConvert enviado
     * dd/mm/yy
     *
     * @return la fecha en formato yyyy/mm/dd
     */
    public static String getFechaYYYYMMDD(Date dateToConvert) {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();
        today.setTime(dateToConvert);

        String fecha;
        fecha = String.format("%04d", today.get(java.util.GregorianCalendar.YEAR));
        fecha += "/";
        fecha += String.format("%02d", (today.get(java.util.GregorianCalendar.MONTH) + 1));
        fecha += "/";
        fecha += String.format("%02d", today.get(java.util.GregorianCalendar.DAY_OF_MONTH));

        return fecha;
    }

    /**
     * Retorna un string yyyy-mm-dd conteniendo el valor dateToConvert enviado
     * dd-mm-yy
     *
     * @param dateToConvert
     * @return la fecha en formato yyyy-mm-dd
     */
    public static String getFechaYYYYMMDD_1(Date dateToConvert) {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();
        today.setTime(dateToConvert);

        String fecha;
        fecha = String.format("%04d", today.get(java.util.GregorianCalendar.YEAR));
        fecha += "-";
        fecha += String.format("%02d", (today.get(java.util.GregorianCalendar.MONTH) + 1));
        fecha += "-";
        fecha += String.format("%02d", today.get(java.util.GregorianCalendar.DAY_OF_MONTH));

        return fecha;
    }

    /**
     * Retorna un string yyyy-mm-dd HH:MM:SS conteniendo el valor dateToConvert
     *
     * @param dateToConvert
     * @return la fecha en formato yyyy-mm-dd HH:MM:SS
     */
    public static String getFechaYYYYMMDDHHMMSS(Date dateToConvert) {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();
        today.setTime(dateToConvert);

        String fechaHora;
        fechaHora = String.format("%04d", today.get(java.util.GregorianCalendar.YEAR));
        fechaHora += "-";
        fechaHora += String.format("%02d", (today.get(java.util.GregorianCalendar.MONTH) + 1));
        fechaHora += "-";
        fechaHora += String.format("%02d", today.get(java.util.GregorianCalendar.DAY_OF_MONTH));
        fechaHora += " ";
        fechaHora += String.format("%02d", today.get(java.util.GregorianCalendar.HOUR_OF_DAY));
        fechaHora += ":";
        fechaHora += String.format("%02d", today.get(java.util.GregorianCalendar.MINUTE));
        fechaHora += ":";
        fechaHora += String.format("%02d", today.get(java.util.GregorianCalendar.SECOND));
        System.out.println("fechaHora=" + fechaHora);
        return fechaHora;
    }

    /**
     * Para la fecha de nacimiento
     *
     * @return campo Date con la fecha 1990-01-01
     */
    public static Date getPastDate() {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();
        today.set(1990, 1, 1);

        return today.getTime();
    }

    /**
     * Retorna la hora del sistema en formato HHmmss
     *
     * @return la hora del sistema en formato HHmmss
     */
    public static String getHora() {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();

        String hora;
        hora = String.format("%02d", today.get(java.util.GregorianCalendar.HOUR_OF_DAY));
        hora += String.format("%02d", today.get(java.util.GregorianCalendar.MINUTE));
        hora += String.format("%02d", today.get(java.util.GregorianCalendar.SECOND));

        return hora;
    }

    /**
     * Retorna la hora del sistema en formato HH:mm:ss
     *
     * @return la hora del sistema en formato HH:mm:ss
     */
    public static String getHora_1(Date dateToConvert) {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();
        today.setTime(dateToConvert);

        String hora;
        hora = String.format("%02d", today.get(java.util.GregorianCalendar.HOUR_OF_DAY));
        hora += ":";
        hora += String.format("%02d", today.get(java.util.GregorianCalendar.MINUTE));
        hora += ":";
        hora += String.format("%02d", today.get(java.util.GregorianCalendar.SECOND));

        return hora;
    }

    /**
     * Retorna la fecha y la hora del sistema en formato yyyy/mm/yy HH:mm:ss
     *
     * @return la fecha y la hora del sistema en formato yyyy/mm/yy HH:mm:ss
     */
    public static String getFechaHoraFormateada() {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();

        String fechaHora;
        fechaHora = String.format("%04d", today.get(java.util.GregorianCalendar.YEAR));
        fechaHora += "/";
        fechaHora += String.format("%02d", (today.get(java.util.GregorianCalendar.MONTH) + 1));
        fechaHora += "/";
        fechaHora += String.format("%02d", today.get(java.util.GregorianCalendar.DAY_OF_MONTH));
        fechaHora += " ";
        fechaHora += String.format("%02d", today.get(java.util.GregorianCalendar.HOUR_OF_DAY));
        fechaHora += ":";
        fechaHora += String.format("%02d", today.get(java.util.GregorianCalendar.MINUTE));
        fechaHora += ":";
        fechaHora += String.format("%02d", today.get(java.util.GregorianCalendar.SECOND));

        return fechaHora;
    }

    /**
     * Retorna la fecha y la hora del sistema en formato yyyymmddHHmmss
     *
     * @return la fecha y hora del sistema en formato yyyymmddHHmmss
     */
    public static String getFechaHoraSinFormato() {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();

        String fechaHora;
        fechaHora = String.format("%04d", today.get(java.util.GregorianCalendar.YEAR));
        fechaHora += String.format("%02d", (today.get(java.util.GregorianCalendar.MONTH) + 1));
        fechaHora += String.format("%02d", today.get(java.util.GregorianCalendar.DAY_OF_MONTH));
        fechaHora += String.format("%02d", today.get(java.util.GregorianCalendar.HOUR_OF_DAY));
        fechaHora += String.format("%02d", today.get(java.util.GregorianCalendar.MINUTE));
        fechaHora += String.format("%02d", today.get(java.util.GregorianCalendar.SECOND));

        return fechaHora;
    }

    /**
     * Retorna la fecha y la hora del sistema en formato yyyymmddHHmmss
     *
     * @return la fecha y hora del sistema en formato yyyymmddHHmmss
     */
    public static String getFechaHoraSinFormato(Date laFecha) {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();
        today.setTime(laFecha);

        String fechaHora;
        fechaHora = String.format("%04d", today.get(java.util.GregorianCalendar.YEAR));
        fechaHora += String.format("%02d", (today.get(java.util.GregorianCalendar.MONTH) + 1));
        fechaHora += String.format("%02d", today.get(java.util.GregorianCalendar.DAY_OF_MONTH));
        fechaHora += String.format("%02d", today.get(java.util.GregorianCalendar.HOUR_OF_DAY));
        fechaHora += String.format("%02d", today.get(java.util.GregorianCalendar.MINUTE));
        fechaHora += String.format("%02d", today.get(java.util.GregorianCalendar.SECOND));

        return fechaHora;
    }

    /**
     * Retorna la fecha y la hora del sistema en formato yyyymmdd
     *
     * @return la fecha y hora del sistema en formato yyyymmdd
     */
    public static String getFechaSinFormato(Date laFecha) {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();
        today.setTime(laFecha);

        String fechaHora;
        fechaHora = String.format("%04d", today.get(java.util.GregorianCalendar.YEAR));
        fechaHora += String.format("%02d", (today.get(java.util.GregorianCalendar.MONTH) + 1));
        fechaHora += String.format("%02d", today.get(java.util.GregorianCalendar.DAY_OF_MONTH));

        return fechaHora;
    }

    /**
     * Retorna la fecha dada en formato ddmmyyyy
     *
     * @return la fecha dada en formato ddmmyyyy
     */
    public static String getFechaSinFormato_v2(Date laFecha) {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();
        today.setTime(laFecha);

        String fechaHora;
        fechaHora = String.format("%02d", today.get(java.util.GregorianCalendar.DAY_OF_MONTH));
        fechaHora += String.format("%02d", (today.get(java.util.GregorianCalendar.MONTH) + 1));
        fechaHora += String.format("%04d", today.get(java.util.GregorianCalendar.YEAR));

        return fechaHora;
    }

    /**
     * Retorna un string mm/yyyy conteniendo el valor dateToConvert enviado
     * mm/dd/yyyy
     *
     * @return la fecha del sistema en formato mm/yyyy
     */
    public static String getFecha_mmyyy(Date laFecha) {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();
        today.setTime(laFecha);

        String fecha;
        fecha = String.format("%02d", (today.get(java.util.GregorianCalendar.MONTH) + 1));
        fecha += "/";
        fecha += String.format("%04d", today.get(java.util.GregorianCalendar.YEAR));

        return fecha;
    }

    public static Date getPrimerDiaDelMes() {
        Calendar cal = Calendar.getInstance();
        cal.set(cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.getActualMinimum(Calendar.DAY_OF_MONTH),
                cal.getMinimum(Calendar.HOUR_OF_DAY),
                cal.getMinimum(Calendar.MINUTE),
                cal.getMinimum(Calendar.SECOND));
        return cal.getTime();
    }

    public static Date getUltimoDiaDelMes() {
        Calendar cal = Calendar.getInstance();
        cal.set(cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.getActualMaximum(Calendar.DAY_OF_MONTH),
                cal.getMaximum(Calendar.HOUR_OF_DAY),
                cal.getMaximum(Calendar.MINUTE),
                cal.getMaximum(Calendar.SECOND));
        return cal.getTime();
    }

    public static Date getPrimerDiaSemana() {
        Calendar cal = Calendar.getInstance();
        cal.setFirstDayOfWeek(Calendar.MONDAY);
        int dayOfWeek = cal.get(Calendar.DAY_OF_WEEK);
        int daysToMonday = (dayOfWeek == Calendar.SUNDAY) ? -6 : Calendar.MONDAY - dayOfWeek;
        cal.add(Calendar.DAY_OF_MONTH, daysToMonday);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTime();
    }

    public static Date getUltimoDiaSemana() {
        Calendar cal = Calendar.getInstance();
        cal.setTime(getPrimerDiaSemana());
        cal.add(Calendar.DAY_OF_MONTH, 6);
        cal.set(Calendar.HOUR_OF_DAY, 23);
        cal.set(Calendar.MINUTE, 59);
        cal.set(Calendar.SECOND, 59);
        cal.set(Calendar.MILLISECOND, 999);
        return cal.getTime();
    }

    public static Date getUltimoFechaDelMes(java.util.Date dateToConvert) {
        GregorianCalendar calendar = new GregorianCalendar();
        calendar.setTime(dateToConvert);

        // Establece el día al último día del mes
        int ultimoDia = calendar.getActualMaximum(Calendar.DAY_OF_MONTH);
        calendar.set(Calendar.DAY_OF_MONTH, ultimoDia);

        // Convertir a java.sql.Date
        return new java.sql.Date(calendar.getTimeInMillis());
    }

    public static Date getFinMesDate(Date fecha) {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();
        today.setTime(fecha);

        Calendar cal = Calendar.getInstance();
        cal.set(today.get(GregorianCalendar.YEAR),
                today.get(GregorianCalendar.MONTH),
                today.getActualMaximum(GregorianCalendar.DAY_OF_MONTH));
        return cal.getTime();
    }

    public static Date getInicioMesDate(Date fecha) {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();
        today.setTime(fecha);

        Calendar cal = Calendar.getInstance();
        cal.set(today.get(GregorianCalendar.YEAR),
                today.get(GregorianCalendar.MONTH),
                today.getActualMinimum(GregorianCalendar.DAY_OF_MONTH));
        return cal.getTime();
    }

    public static String getMesUltimoDia(Date dateToConvert) {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();
        today.setTime(dateToConvert);

        String fecha;
        fecha = String.format("%04d", today.get(java.util.GregorianCalendar.YEAR));
        fecha += "/";
        fecha += String.format("%02d", (today.get(java.util.GregorianCalendar.MONTH) + 1));
        fecha += "/";
        fecha += String.format("%02d", today.getActualMaximum(java.util.GregorianCalendar.DAY_OF_MONTH));

        return fecha;
    }

    public static int getUltimoDiaDelMes(Date dateToConvert) {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();
        today.setTime(dateToConvert);

        return today.getActualMaximum(java.util.GregorianCalendar.DAY_OF_MONTH);
    }

    public static Date getPrimerDiaDelAnio() {
        Calendar cal = Calendar.getInstance();
        cal.set(cal.get(Calendar.YEAR),
                Calendar.JANUARY,
                cal.getActualMinimum(Calendar.DAY_OF_MONTH),
                cal.getMinimum(Calendar.HOUR_OF_DAY),
                cal.getMinimum(Calendar.MINUTE),
                cal.getMinimum(Calendar.SECOND)
        );
        return cal.getTime();
    }

    /**
     * Retorna la fecha en formato dd/mm/yyyy.
     *
     * @param dateToConvert
     * @return String dd/mm/yyyy .
     *
     *
     */
    public static String getFechaDDMMYYYY(Date dateToConvert) {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();
        today.setTime(dateToConvert);

        String fecha;
        fecha = String.format("%02d", today.get(java.util.GregorianCalendar.DAY_OF_MONTH));
        fecha += "/";
        fecha += String.format("%02d", (today.get(java.util.GregorianCalendar.MONTH) + 1));
        fecha += "/";
        fecha += String.format("%04d", today.get(java.util.GregorianCalendar.YEAR));

        return fecha;
    }

    /**
     * Retorna la fecha y la hora del sistema en formato dd/mm/yyyy hh:mm
     *
     * @return la fecha y hora del sistema en formato dd/mm/yyyy hh:mm
     */
    public static String getFechaDDMMYYYY_HHMM() {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();
        today.setTime(new java.util.Date());

        String fechaHora = "";
        fechaHora = String.format("%02d", today.get(java.util.GregorianCalendar.DAY_OF_MONTH));
        fechaHora += "/";
        fechaHora += String.format("%02d", (today.get(java.util.GregorianCalendar.MONTH) + 1));
        fechaHora += "/";
        fechaHora += String.format("%04d", today.get(java.util.GregorianCalendar.YEAR));
        fechaHora += " ";
        fechaHora += String.format("%02d", today.get(java.util.GregorianCalendar.HOUR_OF_DAY));
        fechaHora += ":";
        fechaHora += String.format("%02d", today.get(java.util.GregorianCalendar.MINUTE));

        return fechaHora;
    }

    /**
     * Retorna la fecha y la hora del sistema en formato dd/mm/yyyy hh:mm
     *
     * @param dateTime
     * @return la fecha y hora del sistema en formato dd/mm/yyyy hh:mm
     */
    public static String getFechaDDMMYYYY_HHMM_2(Date dateTime) {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();
        today.setTime(dateTime);

        String fechaHora = "";
        fechaHora = String.format("%02d", today.get(java.util.GregorianCalendar.DAY_OF_MONTH));
        fechaHora += "/";
        fechaHora += String.format("%02d", (today.get(java.util.GregorianCalendar.MONTH) + 1));
        fechaHora += "/";
        fechaHora += String.format("%04d", today.get(java.util.GregorianCalendar.YEAR));
        fechaHora += " ";
        fechaHora += String.format("%02d", today.get(java.util.GregorianCalendar.HOUR_OF_DAY));
        fechaHora += ":";
        fechaHora += String.format("%02d", today.get(java.util.GregorianCalendar.MINUTE));

        return fechaHora;
    }

    /**
     * Retorna la fecha y la hora del sistema en formato dd/mm/yyyy hh:mm:ss
     *
     * @param dateTime
     * @return la fecha y hora del sistema en formato dd/mm/yyyy hh:mm
     */
    public static String getFechaDDMMYYYY_HHMM_SS(Date dateTime) {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();
        today.setTime(dateTime);

        String fechaHora = "";
        fechaHora += String.format("%04d", today.get(GregorianCalendar.YEAR));
        fechaHora += "-";
        fechaHora += String.format("%02d", (today.get(GregorianCalendar.MONTH) + 1));
        fechaHora += "-";
        fechaHora += String.format("%02d", today.get(GregorianCalendar.DAY_OF_MONTH));
        fechaHora += "T";
        fechaHora += String.format("%02d", today.get(GregorianCalendar.HOUR_OF_DAY));
        fechaHora += ":";
        fechaHora += String.format("%02d", today.get(GregorianCalendar.MINUTE));
        fechaHora += ":";
        fechaHora += String.format("%02d", today.get(GregorianCalendar.SECOND));
//        fechaHora += today.toZonedDateTime().getOffset().toString();

        return fechaHora;
    }

    /**
     * Retorna la fecha en formato mm/yyyy
     *
     * @param dateTime fecha a ser convertida
     * @return String la fecha en formato mm/yyyy
     */
    public static String getFechaMMYYYY(Date dateTime) {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();
        today.setTime(dateTime);

        String fecha = "";
        fecha += String.format("%02d", (today.get(java.util.GregorianCalendar.MONTH) + 1));
        fecha += "/";
        fecha += String.format("%04d", today.get(java.util.GregorianCalendar.YEAR));

        return fecha;
    }

    public static String getFechaYYYYMM(Date dateTime) {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();
        today.setTime(dateTime);

        String fecha = "";
        fecha += String.format("%04d", today.get(java.util.GregorianCalendar.YEAR));
        fecha += String.format("%02d", (today.get(java.util.GregorianCalendar.MONTH) + 1));

        return fecha;
    }

    public static String getFechaYYYY(Date dateTime) {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();
        today.setTime(dateTime);

        String fecha = "";
        fecha += String.format("%04d", today.get(java.util.GregorianCalendar.YEAR));

        return fecha;
    }

    public static String getFechaMM(Date dateTime) {
        java.util.GregorianCalendar today = new java.util.GregorianCalendar();
        today.setTime(dateTime);

        String fecha = "";
        fecha += String.format("%02d", (today.get(java.util.GregorianCalendar.MONTH) + 1));

        return fecha;
    }

    /**
     *
     * Retorna la fecha en forma DD/MM/YYY
     *
     * @param
     * @return Date mañana
     */
    public static String getFormatoDDMMYYYY(String dato) {

        String fecha = "";
        fecha += dato.substring(6, 8);
        fecha += "/";
        fecha += dato.substring(4, 6);
        fecha += "/";
        fecha += dato.substring(0, 4);

        return fecha;
    }

    /**
     *
     * Retorna la fecha del dia de Hoy
     *
     * @param
     * @return Date Hoy
     */
    public static Date getToday() {
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DATE, 0);
        Calendar.getInstance(Locale.getDefault());
        return cal.getTime();
    }

    /**
     *
     * Retorna la fecha del dia de mañana
     *
     * @param
     * @return Date mañana
     */
    public static Date getTomorrow() {
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DATE, 1);
        Calendar.getInstance(Locale.getDefault());
        return cal.getTime();
    }

    /**
     *
     * Retorna la fecha del dia de siguiente de una fecha dada
     *
     * @param
     * @return Date mañana
     */
    public static Date getTomorrow(Date today) {
        Calendar cal = Calendar.getInstance();
        cal.setTime(today);
        cal.add(Calendar.DAY_OF_MONTH, 1);
        Calendar.getInstance(Locale.getDefault());
        return cal.getTime();
    }

    /**
     *
     * Retorna la fecha del dia anterior de una fecha dada
     *
     * @param
     * @return Date mañana
     */
    public static Date getYesterday(Date today) {
        Calendar cal = Calendar.getInstance();
        cal.setTime(today);
        cal.add(Calendar.DAY_OF_MONTH, -1);
        Calendar.getInstance(Locale.getDefault());
        return cal.getTime();
    }

    /**
     * Retorna verdadero si la fecha es mayor o igual a hoy
     *
     * @param date la fecha a ser comprobada
     * @return boolean
     */
    public static boolean esMayorIgualHoy(Date date) {
        Calendar laFecha = Calendar.getInstance();
        laFecha.setTime(date);

        Calendar hoy = Calendar.getInstance();

        return (laFecha.after(hoy) || laFecha.equals(hoy));
    }

    /*
     * Función que obtiene los dias transcurridos entre dos fechas.
     * Recibe : Date fechaAntes
     * Return : int dias
     */
    public static int antiguedad(java.util.Date fechaAntes) {
        if(fechaAntes == null) {
            return 0;
        }

        Date fechaHoy  = new Date();

        long diffMs   = fechaHoy.getTime() - fechaAntes.getTime();
        long diasTranscurridos = diffMs / (1000 * 60 * 60 * 24);

       return Math.toIntExact(diasTranscurridos);

    }
}
