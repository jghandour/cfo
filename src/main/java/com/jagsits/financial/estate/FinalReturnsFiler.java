package com.jagsits.financial.estate;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.estate.SharesAtDeath.Payout;
import com.jagsits.financial.estate.SharesAtDeath.Way;
import com.jagsits.financial.estate.SharesAtDeathCalculator.FinalReturnElections;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding;
import com.jagsits.financial.personal.tax.ElectionNotGiven;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxElections;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.personal.tax.PersonalTaxResponse;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One run's final returns filed: the household's returns with each deceased's gain on their shares, as personal tax
 * chooses or with the request's finalReturnElections entry for the filing, each filing once for the asking.
 */
final class FinalReturnsFiler {

    /**
     * A final return filing the response reports: a deceased's the way given, the joint filing of two deaths, the
     * household's without the shares (neither), or, where no holding passes to the estate, the deceased's with their
     * shares passing to the spouse (their rows' gains, no way).
     */
    @Builder
    record FinalReturnFiling(
            @Nullable PersonId deceased, @Nullable Way way, boolean jointly) {

        static final FinalReturnFiling WITHOUT_SHARES =
                FinalReturnFiling.builder().build();
        static final FinalReturnFiling JOINTLY =
                FinalReturnFiling.builder().jointly(true).build();

        static FinalReturnFiling of(PersonId deceased, Way way) {
            return FinalReturnFiling.builder().deceased(deceased).way(way).build();
        }

        /** The deceased's final return with their shares passing to the spouse alone, none to the estate. */
        static FinalReturnFiling withTheSpouse(PersonId deceased) {
            return FinalReturnFiling.builder().deceased(deceased).build();
        }

        static FinalReturnFiling of(FinalReturnElections entry) {
            return FinalReturnFiling.builder()
                    .deceased(entry.findDeceasedId().orElse(null))
                    .way(entry.findWay().orElse(null))
                    .jointly(entry.isJointly())
                    .build();
        }
    }

    /**
     * What personal tax refuses of a filing with an entry's elections: on the entry's elections ({@code onTheEntry},
     * the field beneath them), else on the request's field.
     */
    @Builder
    record FinalReturnRefusal(ValidationError error, boolean onTheEntry) {}

    /** A household's returns filed: the complete request, every election given, and personal tax's response. */
    @Builder
    record FinalReturnsFiled(PersonalTaxRequest complete, PersonalTaxResponse response) {}

    /**
     * Cache key for {@code Asking.finalReturnsChosen}: the household's request before its elections are chosen, and
     * each dying person's estate gifts reserved for their estate's T3 (empty before the T3 is worked).
     */
    @Builder(toBuilder = true)
    record ChosenKey(PersonalTaxRequest request, Map<PersonId, Money> estateClaims) {
        ChosenKey {
            requireNonNull(request);
            estateClaims = Map.copyOf(estateClaims);
        }
    }

    /** An entry naming a filing the response doesn't report. */
    static final String UNREPORTED =
            "must name a filing the calculation reports: a holding's holder in a way, the joint"
                    + " filing of two deaths, the returns without the shares, or a holder alone where every holding passes to"
                    + " the spouse";

    private final RunContext context;
    private final PersonalTaxCalculator personalTaxCalculator;

    /**
     * Sum of total tax across the request's preceding years as last assessed: each preceding year's tax after
     * reassessment is at least nil, so carry-backs cannot reduce prior-year taxes by more than this.
     */
    Money precedingTotalTax() {
        var cached = context.asking().precedingTotalTax;
        if (cached != null) {
            return cached;
        }
        Money total = Money.ZERO;
        for (var py : context.request().getFinalReturns().getPrecedingYears()) {
            total = total.plus(personalTaxCalculator.calculate(py).totalTax());
        }
        context.asking().precedingTotalTax = total;
        return total;
    }

    /**
     * The request's finalReturnElections, each place by the filing it names: a filing given one takes it, the rules'
     * trials too (so a way and a line 100 are chosen under the elections given); one left out is filed as personal tax
     * chooses.
     */
    private final Map<FinalReturnFiling, Integer> given = new HashMap<>();

    FinalReturnsFiler(
            RunContext context, List<FinalReturnElections> entries, PersonalTaxCalculator personalTaxCalculator) {
        this.context = context;
        this.personalTaxCalculator = personalTaxCalculator;
        for (int f = 0; f < entries.size(); f++) {
            given.putIfAbsent(FinalReturnFiling.of(entries.get(f)), f);
        }
    }

    /** The filings the request's finalReturnElections name. */
    Set<FinalReturnFiling> given() {
        return given.keySet();
    }

