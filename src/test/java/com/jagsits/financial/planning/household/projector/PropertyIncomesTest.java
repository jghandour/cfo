package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.planning.flow.TaxCharacter.*;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.personal.attribution.PropertyIncome;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import java.math.BigDecimal;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** The calculator's lines carry an account's income to the same return lines {@link AccountIncome} gives it. */
class PropertyIncomesTest implements WithAssertions {

    @Test
    void anAccountsIncomeGoesOnTheLinesAccountIncomeGivesIt() {
        var amounts = TaxableAmounts.of(INTEREST, Money.of(1_000))
                .plus(FOREIGN_INCOME, Money.of(300))
                .plus(FOREIGN_TAX_WITHHELD, Money.of(45))
                .plus(ELIGIBLE_DIVIDEND, Money.of(500))
                .plus(NON_ELIGIBLE_DIVIDEND, Money.of(200))
                .plus(CAPITAL_GAIN, Money.of(-700))
                .plus(BOND_CAPITAL_GAIN, Money.of(150))
                .plus(TRUST_CAPITAL_GAIN, Money.of(90))
                .plus(INVESTMENT_EXPENSE, Money.of(60))
                .plus(CAPITAL_DIVIDEND, Money.of(400));

        assertThat(PropertyIncomes.toReturn(PropertyIncomes.of(amounts)))
                .isEqualTo(AccountIncome.of(amounts, Rate.ONE));
    }

    /** A year's interest below zero is none, as AccountIncome takes it. */
    @Test
    void negativeInterestIsNone() {
        var amounts = TaxableAmounts.of(INTEREST, Money.of(-50));

        assertThat(PropertyIncomes.of(amounts).getInterestAndInvestmentIncome()).isEqualTo(Money.ZERO);
        assertThat(PropertyIncomes.toReturn(PropertyIncomes.of(amounts)))
                .isEqualTo(AccountIncome.of(amounts, Rate.ONE));
    }

    /** Each line shared among the pieces of the year as a running total at the cent: each line's parts add up to it. */
    @Test
    void eachLineIsSharedInTimeAtTheCent() {
        var income = PropertyIncome.builder()
                .interestAndInvestmentIncome(Money.of("100.01"))
                .sharesGainOrLoss(Money.of("-0.05"))
                .build();

        var parts = PropertyIncomes.sharedInTime(income, List.of(BigDecimal.ONE, BigDecimal.ONE));

        assertThat(parts)
                .extracting(PropertyIncome::getInterestAndInvestmentIncome, PropertyIncome::getSharesGainOrLoss)
                .containsExactly(
                        tuple(Money.of("50.01"), Money.of("-0.03")), tuple(Money.of("50.00"), Money.of("-0.02")));
    }
}
