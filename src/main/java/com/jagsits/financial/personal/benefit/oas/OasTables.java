package com.jagsits.financial.personal.benefit.oas;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.Indexable;
import com.jagsits.financial.common.reference.Indexing;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import tools.jackson.databind.JsonNode;

/**
 * reference/oas/<year>.json: the OAS pension (maximum, start ages, deferral, residence) and the GIS. The maximums and
 * the GIS's thresholds follow prices; the employment and top-up exemptions are fixed (OAS Act s. 2, 12.1).
 */
@Value
@With
@Builder(toBuilder = true)
class OasTables implements ReferenceFile, Indexable<OasTables> {
    ReferenceTable.Status status;
    List<Source> sources;
    JsonNode notes;
    Year year;
    /**
     * The quarter the amounts are for (its first month); the others are indexed from it.
     */
    YearMonth quarter;

    Money maximumMonthly;
    /**
     * Published for the quarters before its quarter that a payment period of the year's months reaches, from July of
     * the year before (OAS Act s. 2 "payment period", s. 7(2)): the year's first quarter is adjusted from the one before.
     */
    List<Quarter> earlierQuarters;
    /** OAS Regulations s. 8. */
    Indexing pensionIndexing;
    /**
     * Statistics Canada's Consumer Price Index for Canada, all items, by month (OAS Act s. 2), from the year's first
     * quarter's second adjustment quarter to the latest published; later months are the plan's.
     */
    List<ConsumerPriceIndex> consumerPriceIndex;
    /** A payment quarter's first adjustment quarter starts this many months before it (OAS Act s. 2). */
    int firstAdjustmentQuarterMonthsBefore;
    /** OAS Regulations s. 9(2). */
    int cpiAverageDecimals;
    /**
     * The decimals Statistics Canada publishes a month's index to: a projected month's too.
     */
    int cpiPublishedDecimals;
    /** OAS Act s. 3(1)(b)(iii), (c)(iii), (2)(b). */
    int adultAge;

    int earliestAge;
    int latestAge;
    /** OAS Act s. 19(1)(b), 21(1)(a): the Allowances from this age until earliestAge. */
    int allowanceAge;

    Rate deferralIncreasePerMonthRate;
    /** OAS Act s. 7.1(4)(a). */
    YearMonth deferralIncreaseFrom;
    /** The pension rises by olderIncreaseRate from the month after the olderAge birthday. */
    int olderAge;

    Rate olderIncreaseRate;
    int fullResidencyYears;
    int minimumResidencyYears;
    /**
     * Under this many years a partial pension is paid only to one resident in Canada the day before approval (OAS Act
     * s. 3(2)(b)), and is suspended suspensionMonthsAfterLeaving after the end of the month they cease to reside there
     * (s. 9(3), (4)), or after that many consecutive months outside Canada, the month they left not counted (s. 9(1),
     * (2)).
     */
    int minimumResidencyYearsAbroad;

    int suspensionMonthsAfterLeaving;
    July1977 july1977;
    Gis gis;

