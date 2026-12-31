package com.jagsits.financial.personal.benefit.cpp;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import lombok.Builder;
import lombok.Value;
import tools.jackson.databind.JsonNode;

/**
 * reference/cpp/retirement-pension.json: the CPP retirement pension's start ages and adjustments, its calculation,
 * survivors.
 */
@Value
@Builder
public class CppPensionTables implements ReferenceFile {
    ReferenceTable.Status status;
    List<Source> sources;
    JsonNode notes;
    int standardAge;
    int earliestAge;
    int latestAge;
    Assignment assignment;
    /** s. 42(1); Regulations s. 77(1)(c). */
    int familyAllowanceChildAge;
    /** s. 46(3), (3.1); Regulations s. 78.3, 78.4. */
    NavigableMap<Year, StartAdjustment> startAdjustments;

    DeathBenefit deathBenefit;
    Disability disability;
    Child child;
    PostRetirementBenefit postRetirementBenefit;
    Calculation calculation;
    /** s. 43, 45(2)(b); Regulations s. 62(3). */
    NavigableMap<Year, Factor> pensionIndexRatios;

    Survivor survivor;

    public InflationIndex pensionIndex(InflationIndex prices) {
        var rates = new LinkedHashMap<Year, Rate>();
        pensionIndexRatios.forEach(
                (year, ratio) -> rates.put(year, Rate.of(ratio.value().subtract(BigDecimal.ONE))));
        prices.rates().forEach((year, rate) -> {
            if (year.isAfter(pensionIndexRatios.lastKey())) {
                rates.put(year, rate);
            }
        });
        return InflationIndex.of(prices.base(), prices.rate(), rates);
    }

    /**
     * B of Regulations s. 78.3 (each month before 65) and 78.4 (each month after); s. 46(3)'s factor before 2011.
     */
    @Value
    @Builder
    public static class StartAdjustment {
        Rate reductionPerMonthRate;
        Rate increasePerMonthRate;
    }

    /**
     * s. 57: the death benefit's fixed sums (not indexed), and for an earlier death its formula's.
     */
    @Value
    @Builder
    public static class DeathBenefit {
        /**
         * s. 57(1)(b) for a death from amountFrom.
         */
        Money amount;

        Year amountFrom;
        /**
         * s. 57(1.1): the most s. 57(1)(a) gives for a death from cappedFrom.
         */
        Money cap;
        /**
         * s. 57(1.2) for a death from additionalFrom.
         */
        Money additionalAmount;

        Year additionalFrom;
        /**
         * s. 57(1)(a): the lesser of this many months of the pension and ympeRate of the year of death's YMPE.
         */
        int pensionMonths;

        Rate ympeRate;
        Year cappedFrom;
    }

    /**
     * The disability pension (s. 56, 69, 70) and the post-retirement disability benefit (s. 59.2, 70.01), and the
     * minimum qualifying period both take (s. 44(2), (4)).
     */
    @Value
    @Builder
    public static class Disability {
        /**
         * s. 56(2): the flat rate benefit commencing before flatRateYear; flatRateYear's is flatRateMonthly × the
         * Pension Index's ratio, adjusted each later year.
         */
        Money earlierFlatRateMonthly;

        Year flatRateYear;
        Money flatRateMonthly;
        /**
         * s. 59.2: postRetirementBenefitYear's benefit is postRetirementBenefitMonthly × the Pension Index's ratio,
         * adjusted each later year.
         */
        Year postRetirementBenefitYear;

        Money postRetirementBenefitMonthly;
        /**
         * s. 56(1)(b): this share of the retirement pension's parts.
         */
        Rate retirementPensionRate;
        /**
         * s. 56(4), (4.1), 48(2)(a)(i), (i.1): the base's average over the months or these, the greater, by the year
         * deemed disabled, each from its year.
         */
        NavigableMap<Year, Integer> minimumMonthsAfterDropout;
        /**
         * s. 69, 70.01: payable from the waitingMonths-th month after the one deemed disabled, or the next where in the
         * waitingWaivedYears before it one was received.
         */
        int waitingMonths;

