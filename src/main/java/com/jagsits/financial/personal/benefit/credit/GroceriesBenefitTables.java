package com.jagsits.financial.personal.benefit.credit;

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
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * reference/benefits/credit/{year}/federal.json: the Canada Groceries and Essentials Benefit (the GST/HST credit) for
 * the benefit year from that July.
 */
@Value
@With
@Builder
@SuppressWarnings("ClassCanBeRecord")
class GroceriesBenefitTables implements ReferenceFile, Indexable<GroceriesBenefitTables> {
    ReferenceTable.Status status;
    List<Source> sources;
    JsonNode notes;
    Year year;
    Money individual;
    Money spouse;

    Money child;
    Money singleSupplement;
    Money singleSupplementThreshold;
    Rate singleSupplementRate;
    Money threshold;
    Rate reductionRate;
    /** Empty for a benefit year before the increase's first (July 2026). */
    @Nullable
    Increase increase;

    Regular regular;
    Money smallQuarterlyPayment;

    /** A one-time additional payment in one of the benefit year's months; empty for a year without one. */
    @Nullable
    AdditionalPayment additionalPayment;

    Indexing indexing;
    /**
     * The regular amounts before rounding, which the next July's are indexed from (ITA s. 117.1(1)(a)). The increase's
     * are the Act's own in the year it enacts them for, whole dollars; a later year's file holds its own before
     * rounding.
     */
    Unrounded unrounded;

    @Override
    public GroceriesBenefitTables indexed(Factor factor) {
        return unrounded.indexed(this::map, indexing, factor);
    }

    @Override
    public Factor yearlyFactor(Factor ratio) {
        return indexing.yearlyFactor(ratio);
    }

    /** The year's amounts, as the formula of s. 122.5(3) (or (3.005)) takes them. */
    Formula formula() {
        return Formula.builder()
                .individual(individual)
                .spouse(spouse)
                .child(child)
                .singleSupplement(singleSupplement)
                .singleSupplementThreshold(singleSupplementThreshold)
                .singleSupplementRate(singleSupplementRate)
                .threshold(threshold)
                .reductionRate(reductionRate)
                .build();
    }

    /**
     * The regular amounts, for a benefit year after the increase's last.
     */
    GroceriesBenefitTables withoutIncrease() {
        return withIndividual(regular.getIndividual())
                .withSpouse(regular.getSpouse())
                .withChild(regular.getChild())
                .withSingleSupplement(regular.getSingleSupplement())
                .withSingleSupplementThreshold(regular.getSingleSupplementThreshold())
                .withThreshold(regular.getThreshold());
    }

    private GroceriesBenefitTables map(Amounts f) {
        return withIndividual(f.at("individual", individual))
                .withSpouse(f.at("spouse", spouse))
                .withChild(f.at("child", child))
                .withSingleSupplement(f.at("singleSupplement", singleSupplement))
                .withSingleSupplementThreshold(f.at("singleSupplementThreshold", singleSupplementThreshold))
                .withThreshold(f.at("threshold", threshold))
                .withRegular(regular.map(f.in("regular")));
    }

    /**
     * A temporary increase to the amounts, through the benefit year lastYear. Its amounts and thresholds are the Act's
     * own (s. 122.5(3.005)), indexed "for a taxation year that begins after 2026" (s. 117.1(2)(m.1)): from July 2027,
     * a year's factor first moving its own July's payments, as the regular amounts' does.
     */
    @Value
    @Builder
    @SuppressWarnings("ClassCanBeRecord")
    static class Increase {
        Year lastYear;
    }

    /**
     * The regular amounts and thresholds (s. 122.5(3)), deemed nil while the increase lasts (s. 122.5(4.6)) but still
     * indexed every year (s. 117.1(2)(m)).
     */
    @Value
    @With
    @Builder
    @SuppressWarnings("ClassCanBeRecord")
    static class Regular {
        Money individual;
        Money spouse;
        Money child;
        Money singleSupplement;
        Money singleSupplementThreshold;
        Money threshold;

        private Regular map(Amounts f) {
            return withIndividual(f.at("individual", individual))
                    .withSpouse(f.at("spouse", spouse))
                    .withChild(f.at("child", child))
                    .withSingleSupplement(f.at("singleSupplement", singleSupplement))
                    .withSingleSupplementThreshold(f.at("singleSupplementThreshold", singleSupplementThreshold))
                    .withThreshold(f.at("threshold", threshold));
        }
    }

    /**
     * A − B's amounts and rates: (a) and (b) the individual's and the qualified relation's, (c) the same for an eligible
     * dependant, (d) each other qualified dependant's, (e) the single supplement, (f) its phase-in over a threshold, and
     * B's reduction over its threshold.
     */
    @Value
    @Builder
    @SuppressWarnings("ClassCanBeRecord")
    static class Formula {
        Money individual;
        Money spouse;
        Money child;
        Money singleSupplement;
        Money singleSupplementThreshold;
        Rate singleSupplementRate;
        Money threshold;
        Rate reductionRate;
    }

    /**
     * ITA s. 122.5(3.004): deemed paid in the month (4.4) specifies, January 2026, for the 2024 taxation year:
     * {@code share} × (A − B) − C, A and B on its own amounts (not indexed), C the month's amount deemed paid under (3).
     */
    @Value
    @Builder
    @SuppressWarnings("ClassCanBeRecord")
    static class AdditionalPayment {
        YearMonth month;
        Rate share;
        Formula amounts;
    }
}
