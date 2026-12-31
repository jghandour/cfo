package com.jagsits.financial.personal.registered;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.*;
import java.math.RoundingMode;
import java.time.Month;
import java.time.Year;
import java.time.YearMonth;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.Value;
import tools.jackson.databind.JsonNode;

/**
 * @param withholding Reg. 103(4)
 * @param moneyPurchaseLimits by the money purchase limit's own year, the RRSP dollar limit's year before (s. 146(1)
 *     "RRSP dollar limit"): the wage index's growth in a year grows that year's average wage, so that year's limit (the
 *     YMPE's convention)
 */
@Builder(toBuilder = true)
record DefaultRrspRules(
        int attributionCalendarYears,
        Money overContributionBuffer,
        int overContributionBufferAge,
        Rate overContributionTaxPerMonthRate,
        Money transitionalAmountMaximum,
        Year transitionalAmountBufferAgeBefore,
        Rate earnedIncomeRate,
        int premiumDaysAfterYearEnd,
        int maturityAge,
        HomeBuyersPlan homeBuyersPlan,
        LifelongLearningPlan lifelongLearningPlan,
        WithholdingTiers withholding,
        IndexedByYear<DollarLimit> moneyPurchaseLimits,
        TablesUsed tables)
        implements RrspRules {

    static final String FILE = "registered/rrsp.json";

    DefaultRrspRules {
        requireNonNull(overContributionBuffer);
        requireNonNull(overContributionTaxPerMonthRate);
        requireNonNull(transitionalAmountMaximum);
        requireNonNull(transitionalAmountBufferAgeBefore);
        requireNonNull(earnedIncomeRate);
        requireNonNull(homeBuyersPlan);
        requireNonNull(lifelongLearningPlan);
        requireNonNull(withholding);
        requireNonNull(moneyPurchaseLimits);
        requireNonNull(tables);
    }

    static DefaultRrspRules of(Undated<Reference> read) {
        var reference = read.file();
        var rules = reference.getRules();
        var limits = new TreeMap<Year, DollarLimit>();
        reference
                .getDollarLimit()
                .forEach((year, limit) -> limits.put(
                        year.minusYears(1),
                        DollarLimit.builder()
                                .limit(limit)
                                .unrounded(limit.toWorking())
                                .indexing(rules.getDollarLimitIndexing())
                                .neverFalls(true)
                                .build()));
        Year last = limits.lastKey();
        limits.put(
                last,
                Maps.getRequired(limits, last).toBuilder()
                        .unrounded(beforeRounding(last, limits, reference))
                        .build());
        return DefaultRrspRules.builder()
                .tables(read.used())
                .earnedIncomeRate(rules.getDeductionLimit().getEarnedIncomeRate())
                .premiumDaysAfterYearEnd(rules.getDeductionLimit().getPremiumDaysAfterYearEnd())
                .maturityAge(rules.getMaturity().getAge())
                .homeBuyersPlan(rules.getHomeBuyersPlan())
                .lifelongLearningPlan(rules.getLifelongLearningPlan())
                .withholding(rules.getWithdrawalWithholding())
                .moneyPurchaseLimits(IndexedByYear.of(ByYear.of(limits)))
                .attributionCalendarYears(rules.getSpousalAttribution().getCalendarYearsCounted())
                .overContributionBuffer(rules.getOverContribution().getBuffer())
                .overContributionBufferAge(rules.getOverContribution().getBufferMinAge())
                .overContributionTaxPerMonthRate(rules.getOverContribution().getTaxPerMonthRate())
                .transitionalAmountMaximum(rules.getOverContribution().getTransitionalAmountMaximum())
                .transitionalAmountBufferAgeBefore(rules.getOverContribution().getTransitionalAmountBufferAgeBefore())
                .build();
    }

    /**
     * s. 147.1(1) "money purchase limit" (o)(i): 2009's × the year's average wage over 2009's, before the rounding. Not
     * a chain, so a projected year's grows from it, never from the published limit. The published limit is the greater
     * of it rounded and the year before's ((o)(ii)), or the app refuses to start.
     */
    private static WorkingMoney beforeRounding(Year year, Map<Year, DollarLimit> published, Reference reference) {
        var base = reference.getRules().getMoneyPurchaseLimitBase();
        var wages = reference.getWageMeasure();
        WorkingMoney product =
                base.getAmount().toWorking().proRata(averageWage(year, wages), averageWage(base.getYear(), wages));
        DollarLimit limit = Maps.getRequired(published, year);
        DollarLimit yearBefore = Maps.getRequired(published, year.minusYears(1));
        Money worked = limit.indexing().round(product).max(yearBefore.limit());
        if (!worked.equals(limit.limit())) {
            throw new IllegalStateException(
                    FILE + "/" + year + ": the money purchase limit worked from the wage measure, " + worked
                            + ", isn't the published " + limit.limit());
        }
        return product;
    }

    /** s. 147.1(1) "average wage": the wage measure's mean over the 12 months to June 30 of the year before. */
    private static WorkingMoney averageWage(Year year, Map<YearMonth, Money> wageMeasure) {
        YearMonth june = year.minusYears(1).atMonth(Month.JUNE);
        return Stream.iterate(june.minusMonths(11), month -> !month.isAfter(june), month -> month.plusMonths(1))
                .map(month -> Maps.getRequired(wageMeasure, month))
                .reduce(Money.ZERO, Money::plus)
                .toWorking()
                .dividedBy(12);
    }

    @Override
    public TablesUsed tablesUsed() {
        return tables;
    }

    @Override
    public List<Year> spousalPremiumYears(Year year) {
        return Stream.iterate(
                        year.minusYears(attributionCalendarYears - 1L), y -> !y.isAfter(year), y -> y.plusYears(1))
                .toList();
    }

    @Override
    public Rate withholdingRate(Money amount) {
        return withholding.rate(amount);
    }

    @Override
    public List<Money> withholdingTierLimits() {
        return withholding.limits();
    }

    @Override
    public int latestConversionAge() {
        return maturityAge;
    }

    @Override
    public Money earnedIncomeForDollarLimit(Year year, InflationIndex wages) {
        return dollarLimit(year.plusYears(1), wages)
                .dividedBy(earnedIncomeRate)
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /**
     * The year before's money purchase limit (s. 146(1) "RRSP dollar limit"): past the published years, the last
     * published one's product before rounding grown with the wage ratio since, to the nearest $10 half up, never below
     * the year before's (s. 147.1(1) "money purchase limit" (o)).
     */
    @Override
    public Money dollarLimit(Year year, InflationIndex wages) {
        Year limitYear = year.minusYears(1);
        var published = moneyPurchaseLimits.published();
        Year from = published.yearFor(limitYear);
        Money limit = published.forYear(limitYear).limit();
        for (Year y = from.plusYears(1); !y.isAfter(limitYear); y = y.plusYears(1)) {
            limit = limit.max(moneyPurchaseLimits.forYear(y, wages).limit());
        }
        return limit;
    }

    @Override
    public Year firstDollarLimitYear() {
        return Collections.min(moneyPurchaseLimits.published().years()).plusYears(1);
    }

    @Value
    @Builder
    static class Reference implements ReferenceFile {
        ReferenceTable.Status status;
        List<Source> sources;
        JsonNode notes;
        Map<Year, Money> dollarLimit;
        /** s. 147.1(1) "wage measure", by month: only the months the averages worked from it need. */
        Map<YearMonth, Money> wageMeasure;

        Rules rules;
    }

    @Value
    @Builder
    static class Rules {
        DeductionLimit deductionLimit;
        Maturity maturity;
        HomeBuyersPlan homeBuyersPlan;
        LifelongLearningPlan lifelongLearningPlan;
        WithholdingTiers withdrawalWithholding;
        SpousalAttribution spousalAttribution;
        OverContribution overContribution;
        Indexing dollarLimitIndexing;
        MoneyPurchaseLimitBase moneyPurchaseLimitBase;
    }

    /** s. 147.1(1) "money purchase limit" (n): 2009's, the amount each later year's is its wage ratio of. */
    @Value
    @Builder
    static class MoneyPurchaseLimitBase {
        Year year;
        Money amount;
    }

    @Value
    @Builder
    static class DeductionLimit {
        Rate earnedIncomeRate;
        int premiumDaysAfterYearEnd;
    }

    @Value
    @Builder
    static class Maturity {
        int age;
    }

    @Value
    @Builder
    static class SpousalAttribution {
        int calendarYearsCounted;
    }

    @Value
    @Builder
    static class OverContribution {
        Money buffer;
        int bufferMinAge;
        Rate taxPerMonthRate;
        Money transitionalAmountMaximum;
        Year transitionalAmountBufferAgeBefore;
    }
}