    /**
     * The noise the request's final returns add to a search on the estate's outcome, filed {@code withoutShares}
     * ({@link DefaultSharesAtDeathCalculator#filingNoise}).
     */
    WorkingMoney filingNoise(PersonalTaxResponse withoutShares) {
        return DefaultSharesAtDeathCalculator.filingNoise(
                context.request().getFinalReturns(), withoutShares, personalTaxCalculator);
    }

    /** Rounding noise for {@code person}'s final return (federal lines plus their province's bounds). */
    WorkingMoney finalReturnNoise(PersonId person) {
        return DefaultSharesAtDeathCalculator.finalReturnNoise(personalTaxCalculator, provinceOf(person));
    }

    /** Strict upper bound on {@code person}'s provincial tax reduction per dollar of additional gift claim. */
    Rate maxProvincialGiftRate(PersonId person) {
        return personalTaxCalculator.solverBounds(provinceOf(person)).maxGiftCreditRate();
    }

    /** {@code person}'s province of residence on the final returns. */
    Province provinceOf(PersonId person) {
        return context.request().getFinalReturns().getPeople().stream()
                .filter(p -> p.getId().equals(person))
                .map(PersonalTaxRequest.Taxpayer::getProvince)
                .findFirst()
                .orElse(Province.DEFAULT);
    }

    /** Whether the request's finalReturnElections name {@code filing}. */
    boolean gives(FinalReturnFiling filing) {
        return given.containsKey(filing);
    }

    /** The elections the request's finalReturnElections give {@code filing}, where they name it: its returns' filing. */
    Optional<PersonalTaxElections> elections(FinalReturnFiling filing) {
        return Optional.ofNullable(given.get(filing))
                .map(place ->
                        context.request().getFinalReturnElections().get(place).getElections());
    }

    /**
     * The household's returns with each person's gain on their shares (Schedule 3's shares line, at the cent as
     * the filer writes it) and the estate's capital losses elected theirs (s. 164(6)(c)), apart, so that s.
     * 164(6)(f)'s caps see them.
     */
    PersonalTaxResponse finalReturns(Map<PersonId, SharesOnFinalReturn> gains, FinalReturnFiling filing) {
        return finalReturnsFiled(gains, filing, Map.of()).response();
    }

    /**
     * The same, passing each dying person's estate gifts reserved for their estate's T3 ({@code estateClaims}) so
     * personal tax raises their returns past the federal tax with what the T3 leaves lost (ignored when the request's
     * {@code finalReturnElections} already gives {@code filing}).
     */
    PersonalTaxResponse finalReturns(
            Map<PersonId, SharesOnFinalReturn> gains, FinalReturnFiling filing, Map<PersonId, Money> estateClaims) {
        return finalReturnsFiled(gains, filing, estateClaims).response();
    }

    /**
     * The same, reading the already-cached filing for {@code elections} (including any raised will-gift claim chosen
     * after the estate's T3 ran), so warning collection reads the exact response reported without re-filing.
     */
    PersonalTaxResponse finalReturnsCached(
            Map<PersonId, SharesOnFinalReturn> gains, FinalReturnFiling filing, PersonalTaxElections elections) {
        if (gives(filing)) {
            return finalReturns(gains, filing);
        }
        var household = context.request().getFinalReturns();
        var filed = household.withPeople(household.getPeople().stream()
                .map(p -> Optional.ofNullable(gains.get(p.getId()))
                        .map(shares -> shares.filedOn(p))
                        .orElse(p))
                .toList());
        var cached = context.asking().finalReturnsCache.get(elections.applyTo(filed));
        return cached != null ? cached : finalReturns(gains, filing);
    }

    /**
     * The same, for a proof's trial (the loss carried back's, LossCarriedBackChosen): filed as {@link #finalReturns}
     * files it, a hit where the asking filed it before, but nothing kept for the asking while the rules choose. A
     * proof may file a hundred thousand gains no response reports, each a household's returns: kept, they'd outgrow
     * the heap; one the response reports is filed again when it's reported. The pure calculation's filings are kept
     * as ever, their refusals read from what's kept.
     */
    PersonalTaxResponse finalReturnsTried(Map<PersonId, SharesOnFinalReturn> gains, FinalReturnFiling filing) {
        return filed(gains, filing, Map.of(), !context.choosing()).response();
    }

    /** The same as {@link #finalReturnsTried(Map, FinalReturnFiling)}, with {@code estateClaims} reserved for the T3. */
    PersonalTaxResponse finalReturnsTried(
            Map<PersonId, SharesOnFinalReturn> gains, FinalReturnFiling filing, Map<PersonId, Money> estateClaims) {
        return filed(gains, filing, estateClaims, !context.choosing()).response();
    }

