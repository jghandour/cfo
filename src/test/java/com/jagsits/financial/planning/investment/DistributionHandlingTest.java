package com.jagsits.financial.planning.investment;

import com.jagsits.financial.common.Money;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A return of capital reinvested: it comes off the cost base when it becomes payable (ITA s. 53(2)(h)(i.1)), past nil a
 * gain (s. 40(3)) added back (s. 53(1)(a)), before the units the distribution's cash buys join it (s. 47(1)).
 */
class DistributionHandlingTest implements WithAssertions {

    private static final Distributions PAID = Distributions.builder()
            .interest(Money.of(50))
            .returnOfCapital(Money.of(100))
            .build();

    /** $300 less the $100 returned is $200, no gain; the $150 reinvested brings it to $350. */
    @Test
    void withinTheCostBaseTheReturnOnlyLowersIt() {
        var reinvested = DistributionHandling.REINVEST.distribute(Money.of(300), PAID);
        assertThat(reinvested.costBase()).isEqualTo(Money.of(350));
        assertThat(reinvested.distributions().returnOfCapitalGain()).isEqualTo(Money.ZERO);
    }

    /**
     * $60 less the $100 returned is $40 below nil: a $40 gain, and the cost base nil, before the $150 reinvested buys
     * units; the cost base is then $150, not the $110 of netting the return against the reinvestment.
     */
    @Test
    void pastTheCostBaseTheReturnIsAGainBeforeTheUnitsBought() {
        var reinvested = DistributionHandling.REINVEST.distribute(Money.of(60), PAID);
        assertThat(reinvested.costBase()).isEqualTo(Money.of(150));
        assertThat(reinvested.distributions().returnOfCapitalGain()).isEqualTo(Money.of(40));
    }

    /** Paid out, the same return leaves the cost base nil with the same $40 gain. */
    @Test
    void paidOutTheReturnIsTheSameGain() {
        var paidOut = DistributionHandling.PAY_OUT.distribute(Money.of(60), PAID);
        assertThat(paidOut.costBase()).isEqualTo(Money.ZERO);
        assertThat(paidOut.distributions().returnOfCapitalGain()).isEqualTo(Money.of(40));
    }

    /** Moved to cash, the same return leaves the paying holding's cost base nil with the same $40 gain. */
    @Test
    void toCashTheReturnIsTheSameGain() {
        var toCash = DistributionHandling.TO_CASH.distribute(Money.of(60), PAID);
        assertThat(toCash.costBase()).isEqualTo(Money.ZERO);
        assertThat(toCash.distributions().returnOfCapitalGain()).isEqualTo(Money.of(40));
        assertThat(DistributionHandling.TO_CASH.paidOut(PAID, Money.of(500))).isEqualTo(Money.ZERO);
        assertThat(DistributionHandling.TO_CASH.reinvested(PAID)).isEqualTo(Money.ZERO);
        assertThat(DistributionHandling.TO_CASH.movesToCash()).isTrue();
    }
}
