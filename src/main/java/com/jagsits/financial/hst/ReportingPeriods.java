package com.jagsits.financial.hst;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A registrant's reporting periods in its fiscal year (ETA s. 245(2), 246 to 249), from the year's threshold amount and
 * its quarters': the calculator's, and the election's validation, which needs their first days (s. 227(2)(b)).
 */
@Builder(toBuilder = true)
record ReportingPeriods(HstTables.Reporting rules) {

    /**
     * A reporting period by its fiscal months, {@code from} (from 0) to {@code to} (exclusive); {@code fiscalYear}
     * where it is the fiscal year (s. 238(1)(a)).
     */
    @Builder(toBuilder = true)
    record Span(HstComparison.Period period, int from, int to, boolean fiscalYear) {
        static Span of(HstComparison.Period period, int from, int to, boolean fiscalYear) {
            return Span.builder()
                    .period(period)
                    .from(from)
                    .to(to)
                    .fiscalYear(fiscalYear)
                    .build();
        }
    }

    /** A reporting period by its days; {@code fiscalYear} where it is the fiscal year (s. 238(1)(a)). */
    @Builder(toBuilder = true)
    record Dated(HstComparison.Period period, LocalDate start, LocalDate end, boolean fiscalYear) {}

    /**
     * The reporting period's threshold amount: the same supplies made in Canada, without exports (ETA s. 249(1)): this
     * year's sales and basic groceries, without its exports, when last year's aren't given.
     */
    WorkingMoney thresholdAmount(HstRequest request) {
        WorkingMoney own = request.findPriorSuppliesInCanada()
                .or(request::findPriorSupplies)
                .map(request::perYear)
                .orElseGet(() -> request.getSales()
                        .plus(request.getBasicGrocerySales())
                        .minus(request.getCapitalRealPropertySales())
                        .toWorking());
        return own.plus(request.findAssociatedSuppliesInCanada()
                .orElse(request.getAssociatedSupplies())
                .toWorking());
    }

    HstTables.Period thresholdPeriod(HstRequest request) {
        return rules.getPeriod(thresholdAmount(request));
    }

    /**
     * An election in effect (ETA s. 246 to 248), else last year's carried where the threshold amount allows it
     * (s. 245(2)(a)(ii), (b)(ii)), else the threshold amount's.
     */
    static HstComparison.Period period(HstRequest request, HstTables.Period thresholdPeriod) {
        List<HstComparison.Period> allowed = Stream.concat(
                        Stream.of(thresholdPeriod.getPeriod()), thresholdPeriod.getElections().stream())
                .toList();
        return Stream.of(request.findElectedPeriod(), request.findPriorPeriod())
                .flatMap(Optional::stream)
                .filter(allowed::contains)
                .findFirst()
                .orElse(thresholdPeriod.getPeriod());
    }

    /**
     * The first fiscal quarter whose threshold amount (ETA s. 249(2), as for the annual period's) has a monthly period:
     * the period is the fiscal month from it (s. 245(2)(b)(i)), a quarterly election ending as it begins (s.
     * 247(2)(b)).
     */
    @Nullable
    Integer monthlyFromQuarter(HstRequest request) {
        return IntStream.rangeClosed(2, FiscalCalendar.QUARTERS)
                .filter(q ->
                        rules.getPeriod(suppliesInCanadaBefore(request, q)).getPeriod() == HstComparison.Period.MONTHLY)
                .boxed()
                .findFirst()
                .orElse(null);
    }

    @Nullable
    Integer annualLastQuarter(HstRequest request, Money limit) {
        return IntStream.rangeClosed(2, 3)
                .filter(q -> suppliesInCanadaBefore(request, q).isGreaterThan(limit.toWorking()))
                .mapToObj(q -> q - 1)
                .findFirst()
                .orElseGet(() -> monthlyFromFourthQuarter(request) ? 3 : null);
    }

    private boolean monthlyFromFourthQuarter(HstRequest request) {
        return rules.getPeriod(suppliesInCanadaBefore(request, FiscalCalendar.QUARTERS))
                        .getPeriod()
                == HstComparison.Period.MONTHLY;
    }

