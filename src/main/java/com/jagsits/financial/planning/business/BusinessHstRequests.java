package com.jagsits.financial.planning.business;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.hst.HstCalculator;
import com.jagsits.financial.hst.HstRequest;
import com.jagsits.financial.planning.common.Market;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.Builder;

/**
 * A business's HST request for a fiscal year, whoever carries it on, from its {@link Hst}: last year's sales its last
 * fiscal year's supplies (no sales of real property, capital assets or exports in the plan); its quick method election
 * in effect when it was on the quick method last year, taken as taking effect on last year's first day, the request
 * undated ({@link HstMethod.Quick} adds last year's revenue and the years the election was tested on). Each owner gives
 * its fiscal years (its year seam) and its associates' supplies.
 */
public final class BusinessHstRequests {

    private static final int QUARTERS = 4;
    private static final int DAYS_IN_YEAR = 365;

    private BusinessHstRequests() {}

    /** A business that charges no HST, for a page to start from: no sales, in its province. */
    public static HstRequest withoutSales(Province province) {
        return HstRequest.builder().sales(Money.ZERO).province(province).build();
    }

    /**
     * Its fiscal year {@code period}, its business earning the whole of it; {@code prior} the fiscal year before it.
     * Empty: a business that charges no HST.
     */
    public static Optional<HstRequest> whole(
            BusinessOwner owner, Province province, TaxYear period, TaxYear prior, Market market) {
        return of(Inputs.builder()
                .owner(owner)
                .province(province)
                .taxYear(period)
                .prior(prior)
                .closes(period.end())
                .market(market)
                .share(Rate.ONE)
                .lastYearShare(Rate.ONE)
                .build());
    }

    /**
     * Its fiscal year's, as the projection works it: the year's sales and taxable expenses for the part of the year its
     * business earns in it (from its start, to its end or {@code closes}: BusinessAccruals.fiscalYearShare), what was
     * earned before the plan's start the fiscal year's all the same, and last year's supplies alike. A business carried
     * on before the plan (undated) earns the whole of its first year.
     *
     * @param prior its fiscal year before {@code taxYear}
     */
    public static Optional<HstRequest> ofFiscalYear(
            BusinessOwner owner, Province province, TaxYear taxYear, TaxYear prior, LocalDate closes, Market market) {
        return of(Inputs.builder()
                .owner(owner)
                .province(province)
                .taxYear(taxYear)
                .prior(prior)
                .closes(closes)
                .market(market)
                .share(BusinessAccruals.fiscalYearShare(owner, closes, taxYear, market))
                .lastYearShare(BusinessAccruals.fiscalYearShare(owner, closes, prior, market))
                .build());
    }

    @Builder(toBuilder = true)
    private record Inputs(
            BusinessOwner owner,
            Province province,
            TaxYear taxYear,
            TaxYear prior,
            LocalDate closes,
            Market market,
            Rate share,
            Rate lastYearShare) {
        private Inputs {
            requireNonNull(owner);
            requireNonNull(province);
            requireNonNull(taxYear);
            requireNonNull(prior);
            requireNonNull(closes);
            requireNonNull(market);
            requireNonNull(share);
            requireNonNull(lastYearShare);
        }
    }

    private static Optional<HstRequest> of(Inputs inputs) {
        var owner = inputs.owner();
        var income = owner.getBusinessIncome();
        if (income == null || income.getHst() == null) {
            return Optional.empty();
        }
        var taxYear = inputs.taxYear();
        var prior = inputs.prior();
        var market = inputs.market();
        Year year = Year.from(taxYear.end());
        var hst = income.getHst();
        var growth = income.getAmount().getGrowth();
        Money sales = part(growth.grow(hst.getRevenue(), year, market), inputs.share());
        Money expenses = part(growth.grow(hst.getTaxableExpenses(), year, market), inputs.share());
        return Optional.of(HstRequest.builder()
                .province(inputs.province())
                .businessType(hst.getBusinessType())
                .sales(sales)
                .taxableExpenses(expenses)
                .months(months(owner, taxYear, inputs.closes(), market, sales, expenses))
                .priorSupplies(
                        part(growth.grow(hst.getRevenue(), Year.from(prior.end()), market), inputs.lastYearShare()))
                .quickElectionDay(hst.methodIn(Year.from(prior.end())) == Hst.Method.QUICK ? prior.start() : null)
                .priorPeriod(hst.findReportingPeriod().orElse(null))
                .build());
    }

