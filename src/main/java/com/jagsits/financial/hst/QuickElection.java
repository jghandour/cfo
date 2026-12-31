package com.jagsits.financial.hst;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import java.time.LocalDate;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/** The quick method's election in the fiscal year (the Streamlined Accounting (GST/HST) Regulations s. 15, 16). */
@Builder(toBuilder = true)
record QuickElection(ReportingPeriods reportingPeriods) {

    /**
     * Where the election stands in the year. In effect at the year's start, it tests last fiscal year (s. 15(3)(b)) and,
     * over the limit, ends at the end of the first fiscal quarter that includes a reporting period (s. 16(2)(c)), an
     * annual filer's all year with last year ((b)); one taking effect in the year, or none given (as one taking effect
     * on its first day), tests the four quarters ending in either of the two before its own (s. 15(3)(a)). A revocation
     * ends it the day before (ETA s. 227(3)(b)). Made before the year, it stands at its start only where no earlier year
     * it was tested on ended it.
     */
    QuickElectionWindow window(HstRequest request, HstTables tables) {
        Rate rate = tables.getRate();
        var rules = tables.getQuickMethod();
        boolean inEffect = request.isQuickMethodElected();
        boolean endedBefore = inEffect && endedBefore(request, rate, rules);
        int from = electionMonth(request);
        WorkingMoney threshold = inEffect
                ? QuickThresholdAmounts.total(request, rate)
                : QuickThresholdAmounts.newElection(request, rate, from / FiscalCalendar.MONTHS_A_QUARTER + 1);
        boolean overLimit =
                threshold.isGreaterThan(rules.getMaximumAnnualSupplies().toWorking());
        boolean applies = !request.isExcludedBusiness() && !endedBefore;
        boolean ends = overLimit && inEffect && applies;
        Integer lastQuarter = ends ? lastQuarter(request) : null;
        return QuickElectionWindow.builder()
                .inEffectAtStart(inEffect)
                .endedBefore(endedBefore)
                .from(from)
                .thresholdAmount(threshold.toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .overLimit(overLimit)
                .byElection(request.isQuickElectionDated())
                .lastQuarter(lastQuarter)
                .endedWithLastYear(ends && lastQuarter == null)
                .revokedFrom(revocationMonth(request))
                .endsWithThisYear(!request.isExcludedBusiness() && !overLimit && endsWithThisYear(request, rate, rules))
                .build();
    }

    /**
     * The quick method's election by its days, with a fiscal year (the regulations' s. 16; ETA s. 227). Elected before
     * the year, its threshold amount is last fiscal year's (s. 15(3)(b)) and it runs as the year's quick method says
     * (s. 16(2)) or until a revocation takes effect (ETA s. 227(3)(b)). Taking effect in the year, it may where the
     * lesser of the four fiscal quarters ending in the last two before its own (s. 15(3)(a), "any period": the
     * registrant's choice), each annualized by its days, with the associates', is within the limit (s. 16(1)(b));
     * that threshold period is every period's of the year, so s. 16(2)(c) ends none in it, and (b) ends it with the
     * year as it carries. s. 16(1)(c) is taken as met.
     */
    static HstComparison.@Nullable QuickMethodElection election(HstRequest request, QuickElectionWindow window) {
        var calendar = request.findFiscalCalendar();
        var day = request.findQuickElectionDay();
        if (calendar.isEmpty() || day.isEmpty()) {
            return null;
        }
        var year = calendar.get();
        var election = HstComparison.QuickMethodElection.builder().totalThresholdAmount(window.thresholdAmount());
        if (request.isExcludedBusiness() || window.endedBefore() || (!window.inEffectAtStart() && window.overLimit())) {
            return election.build();
        }
        LocalDate from = window.inEffectAtStart() ? year.start() : day.get();
        LocalDate last = ceasedOn(window, year);
        if (last == null && window.endsWithThisYear()) {
            last = year.end();
        }
        var revocation = request.findQuickRevocationDay();
        if (revocation.isPresent() && (last == null || !revocation.get().isAfter(last))) {
            last = revocation.get().minusDays(1);
        }
        return election.inEffectFrom(last == null || !last.isBefore(from) ? from : null)
                .lastDay(last)
                .build();
    }

    /**
     * The quick method for s. 248(3)'s annual period cut short, which lies wholly under the method in effect on its
     * first day: used and covering the year's first month; an election in effect at the start but over the limit
     * ends by s. 16(2)(c) only for a monthly or quarterly filer, so for one filing annually it still covers the period.
     */
    HstComparison.@Nullable Quick annualPeriodQuick(
            HstRequest request, QuickElectionWindow window, HstComparison.@Nullable Quick used) {
        if (used == null || window.from() != 0) {
            return null;
        }
        if (!window.byElection()) {
            return used;
        }
        boolean annual = ReportingPeriods.period(request, reportingPeriods.thresholdPeriod(request))
                == HstComparison.Period.ANNUAL;
        boolean over = window.inEffectAtStart() && window.overLimit();
        return annual || !over ? used : null;
    }

    /**
     * The threshold periods an election made before the year was tested on, each annualized (s. 2(3), × 365 / C): the
     * one it was filed on, within the limit (s. 16(1)(b)), then each year's, the next one's threshold period
     * (s. 15(3)(b)), over which s. 16(2)(b) or (c) ends it in or before that next year. With the associates' as the
     * request gives them (the only ones it has).
     */
    private static boolean endedBefore(HstRequest request, Rate rate, HstTables.QuickMethod rules) {
        WorkingMoney associates = QuickThresholdAmounts.associatesWithTax(request, rate);
        WorkingMoney limit = rules.getMaximumAnnualSupplies().toWorking();
        return request.getElectionThresholdPeriods().stream()
                .anyMatch(period -> period.perYear().plus(associates).isGreaterThan(limit));
    }

    /** Over the limit, in effect at the year's start: the end of the quarter s. 16(2)(c) ends it at, or of last year. */
    private static @Nullable LocalDate ceasedOn(QuickElectionWindow window, FiscalCalendar year) {
        if (window.endedWithLastYear()) {
            return year.start().minusDays(1);
        }
        return window.findLastQuarter().map(year::quarterEnd).orElse(null);
    }

    /**
     * The fiscal month an election taking effect in the year begins (its day a reporting period's first, validated):
     * 0 for one in effect at the year's start, one on its first day, none given or an undated year.
     */
    private static int electionMonth(HstRequest request) {
        return request.isQuickMethodElected()
                ? 0
                : request.findQuickElectionDay()
                        .flatMap(day -> request.findFiscalCalendar().map(calendar -> calendar.monthOf(day)))
                        .orElse(0);
    }

    private static @Nullable Integer revocationMonth(HstRequest request) {
        return request.findQuickRevocationDay()
                .flatMap(day -> request.findFiscalCalendar().map(calendar -> calendar.monthOf(day)))
                .orElse(null);
    }

    /**
     * s. 16(2)(b): filing annually all year, with next year an annual period too (carried, ETA s. 245(2)(a)(ii): this
     * year's supplies made in Canada within the annual threshold, s. 249(1)), next year's total threshold amount, this
     * year's revenue with the associates' as given (s. 15(3)(b), 2(3)), over the limit ends the election with this
     * year.
     */
    private boolean endsWithThisYear(HstRequest request, Rate rate, HstTables.QuickMethod rules) {
        var thresholdPeriod = reportingPeriods.thresholdPeriod(request);
        if (ReportingPeriods.period(request, thresholdPeriod) != HstComparison.Period.ANNUAL) {
            return false;
        }
        Money limit = requireNonNull(thresholdPeriod.getUpTo(), "Annual has a threshold");
        boolean annualNextYear = reportingPeriods.annualLastQuarter(request, limit) == null
                && !ReportingPeriods.suppliesInCanadaBefore(request, HstComparison.QuarterThreshold.QUARTERS + 1)
                        .isGreaterThan(limit.toWorking());
        WorkingMoney nextThreshold = QuickThresholdAmounts.total(
                request.toBuilder().priorRevenue(null).priorRevenueEarlier(null).build(), rate);
        return annualNextYear
                && nextThreshold.isGreaterThan(rules.getMaximumAnnualSupplies().toWorking());
    }

    /**
     * The first fiscal quarter that includes a reporting period, read as contains (s. 16(2)(c): (b) takes the fiscal
     * year that is one, so "includes" divides the periods by length): the first for a monthly or quarterly filer and an
     * annual period ending with the first quarter; the one after an annual period ending with the second or third (s.
     * 248(3)'s period lying in no quarter), the fourth the year's end. Empty: filing annually all year, the election
     * ended with last year (s. 16(2)(b)).
     */
    private @Nullable Integer lastQuarter(HstRequest request) {
        var thresholdPeriod = reportingPeriods.thresholdPeriod(request);
        if (ReportingPeriods.period(request, thresholdPeriod) != HstComparison.Period.ANNUAL) {
            return 1;
        }
        Integer annualEnds = reportingPeriods.annualLastQuarter(
                request, requireNonNull(thresholdPeriod.getUpTo(), "Annual has a threshold"));
        if (annualEnds == null) {
            return null;
        }
        return annualEnds == 1 ? 1 : annualEnds + 1;
    }
}