    /** Same as {@link #finalReturnsFiled(Map, FinalReturnFiling)}, for a search trial while choosing. */
    FinalReturnsFiled finalReturnsTriedFiled(Map<PersonId, SharesOnFinalReturn> gains, FinalReturnFiling filing) {
        return filed(gains, filing, Map.of(), !context.choosing());
    }

    /** Same as {@link #finalReturnsFiled(Map, FinalReturnFiling, Map)}, for a search trial while choosing. */
    FinalReturnsFiled finalReturnsTriedFiled(
            Map<PersonId, SharesOnFinalReturn> gains, FinalReturnFiling filing, Map<PersonId, Money> estateClaims) {
        return filed(gains, filing, estateClaims, !context.choosing());
    }

    /**
     * The same, with the complete request filed: as personal tax chooses (the rules), or with the filing's entry
     * applied on personal tax's pure path (the pure calculation), a hit where the rules filed that complete request.
     */
    FinalReturnsFiled finalReturnsFiled(Map<PersonId, SharesOnFinalReturn> gains, FinalReturnFiling filing) {
        return filed(gains, filing, Map.of(), true);
    }

    /**
     * The same as {@link #finalReturnsFiled(Map, FinalReturnFiling)}, with {@code estateClaims} reserved for the T3
     * so personal tax raises lost estate gifts when {@code filing} has no explicit {@code finalReturnElections} entry.
     */
    FinalReturnsFiled finalReturnsFiled(
            Map<PersonId, SharesOnFinalReturn> gains, FinalReturnFiling filing, Map<PersonId, Money> estateClaims) {
        return filed(gains, filing, estateClaims, true);
    }

    /** The household's returns filed, each filing kept for the asking where {@code keep}. */
    private FinalReturnsFiled filed(
            Map<PersonId, SharesOnFinalReturn> gains,
            FinalReturnFiling filing,
            Map<PersonId, Money> estateClaims,
            boolean keep) {
        var household = context.request().getFinalReturns();
        var filed = household.withPeople(household.getPeople().stream()
                .map(p -> Optional.ofNullable(gains.get(p.getId()))
                        .map(shares -> shares.filedOn(p))
                        .orElse(p))
                .toList());
        var place = given.get(filing);
        if (place == null) {
            return filedAsChosen(filed, estateClaims, keep);
        }
        var elections = context.request().getFinalReturnElections().get(place).getElections();
        var complete = elections.applyTo(filed);
        var response = context.asking().finalReturnsCache.get(complete);
        if (response == null) {
            response = filedAsGiven(filed, complete, elections, keep);
            if (keep) {
                context.asking().finalReturnsCache.put(complete, response);
            }
        }
        // A rule's trial filing (a way tried, a line 100 tried) refuses nothing: the pure calculation files each
        // reported filing again with its entry, at the gain the response reports.
        if (!context.choosing()) {
            var at = "finalReturnElections[" + place + "].elections";
            for (var error : context.asking().finalReturnsRefusals.getOrDefault(complete, List.of())) {
                var field = error.onTheEntry()
                        ? at + error.error().field()
                        : error.error().field();
                context.asking()
                        .finalReturnsRefused
                        .computeIfAbsent(error.error().withField(field), _ -> new TreeSet<>())
                        .add(place);
            }
        }
        return FinalReturnsFiled.builder().complete(complete).response(response).build();
    }

    /**
     * The household's returns filed as personal tax chooses, once: the complete request chosen, and personal tax's
     * filing of it as given (its elections reported as given, each marginal rate the choosing run's), kept as filed
     * (each marginal rate with the elections held) for a pure filing of it too, so the rule's calculation and the
     * pure calculation after it report the same returns, each its own marginal rates.
     */
    private FinalReturnsFiled filedAsChosen(PersonalTaxRequest filed, Map<PersonId, Money> estateClaims, boolean keep) {
        var key = ChosenKey.builder().request(filed).estateClaims(estateClaims).build();
        var chosen = context.asking().finalReturnsChosen.get(key);
        if (chosen == null && !keep) {
            chosen = context.asking().finalReturnsTrialCache.getIfPresent(key);
        }
        if (chosen == null) {
            PersonalTaxCalculator.OptimizedAndGiven both;
            try {
                // A trial nothing keeps reads the given filing without marginal rates.
                both = !keep
                        ? personalTaxCalculator.optimizedAndGivenForTrial(filed, estateClaims)
                        : estateClaims.isEmpty()
                                ? personalTaxCalculator.optimizedAndGiven(filed)
                                : personalTaxCalculator.optimizedAndGiven(filed, estateClaims);
            } catch (InvalidRequestException e) {
                // No returns to go on with: refused now, with what the filings before it refused.
                var refused = e.under("finalReturns.");
                for (var error : refused.getErrors()) {
                    context.asking().finalReturnsRefused.computeIfAbsent(error, _ -> new TreeSet<>());
                }
                context.asking().refuseFinalReturns();
                throw refused;
            }
            chosen = FinalReturnsFiled.builder()
                    .complete(both.optimized().request().request())
                    .response(keep ? both.givenWithChosenMarginalRates() : both.given())
                    .build();
            if (keep) {
                context.asking().finalReturnsChosen.put(key, chosen);
                context.asking().finalReturnsCache.putIfAbsent(chosen.complete(), both.given());
            } else {
                context.asking().finalReturnsTrialCache.put(key, chosen);
            }
        }
        return chosen;
    }

