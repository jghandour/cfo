package com.jagsits.financial.hst;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DueDay;
import com.jagsits.financial.common.Jurisdiction;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TimeLimits;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.function.IntFunction;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/** The year's reporting periods, returns and instalments (ETA s. 237, 238, 245 to 249). */
@Builder(toBuilder = true)
record HstReporting(HstTables.Reporting rules, ReportingPeriods reportingPeriods, TimeLimits timeLimits) {

    /**
     * The period the threshold amount sets without an election, or last year's carried over where the threshold amount
     * would let it be elected (ETA s. 245(2)(a)(ii), (b)(ii): a monthly one may always be), and the others it may
     * elect.
     */
    HstComparison.Reporting reporting(
            HstRequest request,
            Money netTax,
            IntFunction<Money> shortPeriodNetTax,
            @Nullable List<HstComparison.Gst34> returns) {
        WorkingMoney supplies = reportingPeriods.thresholdAmount(request);
        var thresholdPeriod = rules.getPeriod(supplies);
        List<HstComparison.Period> allowed = Stream.concat(
                        Stream.of(thresholdPeriod.getPeriod()), thresholdPeriod.getElections().stream())
                .toList();
        HstComparison.Period period = ReportingPeriods.period(request, thresholdPeriod);
        Integer monthlyFrom =
                period == HstComparison.Period.MONTHLY ? null : reportingPeriods.monthlyFromQuarter(request);
        return HstComparison.Reporting.builder()
                .thresholdAmount(supplies.toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .period(period)
                .electablePeriods(allowed.stream().filter(p -> p != period).toList())
                .returnDueMonthsAfterPeriod(getRequired(rules.getReturnDueMonthsAfterPeriod(), period))
                .netTax(netTax)
                .annual(
                        allowed.contains(HstComparison.Period.ANNUAL)
                                ? annual(request, thresholdPeriod, netTax, shortPeriodNetTax)
                                : null)
                .monthlyFromQuarter(monthlyFrom)
                .periods(periods(request, returns))
                .build();
    }

    /**
     * The year's reporting periods, with a fiscal year or months: each dated by the fiscal year, its return due as
     * s. 238(1) says, (a)(iii) for a period that is the fiscal year, (b) for any other; each with its return.
     */
    private List<HstComparison.ReportingPeriod> periods(
            HstRequest request, @Nullable List<HstComparison.Gst34> returns) {
        var calendar = request.findFiscalCalendar();
        if (calendar.isEmpty() && request.getMonths().isEmpty()) {
            return List.of();
        }
        var spans = reportingPeriods.spans(request);
        return IntStream.range(0, spans.size())
                .mapToObj(i -> {
                    var span = spans.get(i);
                    var end = calendar.map(c -> c.monthStart(span.to()).minusDays(1));
                    return HstComparison.ReportingPeriod.builder()
                            .period(span.period())
                            .fromMonth(span.from() + 1)
                            .toMonth(span.to())
                            .start(calendar.map(c -> c.monthStart(span.from())).orElse(null))
                            .end(end.orElse(null))
                            .returnDue(end.map(e -> returnDue(e, span.fiscalYear()))
                                    .orElse(null))
                            .gst34(returns == null ? null : returns.get(i))
                            .build();
                })
                .toList();
    }

    /** A time limit of months after the period's end (Interpretation Act s. 28), payable past a holiday (s. 26). */
    private DueDay returnDue(LocalDate end, boolean fiscalYear) {
        int months = getRequired(
                rules.getReturnDueMonthsAfterPeriod(),
                fiscalYear ? HstComparison.Period.ANNUAL : HstComparison.Period.QUARTERLY);
        return timeLimits.dueDay(end.plusMonths(months), Jurisdiction.FEDERAL);
    }

    private LocalDate payableOn(LocalDate due) {
        return timeLimits.dueOn(due, Jurisdiction.FEDERAL);
    }

    /**
     * Filing annually. The second or third quarter whose threshold amount is over the annual limit ends the annual
     * period before it (ETA s. 248(2)(b), 249(2)), and so does a fourth whose threshold amount makes it monthly
     * (s. 245(2)(b)(i), which carves out only the charities and listed financial institutions (a) makes annual, so it
     * overrides (a)); the quarters before are a period of their own (s. 248(3)) whose instalment base is the lesser of
     * its net tax annualized, A × 365 / B (s. 237(2)(a)(i)), B its days (without dates, its quarters of a 365-day
     * year), and last year's. Each fiscal quarter ending in the period has its instalment, due one month after it
     * (s. 237(1)).
     */
    private HstComparison.Annual annual(
            HstRequest request, HstTables.Period period, Money netTax, IntFunction<Money> shortPeriodNetTax) {
        Money limit = requireNonNull(period.getUpTo(), "A period that may elect annual has a threshold");
        Integer lastQuarter = reportingPeriods.annualLastQuarter(request, limit);
        var instalmentRules = rules.getAnnualFilerInstalments();
        var calendar = request.findFiscalCalendar();
        Money periodNetTax = lastQuarter == null ? netTax : shortPeriodNetTax.apply(lastQuarter);
        WorkingMoney base = periodNetTax.toWorking();
        if (lastQuarter != null) {
            int days = HstComparison.PurchaseThreshold.DAYS_IN_YEAR;
            base = calendar.map(c -> periodNetTax.toWorking().times(days).dividedBy(c.days(1, lastQuarter)))
                    .orElseGet(() -> periodNetTax
                            .toWorking()
                            .times(FiscalCalendar.QUARTERS)
                            .dividedBy(lastQuarter));
        }
        WorkingMoney lesser =
                base.min(request.findPriorNetTax().map(request::perYear).orElse(netTax.toWorking()));
        boolean required = !lesser.isLessThan(instalmentRules.getThreshold().toWorking());
        Money instalment = required
                ? lesser.times(instalmentRules.getShare()).toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                : Money.ZERO;
        // Nil instalments (s. 237(3)) are listed by their days; undated, there's nothing to list.
        int quarters =
                calendar.isPresent() || required ? (lastQuarter == null ? FiscalCalendar.QUARTERS : lastQuarter) : 0;
        var instalments = IntStream.rangeClosed(1, quarters)
                .mapToObj(q -> {
                    var due = calendar.map(c -> c.quarterEnd(q).plusMonths(instalmentRules.getDueMonthsAfterQuarter()));
                    return HstComparison.Instalment.builder()
                            .dueDate(due.orElse(null))
                            .paymentDate(due.map(this::payableOn).orElse(null))
                            .amount(instalment)
                            .build();
                })
                .toList();
        var end = calendar.map(c -> lastQuarter == null ? c.end() : c.quarterEnd(lastQuarter));
        return HstComparison.Annual.builder()
                .returnDueMonthsAfterPeriod(
                        getRequired(rules.getReturnDueMonthsAfterPeriod(), HstComparison.Period.ANNUAL))
                .lastQuarter(lastQuarter)
                .netTax(periodNetTax)
                // A period not a fiscal year, its return due as a quarter's is (s. 238(1)(b)).
                .shortPeriodReturnDueMonthsAfterPeriod(
                        lastQuarter == null
                                ? null
                                : getRequired(rules.getReturnDueMonthsAfterPeriod(), HstComparison.Period.QUARTERLY))
                .instalmentsRequired(required)
                .instalment(instalment)
                .instalmentDueMonthsAfterQuarter(instalmentRules.getDueMonthsAfterQuarter())
                .end(end.orElse(null))
                .returnDue(end.map(e -> returnDue(e, lastQuarter == null)).orElse(null))
                .instalments(instalments)
                .build();
    }
}
