package com.simpletecno.sopdi.utilerias;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;

/**
 * Formato y redondeo de números. Movido sin cambios desde {@link Utileria};
 * los métodos de {@link Utileria} con el mismo nombre delegan aquí.
 */
public final class Numeros {

    public static final DecimalFormat numberFormatMoney = new DecimalFormat("#,###,##0.00");
    public static final DecimalFormat numberFormatEntero = new DecimalFormat("######0.00");
    public static final DecimalFormat numberFormatSimple = new DecimalFormat("######0.0");

    private Numeros() {
    }

    /**
     * Returns the formated form of the number given
     *
     * @param numero Double a Combertir en String dos decimales
     * @return formated String
     */
    public static String format(Double numero) {
        return numberFormatEntero.format(numero + 0.0001);
    }

    public static String format(BigDecimal numero) {
        return numberFormatEntero.format(numero);
    }

    /**
     * Returns the formated form of the number given
     *
     * @param numero Double a Combertir en String un decimal
     * @return formated String
     */
    public static String formatSimple(Double numero) {
        return numberFormatSimple.format(numero + 0.0001);
    }

    /**
     * Returns the formated form of the number given
     *
     * @param n Numero a redondear a dos decimales
     * @return BigDecimal Redondeado
     */
    public static Double round(Number n) {
        return BigDecimal.valueOf(n.doubleValue())
                .setScale(2, RoundingMode.HALF_UP)
                .doubleValue();
    }

    /**
     * Returns the formated form of the number given
     *
     * @param n     Numero a redondear
     * @param scale Numero de decimales a redondear
     * @return BigDecimal Redondeado
     */
    public static double round(Number n, int scale) {
        if (n == null) throw new IllegalArgumentException("El número no puede ser null");
        return BigDecimal.valueOf(n.doubleValue())
                .setScale(scale, RoundingMode.HALF_UP)
                .doubleValue();
    }
}
