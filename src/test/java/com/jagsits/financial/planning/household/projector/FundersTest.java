package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.SpousalLoanId;
import com.jagsits.financial.planning.household.projector.HouseholdFlow.Funder;
import java.util.LinkedHashMap;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** Exact {@link Ratio} shares in {@link Funders}: no 16-digit truncation before splitting amounts. */
class FundersTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");
    private static final SpousalLoanId LOAN = SpousalLoanId.of("spousal-loan");

    @Test
    void byAmountsKeepsExactOneTwelfthRatio() {
        var amounts = new LinkedHashMap<PersonId, Money>();
        amounts.put(ALEX, Money.of(10));
        amounts.put(SAM, Money.of(110));
        var shares = Funders.byAmounts(amounts);
        assertThat(shares.get(Funder.of(ALEX))).isEqualByComparingTo(Ratio.of(1, 12));
        assertThat(shares.get(Funder.of(SAM))).isEqualByComparingTo(Ratio.of(11, 12));
        assertThat(Money.of("0.06").times(shares.get(Funder.of(ALEX)))).isEqualTo(Money.of("0.01"));
    }

    @Test
    void depositedUnitsKeepExactShareRatio() {
        var funders = new Funders(Map.of(ALEX, Rate.ONE), Money.of(10));
        funders.deposited(Money.of(10), Money.of(110), Funders.by(SAM), () -> Money.ZERO);
        var composition = funders.composition();
        assertThat(composition.get(Funder.of(ALEX))).isEqualByComparingTo(Ratio.of(1, 12));
        assertThat(composition.get(Funder.of(SAM))).isEqualByComparingTo(Ratio.of(11, 12));
    }

    @Test
    void separatesDirectLoanFromGiftAndReinvestedOwnerIncome() {
        var funders = new Funders(Map.of(SAM, Rate.ONE), Money.ZERO);
        funders.deposited(Money.ZERO, Money.of(100), Funders.byLoan(ALEX, LOAN), () -> Money.ZERO);
        funders.deposited(Money.of(100), Money.of(100), Funders.by(ALEX), () -> Money.ZERO);
        funders.reinvested(Money.of(220), Money.of(20));

        var composition = funders.composition();
        assertThat(composition.get(Funder.loan(ALEX, LOAN))).isEqualByComparingTo(Ratio.of(5, 11));
        assertThat(composition.get(Funder.of(ALEX))).isEqualByComparingTo(Ratio.of(5, 11));
        assertThat(composition.get(Funder.of(SAM))).isEqualByComparingTo(Ratio.of(1, 11));
        assertThat(funders.isOwn()).isFalse();
    }
}
