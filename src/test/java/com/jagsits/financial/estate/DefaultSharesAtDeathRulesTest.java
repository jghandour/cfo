package com.jagsits.financial.estate;

import com.jagsits.financial.capital.CapitalPropertyRules;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.corporate.tax.WindUpPaidOut;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** The estate's dispositions on the wind-ups, s. 112(3.2) worked by capital.TrustShareLoss, exact to the cent. */
class DefaultSharesAtDeathRulesTest implements WithAssertions {

    /** The reference file's (a)(iii) share, 1/2. */
    private final SharesAtDeathRules rules = new DefaultSharesAtDeathRules(
            CapitalPropertyRules.builder()
                    .capitalDividendStopLossShare(Rate.of("0.5"))
                    .smallHoldingThreshold(Rate.of("0.05"))
                    .build(),
            TablesUsed.NONE);

    private static WindUpPaidOut paid(String paidUpCapital, String capital, String taxable) {
        return WindUpPaidOut.builder()
                .capitalGain(Money.ZERO)
                .fundsDistributed(
                        Money.of(paidUpCapital).plus(Money.of(capital)).plus(Money.of(taxable)))
                .paidUpCapitalReturned(Money.of(paidUpCapital))
                .capitalDividend(Money.of(capital))
                .eligibleDividend(Money.ZERO)
                .nonEligibleDividend(Money.of(taxable))
                .dividendRefund(Money.ZERO)
                .build();
    }

    /**
     * Shares worth $1,000 at the death, a gain of 3¢ on them then, wound up for a $100 capital dividend and no paid-up
     * capital: a $1,000 loss. (a): the lesser of $100 and $1,000 less nil, $100, past half the lesser of $1,000 and
     * 3¢, 1.5¢: $99.985, $99.99 at the cent half up, the half not rounded first ($99.98).
     */
    @Test
    void theHalfOfTheGainAtDeathIsExact() {
        var disposition = rules.windUpDisposition(
                Money.of(1_000), Money.of("0.03"), paid("0", "100", "0"), Money.ZERO, Money.ZERO);

        assertThat(disposition.stopLossReduction()).isEqualTo(Money.of("99.99"));
        assertThat(disposition.capitalGain()).isEqualTo(Money.of("-900.01"));
    }

    /**
     * NewCo's shares, $1,000 at the death less a $400 note, wound up for $50 of paid-up capital, a $300 capital dividend
     * and $100 of taxable: a $550 loss, less the lesser of $300 and $550 less $100, with no (iii) (NewCo's shares weren't
     * acquired as a consequence of the death): $300.
     */
    @Test
    void newCosSharesHaveNoHalfOfTheGainAtDeath() {
        var disposition = rules.pipelineDisposition(Money.of(1_000), Money.of(400), paid("50", "300", "100"));

        assertThat(disposition.stopLossReduction()).isEqualTo(Money.of(300));
        assertThat(disposition.capitalGain()).isEqualTo(Money.of(-250));
    }

    /**
     * The estate received a $200 capital dividend and $500 of taxable dividends on the shares before the wind-up, which
     * pays $100 more of capital and $100 taxable, none of paid-up capital, on shares worth $1,000 at the death with no
     * gain then: a $1,000 loss, less the lesser of $300 and $1,000 less $600, $300.
     */
    @Test
    void theDividendsTheEstateReceivedBeforeTheWindUpCount() {
        var disposition = rules.windUpDisposition(
                Money.of(1_000), Money.ZERO, paid("0", "100", "100"), Money.of(200), Money.of(500));

        assertThat(disposition.stopLossReduction()).isEqualTo(Money.of(300));
        assertThat(disposition.capitalGain()).isEqualTo(Money.of(-700));
    }
}