    /**
     * Its fiscal year's months (ETA s. 243(2)), each one's sales and taxable expenses the year's in proportion to the
     * business income it accrues in the month (BusinessAccruals.fiscalYearIncome), to the cent, what accrued to its end
     * less what accrued before; none where the year accrues none.
     */
    private static List<HstRequest.Month> months(
            BusinessOwner owner, TaxYear taxYear, LocalDate closes, Market market, Money sales, Money expenses) {
        var toMonthEnds = BusinessAccruals.fiscalYearIncomeToMonthEnds(owner, closes, taxYear, market);
        Money total = toMonthEnds.getLast();
        if (!total.isPositive()) {
            return List.of();
        }
        var months = new ArrayList<HstRequest.Month>();
        Money salesBefore = Money.ZERO;
        Money expensesBefore = Money.ZERO;
        for (Money accrued : toMonthEnds) {
            Money salesTo = toCents(sales.proRata(accrued, total));
            Money expensesTo = toCents(expenses.proRata(accrued, total));
            months.add(HstRequest.Month.builder()
                    .sales(salesTo.minus(salesBefore))
                    .taxableExpenses(expensesTo.minus(expensesBefore))
                    .build());
            salesBefore = salesTo;
            expensesBefore = expensesTo;
        }
        return List.copyOf(months);
    }

    /**
     * A year's amount by its fiscal quarters, as its months' sales fall (the business income each accrues,
     * {@link #months}): each quarter what its running total to the cent comes to less the quarter before's; spread
     * evenly where the year's request has no months (a year whose business accrues none).
     */
    public static List<Money> byQuarter(HstRequest year, Money amount) {
        var months = year.getMonths();
        Money sales = months.stream().map(HstRequest.Month::getSales).collect(Money.summing());
        if (months.size() != QUARTERS * 3 || !sales.isPositive()) {
            Money even = amount.dividedBy(QUARTERS).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            Money last = amount.minus(even.times(QUARTERS - 1));
            return List.of(even, even, even, last);
        }
        var quarters = new ArrayList<Money>();
        Money salesTo = Money.ZERO;
        Money before = Money.ZERO;
        for (int q = 0; q < QUARTERS; q++) {
            for (int m = 3 * q; m < 3 * q + 3; m++) {
                salesTo = salesTo.plus(months.get(m).getSales());
            }
            Money to = toCents(amount.proRata(salesTo, sales));
            quarters.add(to.minus(before));
            before = to;
        }
        return List.copyOf(quarters);
    }

    /**
     * An associate's supplies and tax in its last fiscal year (Streamlined Accounting (GST/HST) Regulations s.
     * 2(3)(b)): its sales and the tax on them, its revenue with HST less its sales at its own province's rate.
     */
    public static HstMethod.AssociateSupply asAssociate(HstRequest their, HstCalculator calculator) {
        Money sales = their.getSales();
        return HstMethod.AssociateSupply.builder()
                .supplies(sales)
                .tax(calculator.compare(their).quick().fiscalYearRevenue().minus(sales))
                .build();
    }

    /**
     * An associate's supplies and tax in its last fiscal year {@code period}, annualized by {@code 365 / period.days()}
     * when {@code period} is not 365 days (Streamlined Accounting (GST/HST) Regulations s. 2(3)(b):
     * {@code (D + E) × (365 / F)}; ETA s. 249(1)(b): {@code C × (365 / D)}).
     */
    public static HstMethod.AssociateSupply asAssociate(HstRequest their, TaxYear period, HstCalculator calculator) {
        Money sales = their.getSales();
        Money tax = calculator.compare(their).quick().fiscalYearRevenue().minus(sales);
        long days = period.days();
        return HstMethod.AssociateSupply.builder()
                .supplies(annualize(sales, days))
                .tax(annualize(tax, days))
                .build();
    }

    private static Money annualize(Money amount, long days) {
        return days == DAYS_IN_YEAR
                ? amount
                : toCents(amount.toWorking().times(DAYS_IN_YEAR).dividedBy(days));
    }

    /** Adds associated supplies and tax to {@code request}, preserving any already on it. */
    public static HstRequest withAssociates(HstRequest request, HstMethod.AssociateSupply extra) {
        if (extra.isZero()) {
            return request;
        }
        return request.toBuilder()
                .associatedSupplies(request.getAssociatedSupplies().plus(extra.supplies()))
                .associatedTax(request.findAssociatedTax().orElse(Money.ZERO).plus(extra.tax()))
                .build();
    }

    private static Money toCents(WorkingMoney amount) {
        return amount.toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    private static Money part(Money year, Rate share) {
        return share.compareTo(Rate.ONE) >= 0 ? year : year.times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }
}
