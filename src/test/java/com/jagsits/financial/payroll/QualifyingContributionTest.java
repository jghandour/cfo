package com.jagsits.financial.payroll;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * CPP Regulations s. 5(2)'s rounding of a negative figure, which no scenario reaches: at 5.95% the smallest negative tie
 * is −$0.595 ($10 under the share), more than s. 5(6)'s amount ($0.30 bi-weekly, $0.08 weekly) can lift, so the sum is
 * nil whichever way the tie goes.
 */
class QualifyingContributionTest implements WithAssertions {

    private static final Rate RATE = Rate.of("0.0595");

    @Test
    void aTieRoundsToTheHigherCent() {
        // ±$10 × 5.95% = ±$0.595, equidistant: "to the higher of them".
        WorkingMoney tie = Money.of("10").toWorking().times(RATE);
        assertThat(DefaultPayPeriodCalculator.toTheCentTiesHigher(tie)).isEqualTo(Money.of("0.60"));
        assertThat(DefaultPayPeriodCalculator.toTheCentTiesHigher(tie.negate())).isEqualTo(Money.of("-0.59"));
        // −$2.61 × 5.95% = −$0.155295, nearer −$0.16.
        WorkingMoney under = Money.of("-2.61").toWorking().times(RATE);
        assertThat(DefaultPayPeriodCalculator.toTheCentTiesHigher(under)).isEqualTo(Money.of("-0.16"));
    }
}
