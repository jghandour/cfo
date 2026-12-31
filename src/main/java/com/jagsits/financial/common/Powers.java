package com.jagsits.financial.common;

import java.math.BigDecimal;
import java.math.MathContext;

/**
 * The natural logarithm and exponential in BigDecimal, for {@link Factor}'s fractional powers and roots: the JDK has
 * neither. Worked at {@link #PRECISION} digits, well past a factor's scale, so the factor rounds once from a value
 * whose error is far below its last digit.
 */
final class Powers {

    /** DECIMAL128's 34 digits: a factor near 1 has 16 decimals, so its rounding is off only within 10^-33 of a tie. */
    static final MathContext PRECISION = MathContext.DECIMAL128;

    private static final BigDecimal NEGLIGIBLE = BigDecimal.ONE.movePointLeft(PRECISION.getPrecision() + 2);

    private static final BigDecimal TWO = BigDecimal.valueOf(2);
    private static final BigDecimal LOWER = new BigDecimal("0.75");
    private static final BigDecimal UPPER = new BigDecimal("1.5");
    private static final BigDecimal HALF = new BigDecimal("0.5");
    private static final BigDecimal LN_2 =
            atanhSeries(BigDecimal.ONE.divide(BigDecimal.valueOf(3), PRECISION)).multiply(TWO);

    private Powers() {}

    /**
     * ln x for x > 0: x = m × 2^k with m in [0.75, 1.5], and ln m = 2 atanh((m − 1) / (m + 1)), whose series converges
     * in a few terms there.
     */
    static BigDecimal ln(BigDecimal x) {
        if (x.signum() <= 0) {
            throw new ArithmeticException("ln of " + x);
        }
        int k = 0;
        BigDecimal m = x;
        while (m.compareTo(UPPER) > 0) {
            m = m.divide(TWO, PRECISION);
            k++;
        }
        while (m.compareTo(LOWER) < 0) {
            m = m.multiply(TWO, PRECISION);
            k--;
        }
        BigDecimal z = m.subtract(BigDecimal.ONE).divide(m.add(BigDecimal.ONE), PRECISION);
        BigDecimal ln = atanhSeries(z).multiply(TWO, PRECISION);
        return k == 0 ? ln : ln.add(LN_2.multiply(BigDecimal.valueOf(k), PRECISION), PRECISION);
    }

    private static BigDecimal atanhSeries(BigDecimal z) {
        BigDecimal squared = z.multiply(z, PRECISION);
        BigDecimal power = z;
        BigDecimal sum = z;
        for (long n = 3; ; n += 2) {
            power = power.multiply(squared, PRECISION);
            BigDecimal term = power.divide(BigDecimal.valueOf(n), PRECISION);
            if (term.abs().compareTo(NEGLIGIBLE) < 0) {
                return sum;
            }
            sum = sum.add(term, PRECISION);
        }
    }

    /** e^t: t halved to at most 1/2 for Taylor's series, the result squared back as many times. */
    static BigDecimal exp(BigDecimal t) {
        int halvings = 0;
        BigDecimal r = t;
        while (r.abs().compareTo(HALF) > 0) {
            r = r.divide(TWO, PRECISION);
            halvings++;
        }
        BigDecimal term = BigDecimal.ONE;
        BigDecimal sum = BigDecimal.ONE;
        for (long n = 1; ; n++) {
            term = term.multiply(r, PRECISION).divide(BigDecimal.valueOf(n), PRECISION);
            if (term.abs().compareTo(NEGLIGIBLE) < 0) {
                break;
            }
            sum = sum.add(term, PRECISION);
        }
        for (int i = 0; i < halvings; i++) {
            sum = sum.multiply(sum, PRECISION);
        }
        return sum;
    }
}
