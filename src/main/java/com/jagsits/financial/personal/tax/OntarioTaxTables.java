package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.Amounts;
import com.jagsits.financial.common.reference.Indexable;
import com.jagsits.financial.common.reference.Indexing;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import com.jagsits.financial.common.reference.Unrounded;
import java.time.Year;
import java.util.List;
import java.util.stream.IntStream;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * reference/tax/personal/<year>/on.json. Its caregiver amount's excess for an eligible dependant is worked, on ON428
 * line 58185's worksheet (line 4), from line 58160 alone, so it stands where the federal one is nil.
 */
@Value
@With
@Builder
@SuppressWarnings("ClassCanBeRecord")
class OntarioTaxTables implements TaxTables, Indexable<OntarioTaxTables> {
    ReferenceTable.Status status;
    List<Source> sources;
    JsonNode notes;
    Year taxYear;

    @Builder.Default
    List<Bracket> brackets = List.of();

    Rate creditRate;
    Credits credits;
    DividendTaxCredit dividendTaxCredit;
    Surtax surtax;
    HealthPremium healthPremium;
    TaxReduction taxReduction;
    Lift lift;

    /** Taxation Act, 2007 s. 103.0.2(3): the CARE credit's rate by family adjusted income, not indexed (s. 23(1)). */
    Care care;

    /**
     * The "top marginal tax rate" its tax on split income is at (Taxation Act, 2007 s. 12.1(2), s. 3(1)): its top
     * bracket's with the surtax in it, as split income's tax is outside the surtax's base (s. 16(2)).
     */
    Rate splitIncomeRate;

    /** Taxation Act, 2007 s. 19.2(6): a trust's surtax on its basic additional tax, s. 7.1(1) or (2)'s trusts'. */
    Rate trustAdditionalTaxSurtaxRate;

    Indexing indexing;

    /**
     * The indexed amounts before rounding, which the next year is indexed from (Taxation Act, 2007 s. 23(2) A, "if it
     * had not been rounded to a whole dollar").
     */
    Unrounded unrounded;

    @Override
    public Rate splitIncomeRate() {
        return splitIncomeRate;
    }

    /** Taxation Act, 2007 s. 9(21) II (a). */
    @Override
    public Rate trustDonationRate() {
        return requireNonNull(credits.getDonations().getTrustAboveFirstTierRate());
    }

    /**
     * From the amounts before rounding, "as if it were not rounded" (Ontario's Taxation Act, 2007, s. 23(2)), to the
     * dollar, half up.
     */
    @Override
    public OntarioTaxTables indexed(Factor factor) {
        return unrounded.indexed(this::map, indexing, factor);
    }

    @Override
    public Factor yearlyFactor(Factor ratio) {
        return indexing.yearlyFactor(ratio);
    }

    private OntarioTaxTables map(Amounts f) {
        return withBrackets(Bracket.map(brackets, f))
                .withCredits(credits.map(f.in("credits")))
                .withSurtax(surtax.map(f.in("surtax")))
                .withHealthPremium(healthPremium.map(f.in("healthPremium")))
                .withTaxReduction(taxReduction.map(f.in("taxReduction")))
                .withLift(lift.map(f.in("lift")));
    }

    @Value
    @With
    @Builder
    static class Surtax {
        @Builder.Default
        List<SurtaxTier> tiers = List.of();

        Surtax map(Amounts f) {
            return withTiers(IntStream.range(0, tiers.size())
                    .mapToObj(i -> tiers.get(i)
                            .withOnProvincialTaxOver(f.in("tiers", i)
                                    .at("onProvincialTaxOver", tiers.get(i).getOnProvincialTaxOver())))
                    .toList());
        }
    }

    @Value
    @With
    @Builder
    static class SurtaxTier {
        Money onProvincialTaxOver;
        Rate rate;
    }

    @Value
    @With
    @Builder
    static class HealthPremium {
        @Builder.Default
        List<HealthPremiumTier> tiers = List.of();

        boolean indexed;

        HealthPremium map(Amounts f) {
            return !indexed
                    ? this
                    : withTiers(IntStream.range(0, tiers.size())
                            .mapToObj(i -> {
                                var t = tiers.get(i);
                                var g = f.in("tiers", i);
                                return t.withFrom(g.at("from", t.getFrom()))
                                        .withBase(g.at("base", t.getBase()))
                                        .withCap(g.at("cap", t.getCap()));
                            })
                            .toList());
        }
    }

    @Value
    @With
    @Builder
    static class HealthPremiumTier {
        Money from;
        Money base;
        Rate rate;
        Money cap;
    }

    @Value
    @With
    @Builder
    static class TaxReduction {
        Money basic;
        Money perDependant;
        int dependantMaxAge;

        TaxReduction map(Amounts f) {
            return withBasic(f.at("basic", basic)).withPerDependant(f.at("perDependant", perDependant));
        }
    }

    @Value
    @With
    @Builder
    static class Lift {
        Rate rate;
        Money maximum;
        Rate reductionRate;
        Money individualThreshold;
        Money familyThreshold;
        boolean indexed;

        Lift map(Amounts f) {
            return !indexed
                    ? this
                    : withMaximum(f.at("maximum", maximum))
                            .withIndividualThreshold(f.at("individualThreshold", individualThreshold))
                            .withFamilyThreshold(f.at("familyThreshold", familyThreshold));
        }
    }

    /** Each band's rate where it starts, less the step rate for each step "or part thereof" over its start. */
    @Value
    @Builder
    static class Care {
        Rate stepRate;

        @Builder.Default
        List<CareBand> bands = List.of();
    }

    /** Over {@code over}: {@code rate}, less the step rate for each {@code step} or part of one over it; no step, flat. */
    @Value
    @Builder
    static class CareBand {
        Money over;
        Rate rate;

        @Nullable
        Money step;
    }
}