        int waitingWaivedYears;
        /**
         * s. 44(2)(a), (4): contributions in ofLastYears of the lastYears calendar years last in the contributory
         * period, or in longYears with ofLastYearsLong of the last.
         */
        int lastYears;

        int ofLastYears;
        int longYears;
        int ofLastYearsLong;
        /**
         * S.C. 2007, c. 11, s. 36: s. 44(2)(a)(i.1)'s longYears apply to an application for a disability pension made
         * from longYearsAppliedFrom, the month s. 2 came into force ((1)), and for a late applicant (s. 44(1)(b)(ii))
         * only one deemed disabled from longYearsLateDeemedFrom, 15 months before ((2)).
         */
        YearMonth longYearsAppliedFrom;

        YearMonth longYearsLateDeemedFrom;
        /**
         * s. 44(1)(h)(i), 70.01: a post-retirement disability benefit for a disability deemed from this year.
         */
        Year postRetirementFrom;
        /**
         * A disability deemed before this year is taken as one a disability pension was approved for: the Act's earlier
         * minimum qualifying periods (before s. 44(2)(a)'s four of the last six years, S.C. 1997, c. 40, which Justice
         * Laws doesn't hold) aren't modelled.
         */
        Year minimumQualifyingPeriodFrom;
        /**
         * s. 51(1), B (a): for one born after disabledAfterBornAfter whose retirement pension commences from
         * disabledAfterPensionFrom, a month excluded by reason of disability after the disabledAfterAge-th birthday.
         */
        int disabledAfterAge;

        LocalDate disabledAfterBornAfter;
        Year disabledAfterPensionFrom;
    }

    /**
     * The disabled contributor's child's benefit and the orphan's benefit (s. 59): earlierFlatRateMonthly before
     * flatRateYear, whose amount is flatRateMonthly × the Pension Index's ratio plus flatRateAdded, each later year's
     * the one before's × the ratio; partTimeStudentRate of it for a part-time student. A child is a dependent child at
     * school to the studentAge-th birthday's month (s. 42(1)).
     */
    @Value
    @Builder
    public static class Child {
        Money earlierFlatRateMonthly;
        Year flatRateYear;
        Money flatRateMonthly;
        Money flatRateAdded;
        Rate partTimeStudentRate;
        int studentAge;
    }

    /**
     * Pension sharing (s. 65.1): a single assignment's non-contributor has reached nonContributorAge (s. 65.1(7)(c)),
     * and with one contributor the joint contributory periods end no earlier than the earlier of the non-contributor
     * reaching nonContributorEndAge and the approval (s. 65.1(8)); shareRate of the ratio of the months (s. 65.1(9));
     * it ceases monthsAfterSeparation after the month the spouses begin to live apart (s. 65.1(11)(b)).
     */
    @Value
    @Builder
    public static class Assignment {
        int nonContributorAge;
        int nonContributorEndAge;
        Rate shareRate;
        int monthsAfterSeparation;
    }

    /**
     * s. 59.1(1.1), (3) and (5): each part's C, its pension's replacement rate ÷ 40 as the Act rounds it.
     */
    @Value
    @Builder
    public static class PostRetirementBenefit {
        Rate baseRate;
        Rate firstAdditionalRate;
        Rate secondAdditionalRate;
    }

    @Value
    @Builder
    public static class Calculation {
        int contributoryPeriodStartAge;
        Year contributoryPeriodEarliestYear;
        /**
         * The Year's Basic Exemption from basicExemptionFixedFrom (s. 20(2)); before, the largest multiple of
         * basicExemptionRoundTo within the year's share of the YMPE (s. 20(1)): basicExemptionYmpeRates, each from its
         * year.
         */
        Money basicExemption;

