package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Yields;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.reference.ByYear;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesByYear;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.corporate.tax.PassiveIncomePlanner.PassiveIncomeRequest.Portfolio;
import java.math.RoundingMode;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.NavigableMap;
import java.util.TreeMap;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Runs the corporate tax calculator on this year's investment income for its adjusted aggregate investment income
 * (Schedule 7 line 745), then for next year with the group's active business income at a range of this year's passive
 * incomes. The cost is the extra federal and provincial tax on business income pushed from the small business rate to
 * the general rate, the province's by its own grinds. Tax on the investment income itself is the same at every level
 * and left out. The law is the calculator's; what's here is which levels to try and what they cost.
 */
@RequiredArgsConstructor
class DefaultPassiveIncomePlanner implements PassiveIncomePlanner {

    private static final Money STEP = Money.of(10_000);

    /** The balance the portfolio's income per dollar is worked out on: large enough to keep a rate's digits. */
    private static final Money NOTIONAL_BALANCE = Money.of(1_000_000);

    private static final CorporationId GROUP = CorporationId.of("group");
    private static final CorporationId PORTFOLIO = CorporationId.of("portfolio");

    private final TablesByYear tablesUsed = new TablesByYear();

    private final ByYear<CorporateTaxTables> tablesByYear;
    private final CorporateTaxCalculator calculator;
    private final String engineVersion;

    @Override
    public PassiveIncomePlan plan(PassiveIncomeRequest request) {
        Year year = request.getYear();
        // This year's passive income grinds next year's business limit (s. 125(5.1)), by next year's rules.
        Year limitYear = year.plusYears(1);
        var passive = tablesByYear
                .forYear(limitYear)
                .federal()
                .getBusinessLimitGrinds()
                .getPassiveIncome();
        Money threshold = passive.getThreshold();

        var portfolio = request.findPortfolio();
        var schedule7 = schedule7(request, portfolio.map(Portfolio::getBalance).orElse(Money.ZERO));
        Money current = schedule7.adjustedAggregateInvestmentIncome();

        var taxes = steps(limitYear, request, passive);
        Money eliminatedAt = taxes.lastKey();
        taxes.computeIfAbsent(current, a -> businessTax(limitYear, request, a));

        var base = businessTax(limitYear, request, Money.ZERO);
        Money baseTax = base.totalTax();
        var rates = request.findShareholderRates();
        var levels = new ArrayList<PassiveIncomePlan.Level>();
        taxes.forEach((aaii, tax) -> levels.add(PassiveIncomePlan.Level.builder()
                .adjustedAggregateInvestmentIncome(aaii)
                .current(aaii.compareTo(current) == 0)
                .businessLimit(reducedBusinessLimit(tax))
                .passiveIncomeReduction(
                        tax.smallBusinessDeduction().businessLimit().passiveIncomeReduction())
                .smallBusinessIncome(tax.federal().smallBusinessIncome())
                .fullRateTaxableIncome(tax.fullRateTaxableIncome())
                .businessTax(tax.totalTax())
                .extraTax(tax.totalTax().minus(baseTax))
                .gripAdded(tax.grip().additions())
                .extraTaxAfterPersonalTax(
                        rates.map(r -> afterPersonalTax(base, tax, r)).orElse(null))
                .build()));

        var atCurrent = businessTax(limitYear, request, current);
        var atNextDollar = businessTax(limitYear, request, current.plus(Money.of(1)));
        Money extraTax = atCurrent.totalTax().minus(baseTax);
        Money nextDollar = atNextDollar.totalTax().minus(baseTax);
        return PassiveIncomePlan.builder()
                .engine(Engine.of(engineVersion, calculator.tablesUsed(year).plus(calculator.tablesUsed(limitYear))))
                .province(request.getProvince())
                .year(year)
                .threshold(threshold)
                .schedule7(schedule7)
                .businessLimit(atCurrent.smallBusinessDeduction().businessLimit())
                .eliminatedAt(eliminatedAt)
                .extraTax(extraTax)
                .marginalCost(nextDollar.minus(extraTax))
                .extraTaxAfterPersonalTax(
                        rates.map(r -> afterPersonalTax(base, atCurrent, r)).orElse(null))
                .marginalCostAfterPersonalTax(rates.map(r ->
                                afterPersonalTax(base, atNextDollar, r).minus(afterPersonalTax(base, atCurrent, r)))
                        .orElse(null))
                .portfolio(portfolio
                        .map(_ -> portfolioSize(request, threshold, eliminatedAt))
                        .orElse(null))
                .levels(levels)
                .build();
    }

    /**
     * Next year's return at the threshold and each step above it, up to where line 426 reaches nil: the threshold when
     * the taxable capital's grind takes the whole limit already, else where the passive income's does
     * (s. 125(5.1)(b)).
     */
    private NavigableMap<Money, CorporateTax> steps(
            Year limitYear, PassiveIncomeRequest request, CorporateTaxTables.PassiveIncome passive) {
        var taxes = new TreeMap<Money, CorporateTax>();
        Money threshold = passive.getThreshold();
        var atThreshold = businessTax(limitYear, request, threshold);
        taxes.put(threshold, atThreshold);
        if (!reducedBusinessLimit(atThreshold).isPositive()) {
            return taxes;
        }
        Money eliminatedAt = passive.eliminatedAt();
        for (Money a = threshold.plus(STEP); a.compareTo(eliminatedAt) < 0; a = a.plus(STEP)) {
            taxes.put(a, businessTax(limitYear, request, a));
        }
        taxes.put(eliminatedAt, businessTax(limitYear, request, eliminatedAt));
        return taxes;
    }

