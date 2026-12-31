package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Elected;
import com.jagsits.financial.common.Election;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.OptimizingCalculator.Optimized;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.Calculator;
import com.jagsits.financial.common.reference.Engine;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

public interface PersonalTaxCalculator extends Calculator {
    PersonalTaxResponse calculate(PersonalTaxRequest request);

    /**
     * As {@link #calculate(PersonalTaxRequest)}, with the complete request it filed: each election the request leaves
     * out written as chosen (the T1A lines of the losses carried back to its {@code precedingYears} among them), for
     * what another calculator files again (docs/architecture.md).
     */
    Optimized<PersonalTaxRequest, PersonalTaxResponse> optimized(PersonalTaxRequest request);

    /**
     * As {@link #optimized(PersonalTaxRequest)}, where each person in {@code estateGiftsClaimedByEstate} has had their
     * estate's T3 worked first: that amount of their {@code estateGifts} left unclaimed by their returns is kept for
     * the T3, and the rest of those left is lost (no later T3 claims them), so {@code LEAST_TAX} raises their final
     * return's (and separate return's, and year before's where left out) claim past the federal tax with them even
     * where {@code precedingYears} is empty.
     *
     * @throws IllegalArgumentException if any key is not a taxpayer dying in the request's year or any amount is
     *     negative
     */
    Optimized<PersonalTaxRequest, PersonalTaxResponse> optimized(
            PersonalTaxRequest request, Map<PersonId, Money> estateGiftsClaimedByEstate);

    /**
     * As {@link #optimized}, with what its complete request files given ({@link #calculate(Elected)} of it), for a
     * calculator that files the same complete request again on the pure path and reports it as given.
     */
    OptimizedAndGiven optimizedAndGiven(PersonalTaxRequest request);

    /**
     * As {@link #optimizedAndGiven(PersonalTaxRequest)}, with {@code estateGiftsClaimedByEstate} kept for each
     * estate's T3 and the rest of its left {@code estateGifts} counted lost
     * ({@link #optimized(PersonalTaxRequest, Map)}).
     *
     * @throws IllegalArgumentException if any key is not a taxpayer dying in the request's year or any amount is
     *     negative
     */
    OptimizedAndGiven optimizedAndGiven(PersonalTaxRequest request, Map<PersonId, Money> estateGiftsClaimedByEstate);

    /**
     * As {@link #optimizedAndGiven(PersonalTaxRequest, Map)} ({@code estateGiftsClaimedByEstate} empty: none kept), for
     * a trial whose filing nothing reports (a proof's, a search's): marginal rates are omitted (no trial reads them),
     * lost-gift claims may be raised directly to the deductible maximum without minimizing the claim amount or emitting
     * {@code LOST_GIFTS} convergence warnings (the resulting tax is identical), and where the choosing run already
     * filed the complete request's exact returns it isn't filed again.
     *
     * @throws IllegalArgumentException if any key is not a taxpayer dying in the request's year or any amount is
     *     negative
     */
    default OptimizedAndGiven optimizedAndGivenForTrial(
            PersonalTaxRequest request, Map<PersonId, Money> estateGiftsClaimedByEstate) {
        var both = estateGiftsClaimedByEstate.isEmpty()
                ? optimizedAndGiven(request)
                : optimizedAndGiven(request, estateGiftsClaimedByEstate);
        return both.toBuilder().given(both.givenWithChosenMarginalRates()).build();
    }

    /**
     * How far above its least the couple's tax at the pension split {@code LEAST_TAX} chooses may be, for a giver and a
     * receiver filing in these provinces (docs/model/personal-tax.md, Pension split stability), the tie rule's cent
     * apart. A bound, so its fraction of a cent is taken up to the cent: a calculator answers in money, never a working
     * figure.
     */
    Money pensionSplitMargin(Province giver, Province receiver);