        NavigableMap<Year, Rate> basicExemptionYmpeRates;
        Money basicExemptionRoundTo;
        Year basicExemptionFixedFrom;
        Rate baseReplacementRate;
        Rate firstAdditionalReplacementRate;
        Rate secondAdditionalReplacementRate;
        /**
         * The years the Maximum Pensionable Earnings Average averages (s. 42(1)), each from its year; for one born
         * before mpeaFewestYearsBornBefore, the first's.
         */
        NavigableMap<Year, Integer> mpeaYears;

        Year mpeaFewestYearsBornBefore;
        /**
         * s. 48(4)(a)(i)'s percentage by the year of the month the benefit becomes payable, each from its year.
         */
        NavigableMap<Year, Rate> generalDropoutRates;

        int minimumMonthsAfterDropout;
        int survivorMinimumMonthsAfterDropout;
        SurvivorQualifyingPeriod survivorQualifyingPeriod;
        /**
         * The highest months the first and second additional pensions average over (s. 48.1, 48.2).
         */
        int additionalBestMonths;

        Year firstAdditionalStartYear;
        Map<Year, Rate> firstAdditionalPhaseInRates;
        Year secondAdditionalStartYear;
        /**
         * A disability month's value: this share of the average of the disabilityDropInYears before the year disabled
         * and its own (s. 51.1, 51.2); or the highest value of the disabilityDropInEarlierMonths before the month
         * deemed disabled (s. 51(1)(b)(ii), (c)(ii)).
         */
        Rate disabilityDropInRate;

        int disabilityDropInYears;
        int disabilityDropInEarlierMonths;
        /**
         * s. 53.3(1), 53.4(1): A to E are the childRearingAttributionYears before the year the contributor became a
         * family allowance recipient.
         */
        int childRearingAttributionYears;

        int childRearingAttributionMonths;
        Rate childRearingAttributionMinimumRate;
    }

    /**
     * The minimum qualifying period for the death benefit and the survivor's pension (s. 44(3)): contributions
     * in one of every shareOfYearsDivisor of the contributory period's years and at least minimumYears, or in
     * enoughYears; the years after the one the contributor reaches afterAge without contributions not counted.
     */
    @Value
    @Builder
    public static class SurvivorQualifyingPeriod {
        int shareOfYearsDivisor;
        int minimumYears;
        int enoughYears;
        int afterAge;
    }

    @Value
    @Builder
    public static class Survivor {
        int olderAge;

        Rate age65AndOlderRate;
        Rate underAge65Rate;
        /** s. 58(1.1)(a): the flat rate benefit in flatRateYear, raised each later year by the Pension Index. */
        Year flatRateYear;

        Money flatRateMonthly;
        /** s. 58(2). */
        Rate ownPensionOffsetRate;
        /**
         * s. 58(2)(a), (c) offset a survivor's own retirement pension that commences to be payable after 1997 (this
         * year on), (c) from 65 only for one born after 1932 (this year on); (b), (d) the others, their ceiling the
         * average of this many YMPEs.
         */
        Year ownPensionOffsetFrom;

        Year ownPensionOffsetBornFrom;
        int earlyCeilingYmpeYears;
        /**
         * s. 44(1)(d): from this year every survivor; before, one 65 or older, leastAge or older at the death, with
         * dependent children then, or disabled ((i)); s. 58(1)(a) reduces the earnings-related part of one under 65 by
         * 1/reductionMonths for each month under unreducedAge.
         */
        Year everySurvivorFrom;

        int leastAge;
        int unreducedAge;
        int reductionMonths;
        int dependentChildAge;
        /** s. 58(6) for a death or a disability deemed in this year or later, (6.2) the others. */
        Year disabilityCombinedFrom;

        Rate disabilityLesserShareRate;
        Rate disabilityCeilingShareRate;
        /** ss. 44.2, 73(3) (S.C. 2024, c. 17, ss. 188, 192, 196(2)): divisions while separated bar/cease from here. */
        YearMonth dividedWhileSeparatedFrom;
    }
}
