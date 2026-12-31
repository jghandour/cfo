package com.jagsits.financial.common;

import static com.jagsits.financial.common.testing.TestUtils.money;

import java.math.BigDecimal;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class RatioTest implements WithAssertions {

    /**
     * $2,371.88 of $108,428.80 times $44,609.60 is $975.835 exactly, written $975.84; the share as a decimal (0.41141836...)
     * cut at any number of places fell under the half.
     */
    @Test
    void anAmountTimesAShareIsRoundedOnceAtTheCent() {
        var share = Ratio.of(money("44609.60"), money("108428.80"));

        assertThat(money("2371.88").times(share)).isEqualTo(money("975.84"));
        assertThat(money("-2371.88").times(share)).isEqualTo(money("-975.84"));
    }

    /** A share of a share, its sums and differences, stay exact: a third of 3/7 plus 6/7 of it is 3/7 of a whole. */
    @Test
    void itsArithmeticIsExact() {
        var third = Ratio.of(money("1.00"), money("3.00"));
        var threeSevenths = Ratio.of(money("3.00"), money("7.00"));

        assertThat(threeSevenths.times(third).plus(threeSevenths.times(Ratio.ONE.minus(third))))
                .isEqualTo(threeSevenths);
        assertThat(threeSevenths.dividedBy(threeSevenths)).isEqualTo(Ratio.ONE);
        assertThat(third.min(threeSevenths)).isEqualTo(third);
        assertThat(third.compareTo(threeSevenths)).isNegative();
        assertThat(Ratio.of(WorkingMoney.of(new BigDecimal("0.0000000001")), money("1.00"))
                        .isPositive())
                .isTrue();
    }

    /** Kept in lowest terms: 2/4 is 1/2, equal and hashed alike; a sign is the numerator's. */
    @Test
    void equalSharesAreEqualWhateverTheirTerms() {
        var half = Ratio.of(money("1.00"), money("2.00"));
        var twoQuarters = Ratio.of(money("2.00"), money("4.00"));

        assertThat(twoQuarters).isEqualTo(half).hasSameHashCodeAs(half);
        assertThat(Ratio.of(money("-1.00"), money("2.00"))).isEqualTo(half.negate());
        assertThat(half.negate().signum()).isNegative();
        assertThat(Ratio.of(money("-2.00"), money("4.00")).compareTo(Ratio.ZERO))
                .isNegative();
    }

    /** A difference past the whole goes below nil, exactly: 1/3 less 1/2 is −1/6. */
    @Test
    void aDifferenceCanGoBelowNil() {
        var third = Ratio.of(money("1.00"), money("3.00"));
        var half = Ratio.of(money("1.00"), money("2.00"));

        assertThat(third.minus(half)).isEqualTo(Ratio.of(money("-1.00"), money("6.00")));
        assertThat(third.minus(half).isPositive()).isFalse();
        assertThat(money("6.00").times(third.minus(half))).isEqualTo(money("-1.00"));
    }

    /**
     * $1.23 of loss, 5 of 6 shares' part: $1.025 exactly, written $1.03 (half up, away from nil); 5/6 as a decimal cut
     * at 34 digits left $1.0249999..., written $1.02.
     */
    @Test
    void dollarsTimesACountsShareAreWrittenOnce() {
        var part = Ratio.of(new BigDecimal("5"), new BigDecimal("6"));

        assertThat(Money.ofDollars(Ratio.inDollars(money("-1.23")).times(part))).isEqualTo(money("-1.03"));
    }

    /** A count times a share, the count's places all kept before the one rounding: 1.000000001 × 1/3 to 16 digits. */
    @Test
    void aCountTimesAShareIsRoundedOnce() {
        var third = Ratio.of(money("0.01"), money("0.03"));

        assertThat(third.timesCount(new BigDecimal("1.000000001"), Money.MC))
                .isEqualByComparingTo("0.3333333336666667");
    }

    @Test
    void itsWholeIsAboveNil() {
        assertThatIllegalArgumentException().isThrownBy(() -> Ratio.of(money("1.00"), Money.ZERO));
        assertThatIllegalArgumentException().isThrownBy(() -> Ratio.ONE.dividedBy(Ratio.ZERO));
        assertThatIllegalArgumentException().isThrownBy(() -> Ratio.of(BigDecimal.ONE, BigDecimal.ZERO));
    }
}