    /** The Act doesn't round the indexed amounts. */
    @Override
    public OasTables indexed(Factor factor) {
        return toBuilder()
                .maximumMonthly(maximumMonthly.times(factor).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .gis(gis.indexed(factor))
                .build();
    }

    Optional<Money> findEarlierMaximumMonthly(YearMonth month) {
        return earlierQuarters.stream()
                .filter(q -> !month.isBefore(q.getQuarter())
                        && month.isBefore(q.getQuarter().plusMonths(3)))
                .findFirst()
                .map(Quarter::getMaximumMonthly);
    }

    /** The full pension published for the quarter (its first month): the table's own or an earlier one's. */
    Optional<Money> findPublishedMaximumMonthly(YearMonth quarter) {
        if (quarter.equals(this.quarter)) {
            return Optional.of(maximumMonthly);
        }
        return earlierQuarters.stream()
                .filter(q -> q.getQuarter().equals(quarter))
                .findFirst()
                .map(Quarter::getMaximumMonthly);
    }

    Optional<Factor> findConsumerPriceIndex(YearMonth month) {
        return consumerPriceIndex.stream()
                .filter(c -> c.getMonth().equals(month))
                .findFirst()
                .map(ConsumerPriceIndex::getIndexFactor);
    }

    /**
     * OAS Act s. 3(1)(a), (b): the full pension of one who on {@code date} was a pensioner, or was {@code age} and
     * resident in Canada (or had resided there after 18, or held a visa), with residence in Canada the
     * {@code residedYearsBeforeApproval} before approval, or {@code residedYearsIfPresent} with presence in Canada
     * after 18 before those years {@code presenceTimesAbsences} times the absences in them.
     */
    @Value
    @Builder
    static class July1977 {
        LocalDate date;
        int age;
        int residedYearsBeforeApproval;
        int presenceTimesAbsences;
        int residedYearsIfPresent;
    }

    @Value
    @Builder
    static class ConsumerPriceIndex {
        YearMonth month;
        Factor indexFactor;
    }

    @Value
    @Builder
    static class Quarter {
        YearMonth quarter;

        Money maximumMonthly;
    }

    @Override
    public Factor yearlyFactor(Factor ratio) {
        return ratio;
    }

    @Value
    @With
    @Builder
    static class Gis {
        Level single;
        Level spouseReceivesOas;
        Level spouseWithoutOas;
        Money topUpExemptionSingle;
        Money topUpExemptionCouple;
        Rate topUpReductionRate;
        Money employmentExemption;
        Money employmentPartialExemption;
        Rate employmentPartialExemptionRate;
        /** OAS Act s. 2 "income" (d). */
        Factor unusedDividendTaxCreditFactor;
        /**
         * The Allowance for the Survivor's supplement equivalent (OAS Act s. 22(4)): derived (see the file's notes).
         */
        Money survivorAllowanceSupplementMonthly;

        /** OAS Regulations s. 6. */
        Money minimumAllowanceMonthly;

        /**
         * The amounts published for the quarters before the table's, as the table's earlier quarters (OAS
         * Act s. 12(2), 12.1(3), 22(4.2)).
         */
        List<GisQuarter> earlierQuarters;

        Gis indexed(Factor factor) {
            return withSingle(single.indexed(factor))
                    .withSpouseReceivesOas(spouseReceivesOas.indexed(factor))
                    .withSpouseWithoutOas(spouseWithoutOas.indexed(factor))
                    .withSurvivorAllowanceSupplementMonthly(survivorAllowanceSupplementMonthly
                            .times(factor)
                            .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
        }

        /**
         * A quarter's amounts from the quarter before's: each the Act adjusts (the supplement's maximum, s. 12(2); the
         * top-up's A, s. 12.1(3), 22.1(4); the survivor's supplement equivalent, s. 22(4.2)) times the quarter's ratio,
         * rounded as Regulations s. 8(2) has it.
         */
        Gis adjusted(Factor ratio, Indexing rule) {
            return withSingle(single.adjusted(ratio, rule))
                    .withSpouseReceivesOas(spouseReceivesOas.adjusted(ratio, rule))
                    .withSpouseWithoutOas(spouseWithoutOas.adjusted(ratio, rule))
                    .withSurvivorAllowanceSupplementMonthly(
                            rule.round(survivorAllowanceSupplementMonthly.times(ratio)));
        }

        Optional<Gis> findEarlier(YearMonth month) {
            return earlierQuarters.stream()
                    .filter(q -> !month.isBefore(q.getQuarter())
                            && month.isBefore(q.getQuarter().plusMonths(3)))
                    .findFirst()
                    .map(q -> withSingle(q.getSingle())
                            .withSpouseReceivesOas(q.getSpouseReceivesOas())
                            .withSpouseWithoutOas(q.getSpouseWithoutOas())
                            .withSurvivorAllowanceSupplementMonthly(q.getSurvivorAllowanceSupplementMonthly()));
        }
    }

    @Value
    @Builder
    static class GisQuarter {
        YearMonth quarter;

        Level single;
        Level spouseReceivesOas;
        Level spouseWithoutOas;
        Money survivorAllowanceSupplementMonthly;
    }

    @Value
    @With
    @Builder
    static class Level {
        Money maximumMonthly;
        Money topUpMaximumMonthly;
        Money incomeThreshold;

        Level indexed(Factor factor) {
            return Level.builder()
                    .maximumMonthly(maximumMonthly.times(factor).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                    .topUpMaximumMonthly(
                            topUpMaximumMonthly.times(factor).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                    .incomeThreshold(incomeThreshold.times(factor).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                    .build();
        }

        /**
         * The base (the supplement's maximum) and the top-up each adjusted and rounded on its own: the Act adjusts
         * them apart (s. 12(2), 12.1(3)).
         */
        Level adjusted(Factor ratio, Indexing rule) {
            Money base = rule.round(maximumMonthly.minus(topUpMaximumMonthly).times(ratio));
            Money topUp = rule.round(topUpMaximumMonthly.times(ratio));
            return Level.builder()
                    .maximumMonthly(base.plus(topUp))
                    .topUpMaximumMonthly(topUp)
                    .incomeThreshold(incomeThreshold.times(ratio).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                    .build();
        }
    }
}