    private static Money reducedBusinessLimit(CorporateTax tax) {
        return tax.smallBusinessDeduction().businessLimit().reducedBusinessLimit();
    }

    /**
     * Where the grind starts and ends by the portfolio's balance: its adjusted aggregate investment income per dollar
     * (Schedule 7's on its yields alone, on a notional balance), and what the investment income outside it leaves.
     */
    private PassiveIncomePlan.PortfolioSize portfolioSize(
            PassiveIncomeRequest request, Money threshold, Money eliminatedAt) {
        var alone =
                request.withInvestmentIncome(CorporateInvestmentIncome.builder().build());
        Rate incomeRate = schedule7(alone, NOTIONAL_BALANCE)
                .adjustedAggregateInvestmentIncome()
                .shareOf(NOTIONAL_BALANCE);
        Money other = schedule7(request, Money.ZERO).adjustedAggregateInvestmentIncome();
        return PassiveIncomePlan.PortfolioSize.builder()
                .incomeRate(incomeRate)
                .balanceAtThreshold(balanceFor(threshold, other, incomeRate))
                .balanceAtElimination(balanceFor(eliminatedAt, other, incomeRate))
                .build();
    }

    /** This year's Schedule 7 on the investment income and the portfolio's yields on {@code balance}. */
    private T2Schedule7.Lines schedule7(PassiveIncomeRequest request, Money balance) {
        var income = request.getInvestmentIncome();
        var yields = request.findPortfolio().map(Portfolio::getYields).orElse(Yields.NONE);
        Money foreign = balance.times(yields.getForeignIncomeRate()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        var portfolioDividends = portfolioDividends(balance, yields);
        var dividendsReceived = request.getDividendsReceived();
        if (!portfolioDividends.isEmpty()) {
            var combined = new ArrayList<TaxableDividendReceived>(dividendsReceived.size() + portfolioDividends.size());
            combined.addAll(dividendsReceived);
            combined.addAll(portfolioDividends);
            dividendsReceived = combined;
        }
        return corporation(CorporateTaxRequest.builder()
                        .year(request.getYear())
                        .corporations(List.of(CorporateTaxYear.builder()
                                .id(GROUP)
                                .province(request.getProvince())
                                .investmentIncome(income.toBuilder()
                                        .interest(income.getInterest()
                                                .plus(balance.times(yields.getInterestRate())
                                                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP)))
                                        .foreignNonBusinessIncome(income.getForeignNonBusinessIncome()
                                                .plus(foreign))
                                        .foreignNonBusinessTaxPaid(income.getForeignNonBusinessTaxPaid()
                                                .plus(foreign.times(yields.getForeignTaxRate())
                                                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP)))
                                        .capitalGains(income.getCapitalGains()
                                                .plus(balance.times(yields.getCapitalGainsRate())
                                                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP)))
                                        .build())
                                .dividendsReceived(dividendsReceived)
                                .build()))
                        .build())
                .schedule7();
    }

    /** The portfolio's dividends on {@code balance}, a row of Schedule 3 from payers it isn't connected with. */
    private static List<TaxableDividendReceived> portfolioDividends(Money balance, Yields yields) {
        var dividends = Dividends.builder()
                .capital(Money.ZERO)
                .eligible(
                        balance.times(yields.getEligibleDividendRate()).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .nonEligible(balance.times(yields.getNonEligibleDividendRate())
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .build();
        return dividends.taxable().isPositive()
                ? List.of(TaxableDividendReceived.builder()
                        .fromCorporationId(PORTFOLIO)
                        .dividends(dividends)
                        .build())
                : List.of();
    }

    private CorporateTax businessTax(Year year, PassiveIncomeRequest request, Money aaii) {
        return corporation(CorporateTaxRequest.builder()
                .year(year)
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(GROUP)
                        .province(request.getProvince())
                        .activeBusinessIncome(request.getActiveBusinessIncome())
                        .opening(Opening.builder()
                                .adjustedAggregateInvestmentIncome(aaii)
                                .taxableCapital(request.getTaxableCapital())
                                .build())
                        .build()))
                .build());
    }

    private CorporateTax corporation(CorporateTaxRequest request) {
        return calculator.calculate(request).corporations().values().iterator().next();
    }

    /**
     * The grind's cost once the business income left after tax is paid out as dividends: the extra corporate tax, less
     * the personal tax on the dividends it leaves unpaid (non-eligible ones), less what paying the GRIP it adds as
     * eligible dividends instead of non-eligible ones saves.
     */
    private static Money afterPersonalTax(
            CorporateTax base, CorporateTax tax, PassiveIncomeRequest.ShareholderRates rates) {
        Money extraTax = tax.totalTax().minus(base.totalTax());
        Money moreEligible = tax.grip().additions().minus(base.grip().additions());
        return extraTax.minus(extraTax.times(rates.getNonEligibleDividendRate())
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .minus(moreEligible
                        .times(rates.getNonEligibleDividendRate().minus(rates.getEligibleDividendRate()))
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
    }

    private static @Nullable Money balanceFor(Money amount, Money other, Rate incomeRate) {
        return incomeRate.isPositive()
                ? amount.minus(other).atLeastZero().dividedBy(incomeRate).toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                : null;
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return tablesUsed.get(year, y -> calculator.tablesUsed(y).plus(calculator.tablesUsed(y.plusYears(1))));
    }
}
