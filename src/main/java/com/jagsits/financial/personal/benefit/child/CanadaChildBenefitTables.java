package com.jagsits.financial.personal.benefit.child;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.Amounts;
import com.jagsits.financial.common.reference.Indexable;
import com.jagsits.financial.common.reference.Indexing;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import com.jagsits.financial.common.reference.Unrounded;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import java.util.stream.IntStream;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import tools.jackson.databind.JsonNode;

/**
 * reference/benefits/child/{year}/federal.json: the Canada child benefit for the benefit year from that July.
 */
@Value
@With
@Builder
@SuppressWarnings("ClassCanBeRecord")
class CanadaChildBenefitTables implements ReferenceFile, Indexable<CanadaChildBenefitTables> {
    ReferenceTable.Status status;
    List<Source> sources;
    JsonNode notes;
    Year year;
    Ccb canadaChildBenefit;
    Cdb childDisabilityBenefit;
    /**
     * The first month ITA s. 122.62(10)(c) asks of a person deemed an eligible individual after a child's death that
     * they be resident in Canada at its beginning: it applies to "months that begin after August 31, 2025" (S.C. 2026,
     * c. 3, s. 44(2)).
     */
    YearMonth deathResidenceTestFrom;
    /** s. 122.62(9) to (12) apply to a death after this day (S.C. 2024, c. 17, s. 31(2): "after 2024"). */
    LocalDate deathsDeemedAfter;

    /** s. 122.61(1) E(a): a qualified dependant under 6 at the month's beginning receives the higher amount. */
    int youngChildUnderAge;

    /** s. 122.6 "qualified dependant" (a): under 18 at the month's beginning. */
    int eligibleChildUnderAge;

    /** s. 122.62(9)(b): months after a child's death in which it continues to count. */
    int deemedMonthsAfterDeath;

    Indexing indexing;
    /**
     * The amounts before rounding, which the next July's are indexed from (ITA s. 122.61(5)(a)).
     */
    Unrounded unrounded;

    @Override
    public CanadaChildBenefitTables indexed(Factor factor) {
        return unrounded.indexed(this::map, indexing, factor);
    }

    @Override
    public Factor yearlyFactor(Factor ratio) {
        return indexing.yearlyFactor(ratio);
    }

    private CanadaChildBenefitTables map(Amounts f) {
        var ccb = f.in("canadaChildBenefit");
        var cdb = f.in("childDisabilityBenefit");
        var reductions = canadaChildBenefit.getReductions();
        return withCanadaChildBenefit(canadaChildBenefit
                        .withMaximumUnder6(ccb.at("maximumUnder6", canadaChildBenefit.getMaximumUnder6()))
                        .withMaximum6To17(ccb.at("maximum6To17", canadaChildBenefit.getMaximum6To17()))
                        .withFirstThreshold(ccb.at("firstThreshold", canadaChildBenefit.getFirstThreshold()))
                        .withSecondThreshold(ccb.at("secondThreshold", canadaChildBenefit.getSecondThreshold()))
                        .withReductions(IntStream.range(0, reductions.size())
                                .mapToObj(i -> reductions
                                        .get(i)
                                        .withFirstPhaseReduction(ccb.in("reductions", i)
                                                .at(
                                                        "firstPhaseReduction",
                                                        reductions.get(i).getFirstPhaseReduction())))
                                .toList()))
                .withChildDisabilityBenefit(childDisabilityBenefit
                        .withMaximum(cdb.at("maximum", childDisabilityBenefit.getMaximum()))
                        .withThreshold(cdb.at("threshold", childDisabilityBenefit.getThreshold())));
    }

    @Value
    @With
    @Builder
    @SuppressWarnings("ClassCanBeRecord")
    static class Ccb {
        /** s. 122.61(2): a month's overpayment under this is paid with the year's later months' at once. */
        Money lumpSumUnder;

        Money maximumUnder6;
        Money maximum6To17;
        Money firstThreshold;
        Money secondThreshold;
        List<Reduction> reductions;

        Reduction reduction(int children) {
            return reductions.stream()
                    .filter(r -> r.getChildren() >= children)
                    .findFirst()
                    .orElse(reductions.getLast());
        }
    }

    @Value
    @With
    @Builder
    @SuppressWarnings("ClassCanBeRecord")
    static class Reduction {
        int children;
        Rate firstRate;
        /**
         * The reduction at the second threshold and above it before the second rate: the Act's own amount (s. 122.61(1)
         * Q(c)), indexed and rounded as the others, not the first rate × the gap between the thresholds.
         */
        Money firstPhaseReduction;

        Rate secondRate;
    }

    @Value
    @With
    @Builder
    @SuppressWarnings("ClassCanBeRecord")
    static class Cdb {
        Money maximum;

        Money threshold;
        Rate oneChildRate;
        Rate moreChildrenRate;
    }
}
