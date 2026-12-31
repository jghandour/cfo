package com.jagsits.financial.common;

import java.math.BigDecimal;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class RateTest implements WithAssertions {

    /**
     * The compounding caches' stale-key guard: each call, made after the others have filled the cache, answers for its
     * own rate and years, as worked without the cache.
     */
    @Test
    void compoundingAnswersForItsOwnRateAndYears() {
        var rate = Rate.of(new BigDecimal("0.05"));
        var other = Rate.of(new BigDecimal("0.03"));
        var half = new BigDecimal("0.5");
        var quarter = new BigDecimal("0.25");
        for (int round = 0; round < 2; round++) {
            assertThat(rate.compound(2))
                    .isEqualTo(Factor.of(new BigDecimal("1.05")).pow(2));
            assertThat(rate.compound(3))
                    .isEqualTo(Factor.of(new BigDecimal("1.05")).pow(3));
            assertThat(other.compound(2))
                    .isEqualTo(Factor.of(new BigDecimal("1.03")).pow(2));
            assertThat(rate.compound(half))
                    .isEqualTo(Factor.of(new BigDecimal("1.05")).pow(half));
            assertThat(rate.compound(quarter))
                    .isEqualTo(Factor.of(new BigDecimal("1.05")).pow(quarter));
            assertThat(other.compound(half))
                    .isEqualTo(Factor.of(new BigDecimal("1.03")).pow(half));
        }
        assertThat(rate.compound(2)).isNotEqualTo(rate.compound(3)).isNotEqualTo(other.compound(2));
        assertThat(rate.compound(half)).isNotEqualTo(rate.compound(quarter)).isNotEqualTo(other.compound(half));
        assertThat(rate.compound(new BigDecimal("0.50"))).isEqualTo(rate.compound(half));
        assertThat(rate.compound(1)).isEqualTo(Factor.of(new BigDecimal("1.05")));
        assertThat(Rate.ZERO.compound(5)).isEqualTo(Factor.ONE);
        assertThat(rate.compound(0)).isEqualTo(Factor.ONE);
    }

    @Test
    void complementHandlesIdentitiesAndLargeValues() {
        assertThat(Rate.ZERO.complement()).isSameAs(Rate.ONE);
        assertThat(Rate.ONE.complement()).isSameAs(Rate.ZERO);

        var rate = Rate.of("0.2965");
        assertThat(rate.complement()).isEqualTo(Rate.of("0.7035"));

        var huge = Rate.of(new BigDecimal("100000000000000000000"));
        assertThat(huge.complement()).isEqualTo(Rate.of(BigDecimal.ONE.subtract(huge.value())));
    }

    @Test
    void arithmeticFastPathsAndOverflowFallbackMatchBigDecimal() {
        var a = Rate.of("0.1234567890123456");
        var b = Rate.of("0.8765432109876544");
        assertThat(a.plus(b)).isSameAs(Rate.ONE);
        assertThat(a.plus(Rate.ZERO)).isSameAs(a);
        assertThat(Rate.ZERO.plus(a)).isSameAs(a);
        assertThat(a.minus(Rate.ZERO)).isSameAs(a);
        assertThat(Rate.ONE.minus(a)).isEqualTo(b);
        assertThat(a.minus(a)).isSameAs(Rate.ZERO);

        var half = Rate.of("0.5");
        assertThat(a.times(Rate.ZERO)).isSameAs(Rate.ZERO);
        assertThat(Rate.ZERO.times(a)).isSameAs(Rate.ZERO);
        assertThat(a.times(Rate.ONE)).isSameAs(a);
        assertThat(Rate.ONE.times(a)).isSameAs(a);
        assertThat(a.times(half)).isEqualTo(Rate.of(a.value().multiply(half.value())));
        assertThat(a.times(Factor.ZERO)).isSameAs(Rate.ZERO);
        assertThat(a.times(Factor.ONE)).isSameAs(a);
        assertThat(a.times(Factor.of(new BigDecimal("1.05"))))
                .isEqualTo(Rate.of(a.value().multiply(new BigDecimal("1.05"))));

        // Exceeds signed 64-bit unscaled range (fitsLong == false) and triggers BigDecimal fallback.
        var huge = Rate.of(new BigDecimal("100000000000000000000"));
        var alsoHuge = Rate.of(new BigDecimal("200000000000000000000"));
        assertThat(huge.plus(alsoHuge)).isEqualTo(Rate.of(new BigDecimal("300000000000000000000")));
        assertThat(alsoHuge.minus(huge)).isEqualTo(huge);
        assertThat(huge.times(Rate.of("0.5"))).isEqualTo(Rate.of(new BigDecimal("50000000000000000000")));
        assertThat(huge.times(Factor.of(2))).isEqualTo(alsoHuge);
        assertThat(huge.compareTo(alsoHuge)).isNegative();
        assertThat(huge.isPositive()).isTrue();
        assertThat(huge.isZero()).isFalse();
        assertThat(huge.isNegative()).isFalse();
        assertThat(huge).isNotEqualTo(alsoHuge);

        // Long multiplication overflow while both operands fit in long.
        var largeLongRate = Rate.of("100.1234567890123456");
        assertThat(largeLongRate.times(largeLongRate))
                .isEqualTo(Rate.of(largeLongRate.value().multiply(largeLongRate.value())));
        assertThat(largeLongRate.times(Factor.of(new BigDecimal("100.1234567890123456"))))
                .isEqualTo(Rate.of(largeLongRate.value().multiply(new BigDecimal("100.1234567890123456"))));
    }
}
