package com.jagsits.financial.app;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.hst.HstCalculator;
import com.jagsits.financial.hst.HstRequest;
import com.jagsits.financial.planning.business.Hst;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.projection.ProjectionEngine.FromPlanRequest;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Each corporation's HST request from a plan (HstRequests, what the HST page fills from the plan) against
 * the plan and the projection's first year: its province and business type the plan's, its sales and taxable running
 * costs the plan's in startDate dollars (grown alike), last year's supplies its sales a year before, its associates'
 * supplies theirs; and for a business on the quick method that year, the HST it keeps in the projection is the
 * calculator's on that request, last year's revenue with HST the calculator's on last year's sales, the election tested
 * as the projection tests it, less the credits on its running costs it gives up: asked, as the projection asks it,
 * with the fiscal year's sales and running costs (the year's for the days its business earns in it, before the plan's
 * start too), and booked for the plan's part of those days.
 */
final class HstRequestsChecks implements WithAssertions {

    private static final int QUARTERS = 4;

    @Autowired
    HstCalculator calculator;

    final JsonMapper json = Json.mapper();

    void theMappedRequestIsThePlansAndGivesTheProjectionsHst(PlanCase plan) {
        var request = plan.request();
        JsonNode first = plan.projectionTree().path("years").path(0);
        Year year = Year.of(first.path("year").asInt());
        // The start the projection resolved (a plan may leave it to the run's day).
        LocalDate start = LocalDate.parse(
                plan.projectionTree().path("summary").path("startDate").asString());
        var differences = new ArrayList<String>();
        for (var corporation : request.getCorporations()) {
            var mapped = plan.calculatorRequests(FromPlanRequest.Subject.OfCorporation.builder()
                            .corporationId(corporation.getId())
                            .build())
                    .hst();
            assertThat(mapped).as("%s", corporation.getId()).isNotNull();
            var income = corporation.getBusinessIncome();
            var hst = income == null ? null : income.getHst();
            if (hst == null) {
                assertThat(mapped.getSales().isZero())
                        .as("%s: no HST, no sales", corporation.getId())
                        .isTrue();
                continue;
            }
            var row =
                    first.path("corporations").path(corporation.getId().value()).path("nominal");
            check(differences, corporation, mapped, hst, row, year, start);
        }
        assertThat(differences).as(plan.label()).isEmpty();
    }

    /**
     * The months' sales and taxable expenses as the year's {@code sales} and {@code expenses} split in the months'
     * proportions, to the cent, what each takes to its end less what the months before took (HstRequests' months).
     */
    private static List<HstRequest.Month> scaled(List<HstRequest.Month> months, Money sales, Money expenses) {
        Money monthsSales = months.stream().map(HstRequest.Month::getSales).collect(Money.summing());
        Money monthsExpenses =
                months.stream().map(HstRequest.Month::getTaxableExpenses).collect(Money.summing());
        var scaled = new ArrayList<HstRequest.Month>();
        Money salesTo = Money.ZERO;
        Money expensesTo = Money.ZERO;
        Money salesBefore = Money.ZERO;
        Money expensesBefore = Money.ZERO;
        for (var month : months) {
            salesTo = salesTo.plus(month.getSales());
            expensesTo = expensesTo.plus(month.getTaxableExpenses());
            Money s = cumulative(sales, salesTo, monthsSales);
            Money e = cumulative(expenses, expensesTo, monthsExpenses);
            scaled.add(month.toBuilder()
                    .sales(s.minus(salesBefore))
                    .taxableExpenses(e.minus(expensesBefore))
                    .build());
            salesBefore = s;
            expensesBefore = e;
        }
        return scaled;
    }

