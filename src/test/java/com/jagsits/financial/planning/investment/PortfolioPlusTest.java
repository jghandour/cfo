package com.jagsits.financial.planning.investment;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.InvestmentId;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** Holdings split into shares and put together (a co-owner's share of a transfer, a second transfer to a trust). */
class PortfolioPlusTest implements WithAssertions {

    private static Investment investment(String id, long balance, long cost) {
        return Investment.builder()
                .id(InvestmentId.of(id))
                .balance(Money.of(balance))
                .adjustedCostBase(Money.of(cost))
                .annualReturnRate(Rate.ZERO)
                .build();
    }

    @Test
    void aShareTakesThatShareOfEachHoldingsValueAndCost() {
        var part = new Portfolio(List.of(investment("fund", 1_000, 600))).share(Rate.of("0.25"));
        assertThat(part.value()).isEqualTo(Money.of(250));
        assertThat(part.costBase()).isEqualTo(Money.of(150));
    }

    /** The same investment is one holding, its value and cost added; another is a holding of its own. */
    @Test
    void theSameInvestmentIsOneHolding() {
        var first = new Portfolio(List.of(investment("fund", 1_000, 600)));
        var second = new Portfolio(List.of(investment("fund", 500, 500), investment("bond", 200, 200)));
        var both = first.plus(second);
        assertThat(both.investments()).hasSize(2);
        assertThat(both.valueAt(0)).isEqualTo(Money.of(1_500));
        assertThat(both.costBaseAt(0)).isEqualTo(Money.of(1_100));
        assertThat(both.valueAt(1)).isEqualTo(Money.of(200));
        assertThat(both.value()).isEqualTo(Money.of(1_700));
        assertThat(first.value()).isEqualTo(Money.of(1_000));
    }
}