    /**
     * Rounding noise and rate bounds for {@code province}'s personal return in solver searches (each noise bound
     * rounded up to the cent: a calculator answers in money, never a working figure).
     */
    ProvincialSolverBounds solverBounds(Province province);

    /**
     * Per-province rounding noise and gift-rate bounds for personal returns in solver searches.
     *
     * @param finalReturn         provincial lines on the deceased's final return
     * @param spouse              provincial lines on the surviving spouse's return
     * @param minimumTaxCarryover provincial share of a minimum tax carryover
     * @param precedingYear       provincial lines on a reassessed preceding-year return (including minimum tax)
     * @param rightsOrThings      provincial lines on a separate return of rights or things
     * @param tuition             provincial tuition income-limit lines
     * @param gifts               provincial donation credit tiers
     * @param maxGiftCreditRate   strict upper bound on provincial tax reduction per dollar of additional gift claim
     *     past the federal tax
     */
    @Builder(toBuilder = true)
    record ProvincialSolverBounds(
            Money finalReturn,
            Money spouse,
            Money minimumTaxCarryover,
            Money precedingYear,
            Money rightsOrThings,
            Money tuition,
            Money gifts,
            Rate maxGiftCreditRate) {

        public static final ProvincialSolverBounds ZERO = ProvincialSolverBounds.builder()
                .finalReturn(Money.ZERO)
                .spouse(Money.ZERO)
                .minimumTaxCarryover(Money.ZERO)
                .precedingYear(Money.ZERO)
                .rightsOrThings(Money.ZERO)
                .tuition(Money.ZERO)
                .gifts(Money.ZERO)
                .maxGiftCreditRate(Rate.ZERO)
                .build();

        public ProvincialSolverBounds {
            requireNonNull(finalReturn);
            requireNonNull(spouse);
            requireNonNull(minimumTaxCarryover);
            requireNonNull(precedingYear);
            requireNonNull(rightsOrThings);
            requireNonNull(tuition);
            requireNonNull(gifts);
            requireNonNull(maxGiftCreditRate);
        }
    }

    /**
     * The optimized filing with its complete request's pure filing beside it.
     *
     * @param optimized the request's elections chosen and filed
     * @param given the complete request filed with every election given: its elections reported as given, its
     *     marginal rate with them held
     */
    @Builder(toBuilder = true)
    record OptimizedAndGiven(Optimized<PersonalTaxRequest, PersonalTaxResponse> optimized, PersonalTaxResponse given) {

        public OptimizedAndGiven {
            requireNonNull(optimized);
            requireNonNull(given);
        }

        /**
         * The filing as given, each return's marginal rate the choosing run's: the returns a hundred dollars richer
         * choose again what the request left out (a gift claim), as {@code optimized} reports them for it.
         */
        public PersonalTaxResponse givenWithChosenMarginalRates() {
            var chosen = optimized.result().people();
            var people = new LinkedHashMap<PersonId, PersonalTaxResponse.Person>();
            given.people()
                    .forEach((id, person) -> people.put(
                            id,
                            person.withTax(person.tax()
                                    .withMarginalRate(
                                            getRequired(chosen, id).tax().marginalRate()))));
            return given.withPeople(people);
        }
    }

    /**
     * The request filed with every election it makes given, choosing none of them.
     *
     * @throws com.jagsits.financial.common.validation.InvalidRequestException naming what it refuses of the elections
     * @throws ElectionNotGiven where filing finds an election the request leaves out that {@link #notGiven} can't name
     *     up front (a return's own, or a household claim more than one way leaves open)
     */
    PersonalTaxResponse calculate(Elected<PersonalTaxRequest> request);

    /**
     * The request as the elections-checked input {@code calculate} takes.
     *
     * @throws IllegalArgumentException naming the elections the request leaves out
     */
    static Elected<PersonalTaxRequest> elected(PersonalTaxRequest request) {
        return Elected.of(request, ElectingPersonalTaxCalculator.ELECTIONS);
    }