    private static Money cumulative(Money year, Money to, Money total) {
        return total.isZero() ? Money.ZERO : year.proRata(to, total).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    private void check(
            List<String> differences,
            Corporation corporation,
            HstRequest mapped,
            Hst hst,
            JsonNode row,
            Year year,
            LocalDate planStart) {
        String id = corporation.getId().value();
        if (mapped.getProvince() != corporation.findProvince().orElse(Province.DEFAULT)) {
            differences.add(id + ": province " + mapped.getProvince());
        }
        if (mapped.getBusinessType() != hst.getBusinessType()) {
            differences.add(id + ": businessType " + mapped.getBusinessType());
        }
        if (hst.getRevenue().isPositive()) {
            BigDecimal growth = mapped.getSales().ratioTo(hst.getRevenue());
            if (cents(mapped.getTaxableExpenses().amount())
                            .compareTo(cents(hst.getTaxableExpenses().amount().multiply(growth, MathContext.DECIMAL64)))
                    != 0) {
                differences.add(id + ": taxableExpenses " + mapped.getTaxableExpenses());
            }
        }
        if (hst.methodIn(year) != Hst.Method.QUICK) {
            if (row.path("hstKept").decimalValue().signum() != 0) {
                differences.add(id + ": HST kept on the regular method, " + row.path("hstKept"));
            }
            return;
        }
        // A corporation charging HST has business income.
        var income = requireNonNull(corporation.getBusinessIncome());
        BigDecimal yearly = hst.getRevenue().isPositive()
                ? income.getAmount()
                        .getValue()
                        .amount()
                        .multiply(mapped.getSales().ratioTo(hst.getRevenue()), MathContext.DECIMAL64)
                : income.getAmount().getValue().amount();
        BigDecimal earned = row.path("businessIncome").decimalValue();
        // The fiscal year's business income: the plan's, and what the business earned before the plan's start, its
        // year's days from its first in the year (both end on the same day: the business's end or a wind-up's).
        // Undated, it was carried on before the plan: the whole year. Each accrued at the cent, as the plan books it.
        var taxYear = corporation.taxYearEndingIn(year);
        LocalDate fiscalFrom = max(taxYear.start(), income.findStartDate().orElse(taxYear.start()));
        LocalDate planFrom = max(fiscalFrom, planStart);
        BigDecimal fiscalYearIncome = earned.add(cents(yearly.multiply(
                        BigDecimal.valueOf(ChronoUnit.DAYS.between(fiscalFrom, planFrom)), MathContext.DECIMAL64)
                .divide(BigDecimal.valueOf(taxYear.days()), MathContext.DECIMAL64)));
        if (yearly.signum() == 0 || earned.signum() == 0) {
            if (row.path("hstKept").decimalValue().signum() != 0) {
                differences.add(id + ": HST kept with no business income, " + row.path("hstKept"));
            }
            return;
        }
        // The calculator asked as the projection asks it (CorporateHst): the fiscal year's sales and taxable running
        // costs, the year's for the share of it the business earns.
        BigDecimal share = fiscalYearIncome.divide(yearly, MathContext.DECIMAL64);
        if (share.compareTo(BigDecimal.ONE) < 0) {
            Money sales = mapped.getSales().times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            Money expenses = mapped.getTaxableExpenses().times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            mapped = mapped.toBuilder()
                    .sales(sales)
                    .taxableExpenses(expenses)
                    .months(scaled(mapped.getMonths(), sales, expenses))
                    .build();
        }
        Money lastYearSales =
                Money.of(json.valueToTree(mapped).path("priorSupplies").decimalValue());
        var lastYear = calculator.compare(sold(mapped, lastYearSales));
        Money last = lastYear.quick().fiscalYearRevenue();
        Money before =
                calculator.compare(sold(mapped, yearBeforeLast(mapped))).quick().fiscalYearRevenue();
        var asked = mapped.toBuilder().priorRevenue(last).build();
        // As the projection asks it (HstMethod.Quick): an election made before the year, tested on the year before
        // last; one not in effect, made again on the year's first day, on the five quarters before it.
        var comparison = asked.findQuickElectionDay().isPresent()
                ? calculator.compare(withThresholdPeriod(asked, before))
                : null;
        if (comparison == null || !comparison.quick().eligible()) {
            var priorQuarters = new ArrayList<>(asked.getPriorQuarterRevenue());
            priorQuarters.add(before.dividedBy(QUARTERS).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
            Money lastQuarter = last.dividedBy(QUARTERS).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            for (int i = 0; i < QUARTERS; i++) {
                priorQuarters.add(lastQuarter);
            }
            comparison = calculator.compare(asked.toBuilder()
                    .quickElectionDay(null)
                    .priorQuarterRevenue(priorQuarters)
                    .build());
        }
        var quick = comparison.quick();
        BigDecimal kept = quick.eligible()
                ? quick.kept()
                        .minus(comparison.regular().inputTaxCredits())
                        .plus(quick.inputTaxCredits())
                        .amount()
                : BigDecimal.ZERO;
        // Booked for the plan's part of the fiscal year's days, at the cent (the rest on the start year's return
        // alone).
        BigDecimal expected =
                cents(kept.multiply(earned, MathContext.DECIMAL64).divide(fiscalYearIncome, MathContext.DECIMAL64));
        BigDecimal actual = row.path("hstKept").isMissingNode()
                ? BigDecimal.ZERO
                : row.path("hstKept").decimalValue();
        if (expected.compareTo(actual) != 0) {
            differences.add(id + ": hstKept " + actual + ", the calculator's " + expected);
        }
    }

    private static HstRequest withThresholdPeriod(HstRequest asked, Money revenue) {
        var periods = new ArrayList<>(asked.getElectionThresholdPeriods());
        periods.add(HstRequest.ThresholdPeriod.builder().revenue(revenue).build());
        return asked.toBuilder().electionThresholdPeriods(periods).build();
    }

    /** The year before last's sales: the small supplier test's first four calendar quarters. */
    private Money yearBeforeLast(HstRequest mapped) {
        var quarters = json.valueToTree(mapped).path("smallSupplier").path("quarters");
        BigDecimal sales = BigDecimal.ZERO;
        for (int i = 0; i < QUARTERS; i++) {
            sales = sales.add(quarters.path(i).path("taxableSupplies").decimalValue());
        }
        return Money.of(sales);
    }

    /** The business's year with these sales alone, for its revenue with HST. */
    private static HstRequest sold(HstRequest mapped, Money sales) {
        return HstRequest.builder()
                .province(mapped.getProvince())
                .businessType(mapped.getBusinessType())
                .sales(sales)
                .build();
    }

    private static LocalDate max(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }

    private static BigDecimal cents(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP);
    }
}
