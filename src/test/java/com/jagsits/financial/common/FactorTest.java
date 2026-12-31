package com.jagsits.financial.common;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Random;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class FactorTest implements WithAssertions {

    private static final MathContext WIDE = new MathContext(60, RoundingMode.HALF_EVEN);

    /**
     * A power and a root rounded once to the scale: the same as the exact value's rounding, worked here another way
     * (Newton's n-th root of the exact whole power), never through ln and exp.
     */
    @Test
    void fractionalPowersAndRootsRoundOnceFromTheExactValue() {
        var random = new Random(1);
        for (int i = 0; i < 300; i++) {
            var x = BigDecimal.valueOf(
                    500_000_000_000_000L + Math.floorMod(random.nextLong(), 1_500_000_000_000_000L), Rate.SCALE);
            int hundredths = 1 + random.nextInt(99);
            var exponent = BigDecimal.valueOf(hundredths, 2);
            assertThat(Factor.of(x).pow(exponent))
                    .as("%s^%s", x, exponent)
                    .isEqualTo(Factor.of(root(x.pow(hundredths), 100)));
            int n = 2 + random.nextInt(100);
            assertThat(Factor.of(x).root(n)).as("%s^(1/%s)", x, n).isEqualTo(Factor.of(root(x, n)));
        }
        // Far from 1: an average year over a century's growth, and a fall.
        assertThat(Factor.of(new BigDecimal("1234.5678")).root(97))
                .isEqualTo(Factor.of(root(new BigDecimal("1234.5678"), 97)));
        assertThat(Factor.of(new BigDecimal("0.01")).pow(new BigDecimal("2.5")))
                .isEqualTo(Factor.of(root(new BigDecimal("0.01").pow(5), 2)));
    }

    @Test
    void wholePowersAreExact() {
        var x = new BigDecimal("1.0234567890123457");
        assertThat(Factor.of(x).pow(60)).isEqualTo(Factor.of(x.pow(60)));
        assertThat(Factor.of(x).pow(new BigDecimal("3.000"))).isEqualTo(Factor.of(x.pow(3)));
        assertThat(Factor.of(x).pow(-7))
                .isEqualTo(Factor.of(BigDecimal.ONE.divide(x.pow(7), Rate.SCALE, RoundingMode.HALF_EVEN)));
        assertThat(Factor.of(x).pow(BigDecimal.ZERO)).isEqualTo(Factor.ONE);
    }

    @Test
    void arithmeticFastPathsAndOverflowFallbackMatchBigDecimal() {
        var a = Factor.of(new BigDecimal("1.2345678901234567"));
        var b = Factor.of(new BigDecimal("2.7654321098765433"));
        assertThat(a.plus(Factor.ZERO)).isSameAs(a);
        assertThat(Factor.ZERO.plus(a)).isSameAs(a);
        assertThat(a.plus(b)).isEqualTo(Factor.of(4));

        assertThat(a.times(Factor.ZERO)).isSameAs(Factor.ZERO);
        assertThat(Factor.ZERO.times(a)).isSameAs(Factor.ZERO);
        assertThat(a.times(Factor.ONE)).isSameAs(a);
        assertThat(Factor.ONE.times(a)).isSameAs(a);
        assertThat(a.times(b)).isEqualTo(Factor.of(a.value().multiply(b.value())));
        assertThat(a.compareTo(b)).isNegative();
        assertThat(a).isNotEqualTo(b);

        // Long multiplication overflow fallback when both operands fit in long.
        var large = Factor.of(new BigDecimal("100.1234567890123456"));
        assertThat(large.times(large)).isEqualTo(Factor.of(large.value().multiply(large.value())));

        // BigDecimal fallback when unscaled value exceeds signed 64-bit range (fitsLong == false).
        var huge = Factor.of(new BigDecimal("100000000000000000000"));
        var alsoHuge = Factor.of(new BigDecimal("200000000000000000000"));
        assertThat(huge.plus(alsoHuge)).isEqualTo(Factor.of(new BigDecimal("300000000000000000000")));
        assertThat(huge.times(Factor.of(2))).isEqualTo(alsoHuge);
        assertThat(huge.compareTo(alsoHuge)).isNegative();
        assertThat(huge).isNotEqualTo(alsoHuge);
    }

    private static BigDecimal root(BigDecimal a, int n) {
        var estimate = new BigDecimal(Double.toString(Math.exp(Math.log(a.doubleValue()) / n)));
        var big = BigDecimal.valueOf(n);
        for (int i = 0; i < 100; i++) {
            var next = estimate.multiply(BigDecimal.valueOf(n - 1L))
                    .add(a.divide(estimate.pow(n - 1, WIDE), WIDE))
                    .divide(big, WIDE);
            if (next.subtract(estimate).abs().compareTo(BigDecimal.ONE.movePointLeft(55)) < 0) {
                return next;
            }
            estimate = next;
        }
        throw new AssertionError("no convergence for " + a);
    }
}
