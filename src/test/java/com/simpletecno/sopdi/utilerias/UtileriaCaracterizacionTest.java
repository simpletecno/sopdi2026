package com.simpletecno.sopdi.utilerias;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import java.math.BigDecimal;
import java.text.DecimalFormatSymbols;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.TimeZone;

import static org.junit.Assert.*;

/**
 * Fija el comportamiento actual de los métodos de fechas y números de {@link Utileria}.
 * Sirve de red de seguridad al mover ese código a clases por tema: estas pruebas deben
 * pasar igual antes y después del cambio.
 */
public class UtileriaCaracterizacionTest {

    private static TimeZone zonaOriginal;

    /** 2025-03-07 09:05:04.321, viernes. */
    private static Date fecha;
    /** 2024-02-10 00:00:00 (año bisiesto). */
    private static Date febreroBisiesto;

    @BeforeClass
    public static void fijarZona() {
        zonaOriginal = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("America/Guatemala"));
        fecha = crear(2025, Calendar.MARCH, 7, 9, 5, 4, 321);
        febreroBisiesto = crear(2024, Calendar.FEBRUARY, 10, 0, 0, 0, 0);
    }

    @AfterClass
    public static void restaurarZona() {
        TimeZone.setDefault(zonaOriginal);
    }

    private static Date crear(int anio, int mes, int dia, int hora, int minuto, int segundo, int ms) {
        GregorianCalendar c = new GregorianCalendar();
        c.clear();
        c.set(anio, mes, dia, hora, minuto, segundo);
        c.set(Calendar.MILLISECOND, ms);
        return c.getTime();
    }

    private static String hoy(String patron) {
        return new SimpleDateFormat(patron).format(new Date());
    }

    // ---------- Números ----------

    @Test
    public void formatoNumerico() {
        // Los DecimalFormat son estáticos: toman el separador del Locale vigente cuando se cargó
        // la clase (otra prueba puede haberla cargado con Locale.FRANCE). Se lee del formato mismo.
        DecimalFormatSymbols simbolos = Utileria.numberFormatEntero.getDecimalFormatSymbols();
        char sep = simbolos.getDecimalSeparator();
        assertEquals("1234" + sep + "57", Utileria.format(1234.5678));
        assertEquals("0" + sep + "01", Utileria.format(0.005));
        assertEquals("-2" + sep + "50", Utileria.format(-2.5));
        // format(BigDecimal) no suma 0.0001 y DecimalFormat redondea HALF_EVEN: .565 -> .56
        assertEquals("1234" + sep + "56", Utileria.format(new BigDecimal("1234.565")));
        assertEquals("1234" + sep + "58", Utileria.format(new BigDecimal("1234.575")));
        assertEquals("12" + sep + "4", Utileria.formatSimple(12.35));
        char miles = Utileria.numberFormatMoney.getDecimalFormatSymbols().getGroupingSeparator();
        assertEquals("1" + miles + "234" + sep + "57", Utileria.numberFormatMoney.format(1234.567));
    }

    @Test
    public void redondeo() {
        assertEquals(Double.valueOf(2.68), Utileria.round(2.675));
        assertEquals(Double.valueOf(-1.01), Utileria.round(-1.005));
        assertEquals(Double.valueOf(10.0), Utileria.round(10));
        assertEquals(3.142, Utileria.round(3.14159, 3), 0.0);
        assertEquals(3.0, Utileria.round(2.5, 0), 0.0);
        try {
            Utileria.round(null, 2);
            fail("round(null, scale) debe lanzar IllegalArgumentException");
        } catch (IllegalArgumentException esperado) {
            assertEquals("El número no puede ser null", esperado.getMessage());
        }
    }

    // ---------- Fechas con fecha dada ----------

    @Test
    public void formatosDeFechaEstaticos() {
        assertEquals("07/03/2025", Utileria.getStaticFecha(fecha));
        assertEquals("", Utileria.getStaticFecha(null));
        assertEquals("03", Utileria.getStaticMes(fecha));
        assertEquals("2025", Utileria.getStaticAno(fecha));
        assertEquals(31, Utileria.getStaticUltimoDiaDelMes(fecha));
        assertEquals(29, Utileria.getStaticUltimoDiaDelMes(febreroBisiesto));
        assertEquals("2025-03-07", Utileria.getFechaYYYYMMDD_1(fecha));
        assertEquals("2025-03-07 09:05:04", Utileria.getFechaYYYYMMDDHHMMSS(fecha));
        assertEquals("09:05:04", Utileria.getHora_1(fecha));
        assertEquals("07/03/2025", Utileria.getFechaDDMMYYYY(fecha));
        assertEquals("07/03/2025 09:05", Utileria.getFechaDDMMYYYY_HHMM_2(fecha));
        assertEquals("2025-03-07T09:05:04", Utileria.getFechaDDMMYYYY_HHMM_SS(fecha));
        assertEquals("03/2025", Utileria.getFechaMMYYYY(fecha));
        assertEquals("202503", Utileria.getFechaYYYYMM(fecha));
        assertEquals("2025", Utileria.getFechaYYYY(fecha));
        assertEquals("03", Utileria.getFechaMM(fecha));
        assertEquals("07/03/2025", Utileria.getFormatoDDMMYYYY("20250307"));
    }

    @Test
    public void formatosDeFechaDeInstancia() {
        Utileria u = new Utileria();
        assertEquals("07/03/2025", u.getFecha(fecha));
        assertEquals("2025/03/07", u.getFechaYYYYMMDD(fecha));
        assertEquals("20250307090504", u.getFechaHoraSinFormato(fecha));
        assertEquals("20250307", u.getFechaSinFormato(fecha));
        assertEquals("07032025", u.getFechaSinFormato_v2(fecha));
        assertEquals("03/2025", u.getFecha_mmyyy(fecha));
        assertEquals("2025/03/31", u.getMesUltimoDia(fecha));
        assertEquals("2024/02/29", u.getMesUltimoDia(febreroBisiesto));
        assertEquals(31, u.getUltimoDiaDelMes(fecha));
        assertEquals(29, u.getUltimoDiaDelMes(febreroBisiesto));
    }

    @Test
    public void calculosDeFechaDada() {
        SimpleDateFormat completo = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS");

        Date finMesSql = Utileria.getUltimoFechaDelMes(fecha);
        assertTrue(finMesSql instanceof java.sql.Date);
        assertEquals("2025-03-31 09:05:04.321", completo.format(finMesSql));

        // getFinMesDate / getInicioMesDate conservan la hora ACTUAL, no la de la fecha recibida
        Date antes = new Date();
        Date finMes = Utileria.getFinMesDate(fecha);
        assertEquals("2025-03-31", new SimpleDateFormat("yyyy-MM-dd").format(finMes));
        assertEquals(new SimpleDateFormat("HH:mm").format(antes), new SimpleDateFormat("HH:mm").format(finMes));
        assertEquals("2025-03-01", new SimpleDateFormat("yyyy-MM-dd").format(Utileria.getInicioMesDate(fecha)));

        assertEquals("2025-03-08 09:05:04.321", completo.format(Utileria.getTomorrow(fecha)));
        assertEquals("2025-03-06 09:05:04.321", completo.format(Utileria.getYesterday(fecha)));
        assertEquals("2024-03-01 00:00:00.000",
                completo.format(Utileria.getTomorrow(crear(2024, Calendar.FEBRUARY, 29, 0, 0, 0, 0))));

        assertEquals("1990-02-01", new SimpleDateFormat("yyyy-MM-dd").format(new Utileria().getPastDate()));

        assertEquals(0, Utileria.antiguedad(null));
        Date haceDiezDias = new Date(System.currentTimeMillis() - 10L * 24 * 60 * 60 * 1000 - 60_000);
        assertEquals(10, Utileria.antiguedad(haceDiezDias));
    }

    // ---------- Fechas relativas a hoy ----------

    @Test
    public void fechasRelativasAHoy() {
        Utileria u = new Utileria();
        assertEquals(hoy("yyyy/MM/dd"), u.getFecha());
        assertEquals(hoy("dd/MM/yyyy"), Utileria.getStaticFecha());
        assertEquals(hoy("MM/dd/yyyy"), u.getFecha_mmddyyy());
        assertEquals(hoy("yyyy-MM-dd"), Utileria.getFechaYYYYMMDD_1(Utileria.getToday()));
        assertEquals(hoy("dd/MM/yyyy"), Utileria.getFechaDDMMYYYY_HHMM().substring(0, 10));
        assertEquals(hoy("yyyy/MM/dd"), u.getFechaHoraFormateada().substring(0, 10));
        assertEquals(hoy("yyyyMMdd"), u.getFechaHoraSinFormato().substring(0, 8));
        assertEquals(6, u.getHora().length());

        SimpleDateFormat completo = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        assertEquals(hoy("yyyy-MM-") + "01 00:00:00", completo.format(Utileria.getPrimerDiaDelMes()));
        Calendar c = Calendar.getInstance();
        String ultimo = String.format("%02d", c.getActualMaximum(Calendar.DAY_OF_MONTH));
        assertEquals(hoy("yyyy-MM-") + ultimo + " 23:59:59", completo.format(Utileria.getUltimoDiaDelMes()));
        assertEquals(hoy("yyyy-") + "01-01 00:00:00", completo.format(Utileria.getPrimerDiaDelAnio()));

        Calendar lunes = Calendar.getInstance();
        lunes.setTime(Utileria.getPrimerDiaSemana());
        assertEquals(Calendar.MONDAY, lunes.get(Calendar.DAY_OF_WEEK));
        assertEquals(0, lunes.get(Calendar.HOUR_OF_DAY));
        Calendar domingo = Calendar.getInstance();
        domingo.setTime(Utileria.getUltimoDiaSemana());
        assertEquals(Calendar.SUNDAY, domingo.get(Calendar.DAY_OF_WEEK));
        assertEquals(999, domingo.get(Calendar.MILLISECOND));
        assertTrue(Utileria.getUltimoDiaSemana().getTime() - Utileria.getPrimerDiaSemana().getTime()
                == 7L * 24 * 60 * 60 * 1000 - 1);

        long manana = Utileria.getTomorrow().getTime() - System.currentTimeMillis();
        assertTrue(manana > 23L * 60 * 60 * 1000 && manana <= 25L * 60 * 60 * 1000);

        assertTrue(Utileria.esMayorIgualHoy(Utileria.getTomorrow()));
        assertFalse(Utileria.esMayorIgualHoy(Utileria.getYesterday(new Date())));
    }

    // ---------- Lo que se queda en Utileria ----------

    @Test
    public void utileriasGenerales() {
        Utileria u = new Utileria();
        assertEquals(12, u.getReferencia().length());
        assertEquals("00042", u.rellenaString("42", '0', 5, 0));
        assertEquals("42xxx", u.rellenaString("42", 'x', 5, 1));
        assertEquals("abc", u.rellenaString("abcdef", '0', 3, 0));
        assertEquals("Lado es incorrecto", u.rellenaString("4", '0', 3, 7));
        assertEquals("01016", Utileria.obtenerCodigoPostal("Zona 16 Santa Rosita"));
        assertEquals("01010", Utileria.obtenerCodigoPostal("4a avenida z10"));
        assertEquals("01001", Utileria.obtenerCodigoPostal("Zona 20"));
        assertEquals("a b", Utileria.removeFormattingCharacters("\ta\n b\r "));
        assertEquals(36, Utileria.getUUID().length());
        assertEquals(36, Utileria.getUUID_2().length());
    }
}