    /**
     * The form lines of the household's elections the request leaves out, in the order the electing calculator chooses
     * them; each return's own, and a claim more than one way leaves open, are found filing ({@link ElectionNotGiven}).
     */
    static List<String> notGiven(PersonalTaxRequest request) {
        return ElectingPersonalTaxCalculator.ELECTIONS.stream()
                .filter(e -> !e.given(request))
                .map(Election::formLine)
                .toList();
    }

    /**
     * Where any of the combined rates changes, found by scanning taxable income up to a ceiling and refining each
     * change to the dollar. Bands narrower than a minimum (a provincial health levy's steps) are folded into their
     * neighbours.
     */
    MarginalRates marginalRates(Year year, Province province, int age);

    @Builder(toBuilder = true)
    record MarginalRatesRequest(
            @NotNull Year year,
            @Nullable Province province,
            @Nullable @Min(0) Integer age) {}

    /**
     * Combined federal and provincial marginal rates for one person in a year, as bands of their other income: on
     * ordinary income (whose band tops are natural targets for filling a bracket) and on a dividend of each type.
     */
    @With
    @Builder(toBuilder = true)
    record MarginalRates(
            Engine engine,
            Year year,
            int age,
            List<Band> bands,

            @Statute(act = Act.INCOME_TAX_ACT, section = "180.2(2)(b)", name = "Social benefits repayment threshold")
            Money oasRecoveryThreshold) {

        public MarginalRates {
            requireNonNull(engine);
            requireNonNull(year);
            bands = List.copyOf(bands);
            requireNonNull(oasRecoveryThreshold);
        }

        /**
         * Incomes worth filling to, in order: the top of each taxed band (with its rate and the next band's) and the
         * OAS recovery threshold.
         */
        // Serialized as fillTargets.
        @SuppressWarnings("unused")
        public List<FillTarget> getFillTargets() {
            var targets = new ArrayList<FillTarget>();
            for (int i = 0; i + 1 < bands.size(); i++) {
                var band = bands.get(i);
                var next = bands.get(i + 1);
                // A band that differs only in its dividend rates keeps the ordinary rate (the same value), so it's no
                // top.
                if (band.rate().isPositive() && !next.rate().equals(band.rate())) {
                    targets.add(FillTarget.builder()
                            .income(requireNonNull(band.to()))
                            .type(FillTarget.Type.BAND_TOP)
                            .rate(band.rate())
                            .aboveRate(next.rate())
                            .build());
                }
            }
            targets.add(FillTarget.builder()
                    .income(oasRecoveryThreshold)
                    .type(FillTarget.Type.OAS_RECOVERY_THRESHOLD)
                    .build());
            targets.sort(comparing(FillTarget::income));
            return targets;
        }

        /**
         * A band's top (its rate and the rate above it), or the OAS recovery threshold (no rates).
         */
        @Builder(toBuilder = true)
        public record FillTarget(
                @Planner Money income,
                Type type,
                @Planner @Nullable Rate rate,
                @Planner @Nullable Rate aboveRate) {
            public FillTarget {
                requireNonNull(income);
                requireNonNull(type);
            }

            public enum Type {
                BAND_TOP,
                OAS_RECOVERY_THRESHOLD
            }
        }

        /**
         * A range of other income over which the marginal rates stay the same.
         *
         * @param eligibleDividendRate    on an eligible dividend received (its gross-up taxed, its credit taken);
         *     negative where the credit lowers the tax on the other income
         */
        @With
        @Builder(toBuilder = true)
        public record Band(
                @Planner Money from,
                @Nullable @Planner Money to,
                @Planner Rate rate,
                @Planner Rate eligibleDividendRate,
                @Planner Rate nonEligibleDividendRate) {

            public Band {
                requireNonNull(from);
                requireNonNull(rate);
                requireNonNull(eligibleDividendRate);
                requireNonNull(nonEligibleDividendRate);
            }
        }
    }
}
