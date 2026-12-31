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
import java.util.List;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import tools.jackson.databind.JsonNode;

/**
 * reference/benefits/child/{year}/on.json: the Ontario child benefit for the benefit year from that July.
 */
@Value
@With
@Builder
class OntarioChildBenefitTables implements ReferenceFile, Indexable<OntarioChildBenefitTables> {
    ReferenceTable.Status status;
    List<Source> sources;
    JsonNode notes;
    Year year;
    Ocb ontarioChildBenefit;
    /** A year's benefit less than this is nil (s. 104(6.2)); not indexed. */
    Money smallestYear;
    /** Nothing is repayable for a year this much or less (s. 104(9)); not indexed. */
    Money repaymentThreshold;
    /** s. 104(2.1) applies ITA s. 122.62(9) and (10) to a death after this day ("after 2024"). */
    LocalDate deathsDeemedAfter;

    Indexing indexing;
    /**
     * The amounts before rounding, which the next July's are indexed from (Taxation Act, 2007 s. 23(3.5) J).
     */
    Unrounded unrounded;

    @Override
    public OntarioChildBenefitTables indexed(Factor factor) {
        return unrounded.indexed(this::map, indexing, factor);
    }

    @Override
    public Factor yearlyFactor(Factor ratio) {
        return indexing.yearlyFactor(ratio);
    }

    private OntarioChildBenefitTables map(Amounts f) {
        return withOntarioChildBenefit(ontarioChildBenefit
                .withMaximum(f.at("ontarioChildBenefit.maximum", ontarioChildBenefit.getMaximum()))
                .withThreshold(f.at("ontarioChildBenefit.threshold", ontarioChildBenefit.getThreshold())));
    }

    @Value
    @With
    @Builder
    static class Ocb {
        Money maximum;

        Money threshold;
        Rate reductionRate;
    }
}
