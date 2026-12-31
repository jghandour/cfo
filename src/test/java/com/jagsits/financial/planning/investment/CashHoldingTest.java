package com.jagsits.financial.planning.investment;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Yields;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.InvestmentId;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.PathMarket;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class CashHoldingTest implements WithAssertions {

    private static final LocalDate JAN_1 = LocalDate.parse("2026-01-01");
    private static final LocalDate DEC_31_NEXT = LocalDate.parse("2027-01-01");

    @Test
    void cashIgnoresMarketCrashAndKeepsCostBaseEqualToValue() {
        var assumptions = Assumptions.builder()
                .inflationRate(Rate.of("0.02"))
                .wageGrowthRate(Rate.of("0.025"))
                .shelterRate(Rate.of("0.02"))
                .indexationRate(Rate.of("0.02"))
                .build();
        var crash = PathMarket.of(
                assumptions,
                Year.of(2026),
                Map.of(Year.of(2026), Rate.of("0.02")),
                Map.of(Year.of(2026), Rate.of("-0.25")));

        var etf = Investment.builder()
                .id(InvestmentId.of("etf"))
                .balance(Money.of(10_000))
                .adjustedCostBase(Money.of(10_000))
                .annualReturnRate(Rate.of("0.08"))
                .build();
        var cash = Investment.builder()
                .id(InvestmentId.of("cash"))
                .type(Investment.Type.CASH)
                .balance(Money.of(2_000))
                .adjustedCostBase(Money.of(1_500))
                .annualReturnRate(Rate.of("0.04"))
                .build();

        var portfolio = new Portfolio(List.of(etf, cash));
        assertThat(portfolio.costBaseAt(1)).isEqualTo(Money.of(2_000));

        var paid = portfolio.grow(JAN_1, DEC_31_NEXT, crash, DistributionHandling.REINVEST);

        assertThat(paid.interest()).isEqualTo(Money.of(80));
        assertThat(portfolio.valueAt(1)).isEqualTo(Money.of(2_080));
        assertThat(portfolio.costBaseAt(1)).isEqualTo(Money.of(2_080));
        assertThat(portfolio.valueAt(0)).isLessThan(Money.of(10_000));
    }

    @Test
    void leastAndMostGainFirstDrainCashBeforeSecurities() {
        var lowGain = Investment.builder()
                .id(InvestmentId.of("low"))
                .balance(Money.of(10_000))
                .adjustedCostBase(Money.of(9_500))
                .annualReturnRate(Rate.of("0.05"))
                .build();
        var highGain = Investment.builder()
                .id(InvestmentId.of("high"))
                .balance(Money.of(10_000))
                .adjustedCostBase(Money.of(2_000))
                .annualReturnRate(Rate.of("0.05"))
                .build();
        var cash = Investment.builder()
                .id(InvestmentId.of("cash"))
                .type(Investment.Type.CASH)
                .balance(Money.of(3_000))
                .adjustedCostBase(Money.of(3_000))
                .annualReturnRate(Rate.ZERO)
                .build();

        var leastPortfolio = new Portfolio(
                List.of(lowGain, highGain, cash),
                LeastGainFirstTrading.builder().build().rule(List.of(lowGain, highGain, cash)));
        leastPortfolio.withdraw(Money.of(2_000));
        assertThat(leastPortfolio.valueAt(2)).isEqualTo(Money.of(1_000));
        assertThat(leastPortfolio.valueAt(0)).isEqualTo(Money.of(10_000));
        assertThat(leastPortfolio.valueAt(1)).isEqualTo(Money.of(10_000));

        var mostPortfolio = new Portfolio(
                List.of(lowGain, highGain, cash),
                MostGainFirstTrading.builder().build().rule(List.of(lowGain, highGain, cash)));
        mostPortfolio.withdraw(Money.of(4_000));
        assertThat(mostPortfolio.valueAt(2)).isEqualTo(Money.ZERO);
        assertThat(mostPortfolio.valueAt(1)).isEqualTo(Money.of(9_000));
        assertThat(mostPortfolio.valueAt(0)).isEqualTo(Money.of(10_000));
    }

    @Test
    void toCashMovesNetDistributionsToCashHoldingAndAutoCreatesOneWhenMissing() {
        var market = Market.constant(
                Assumptions.builder()
                        .inflationRate(Rate.of("0.02"))
                        .wageGrowthRate(Rate.of("0.025"))
                        .shelterRate(Rate.of("0.02"))
                        .indexationRate(Rate.of("0.02"))
                        .build(),
                Year.of(2026));

        var etf = Investment.builder()
                .id(InvestmentId.of("etf"))
                .balance(Money.of(10_000))
                .adjustedCostBase(Money.of(10_000))
                .annualReturnRate(Rate.of("0.05"))
                .yields(Yields.builder().eligibleDividendRate(Rate.of("0.02")).build())
                .build();

        var listed = ListedHoldings.builder().investments(List.of(etf)).build();
        var portfolio =
                listed.findPortfolio(InvestmentId.of("acct"), true, true).orElseThrow();
        assertThat(portfolio.investments()).hasSize(2);
        assertThat(portfolio.isCashAt(1)).isTrue();

        var paid = portfolio.grow(JAN_1, DEC_31_NEXT, market, DistributionHandling.TO_CASH);
        assertThat(paid.eligibleDividends()).isEqualTo(Money.of(200));
        assertThat(portfolio.valueAt(1)).isEqualTo(Money.of(200));
        assertThat(portfolio.costBaseAt(1)).isEqualTo(Money.of(200));
        assertThat(portfolio.valueAt(0)).isEqualTo(Money.of(10_300));
    }

    @Test
    void summaryHoldingsWithCashLowersToCashFirstWithdrawalAndInvestedDeposit() {
        var summary = SummaryHoldings.builder()
                .balance(Money.of(50_000))
                .adjustedCostBase(Money.of(40_000))
                .annualReturnRate(Rate.of("0.06"))
                .cashBalance(Money.of(5_000))
                .cashReturnRate(Rate.of("0.03"))
                .build();

        assertThat(summary.accountBalance()).isEqualTo(Money.of(55_000));
        assertThat(summary.openingValue(Investment.Type.CASH)).isEqualTo(Money.of(5_000));

        var registeredPortfolio =
                summary.findPortfolio(InvestmentId.of("tfsa"), false, false).orElseThrow();
        assertThat(registeredPortfolio.investments()).hasSize(2);
        assertThat(registeredPortfolio.isCashAt(1)).isTrue();

        registeredPortfolio.deposit(Money.of(1_000));
        assertThat(registeredPortfolio.valueAt(0)).isEqualTo(Money.of(51_000));
        assertThat(registeredPortfolio.valueAt(1)).isEqualTo(Money.of(5_000));

        registeredPortfolio.withdraw(Money.of(3_000));
        assertThat(registeredPortfolio.valueAt(0)).isEqualTo(Money.of(51_000));
        assertThat(registeredPortfolio.valueAt(1)).isEqualTo(Money.of(2_000));
    }

    @Test
    void propertyTradesIgnoresCashPositions() {
        var trades = new PropertyTrades(Map.of(), Set.of());
        var acct = AccountId.of("nonreg");
        var cash = Investment.builder()
                .id(InvestmentId.of("cash"))
                .type(Investment.Type.CASH)
                .balance(Money.of(5_000))
                .adjustedCostBase(Money.of(5_000))
                .annualReturnRate(Rate.ZERO)
                .build();
        var portfolio = new Portfolio(List.of(cash));
        var before = PropertyTrades.positions(acct, portfolio);
        assertThat(before).isEmpty();
        assertThat(PropertyTrades.costs(acct, portfolio, portfolio::costBaseAt)).isEmpty();
        assertThat(PropertyTrades.values(acct, portfolio, portfolio::valueAt)).isEmpty();
        trades.opened(acct, portfolio, JAN_1);
        assertThat(trades.holds(PropertyTrades.Held.of(acct, cash))).isFalse();
        portfolio.withdraw(Money.of(1_000));
        var changed = trades.traded(acct, portfolio, before, LocalDate.parse("2026-06-01"), true);
        assertThat(changed).isEmpty();
    }

    @Test
    void propertyTradesSkipsCashBesideSecuritiesInPositionsCostsAndValues() {
        var acct = AccountId.of("nonreg");
        var etf = Investment.builder()
                .id(InvestmentId.of("etf"))
                .security("XEQT")
                .balance(Money.of(10_000))
                .adjustedCostBase(Money.of(6_000))
                .annualReturnRate(Rate.of("0.06"))
                .build();
        var cash = Investment.builder()
                .id(InvestmentId.of("cash"))
                .type(Investment.Type.CASH)
                .balance(Money.of(5_000))
                .adjustedCostBase(Money.of(5_000))
                .annualReturnRate(Rate.ZERO)
                .build();
        var portfolio = new Portfolio(List.of(etf, cash));
        var etfKey = PropertyTrades.Held.of(acct, etf);

        assertThat(PropertyTrades.positions(acct, portfolio)).containsOnlyKeys(etfKey);
        assertThat(PropertyTrades.costs(acct, portfolio, portfolio::costBaseAt))
                .containsExactly(Map.entry(etfKey, Money.of(6_000)));
        assertThat(PropertyTrades.values(acct, portfolio, portfolio::valueAt))
                .containsExactly(Map.entry(etfKey, Money.of(10_000)));

        var trades = new PropertyTrades(Map.of(), Set.of());
        trades.opened(acct, portfolio, JAN_1);
        assertThat(trades.holds(etfKey)).isTrue();
        assertThat(trades.holds(PropertyTrades.Held.of(acct, cash))).isFalse();
    }

    @Test
    void withdrawInKindExcludesCashAcrossTradingRules() {
        var etf = Investment.builder()
                .id(InvestmentId.of("etf"))
                .balance(Money.of(10_000))
                .adjustedCostBase(Money.of(4_000))
                .annualReturnRate(Rate.of("0.06"))
                .build();
        var cash = Investment.builder()
                .id(InvestmentId.of("cash"))
                .type(Investment.Type.CASH)
                .balance(Money.of(5_000))
                .adjustedCostBase(Money.of(5_000))
                .annualReturnRate(Rate.ZERO)
                .build();

        // SummaryHoldings with cashBalance: in-kind gift takes securities, leaving cashBalance intact.
        var summary = SummaryHoldings.builder()
                .balance(Money.of(10_000))
                .adjustedCostBase(Money.of(4_000))
                .annualReturnRate(Rate.of("0.06"))
                .cashBalance(Money.of(5_000))
                .build()
                .findPortfolio(InvestmentId.of("sum"), true, false)
                .orElseThrow();
        assertThat(summary.nonCashValue()).isEqualTo(Money.of(10_000));
        assertThat(summary.withdrawInKind(Money.of(4_000))).isEqualTo(Money.of(2_400));
        assertThat(summary.valueAt(0)).isEqualTo(Money.of(6_000));
        assertThat(summary.valueAt(1)).isEqualTo(Money.of(5_000));

        // ByValue, LeastGainFirst, MostGainFirst: all leave CASH untouched during withdrawInKind.
        for (var trading : List.<Trading>of(
                ByValueTrading.builder().build(),
                LeastGainFirstTrading.builder().build(),
                MostGainFirstTrading.builder().build())) {
            var portfolio = new Portfolio(List.of(etf, cash), trading.rule(List.of(etf, cash)));
            assertThat(portfolio.nonCashValue()).isEqualTo(Money.of(10_000));
            assertThat(portfolio.withdrawInKind(Money.of(4_000))).isEqualTo(Money.of(2_400));
            assertThat(portfolio.valueAt(0)).isEqualTo(Money.of(6_000));
            assertThat(portfolio.valueAt(1)).isEqualTo(Money.of(5_000));
        }

        // All-cash portfolio has zero non-cash value and withdrawInKind leaves cash untouched.
        var cashOnly = new Portfolio(List.of(cash));
        assertThat(cashOnly.nonCashValue()).isEqualTo(Money.ZERO);
        assertThat(cashOnly.withdrawInKind(Money.of(1_000))).isEqualTo(Money.ZERO);
        assertThat(cashOnly.valueAt(0)).isEqualTo(Money.of(5_000));
    }

    @Test
    void depositsIntoListedHoldingsWithCashInvestInSecuritiesAndFallBackWhenAllCash() {
        var etfA = Investment.builder()
                .id(InvestmentId.of("etf-a"))
                .balance(Money.of(6_000))
                .adjustedCostBase(Money.of(6_000))
                .annualReturnRate(Rate.of("0.06"))
                .build();
        var etfB = Investment.builder()
                .id(InvestmentId.of("etf-b"))
                .balance(Money.of(4_000))
                .adjustedCostBase(Money.of(4_000))
                .annualReturnRate(Rate.of("0.06"))
                .build();
        var explicitCash = Investment.builder()
                .id(InvestmentId.of("cash"))
                .type(Investment.Type.CASH)
                .balance(Money.of(5_000))
                .adjustedCostBase(Money.of(5_000))
                .annualReturnRate(Rate.ZERO)
                .build();

        // TO_CASH synthetic cash under ByValue and GainOrder: deposits go 100% into securities by value.
        for (var trading : List.<Trading>of(
                ByValueTrading.builder().build(),
                LeastGainFirstTrading.builder().build(),
                MostGainFirstTrading.builder().build())) {
            var toCash = ListedHoldings.builder()
                    .investments(List.of(etfA, etfB))
                    .trading(trading)
                    .build()
                    .findPortfolio(InvestmentId.of("acct"), true, true)
                    .orElseThrow();
            toCash.deposit(Money.of(1_000));
            assertThat(toCash.valueAt(0)).isEqualTo(Money.of(6_600));
            assertThat(toCash.valueAt(1)).isEqualTo(Money.of(4_400));
            assertThat(toCash.valueAt(2)).isEqualTo(Money.ZERO);

            // Explicit positive cash holding is also excluded from deposit weighting.
            var withCash =
                    new Portfolio(List.of(etfA, etfB, explicitCash), trading.rule(List.of(etfA, etfB, explicitCash)));
            withCash.deposit(Money.of(1_000));
            assertThat(withCash.valueAt(0)).isEqualTo(Money.of(6_600));
            assertThat(withCash.valueAt(1)).isEqualTo(Money.of(4_400));
            assertThat(withCash.valueAt(2)).isEqualTo(Money.of(5_000));
        }

        // When non-cash holdings are currently $0 beside positive cash, deposits still invest in securities.
        var emptyEtf = etfA.withBalance(Money.ZERO).withAdjustedCostBase(Money.ZERO);
        var zeroSec = new Portfolio(List.of(emptyEtf, explicitCash));
        zeroSec.deposit(Money.of(1_000));
        assertThat(zeroSec.valueAt(0)).isEqualTo(Money.of(1_000));
        assertThat(zeroSec.valueAt(1)).isEqualTo(Money.of(5_000));

        // When ONLY CASH holdings exist, deposits fall back cleanly to cash.
        var allCash = new Portfolio(List.of(explicitCash));
        allCash.deposit(Money.of(1_000));
        assertThat(allCash.valueAt(0)).isEqualTo(Money.of(6_000));
        assertThat(allCash.costBaseAt(0)).isEqualTo(Money.of(6_000));

        var emptyCash =
                new Portfolio(List.of(explicitCash.withBalance(Money.ZERO).withAdjustedCostBase(Money.ZERO)));
        emptyCash.deposit(Money.of(500));
        assertThat(emptyCash.valueAt(0)).isEqualTo(Money.of(500));
        assertThat(emptyCash.costBaseAt(0)).isEqualTo(Money.of(500));
    }

    @Test
    void payOutDeductsCashInterestFromCashHolding() {
        var market = Market.constant(
                Assumptions.builder()
                        .inflationRate(Rate.of("0.02"))
                        .wageGrowthRate(Rate.of("0.025"))
                        .shelterRate(Rate.of("0.02"))
                        .indexationRate(Rate.of("0.02"))
                        .build(),
                Year.of(2026));
        var cash = Investment.builder()
                .id(InvestmentId.of("cash"))
                .type(Investment.Type.CASH)
                .balance(Money.of(10_000))
                .adjustedCostBase(Money.of(10_000))
                .annualReturnRate(Rate.of("0.05"))
                .build();
        var portfolio = new Portfolio(List.of(cash));

        var paid = portfolio.grow(JAN_1, DEC_31_NEXT, market, DistributionHandling.PAY_OUT);
        assertThat(paid.interest()).isEqualTo(Money.of(500));
        assertThat(portfolio.valueAt(0)).isEqualTo(Money.of(10_500));

        portfolio.payOut(Money.of(500));
        assertThat(portfolio.valueAt(0)).isEqualTo(Money.of(10_000));
        assertThat(portfolio.costBaseAt(0)).isEqualTo(Money.of(10_000));
    }

    @Test
    void listedHoldingsNormalizationDefaultsEmptyCashRateToZero() {
        var cash = Investment.builder()
                .id(InvestmentId.of("cash"))
                .type(Investment.Type.CASH)
                .balance(Money.of(2_000))
                .build();
        var normalized = (ListedHoldings)
                ListedHoldings.builder().investments(List.of(cash)).build().normalized(Rate.of("0.07"));
        var normalizedCash = normalized.getInvestments().getFirst();
        assertThat(normalizedCash.getAnnualReturnRate()).isEqualTo(Rate.ZERO);
        assertThat(normalizedCash.getAdjustedCostBase()).isEqualTo(Money.of(2_000));
    }
}