    /**
     * The year's reporting periods by their fiscal months, {@code from} (from 0) to {@code to} (exclusive) (ETA
     * s. 245(2)): annual, the year, or s. 248(3)'s period to the end of the quarter before the one s. 248(2)(b) or
     * 245(2)(b)(i) ends it at; after it, or quarterly, each fiscal quarter, until the one whose threshold amount passes
     * the monthly threshold ((b)(i)), from which each is a fiscal month ((b)(ii) keeps it so).
     */
    List<Span> spans(HstRequest request) {
        var thresholdPeriod = thresholdPeriod(request);
        var period = period(request, thresholdPeriod);
        Integer monthlyFrom = period == HstComparison.Period.MONTHLY ? null : monthlyFromQuarter(request);
        var periods = new ArrayList<Span>();
        int from = 1;
        if (period == HstComparison.Period.ANNUAL) {
            Integer last = annualLastQuarter(request, requireNonNull(thresholdPeriod.getUpTo(), "Annual has one"));
            if (last == null) {
                return List.of(Span.of(HstComparison.Period.ANNUAL, 0, QuickElectionWindow.MONTHS, true));
            }
            periods.add(Span.of(HstComparison.Period.ANNUAL, 0, FiscalCalendar.MONTHS_A_QUARTER * last, false));
            from = last + 1;
        }
        for (int q = from; q <= FiscalCalendar.QUARTERS; q++) {
            int first = FiscalCalendar.MONTHS_A_QUARTER * (q - 1);
            boolean monthly = period == HstComparison.Period.MONTHLY || (monthlyFrom != null && q >= monthlyFrom);
            if (!monthly) {
                periods.add(
                        Span.of(HstComparison.Period.QUARTERLY, first, first + FiscalCalendar.MONTHS_A_QUARTER, false));
                continue;
            }
            for (int k = first; k < first + FiscalCalendar.MONTHS_A_QUARTER; k++) {
                periods.add(Span.of(HstComparison.Period.MONTHLY, k, k + 1, false));
            }
        }
        return periods;
    }

    /** The year's reporting periods by their days. */
    List<Dated> dated(HstRequest request, FiscalCalendar calendar) {
        return spans(request).stream()
                .map(span -> Dated.builder()
                        .period(span.period())
                        .start(calendar.monthStart(span.from()))
                        .end(calendar.monthStart(span.to()).minusDays(1))
                        .fiscalYear(span.fiscalYear())
                        .build())
                .toList();
    }

    /**
     * A fiscal quarter's threshold amount for the reporting period (ETA s. 249(2)): this year's supplies made in Canada
     * before it, basic groceries in, without exports and its real property that is capital property, with the
     * associates'.
     */
    static WorkingMoney suppliesInCanadaBefore(HstRequest request, int quarter) {
        return suppliesBefore(
                        request,
                        quarter,
                        q -> q.sales().plus(q.basicGrocerySales()),
                        request.getSales().plus(request.getBasicGrocerySales()),
                        q -> q.findAssociatedSuppliesInCanada()
                                .or(q::findAssociatedSupplies)
                                .orElse(Money.ZERO),
                        request.findAssociatedSuppliesInCanada().orElse(request.getAssociatedSupplies()))
                .minus(request.capitalRealPropertySalesIn(quarter - 1));
    }

    /**
     * A fiscal quarter's threshold amount: the business's own supplies in the year's quarters before it (its quarters'
     * when given, else the year's spread evenly) and the associates' in their quarters ending in those (by the
     * quarters when each gives them, else last year's spread evenly).
     */
    static WorkingMoney suppliesBefore(
            HstRequest request,
            int quarter,
            Function<HstRequest.Quarter, Money> own,
            Money yearOwn,
            Function<HstRequest.Quarter, Money> quarterAssociates,
            Money lastYearAssociates) {
        int quarters = FiscalCalendar.QUARTERS;
        if (request.getQuarters().isEmpty()) {
            return yearOwn.plus(lastYearAssociates)
                    .toWorking()
                    .times(quarter - 1)
                    .dividedBy(quarters);
        }
        var before = request.getQuarters().subList(0, quarter - 1);
        WorkingMoney associates = request.hasQuarterlyAssociatedSupplies()
                ? before.stream()
                        .map(quarterAssociates)
                        .collect(Money.summing())
                        .toWorking()
                : lastYearAssociates.toWorking().times(quarter - 1).dividedBy(quarters);
        return before.stream().map(own).collect(Money.summing()).toWorking().plus(associates);
    }
}
