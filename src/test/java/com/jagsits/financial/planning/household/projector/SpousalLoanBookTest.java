package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Yields;
import com.jagsits.financial.common.id.InvestmentId;
import com.jagsits.financial.planning.investment.Investment;
import com.jagsits.financial.planning.investment.ListedHoldings;
import com.jagsits.financial.planning.investment.SummaryHoldings;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;

@NullMarked
class SpousalLoanBookTest implements WithAssertions {

    @Test
    void pureCapitalGainHoldingsDoNotEarnIncomeFromProperty() {
        var summaryCapitalGainOnly = SummaryHoldings.builder()
                .balance(Money.of(50_000))
                .annualReturnRate(Rate.of("0.08"))
                .yields(Yields.builder()
                        .capitalGainsRate(Rate.of("0.03"))
                        .returnOfCapitalRate(Rate.of("0.01"))
                        .build())
                .build();
        var listedCapitalGainOnly = ListedHoldings.builder()
                .investments(List.of(Investment.builder()
                        .id(InvestmentId.of("growth"))
                        .balance(Money.of(50_000))
                        .annualReturnRate(Rate.of("0.08"))
                        .yields(Yields.builder()
                                .capitalGainsRate(Rate.of("0.02"))
                                .returnOfCapitalRate(Rate.of("0.01"))
                                .build())
                        .build()))
                .build();

        assertThat(SpousalLoanBook.earnsIncome(summaryCapitalGainOnly)).isFalse();
        assertThat(SpousalLoanBook.earnsIncome(listedCapitalGainOnly)).isFalse();
    }

    @Test
    void dividendInterestAndForeignIncomeYieldsEarnIncomeFromProperty() {
        for (var yields : List.of(
                Yields.builder().interestRate(Rate.of("0.02")).build(),
                Yields.builder().eligibleDividendRate(Rate.of("0.02")).build(),
                Yields.builder().nonEligibleDividendRate(Rate.of("0.02")).build(),
                Yields.builder().foreignIncomeRate(Rate.of("0.02")).build())) {
            var summary = SummaryHoldings.builder()
                    .balance(Money.of(50_000))
                    .annualReturnRate(Rate.of("0.05"))
                    .yields(yields)
                    .build();
            var listed = ListedHoldings.builder()
                    .investments(List.of(Investment.builder()
                            .id(InvestmentId.of("inc"))
                            .balance(Money.of(50_000))
                            .annualReturnRate(Rate.of("0.05"))
                            .yields(yields)
                            .build()))
                    .build();
            assertThat(SpousalLoanBook.earnsIncome(summary)).isTrue();
            assertThat(SpousalLoanBook.earnsIncome(listed)).isTrue();
        }
    }

    @Test
    void cashBalanceAndCashHoldingRequirePositiveReturnRateToEarnIncome() {
        var summaryWithInterestCash = SummaryHoldings.builder()
                .balance(Money.of(50_000))
                .annualReturnRate(Rate.of("0.07"))
                .cashBalance(Money.of(5_000))
                .cashReturnRate(Rate.of("0.03"))
                .build();
        var summaryWithZeroCash = SummaryHoldings.builder()
                .balance(Money.of(50_000))
                .annualReturnRate(Rate.of("0.07"))
                .cashBalance(Money.of(5_000))
                .cashReturnRate(Rate.ZERO)
                .build();
        var listedWithInterestCash = ListedHoldings.builder()
                .investments(List.of(Investment.builder()
                        .id(InvestmentId.of("cash"))
                        .type(Investment.Type.CASH)
                        .balance(Money.of(5_000))
                        .annualReturnRate(Rate.of("0.03"))
                        .build()))
                .build();
        var listedWithZeroCash = ListedHoldings.builder()
                .investments(List.of(Investment.builder()
                        .id(InvestmentId.of("cash"))
                        .type(Investment.Type.CASH)
                        .balance(Money.of(5_000))
                        .annualReturnRate(Rate.ZERO)
                        .build()))
                .build();

        assertThat(SpousalLoanBook.earnsIncome(summaryWithInterestCash)).isTrue();
        assertThat(SpousalLoanBook.earnsIncome(summaryWithZeroCash)).isFalse();
        assertThat(SpousalLoanBook.earnsIncome(listedWithInterestCash)).isTrue();
        assertThat(SpousalLoanBook.earnsIncome(listedWithZeroCash)).isFalse();

        var summaryNoCashBalanceWithReturnRate = SummaryHoldings.builder()
                .balance(Money.of(50_000))
                .annualReturnRate(Rate.of("0.07"))
                .cashReturnRate(Rate.of("0.03"))
                .build();
        var summaryZeroCashBalanceWithRoc = SummaryHoldings.builder()
                .balance(Money.of(50_000))
                .annualReturnRate(Rate.of("0.07"))
                .cashBalance(Money.ZERO)
                .cashReturnRate(Rate.of("0.03"))
                .yields(Yields.builder().returnOfCapitalRate(Rate.of("0.02")).build())
                .build();

        assertThat(SpousalLoanBook.earnsIncome(summaryNoCashBalanceWithReturnRate, false))
                .isFalse();
        assertThat(SpousalLoanBook.earnsIncome(summaryZeroCashBalanceWithRoc, false))
                .isFalse();
        assertThat(SpousalLoanBook.earnsIncome(summaryZeroCashBalanceWithRoc, true))
                .isTrue();
    }
}
