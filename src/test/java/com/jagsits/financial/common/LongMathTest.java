package com.jagsits.financial.common;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class LongMathTest implements WithAssertions {

    private static final BigDecimal TEN_16 = BigDecimal.TEN.pow(16);
    private static final BigDecimal TEN_8 = BigDecimal.TEN.pow(8);

    @Test
    void multiplyScale16HalfEvenMatchesBigDecimalAcrossSignsTiesAndBoundaries() {
        long[] values = {
            0L,
            1L,
            -1L,
            2L,
            -2L,
            5_000_000_000_000_000L,
            -5_000_000_000_000_000L,
            150_000_000_000_000_0L,
            1_000_000_000_000_000L,
            10_000_000_000_000_000L,
            123_456_789_012_345L,
            -123_456_789_012_345L,
            999_999_999_999_999_999L,
            -999_999_999_999_999_999L,
            Long.MAX_VALUE,
            -Long.MAX_VALUE,
            Long.MIN_VALUE
        };
        for (long a : values) {
            for (long b : values) {
                long got = LongMath.multiplyScale16HalfEven(a, b);
                BigDecimal expected =
                        BigDecimal.valueOf(a).multiply(BigDecimal.valueOf(b)).divide(TEN_16, 0, RoundingMode.HALF_EVEN);
                if (got == LongMath.OVERFLOW) {
                    boolean outOfRange = expected.compareTo(BigDecimal.valueOf(Long.MAX_VALUE)) > 0
                            || expected.compareTo(BigDecimal.valueOf(-Long.MAX_VALUE)) < 0
                            || a == Long.MIN_VALUE
                            || b == Long.MIN_VALUE;
                    assertThat(outOfRange)
                            .as("overflow for %d * %d (expected %s)", a, b, expected)
                            .isTrue();
                } else {
                    assertThat(BigDecimal.valueOf(got))
                            .as("%d * %d / 10^16", a, b)
                            .isEqualByComparingTo(expected);
                }
            }
        }
    }

    @Test
    void multiplyScale8HalfEvenMatchesBigDecimalAcrossSignsTiesAndBoundaries() {
        long[] cents = {
            0L,
            1L,
            -1L,
            2L,
            -2L,
            100L,
            -100L,
            12_345_678L,
            -12_345_678L,
            92_233_720_368L,
            -92_233_720_368L,
            Long.MAX_VALUE,
            Long.MIN_VALUE
        };
        long[] rates = {
            0L,
            1L,
            -1L,
            50_000_000L,
            150_000_000L,
            1_500_000_000_000_000L,
            10_000_000_000_000_000L,
            -10_000_000_000_000_000L,
            Long.MAX_VALUE,
            Long.MIN_VALUE
        };
        for (long a : cents) {
            for (long b : rates) {
                long got = LongMath.multiplyScale8HalfEven(a, b);
                BigDecimal expected =
                        BigDecimal.valueOf(a).multiply(BigDecimal.valueOf(b)).divide(TEN_8, 0, RoundingMode.HALF_EVEN);
                if (got == LongMath.OVERFLOW) {
                    boolean outOfRange = expected.compareTo(BigDecimal.valueOf(Long.MAX_VALUE)) > 0
                            || expected.compareTo(BigDecimal.valueOf(-Long.MAX_VALUE)) < 0
                            || a == Long.MIN_VALUE
                            || b == Long.MIN_VALUE;
                    assertThat(outOfRange)
                            .as("overflow for %d * %d (expected %s)", a, b, expected)
                            .isTrue();
                } else {
                    assertThat(BigDecimal.valueOf(got))
                            .as("%d * %d / 10^8", a, b)
                            .isEqualByComparingTo(expected);
                }
            }
        }
    }

    @Test
    void dividePositiveMatchesBigDecimalForAllRoundingModes() {
        long[] dividends = {
            -15L, -10L, -7L, -5L, -4L, -1L, 0L, 1L, 4L, 5L, 7L, 10L, 15L, Long.MAX_VALUE, -Long.MAX_VALUE
        };
        long[] divisors = {1L, 2L, 3L, 4L, 5L, 10L, 11L, 100L, 100_000_000L, Long.MAX_VALUE};
        for (long a : dividends) {
            for (long b : divisors) {
                for (RoundingMode mode : RoundingMode.values()) {
                    if (mode == RoundingMode.UNNECESSARY) {
                        if (a % b == 0) {
                            assertThat(LongMath.dividePositive(a, b, mode)).isEqualTo(a / b);
                        } else {
                            assertThatThrownBy(() -> LongMath.dividePositive(a, b, mode))
                                    .isInstanceOf(ArithmeticException.class);
                        }
                    } else {
                        long expected = BigDecimal.valueOf(a)
                                .divide(BigDecimal.valueOf(b), 0, mode)
                                .longValueExact();
                        assertThat(LongMath.dividePositive(a, b, mode))
                                .as("%d / %d (%s)", a, b, mode)
                                .isEqualTo(expected);
                    }
                }
            }
        }
    }

    @Test
    void workingMoneyFallsBackToBigDecimalPastLongRange() {
        WorkingMoney huge = WorkingMoney.of(new BigDecimal("1000000000000.1234567891"));
        assertThat(huge.plus(WorkingMoney.of(new BigDecimal("0.0000000009"))))
                .isEqualTo(WorkingMoney.of(new BigDecimal("1000000000000.1234567900")));
        assertThat(huge.times(Rate.of("0.5"))).isEqualTo(WorkingMoney.of(new BigDecimal("500000000000.0617283946")));
        assertThat(huge.minus(huge)).isEqualTo(WorkingMoney.ZERO);
    }
}
