package com.jagsits.financial.planning.investment;

import com.jagsits.financial.common.Money;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class ByValueRuleTest implements WithAssertions {

    private static final Money VALUE = Money.of(100);

    @Test
    void aSaleTakesItsShareOfEachHoldingAndItsCostBase() {
        Money[] values = {Money.of(60), Money.of(40)};
        Money[] costBases = {Money.of(30), Money.of(10)};

        new ByValueRule().sell(values, costBases, VALUE, Money.of(50));

        assertThat(values).containsExactly(Money.of(30), Money.of(20));
        assertThat(costBases).containsExactly(Money.of(15), Money.of(5));
    }

    /** Asked for more than it holds, it sells what it holds: nothing is left, nor any cost base. */
    @Test
    void aSalePastTheValueSellsWhatItHolds() {
        Money[] values = {Money.of(60), Money.of(40)};
        Money[] costBases = {Money.of(30), Money.of(10)};

        new ByValueRule().sell(values, costBases, VALUE, Money.of(150));

        assertThat(values).containsExactly(Money.ZERO, Money.ZERO);
        assertThat(costBases).containsExactly(Money.ZERO, Money.ZERO);
    }
}