    /**
     * The household's returns with the entry's elections, on personal tax's pure path. What it refuses (an
     * election left out, on the entry's elections; personal's own errors, an election's on the entry where the
     * entry gives it, else on finalReturns) is kept for the request's refusal, and the returns filed as personal
     * tax chooses so the calculation goes on to the other filings' refusals.
     */
    private PersonalTaxResponse filedAsGiven(
            PersonalTaxRequest filed, PersonalTaxRequest complete, PersonalTaxElections elections, boolean keep) {
        var refusals = new ArrayList<FinalReturnRefusal>();
        if (keep) {
            context.asking().finalReturnsRefusals.put(complete, refusals);
        }
        var missing = PersonalTaxCalculator.notGiven(complete);
        if (!missing.isEmpty()) {
            return notGiven(filed, refusals, String.join(", ", missing), keep);
        }
        try {
            return personalTaxCalculator.calculate(PersonalTaxCalculator.elected(complete));
        } catch (ElectionNotGiven e) {
            return notGiven(filed, refusals, e.formLine(), keep);
        } catch (InvalidRequestException e) {
            for (var error : e.getErrors()) {
                boolean onTheEntry =
                        PersonalTaxElections.isElectionField(error.field()) && elections.gives(error.field());
                refusals.add(FinalReturnRefusal.builder()
                        .error(error.withField(onTheEntry ? "." + error.field() : "finalReturns." + error.field()))
                        .onTheEntry(onTheEntry)
                        .build());
            }
            return filedAsChosen(filed, Map.of(), keep).response();
        }
    }

    /** An election the entry leaves out, refused on the entry's elections; the returns filed as personal chooses. */
    private PersonalTaxResponse notGiven(
            PersonalTaxRequest filed, List<FinalReturnRefusal> refusals, String formLines, boolean keep) {
        refusals.add(FinalReturnRefusal.builder()
                .error(ValidationError.of("", "must give " + formLines))
                .onTheEntry(true)
                .build());
        return filedAsChosen(filed, Map.of(), keep).response();
    }

    /**
     * Given finalReturnElections, every entry must name a filing the response reports: each deceased's final return
     * in each way, the joint filing with two deaths, or the returns without the shares. That every reported filing
     * has its entry is the pure calculation's precondition (ElectingSharesAtDeathCalculator's FINAL_RETURNS step
     * writes each left out).
     */
    void refuseUnmatchedFinalReturns() {
        refuseUnmatchedFinalReturns(reportedFinalReturns());
    }

    /** Every finalReturnElections entry must name one of {@code reported}. */
    void refuseUnmatchedFinalReturns(Set<FinalReturnFiling> reported) {
        var entries = context.request().getFinalReturnElections();
        var errors = new ArrayList<ValidationError>();
        for (int f = 0; f < entries.size(); f++) {
            if (!reported.contains(FinalReturnFiling.of(entries.get(f)))) {
                errors.add(ValidationError.of("finalReturnElections[" + f + "]", UNREPORTED));
            }
        }
        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors);
        }
    }

    /**
     * The final return filings the response reports: the returns without the shares, each deceased's in each way they
     * can take (a deceased with a holding redeemed neither the 50% solution nor the pipeline), and the joint filing
     * with two deaths.
     */
    Set<FinalReturnFiling> reportedFinalReturns() {
        var reported = new LinkedHashSet<FinalReturnFiling>();
        reported.add(FinalReturnFiling.WITHOUT_SHARES);
        context.holdings().keySet().forEach(person -> {
            var holdings = getRequired(context.holdings(), person);
            boolean pipeline = holdings.stream().anyMatch(h -> h.findPipeline().isPresent());
            boolean redeemed = holdings.stream().anyMatch(Holding::isRedeemed);
            for (var way : Way.values()) {
                if (redeemed ? way.paidBy() == Payout.WIND_UP : way != Way.PIPELINE || pipeline) {
                    reported.add(FinalReturnFiling.of(person, way));
                }
            }
        });
        if (context.holdings().size() > 1) {
            reported.add(FinalReturnFiling.JOINTLY);
        }
        return reported;
    }
}
