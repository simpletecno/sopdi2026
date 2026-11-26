package com.simpletecno.sopdi.extras.infile;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Importes de una línea FACT/NCRE o de un RDON, compartidos por XML y asientos.
 */
public final class CalculoFiscal {
    private CalculoFiscal() {
    }

    public static BigDecimal base(BigDecimal total, boolean exento) {
        return exento ? total.setScale(2, RoundingMode.HALF_UP)
                : total.divide(new BigDecimal("1.12"), 2, RoundingMode.HALF_UP);
    }

    public static BigDecimal iva(BigDecimal total, boolean exento) {
        return total.subtract(base(total, exento)).setScale(2, RoundingMode.HALF_UP);
    }
}
