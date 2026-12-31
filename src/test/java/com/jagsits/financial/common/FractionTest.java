package com.jagsits.financial.common;

import com.jagsits.financial.common.form.Precision;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class FractionTest implements WithAssertions {

    /** 38 1/3% of $3,000,690 is $1,150,264.50, written $1,150,265; the rate cut at 16 digits fell short of the half. */
    @Test
    void anAmountTimesTheActsFractionIsExact() {
        var partIV = Fraction.of(23, 60);

        var tax = Money.of(new BigDecimal("3000690")).times(partIV);

        assertThat(tax.amount()).isEqualByComparingTo("1150264.5");
        assertThat(tax.toMoney(Precision.DOLLARS, RoundingMode.HALF_UP)).isEqualTo(Money.of(new BigDecimal("1150265")));
    }

    @Test
    void dividingByAFractionMultipliesByItsInverse() {
        var divisor = Fraction.of(29, 75);

        assertThat(Money.of(new BigDecimal("29")).dividedBy(divisor).amount()).isEqualByComparingTo("75");
    }

    @Test
    void equalityHashCodeToStringAndJsonDeserialization() {
        var a = Fraction.of(23, 60);
        var b = Fraction.of(23, 60);
        var differentNum = Fraction.of(24, 60);
        var differentDen = Fraction.of(23, 61);

        assertThat(a).isEqualTo(b).hasSameHashCodeAs(b);
        assertThat(a)
                .isNotEqualTo(differentNum)
                .isNotEqualTo(differentDen)
                .isNotEqualTo(null)
                .isNotEqualTo("23/60");
        assertThat(a).hasToString("23/60");
        assertThat(Json.mapper().readValue("{\"numerator\":23,\"denominator\":60}", Fraction.class))
                .isEqualTo(a);
    }
}
