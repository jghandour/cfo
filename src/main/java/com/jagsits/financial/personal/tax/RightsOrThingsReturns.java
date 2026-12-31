package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;
import static java.util.Objects.requireNonNullElse;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.common.solver.Threshold;
import com.jagsits.financial.personal.tax.DefaultPersonalTaxEngine.FiledYear;
import com.jagsits.financial.personal.tax.PersonalTaxEngine.Household;
import com.jagsits.financial.personal.tax.SplitPensionReturns.Filed;
import java.math.RoundingMode;
import java.time.Year;
import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * A death's separate return of rights or things (s. 70(2)) and the amounts it shares with the final return (s.
 * 118.93): the year filed as if none were, the returns with each final and separate return's claims as given, the
 * final return's claim options the electing engine compares, the separate returns' tax and their claims' refusals, and
 * the shared amounts' least claims. One per engine, over its tables, claims and pension split; the filing and the
 * year's returns asked back of the engine ({@link Work}).
 */
@RequiredArgsConstructor
final class RightsOrThingsReturns {

    /** What the separate returns ask of their engine: the year's returns, a return and a filing. */
    interface Work {

        /** The year's returns, each worked once, by the engine's {@link Choosing}. */
        YearReturns returns(Year year, InflationIndex inflation);

        /** A return on its own, as the engine works one. */
        PersonalTax tax(Year year, TaxpayerIncome income, InflationIndex inflation);

        /** One filing's returns, with the workers benefit each deems paid, beside {@code separate}. */
        Filed filed(
                FilingYear year,
                Map<PersonId, TaxpayerIncome> incomes,
                HouseholdClaims.SeparateReturns separate,
                YearReturns returns);
    }

    private final IndexedByYear<TaxTables.Federal> federalTables;
    private final ByProvince<ProvincialTax> provinces;
    private final HouseholdClaims claims;
    private final SplitPensionReturns split;
    private final SeparateReturnLimits refused;
    private final Work work;

    static Set<PersonId> separatelyElected(FilingYear year, Map<PersonId, TaxpayerIncome> given) {
        var separate = new LinkedHashSet<PersonId>();
        given.keySet().stream()
                .filter(id -> year.owingRightsOrThings().contains(id)
                        && Boolean.TRUE.equals(
                                getRequired(given, id).separateReturns().elected()))
                .forEach(separate::add);
        return separate;
    }

    /** Each death's rights or things on the final return's employment income, or off it onto its separate return. */
    static Map<PersonId, TaxpayerIncome> withRightsOrThingsPlaced(
            Map<PersonId, TaxpayerIncome> given, Set<PersonId> elected) {
        var incomes = new LinkedHashMap<PersonId, TaxpayerIncome>();
        given.forEach((id, income) -> {
            var sep = income.separateReturns();
            var cleared = sep.withRightsOrThings(Money.ZERO);
            incomes.put(
                    id,
                    elected.contains(id)
                            ? income.withSeparateReturns(cleared)
                            : income.toBuilder()
                                    .lines(income.lines().toBuilder()
                                            .employmentIncome(income.lines()
                                                    .employmentIncome()
                                                    .plus(sep.rightsOrThings()))
                                            .build())
                                    .separateReturns(cleared)
                                    .build());
        });
        return incomes;
    }

    /**
     * A year with a separate return of rights or things elected filed with every shared amount on the final return
     * (s. 118.93): its incomes, the rights or things placed and no claim given, and what each elected return shares
     * with its final return (none where nothing is shared).
     *
     * @param separate the separate returns beside the year as filed so
     * @param ruled    whether a return was given rules for its own claims the year leaves open: the year's own filing,
     *     where the same, is filed again without them ({@link #asFiled})
     */
    @Builder
    record Unclaimed(
            Map<PersonId, TaxpayerIncome> incomes,
            Household household,
            HouseholdClaims.@Nullable Claimants claimants,
            Map<PersonId, Shared> shared,
            HouseholdClaims.SeparateReturns separate,
            boolean ruled) {

        Unclaimed {
            incomes = Maps.copyOf(incomes);
            shared = Maps.copyOf(shared);
        }
    }

    /**
     * The year filed as if no separate return were (s. 118.93: what "would be deductible"), from the claims the year
     * gives: a return's own claim its fields leave open there and not on the return filed, as on no return filed, the
     * most its rules deduct.
     */
    Unclaimed unclaimed(FilingYear year, YearReturns returns) {
        var given = new LinkedHashMap<PersonId, TaxpayerIncome>();
        var asIfNone = new LinkedHashMap<PersonId, TaxpayerIncome>();
        boolean ruled = false;
        for (var entry : DefaultPersonalTaxEngine.fromSlips(year.incomes()).entrySet()) {
            var income = entry.getValue();
            var unclaimed = income.toBuilder()
                    .separateReturns(
                            income.separateReturns().withFinalReturnClaims(null).withRightsOrThingsClaims(null))
                    .build();
            given.put(entry.getKey(), unclaimed);
            boolean open = income.rules() == null && !FilingYear.givesEach(year.donations(), unclaimed);
            ruled |= open;
            asIfNone.put(
                    entry.getKey(),
                    open ? unclaimed.toBuilder().rules(ReturnRules.DEFAULT).build() : unclaimed);
        }
        var elected = separatelyElected(year, given);
        var incomes = withRightsOrThingsPlaced(given, elected);
        var separate = separateReturns(year, given, elected, Map.of(), false);
        var filed = work.filed(year, withRightsOrThingsPlaced(asIfNone, elected), separate, returns);
        var household = filed.household();
        var shared = new LinkedHashMap<PersonId, Shared>();
        for (var id : elected) {
            var tax = household.taxes().get(id);
            if (tax != null) {
                var all = sharedAmounts(
                        year.year(),
                        getRequired(given, id).separateReturns().rightsOrThings(),
                        getRequired(household.claimed(), id),
                        tax,
                        year.inflation());
                if (all != null) {
                    shared.put(id, all);
                }
            }
        }
        return Unclaimed.builder()
                .incomes(incomes)
                .household(household)
                .claimants(filed.claimants())
                .shared(shared)
                .separate(separate)
                .ruled(ruled)
                .build();
    }

    /**
     * The year's own filing where it is {@code unclaimed}'s (every shared amount on the final return): its returns,
     * filed again as the year gives them where a return was given rules there, so a claim the year leaves open is
     * refused on the pure engine as on any return.
     */
    private Filed asFiled(FilingYear year, Unclaimed unclaimed, YearReturns returns) {
        return unclaimed.ruled()
                ? work.filed(year, unclaimed.incomes(), unclaimed.separate(), returns)
                : Filed.builder()
                        .household(unclaimed.household())
                        .claimants(unclaimed.claimants())
                        .build();
    }

    /**
     * The returns with each final return's and separate return's claims under s. 118.93 as given; one filed with all
     * shared amounts on the final return ({@link FilingYear#allOnFinalReturn}) and no explicit separate-return claims
     * reuses {@code unclaimed}'s final returns.
     */
    FiledYear sharedAsClaimed(FilingYear year, Unclaimed unclaimed, YearReturns returns) {
        var given = DefaultPersonalTaxEngine.fromSlips(year.incomes());
        var elected = separatelyElected(year, given);
        if (elected.isEmpty()) {
            var filed = asFiled(year, unclaimed, returns);
            return FiledYear.builder()
                    .household(filed.household())
                    .year(year)
                    .claimants(filed.claimants())
                    .build();
        }
        var incomes = new LinkedHashMap<>(unclaimed.incomes());
        var sharedLeft = new LinkedHashMap<PersonId, Shared>();
        boolean refilingFinal = false;
        for (var id : elected) {
            var income = getRequired(given, id);
            var caps = capped(year, unclaimed, id, income);
            if (caps != null) {
                refilingFinal = true;
                var existing = getRequired(incomes, id);
                incomes.put(
                        id,
                        existing.withSeparateReturns(existing.separateReturns().toBuilder()
                                .federalLineCaps(caps.federal())
                                .provincialLineCaps(caps.provincial())
                                .section110Caps(caps.section110())
                                .build()));
                sharedLeft.put(
                        id, unclaimed.shared().getOrDefault(id, Shared.NONE).less(finalClaims(income)));
            } else {
                sharedLeft.put(id, Shared.NONE);
            }
        }
        Filed filed;
        if (!refilingFinal) {
            filed = asFiled(year, unclaimed, returns);
        } else {
            try {
                filed = work.filed(year, incomes, separateReturns(year, given, elected, sharedLeft, true), returns);
            } catch (HouseholdClaims.DependantDisabilityPastEntitlement _) {
                // Every household claims option left less 31800 entitlement than the explicit finalReturnClaims;
                // refile with clamped caps so validateSeparateReturnClaims gathers every line violation cleanly.
                filed = work.filed(year, incomes, separateReturns(year, given, elected, sharedLeft, false), returns);
            }
        }
        return FiledYear.builder()
                .household(withSeparateReturns(year, given, filed.household(), elected, sharedLeft))
                .year(year)
                .claimants(filed.claimants())
                .build();
    }

    /** No claim given: each line of a return's claims left out. */
    private static final PersonalTaxRequest.SeparateReturnClaims NONE_GIVEN =
            PersonalTaxRequest.SeparateReturnClaims.builder().build();

    /** The s. 118.2 amount given nil on the final return (all of it the separate return's), each other line left out. */
    private static final PersonalTaxRequest.SeparateReturnClaims MEDICAL_ON_SEPARATE_RETURN =
            PersonalTaxRequest.SeparateReturnClaims.builder()
                    .allowableMedicalExpenses(Money.ZERO)
                    .provincialAllowableMedicalExpenses(Money.ZERO)
                    .build();

    private static final PersonalTaxRequest.SeparateReturnClaims S110_ON_SEPARATE_RETURN =
            PersonalTaxRequest.SeparateReturnClaims.builder()
                    .otherPaymentsDeduction(Money.ZERO)
                    .treatyExemptDeduction(Money.ZERO)
                    .usSocialSecurityDeduction(Money.ZERO)
                    .build();

    /**
     * The final return's claims as the request's convention reads them beside a separate return's: those given, or,
     * where only the separate return's are, none given (each line left out, claimed by {@link #finalReturnCaps}).
     */
    private static PersonalTaxRequest.SeparateReturnClaims finalClaims(TaxpayerIncome income) {
        return requireNonNullElse(income.separateReturns().finalReturnClaims(), NONE_GIVEN);
    }

    /**
     * The final return's caps where the request gives either return's s. 118.93 claims ({@link #finalReturnCaps}): its
     * lines left out are claimed within what the one total leaves after every claim given on either return, whatever
     * the claims given are of; none where it files as {@code unclaimed}'s (all on it).
     */
    private @Nullable FinalCaps capped(FilingYear year, Unclaimed unclaimed, PersonId id, TaxpayerIncome income) {
        var finalTax = getRequired(unclaimed.household().taxes(), id);
        var sep = income.separateReturns();
        if (!claimsGiven(income) || year.allOnFinalReturn().contains(id)) {
            if (!Section110Line.OTHER_PAYMENTS.of(finalTax).isPositive()) {
                return null;
            }
            var deceased = getRequired(unclaimed.household().claimed(), id);
            var one = oneReturn(year.year(), sep.rightsOrThings(), deceased, finalTax, year.inflation());
            Money oneS110 = Section110Line.total(one);
            if (!Section110Line.total(finalTax).isGreaterThan(oneS110)) {
                return null;
            }
            return FinalCaps.builder()
                    .federal(TaxpayerIncome.LineCaps.NONE)
                    .provincial(TaxpayerIncome.LineCaps.NONE)
                    .section110(Section110Line.fillFinal(oneS110, Section110Line.amounts(finalTax), Map.of(), Map.of()))
                    .build();
        }
        var fc = finalClaims(income);
        return finalReturnCaps(
                year.year(),
                year.inflation(),
                FinalCapsInputs.builder()
                        .amount(sep.rightsOrThings())
                        .deceased(getRequired(unclaimed.household().claimed(), id))
                        .finalTax(finalTax)
                        .gifts(giftsItCouldClaim(year, unclaimed, id, income))
                        .finalClaims(fc)
                        .separateClaims(sep.rightsOrThingsClaims())
                        .build());
    }

    /**
     * The gifts the deceased's one return could claim (s. 118.93's "could be deducted ... if no separate returns were
     * filed"): their own and what the household's pool leaves after the other's return and the separate returns filed
     * before theirs ({@link #givenPoolDrawBefore}), as {@link SeparateReturnLimits} counts them; and the final return's
     * gifts claim as the request gives it ({@code givenIncome}'s), not as the year chose it.
     */
    private static DeceasedGifts giftsItCouldClaim(
            FilingYear year, Unclaimed unclaimed, PersonId id, TaxpayerIncome givenIncome) {
        return DeceasedGifts.builder()
                .available(maxGiftsAvailable(
                        id,
                        unclaimed.household().claimed(),
                        unclaimed.household().taxes(),
                        year.donations(),
                        givenPoolDrawBefore(year, unclaimed, id)))
                .finalGiven(givenIncome.findGiftsClaimed().orElse(null))
                .build();
    }

    /**
     * What the separate returns filed before {@code id}'s take of the household's pool of gifts by their gifts claims
     * given, each as its return deducts it ({@link SeparateReturnFiling#file}: of what its final return leaves, up to
     * that return's net income): two who die in a year each file one, and the gifts the first's claims aren't the
     * second's to count in its one total (s. 118.1(1): a gift is deducted once). A separate return's gifts left out
     * take none here: they are worked after the final returns' lines ({@link
     * SeparateReturnFiling#separateGiftsWithinTheTotal}).
     */
    private static Money givenPoolDrawBefore(FilingYear year, Unclaimed unclaimed, PersonId id) {
        var given = DefaultPersonalTaxEngine.fromSlips(year.incomes());
        var claimed = unclaimed.household().claimed();
        var taxes = unclaimed.household().taxes();
        Money drawn = Money.ZERO;
        for (var earlier : separatelyElected(year, given)) {
            if (earlier.equals(id)) {
                break;
            }
            var finalTax = taxes.get(earlier);
            var claims = getRequired(given, earlier).separateReturns().rightsOrThingsClaims();
            var giftsClaimed = claims == null ? Optional.<Money>empty() : claims.findGiftsClaimed();
            if (finalTax == null || giftsClaimed.isEmpty()) {
                continue;
            }
            Money ownGifts = getRequired(claimed, earlier).credits().ownGifts();
            Money onFinal = finalTax.findAllowableDonations().orElse(Money.ZERO);
            Money onSeparate = giftsClaimed
                    .get()
                    .min(maxGiftsAvailable(earlier, claimed, taxes, year.donations(), drawn)
                            .minus(onFinal)
                            .atLeastZero())
                    .min(finalTax.netIncome().atLeastZero());
            drawn = drawn.plus(onFinal.plus(onSeparate)
                    .minus(ownGifts)
                    .atLeastZero()
                    .minus(onFinal.minus(ownGifts).atLeastZero()));
        }
        return drawn;
    }

    /**
     * The gifts s. 118.93's one total counts beside the final return's lines left out: {@code available}, those the
     * one return could claim; {@code finalGiven}, the final return's gifts claim given (null: left out, counted at the
     * most it can claim).
     */
    @Builder
    record DeceasedGifts(Money available, @Nullable Money finalGiven) {}

    /**
     * The final return's candidate s. 118.93 claims for {@link PersonalTaxPolicy.FinalReturnClaims#LEAST_TAX}:
     * first the two canonical ways from {@code unclaimed}'s winner (least on final / all s. 118.3 on final), then
     * (when household claims are open) any distinct splits derived from other valid {@link HouseholdClaims}
     * options so the spouse amount, the dependants' claimants, s. 118.93's split and the separate returns' claims are
     * weighed jointly rather than locking s. 118.93 onto claims chosen before the split.
     */
    List<FilingYear> finalReturnClaimOptions(FilingYear year, Unclaimed unclaimed) {
        var given = DefaultPersonalTaxEngine.fromSlips(year.incomes());
        var elected = separatelyElected(year, given);
        var rest = new LinkedHashMap<>(year.incomes());
        var allOnFinal = new LinkedHashMap<>(year.incomes());
        var restAllOn = new HashSet<>(year.allOnFinalReturn());
        var allOn = new HashSet<>(year.allOnFinalReturn());
        var openIds = new ArrayList<PersonId>();
        boolean chosen = false;
        for (var id : elected) {
            var givenSep = getRequired(given, id).separateReturns();
            if (givenSep.finalReturnClaims() != null
                    || givenSep.rightsOrThingsClaims() != null
                    || year.allOnFinalReturn().contains(id)) {
                continue;
            }
            openIds.add(id);
            var all = unclaimed.shared().get(id);
            if (all == null) {
                restAllOn.add(id);
                allOn.add(id);
                continue;
            }
            chosen = true;
            var deceased = getRequired(unclaimed.household().claimed(), id);
            var income = getRequired(year.incomes(), id);
            rest.put(
                    id,
                    income.withSeparateReturns(income.separateReturns()
                            .withFinalReturnClaims(
                                    claims(sharedOnFinalReturn(year.year(), deceased, all, false, year.inflation())))));
            if (deceased.claims().hasMedicalExpenses()) {
                allOnFinal.put(
                        id,
                        income.withSeparateReturns(income.separateReturns()
                                .withFinalReturnClaims(claims(
                                        sharedOnFinalReturn(year.year(), deceased, all, true, year.inflation())))));
            } else {
                allOn.add(id);
            }
        }
        var restOnSeparateReturn =
                year.withIncomes(rest).toBuilder().allOnFinalReturn(restAllOn).build();
        var options = new ArrayList<FilingYear>();
        var seen = new HashSet<SplitKey>();
        addCandidate(options, seen, restOnSeparateReturn, openIds);
        if (chosen) {
            addCandidate(
                    options,
                    seen,
                    year.withIncomes(allOnFinal).toBuilder()
                            .allOnFinalReturn(allOn)
                            .build(),
                    openIds);
        }
        for (var id : openIds) {
            var finalTax = unclaimed.household().taxes().get(id);
            if (finalTax != null) {
                var deceased = getRequired(unclaimed.household().claimed(), id);
                var income = getRequired(year.incomes(), id);
                for (var whole : listedOnTheReturns(
                        year.year(),
                        getRequired(given, id).separateReturns().rightsOrThings(),
                        deceased,
                        finalTax,
                        giftsItCouldClaim(year, unclaimed, id, getRequired(given, id)),
                        year.inflation())) {
                    var incomes = new LinkedHashMap<>(rest);
                    incomes.put(
                            id,
                            income.withSeparateReturns(income.separateReturns().toBuilder()
                                    .finalReturnClaims(whole.claims())
                                    .rightsOrThingsClaims(whole.rightsOrThings())
                                    .build()));
                    var onBoth = new HashSet<>(restAllOn);
                    onBoth.remove(id);
                    addCandidate(
                            options,
                            seen,
                            year.withIncomes(incomes).toBuilder()
                                    .allOnFinalReturn(onBoth)
                                    .build(),
                            openIds);
                }
            }
        }
        if (!openIds.isEmpty()) {
            var pool = new CandidatePool(options, seen, openIds);
            addJointClaimOptions(year, unclaimed, given, elected, pool);
            pool.addConventionsWays(year, unclaimed, rest, restAllOn);
        }
        return options;
    }

    @RequiredArgsConstructor
    private static final class CandidatePool {

        private final List<FilingYear> options;
        private final Set<SplitKey> seen;
        private final List<PersonId> openIds;

        /**
         * The request's own convention's ways (docs/model/personal-tax.md, Conventions, s. 118.93's one total), each
         * filed as the request giving it files: the final return's claims given with every line left out, and (where
         * the person has medical expenses) the same with its s. 118.2 amount nil, the separate return's claims absent;
         * the full cross product across every open filer's convention ways (and, of several, beside each other's rest
         * on the separate return). Weighed last, so an earlier way is kept on a tie and the choice is never more tax
         * than a way a request can give without a line.
         */
        void addConventionsWays(
                FilingYear year, Unclaimed unclaimed, Map<PersonId, TaxpayerIncome> rest, Set<PersonId> restAllOn) {
            var waysPerId = new ArrayList<List<SplitChoice>>(openIds.size());
            for (var id : openIds) {
                var ways = new ArrayList<SplitChoice>(4);
                ways.add(SplitChoice.builder()
                        .claims(NONE_GIVEN)
                        .allOnFinal(false)
                        .build());
                if (getRequired(unclaimed.household().claimed(), id).claims().hasMedicalExpenses()) {
                    ways.add(SplitChoice.builder()
                            .claims(MEDICAL_ON_SEPARATE_RETURN)
                            .allOnFinal(false)
                            .build());
                }
                if (Section110Line.total(getRequired(unclaimed.household().taxes(), id))
                        .isPositive()) {
                    ways.add(SplitChoice.builder()
                            .claims(S110_ON_SEPARATE_RETURN)
                            .allOnFinal(false)
                            .build());
                }
                if (openIds.size() > 1) {
                    var restSep = getRequired(rest, id).separateReturns();
                    ways.add(SplitChoice.builder()
                            .claims(restSep.finalReturnClaims())
                            .rightsOrThings(restSep.rightsOrThingsClaims())
                            .allOnFinal(restAllOn.contains(id))
                            .build());
                }
                waysPerId.add(ways);
            }
            expandJointChoices(year, waysPerId, 0, new LinkedHashMap<>(rest), new HashSet<>(restAllOn));
        }

        void expandJointChoices(
                FilingYear year,
                List<List<SplitChoice>> choicesPerId,
                int depth,
                Map<PersonId, TaxpayerIncome> incomes,
                Set<PersonId> allOnFinal) {
            if (depth == openIds.size()) {
                addCandidate(
                        options,
                        seen,
                        year.withIncomes(new LinkedHashMap<>(incomes)).toBuilder()
                                .allOnFinalReturn(Set.copyOf(allOnFinal))
                                .build(),
                        openIds);
                return;
            }
            var id = openIds.get(depth);
            var original = getRequired(year.incomes(), id);
            for (var choice : choicesPerId.get(depth)) {
                if (choice.allOnFinal()) {
                    incomes.put(
                            id,
                            original.withSeparateReturns(
                                    original.separateReturns().withFinalReturnClaims(null)));
                    allOnFinal.add(id);
                } else {
                    incomes.put(
                            id,
                            original.withSeparateReturns(original.separateReturns().toBuilder()
                                    .finalReturnClaims(choice.claims())
                                    .rightsOrThingsClaims(choice.rightsOrThings())
                                    .build()));
                    allOnFinal.remove(id);
                }
                expandJointChoices(year, choicesPerId, depth + 1, incomes, allOnFinal);
            }
            incomes.put(id, original);
            allOnFinal.remove(id);
        }
    }

    /** Deduplication key for candidate s. 118.93 splits across open separate-return filers. */
    @Builder
    private record SplitKey(
            Map<PersonId, PersonalTaxRequest.@Nullable SeparateReturnClaims> claims,
            Map<PersonId, PersonalTaxRequest.@Nullable SeparateReturnClaims> rightsOrThings,
            Set<PersonId> allOnFinal) {

        SplitKey {
            claims = Maps.copyOf(claims);
            rightsOrThings = Maps.copyOf(rightsOrThings);
            allOnFinal = Set.copyOf(allOnFinal);
        }
    }

    /**
     * One open filer's s. 118.93 split choice: either explicit {@code finalReturnClaims} (with the separate return's
     * own, {@code rightsOrThings}, where the choice gives them) or {@code allOnFinal}.
     */
    @Builder
    private record SplitChoice(
            PersonalTaxRequest.@Nullable SeparateReturnClaims claims,
            PersonalTaxRequest.@Nullable SeparateReturnClaims rightsOrThings,
            boolean allOnFinal) {}

    private static void addCandidate(
            List<FilingYear> options, Set<SplitKey> seen, FilingYear candidate, List<PersonId> openIds) {
        var map = new LinkedHashMap<PersonId, PersonalTaxRequest.@Nullable SeparateReturnClaims>();
        var separate = new LinkedHashMap<PersonId, PersonalTaxRequest.@Nullable SeparateReturnClaims>();
        for (var id : openIds) {
            var sep = getRequired(candidate.incomes(), id).separateReturns();
            map.put(id, sep.finalReturnClaims());
            separate.put(id, sep.rightsOrThingsClaims());
        }
        if (seen.add(SplitKey.builder()
                .claims(map)
                .rightsOrThings(separate)
                .allOnFinal(candidate.allOnFinalReturn())
                .build())) {
            options.add(candidate.toBuilder()
                    .validateFiledClaims(Set.copyOf(openIds))
                    .build());
        }
    }

    /**
     * For every valid {@link HouseholdClaims} option, derives each open filer's s. 118.93 splits on that option's
     * final return and adds any distinct candidate {@link FilingYear}s not already produced by {@code unclaimed}.
     */
    private void addJointClaimOptions(
            FilingYear year,
            Unclaimed unclaimed,
            Map<PersonId, TaxpayerIncome> given,
            Set<PersonId> elected,
            CandidatePool pool) {
        var openIds = pool.openIds;
        var returns = work.returns(year.year(), year.inflation());
        boolean hasExplicitOther = elected.size() > openIds.size();
        var baseIncomes = new LinkedHashMap<>(unclaimed.incomes());
        var otherSharedLeft = new LinkedHashMap<PersonId, Shared>();
        if (hasExplicitOther) {
            for (var id : elected) {
                if (openIds.contains(id)) {
                    continue;
                }
                var income = getRequired(given, id);
                var caps = capped(year, unclaimed, id, income);
                if (caps != null) {
                    var baseIncome = getRequired(baseIncomes, id);
                    baseIncomes.put(
                            id,
                            baseIncome.withSeparateReturns(baseIncome.separateReturns().toBuilder()
                                    .federalLineCaps(caps.federal())
                                    .provincialLineCaps(caps.provincial())
                                    .section110Caps(caps.section110())
                                    .build()));
                    otherSharedLeft.put(
                            id, unclaimed.shared().getOrDefault(id, Shared.NONE).less(finalClaims(income)));
                }
            }
        }
        var placedIncomes = split.placed(year.year(), baseIncomes, year.inflation());
        boolean twoOfACouple = year.couple() && placedIncomes.size() == 2;
        Map<PersonId, Money> splitsOut;
        var asElected = year.asElected();
        if (asElected != null) {
            var federal = federalTables.forYear(year.year(), year.inflation());
            boolean splits = twoOfACouple
                    && placedIncomes.containsKey(asElected.fromId())
                    && T1032.maySplit(federal, getRequired(placedIncomes, asElected.fromId()));
            splitsOut = splits
                    ? Map.of(
                            asElected.fromId(),
                            asElected
                                    .amount()
                                    .min(T1032.maximumSplit(federal, getRequired(placedIncomes, asElected.fromId()))))
                    : Map.of();
        } else {
            splitsOut = twoOfACouple ? split.electedSplits(year.year(), placedIncomes, year.inflation()) : Map.of();
        }
        var splitIncomes = split.applySplits(year.year(), placedIncomes, splitsOut, year.inflation());
        var separate = separateReturns(year, given, elected, otherSharedLeft, false);
        var valid =
                claims.validOptions(returns, splitIncomes, twoOfACouple, year.donations(), year.dependants(), separate);
        if (valid.isEmpty() || (valid.size() == 1 && openIds.size() <= 1 && !hasExplicitOther)) {
            return;
        }
        var cachedSplits = new HashMap<Map.Entry<PersonId, TaxpayerIncome>, List<SplitChoice>>();
        for (var optionIncomes : valid) {
            var choicesPerId = new ArrayList<List<SplitChoice>>(openIds.size());
            for (var id : openIds) {
                var deceased = getRequired(optionIncomes, id);
                choicesPerId.add(cachedSplits.computeIfAbsent(Map.entry(id, deceased), _ -> {
                    var finalTax = returns.of(deceased);
                    var rot = getRequired(given, id).separateReturns().rightsOrThings();
                    var all = sharedAmounts(year.year(), rot, deceased, finalTax, year.inflation());
                    var listed = listedOnTheReturns(
                            year.year(),
                            rot,
                            deceased,
                            finalTax,
                            giftsItCouldClaim(year, unclaimed, id, getRequired(given, id)),
                            year.inflation());
                    var list = new ArrayList<SplitChoice>();
                    if (all == null) {
                        list.add(SplitChoice.builder().allOnFinal(true).build());
                        list.addAll(listed);
                        return list;
                    }
                    var least = claims(sharedOnFinalReturn(year.year(), deceased, all, false, year.inflation()));
                    list.add(SplitChoice.builder()
                            .claims(least)
                            .allOnFinal(false)
                            .build());
                    if (deceased.claims().hasMedicalExpenses()) {
                        list.add(SplitChoice.builder()
                                .claims(claims(sharedOnFinalReturn(year.year(), deceased, all, true, year.inflation())))
                                .allOnFinal(false)
                                .build());
                    } else {
                        list.add(SplitChoice.builder().allOnFinal(true).build());
                    }
                    list.addAll(listed);
                    return list;
                }));
            }
            pool.expandJointChoices(
                    year, choicesPerId, 0, new LinkedHashMap<>(year.incomes()), new HashSet<>(year.allOnFinalReturn()));
        }
    }

    /**
     * s. 118.93 holds the credits both returns claim under its listed provisions together to what one return could
     * deduct ("the total of all deductions claimed in all those returns ... shall not exceed the total that could be
     * deducted ... if no separate returns were filed"), each return's line within the deceased's own entitlement (s.
     * 70(2)(c): "the deductions to which the taxpayer was entitled", worked on the final return's figures,
     * {@link TaxpayerIncome.TaxpayersFigures}). The choices: the s. 118.2 amount claimed first on the final return or
     * all on the separate return; the final return claiming of the other listed lines the least that leaves its tax
     * where all of them would ({@link ListedLine#ORDER}, federal and the province's apart), then, after both, all of them
     * up to what one return's total leaves (the request's own default, {@link #finalReturnCaps} with none given, or with
     * the s. 118.2 amount given nil; where it differs); the separate return the rest of the total with the gifts'
     * credit room ({@link #separateGiftsRoom}), its s. 118.2 amount first, each line within what it may deduct. The
     * tuition stays as the final return claims it, the gifts within their own cap ({@link #donationCreditLeft}).
     */
    private List<SplitChoice> listedOnTheReturns(
            Year year,
            Money amount,
            TaxpayerIncome deceased,
            PersonalTax finalTax,
            DeceasedGifts gifts,
            InflationIndex inflation) {
        var returns = work.returns(year, inflation);
        var province = provinces.get(deceased.province());
        var one = returns.of(withFiledForeignTaxDeduction(deceased, finalTax)
                .withLines(deceased.lines().toBuilder()
                        .employmentIncome(deceased.lines().employmentIncome().plus(amount))
                        .build()));
        Money federalTotal = one.federalCredits().sum(CreditAmounts.SEPARATE_RETURN_LISTED);
        Money provincialTotal = province.separateReturnListedAmounts(one.provincial());
        Money oneS110Total = Section110Line.total(one);
        var s110Splits = new ArrayList<Money>(2);
        s110Splits.add(Money.ZERO);
        if (oneS110Total.isPositive()) {
            Money bestX = bestS110OnSeparate(year, amount, deceased, finalTax, one, inflation);
            if (bestX.isPositive()) {
                s110Splits.add(bestX);
            }
        }
        var fullFinalS110 = Section110Line.amounts(finalTax);
        var oneS110 = Section110Line.amounts(one);
        var splitter = new ListedSplitter(year, inflation, amount, one, federalTotal, provincialTotal);
        var choices = new ArrayList<SplitChoice>(4 * s110Splits.size());
        var allOnFinal = new ArrayList<SplitChoice>(2 * s110Splits.size());
        var placements = deceased.claims().hasMedicalExpenses() ? List.of(false, true) : List.of(true);
        for (Money s110OnSeparate : s110Splits) {
            Map<Section110Line, Money> sepS110Map =
                    oneS110Total.isPositive() ? Section110Line.allocateToSeparate(s110OnSeparate, oneS110) : Map.of();
            TaxpayerIncome.Section110Caps finalS110Caps = oneS110Total.isPositive()
                    ? Section110Line.fillFinal(oneS110Total, fullFinalS110, Map.of(), sepS110Map)
                    : TaxpayerIncome.Section110Caps.NONE;
            TaxpayerIncome.Section110Caps sepS110Caps =
                    oneS110Total.isPositive() ? Section110Line.toCaps(sepS110Map) : TaxpayerIncome.Section110Caps.NONE;
            var deceasedAtS110 = finalS110Caps.isNone()
                    ? deceased
                    : deceased.withSeparateReturns(deceased.separateReturns().withSection110Caps(finalS110Caps));
            for (boolean medicalOnFinal : placements) {
                @Nullable Money medicalCap = medicalOnFinal ? null : Money.ZERO;
                var sepAtS110 = deceasedAtS110.separateReturns();
                var full = returns.of(deceasedAtS110.withSeparateReturns(sepAtS110.toBuilder()
                        .federalLineCaps(TaxpayerIncome.LineCaps.builder()
                                .medicalExpenses(medicalCap)
                                .build())
                        .provincialLineCaps(TaxpayerIncome.LineCaps.builder()
                                .medicalExpenses(medicalCap)
                                .build())
                        .build()));
                var federalOnFinal = leastOnFinal(
                        full,
                        one,
                        federalTotal,
                        true,
                        t -> returns.of(deceasedAtS110.withSeparateReturns(sepAtS110.toBuilder()
                                        .federalLineCaps(ListedLine.caps(t, true))
                                        .provincialLineCaps(ListedLine.caps(
                                                ListedLine.within(
                                                        provincialTotal,
                                                        ListedLine.amounts(full, false),
                                                        ListedLine.amounts(one, false)),
                                                false))
                                        .build()))
                                .netFederalTax());
                var provincialOnFinal = leastOnFinal(
                        full,
                        one,
                        provincialTotal,
                        false,
                        t -> returns.of(deceasedAtS110.withSeparateReturns(sepAtS110.toBuilder()
                                        .federalLineCaps(ListedLine.caps(federalOnFinal, true))
                                        .provincialLineCaps(ListedLine.caps(t, false))
                                        .build()))
                                .provincial()
                                .total());
                choices.add(
                        splitter.split(deceasedAtS110, federalOnFinal, provincialOnFinal, finalS110Caps, sepS110Caps));
                var conventionFc = medicalOnFinal ? NONE_GIVEN : MEDICAL_ON_SEPARATE_RETURN;
                if (!finalS110Caps.isNone()) {
                    var fcBuilder = conventionFc.toBuilder();
                    Section110Line.claim(fcBuilder, finalS110Caps);
                    conventionFc = fcBuilder.build();
                }
                PersonalTaxRequest.SeparateReturnClaims conventionRc = null;
                if (!sepS110Caps.isNone()) {
                    var rcBuilder = PersonalTaxRequest.SeparateReturnClaims.builder();
                    Section110Line.claim(rcBuilder, sepS110Caps);
                    conventionRc = rcBuilder.build();
                }
                var asDefault = finalReturnCaps(
                        year,
                        inflation,
                        FinalCapsInputs.builder()
                                .amount(amount)
                                .deceased(deceased)
                                .finalTax(finalTax)
                                .gifts(gifts)
                                .finalClaims(conventionFc)
                                .separateClaims(conventionRc)
                                .build());
                var federalAll = ListedLine.claimed(asDefault.federal());
                var provincialAll = ListedLine.claimed(asDefault.provincial());
                if (!federalAll.equals(federalOnFinal) || !provincialAll.equals(provincialOnFinal)) {
                    allOnFinal.add(
                            splitter.split(deceasedAtS110, federalAll, provincialAll, finalS110Caps, sepS110Caps));
                }
            }
        }
        choices.addAll(allOnFinal);
        return choices;
    }

    /**
     * Least-tax amount of s. 110 deductions to move from the final return to the separate return under s. 114.2,
     * evaluated across the piecewise-linear bracket and zero-tax corners of both returns; nil on a tie.
     */
    private Money bestS110OnSeparate(
            Year year,
            Money amount,
            TaxpayerIncome deceased,
            PersonalTax finalTax,
            PersonalTax one,
            InflationIndex inflation) {
        Money oneTotal = Section110Line.total(one);
        var oneAmounts = Section110Line.amounts(one);
        var fullFinalAmounts = Section110Line.amounts(finalTax);
        var returns = work.returns(year, inflation);
        var federal = federalTables.forYear(year, inflation);
        var provinceTables = provinces.get(deceased.province()).tables(year, inflation);
        var sepAtZero = work.tax(
                year,
                separateReturnIncome(amount, deceased, deceased, finalTax, SeparateCaps.NONE, SeparateGifts.NONE),
                inflation);
        if (sepAtZero.totalTax().isZero()) {
            return Money.ZERO;
        }
        Money finalTaxableWithoutS110 = finalTax.taxableIncome().plus(Section110Line.total(finalTax));
        var candidates = new TreeSet<Money>();
        candidates.add(Money.ZERO);
        candidates.add(oneTotal);
        addClamped(candidates, amount, oneTotal);
        Money us = getRequired(oneAmounts, Section110Line.US_SOCIAL_SECURITY);
        Money treaty = getRequired(oneAmounts, Section110Line.TREATY_EXEMPT);
        addClamped(candidates, us, oneTotal);
        addClamped(candidates, us.plus(treaty), oneTotal);
        addClamped(candidates, amount.minus(sepAtZero.federalCredits().total()), oneTotal);
        addClamped(
                candidates,
                finalTax.federalCredits().total().minus(finalTaxableWithoutS110).plus(oneTotal),
                oneTotal);
        for (var bracket : federal.getBrackets()) {
            addClamped(candidates, amount.minus(bracket.getFrom()), oneTotal);
            addClamped(
                    candidates, bracket.getFrom().minus(finalTaxableWithoutS110).plus(oneTotal), oneTotal);
        }
        for (var bracket : provinceTables.getBrackets()) {
            addClamped(candidates, amount.minus(bracket.getFrom()), oneTotal);
            addClamped(
                    candidates, bracket.getFrom().minus(finalTaxableWithoutS110).plus(oneTotal), oneTotal);
        }
        Money bestX = Money.ZERO;
        Money bestTax = null;
        for (Money x : candidates) {
            var sepMap = Section110Line.allocateToSeparate(x, oneAmounts);
            var finCaps = Section110Line.fillFinal(oneTotal, fullFinalAmounts, Map.of(), sepMap);
            var fin = returns.of(
                    deceased.withSeparateReturns(deceased.separateReturns().withSection110Caps(finCaps)));
            var sep = work.tax(
                    year,
                    separateReturnIncome(
                            amount,
                            deceased,
                            deceased,
                            fin,
                            SeparateCaps.builder()
                                    .section110(Section110Line.toCaps(sepMap))
                                    .build(),
                            SeparateGifts.NONE),
                    inflation);
            Money totalTax = fin.totalTax().plus(sep.totalTax());
            if (bestTax == null || totalTax.isLessThan(bestTax)) {
                bestTax = totalTax;
                bestX = x;
            }
        }
        return bestX;
    }

    private static void addClamped(Set<Money> candidates, Money value, Money max) {
        candidates.add(value.atLeastZero().min(max));
    }

    /**
     * Splits of the listed lines for one deceased filer against one return's totals ({@code federalTotal}, {@code
     * provincialTotal}) in {@link ListedLine#ORDER}, the s. 118.2 amount first, each line within the deceased's own
     * entitlement and, but the s. 118.2 amount, one return's: the s. 118.2 amount the final return leaves is the
     * separate return's to claim whichever return claims it first, as the request's own convention claims it ({@link
     * #finalReturnCaps}).
     */
    @RequiredArgsConstructor
    private final class ListedSplitter {

        private final Year year;
        private final InflationIndex inflation;
        private final Money amount;
        private final PersonalTax one;
        private final Money federalTotal;
        private final Money provincialTotal;

        SplitChoice split(
                TaxpayerIncome deceased,
                Map<ListedLine, Money> federalOnFinal,
                Map<ListedLine, Money> provincialOnFinal,
                TaxpayerIncome.Section110Caps finalS110Caps,
                TaxpayerIncome.Section110Caps separateS110Caps) {
            var returns = work.returns(year, inflation);
            var province = provinces.get(deceased.province());
            var finalReturn = returns.of(deceased.withSeparateReturns(deceased.separateReturns().toBuilder()
                    .federalLineCaps(ListedLine.caps(federalOnFinal, true))
                    .provincialLineCaps(ListedLine.caps(provincialOnFinal, false))
                    .section110Caps(finalS110Caps)
                    .build()));
            var separate = work.tax(
                    year,
                    separateReturnIncome(
                            amount,
                            deceased,
                            deceased,
                            finalReturn,
                            SeparateCaps.builder()
                                    .federal(TaxpayerIncome.LineCaps.builder()
                                            .canadaEmployment(canadaEmploymentEntitled(year, deceased, inflation))
                                            .tuition(Money.ZERO)
                                            .tuitionFromChildren(Money.ZERO)
                                            .build())
                                    .provincial(TaxpayerIncome.LineCaps.builder()
                                            .tuition(Money.ZERO)
                                            .build())
                                    .section110(separateS110Caps)
                                    .build(),
                            SeparateGifts.NONE),
                    inflation);
            var gifts = separateGiftsRoom(year, inflation, province, one, deceased, finalReturn);
            var federalOnSeparate = ListedLine.within(
                    federalTotal
                            .plus(gifts.federal())
                            .minus(finalReturn.federalCredits().sum(CreditAmounts.SEPARATE_RETURN_LISTED)),
                    ListedLine.amounts(separate, true),
                    ListedLine.amounts(one, true));
            var provincialOnSeparate = ListedLine.within(
                    provincialTotal
                            .plus(gifts.provincial())
                            .minus(province.separateReturnListedAmounts(finalReturn.provincial())),
                    ListedLine.amounts(separate, false),
                    ListedLine.amounts(one, false));
            var claims = PersonalTaxRequest.SeparateReturnClaims.builder();
            var rightsOrThings = PersonalTaxRequest.SeparateReturnClaims.builder();
            ListedLine.claim(claims, federalOnFinal, provincialOnFinal);
            ListedLine.claim(rightsOrThings, federalOnSeparate, provincialOnSeparate);
            Section110Line.claim(claims, finalS110Caps);
            Section110Line.claim(rightsOrThings, separateS110Caps);
            return SplitChoice.builder()
                    .claims(claims.build())
                    .rightsOrThings(rightsOrThings.build())
                    .allOnFinal(false)
                    .build();
        }
    }

    /**
     * The gifts' credit room ({@link #giftsRoom}) a split leaves the separate return's lines, its gifts left out: the
     * final return's as {@code finalReturn} claims them, the separate return's at most all the gifts that leaves of
     * the deceased's; none where the final return's gifts claim is given (held with the household's as the year files).
     */
    private GiftsRoom separateGiftsRoom(
            Year year,
            InflationIndex inflation,
            ProvincialTax province,
            PersonalTax one,
            TaxpayerIncome deceased,
            PersonalTax finalReturn) {
        if (deceased.findGiftsClaimed().isPresent()) {
            return GiftsRoom.NONE;
        }
        Money available = deceased.claims().donations();
        Money finalGifts = finalReturn.findAllowableDonations().orElse(Money.ZERO);
        return giftsRoom(
                year,
                inflation,
                province,
                GiftsCompare.builder()
                        .one(one)
                        .finalReturn(finalReturn)
                        .available(available)
                        .finalGifts(finalGifts)
                        .separateGifts(available.minus(finalGifts).atLeastZero())
                        .build());
    }

    /**
     * What a return claims that one return's total counts beside the lines {@link ListedLine} moves (the tuition, lines
     * 32300 and 32400, and the province's): T1's or the province's.
     */
    private static Money othersCounted(ProvincialTax province, PersonalTax tax, boolean federal) {
        Money counted = federal
                ? tax.federalCredits().sum(CreditAmounts.SEPARATE_RETURN_LISTED)
                : province.separateReturnListedAmounts(tax.provincial());
        return counted.minus(Money.sum(ListedLine.amounts(tax, federal).values()));
    }

    /**
     * The final return's claims of the listed lines ({@link ListedLine#ORDER}): the s. 118.2 amount {@code full} claims,
     * then the others in order, the least whose {@code tax} is no more than all of them give; each line at most one
     * return's, all of them never past its {@code total} (s. 118.93: the final return's own s. 118.2 amount, on 3% of
     * its own income, can pass one return's). Held so, what the final return claims leaves the separate return, line
     * by line, what one return's leaves, as it claims beside a final return's claims given alone.
     */
    private static Map<ListedLine, Money> leastOnFinal(
            PersonalTax full,
            PersonalTax one,
            Money total,
            boolean federal,
            Function<Map<ListedLine, Money>, Money> tax) {
        var oneReturns = ListedLine.amounts(one, federal);
        var all =
                ListedLine.within(total, ListedLine.atMost(ListedLine.amounts(full, federal), oneReturns), oneReturns);
        Money others = Money.ZERO;
        for (var line : ListedLine.ORDER) {
            if (line != ListedLine.MEDICAL_EXPENSES) {
                others = others.plus(getRequired(all, line));
            }
        }
        Money target = tax.apply(all);
        Money least = Threshold.least(
                        Money.ZERO,
                        others,
                        t -> !tax.apply(ListedLine.filled(all, t)).isGreaterThan(target),
                        LEAST_CLAIMED_LIMIT)
                .value();
        return ListedLine.filled(all, least);
    }

    private static PersonalTaxRequest.SeparateReturnClaims claims(Shared claimed) {
        return PersonalTaxRequest.SeparateReturnClaims.builder()
                .disabilityAmount(claimed.federalOwnDisability())
                .disabilityAmountTransferredFromDependant(claimed.federalDependantDisability())
                .allowableMedicalExpenses(claimed.federalMedical())
                .provincialDisabilityAmount(claimed.provincialOwnDisability())
                .provincialDisabilityAmountTransferredFromDependant(claimed.provincialDependantDisability())
                .provincialAllowableMedicalExpenses(claimed.provincialMedical())
                .build();
    }

    /**
     * The separate returns' tax for the claims' options, each on the deceased's claims and final return there, the
     * separate return claiming whichever it may ({@link SeparateReturnEntitlements#claimOptions}) leaves it the least tax, as it is then filed.
     */
    private HouseholdClaims.SeparateReturns separateReturns(
            FilingYear filingYear,
            Map<PersonId, TaxpayerIncome> given,
            Set<PersonId> elected,
            Map<PersonId, Shared> sharedLeft,
            boolean strictDependantDisability) {
        if (elected.isEmpty()) {
            return HouseholdClaims.SeparateReturns.NONE;
        }
        Year year = filingYear.year();
        var inflation = filingYear.inflation();
        boolean couple = filingYear.couple();
        Money householdDonations = filingYear.donations();
        var dependants = filingYear.dependants();
        var federal = federalTables.forYear(year, inflation);
        int adultFromAge = federal.getCredits().getCaregiver().getAdultFromAge();
        boolean anyDisabledDependant = dependants.stream().anyMatch(ClaimedDependant::disabilityTaxCredit);
        return new HouseholdClaims.SeparateReturns() {
            @Override
            public Set<PersonId> filers() {
                return elected;
            }

            @Override
            public @Nullable Money tax(Map<PersonId, TaxpayerIncome> option, Map<PersonId, PersonalTax> finalReturns) {
                Money total = Money.ZERO;
                Money poolUsedByEarlierSeparate = Money.ZERO;
                for (var id : elected) {
                    if (!finalReturns.containsKey(id)) {
                        continue;
                    }
                    var givenIncome = getRequired(given, id);
                    var deceasedFinal = getRequired(option, id);
                    var finalReturn = getRequired(finalReturns, id);
                    var givenSep = givenIncome.separateReturns();
                    var baseLeft = sharedLeft.getOrDefault(id, Shared.NONE);
                    Shared left = anyDisabledDependant
                            ? sharedLeftForOption(
                                    year,
                                    inflation,
                                    deceasedFinal,
                                    givenSep.finalReturnClaims(),
                                    baseLeft,
                                    strictDependantDisability)
                            : baseLeft;
                    Money availableGifts = givenIncome.elections().gifts().isGiven()
                            ? maxGiftsAvailable(id, option, finalReturns, householdDonations, poolUsedByEarlierSeparate)
                            : deceasedFinal.claims().donations();
                    var filing = new SeparateReturnFiling(
                            year,
                            inflation,
                            givenSep.rightsOrThings(),
                            deceasedFinal,
                            finalReturn,
                            givenSep.rightsOrThingsClaims(),
                            availableGifts);
                    boolean hasClaimsGiven = claimsGiven(givenIncome);
                    var optionHousehold = Household.builder()
                            .taxes(finalReturns)
                            .claimed(option)
                            .dependants(dependants)
                            .build();
                    PersonalTax leastReturn = null;
                    ProvincialClaimUnfileable unfileable = null;
                    for (var claims : SeparateReturnEntitlements.claimOptions(
                            id, deceasedFinal, given, optionHousehold, couple, adultFromAge)) {
                        try {
                            PersonalTax candidate = filing.file(claims, left, hasClaimsGiven);
                            if (leastReturn == null || candidate.totalTax().isLessThan(leastReturn.totalTax())) {
                                leastReturn = candidate;
                            }
                        } catch (ProvincialClaimUnfileable e) {
                            unfileable = e;
                        }
                    }
                    if (leastReturn == null) {
                        if (unfileable != null) {
                            throw unfileable;
                        }
                        return null;
                    }
                    poolUsedByEarlierSeparate = poolUsedByEarlierSeparate.plus(
                            separatePoolDraw(deceasedFinal.credits().ownGifts(), finalReturn, leastReturn));
                    total = total.plus(leastReturn.totalTax());
                }
                return total;
            }
        };
    }

    /**
     * Adjusts {@code sharedLeft}'s dependant disability share (31800 / provincial) to the option's actual dependant
     * disability entitlement (since different {@link HouseholdClaims} options can assign a disabled dependant to
     * different claimants); when {@code strictDependantDisability} is set and an explicit {@code fc} claims more 31800
     * than this option allows, throws {@link HouseholdClaims.DependantDisabilityPastEntitlement}.
     */
    private Shared sharedLeftForOption(
            Year year,
            InflationIndex inflation,
            TaxpayerIncome deceasedFinal,
            PersonalTaxRequest.@Nullable SeparateReturnClaims fc,
            Shared baseLeft,
            boolean strictDependantDisability) {
        if (fc == null) {
            return baseLeft;
        }
        var federal = federalTables.forYear(year, inflation);
        Money fedEntitled = Schedule1.dependantDisability(federal, deceasedFinal.claims());
        var provTables = provinces.get(deceasedFinal.province()).tables(year, inflation);
        Money provEntitled = Schedule1.dependantDisability(provTables, deceasedFinal.claims());
        var fcFed = fc.findDisabilityAmountTransferredFromDependant();
        var fcProv = fc.findProvincialDisabilityAmountTransferredFromDependant();
        if (strictDependantDisability
                && ((fcFed.isPresent() && fcFed.get().isGreaterThan(fedEntitled))
                        || (fcProv.isPresent() && fcProv.get().isGreaterThan(provEntitled)))) {
            throw new HouseholdClaims.DependantDisabilityPastEntitlement();
        }
        Money fedLeft = fcFed.map(c -> fedEntitled.minus(c).atLeastZero()).orElse(Money.ZERO);
        Money provLeft = fcProv.map(c -> provEntitled.minus(c).atLeastZero()).orElse(Money.ZERO);
        if (fedLeft.equals(baseLeft.federalDependantDisability())
                && provLeft.equals(baseLeft.provincialDependantDisability())) {
            return baseLeft;
        }
        return Shared.builder()
                .federalOwnDisability(baseLeft.federalOwnDisability())
                .federalDependantDisability(fedLeft)
                .provincialOwnDisability(baseLeft.provincialOwnDisability())
                .provincialDependantDisability(provLeft)
                .federalMedical(baseLeft.federalMedical())
                .provincialMedical(baseLeft.provincialMedical())
                .build();
    }

    private Household withSeparateReturns(
            FilingYear filingYear,
            Map<PersonId, TaxpayerIncome> given,
            Household household,
            Set<PersonId> elected,
            Map<PersonId, Shared> sharedLeft) {
        Year year = filingYear.year();
        boolean checksClaims = !filingYear.claimsReadAsGiven();
        var validateFiledClaims = filingYear.validateFiledClaims();
        boolean couple = filingYear.couple();
        Money householdDonations = filingYear.donations();
        var dependants = filingYear.dependants();
        var inflation = filingYear.inflation();
        var federal = federalTables.forYear(year, inflation);
        int adultFromAge = federal.getCredits().getCaregiver().getAdultFromAge();
        boolean anyDisabledDependant = dependants.stream().anyMatch(ClaimedDependant::disabilityTaxCredit);
        var taxes = new LinkedHashMap<>(household.taxes());
        var built = new LinkedHashMap<PersonId, SeparateBuilt>();
        Money poolUsedByEarlierSeparate = Money.ZERO;
        for (var id : elected) {
            var tax = taxes.get(id);
            if (tax != null) {
                var givenIncome = getRequired(given, id);
                var deceasedFinal = getRequired(household.claimed(), id);
                var givenSep = givenIncome.separateReturns();
                var baseLeft = sharedLeft.getOrDefault(id, Shared.NONE);
                Shared optionLeft = anyDisabledDependant
                        ? sharedLeftForOption(
                                year, inflation, deceasedFinal, givenSep.finalReturnClaims(), baseLeft, false)
                        : baseLeft;
                Money availableGifts = givenIncome.elections().gifts().isGiven()
                        ? maxGiftsAvailable(
                                id, household.claimed(), taxes, householdDonations, poolUsedByEarlierSeparate)
                        : deceasedFinal.claims().donations();
                var filing = new SeparateReturnFiling(
                        year,
                        inflation,
                        givenSep.rightsOrThings(),
                        deceasedFinal,
                        tax,
                        givenSep.rightsOrThingsClaims(),
                        availableGifts);
                boolean hasClaimsGiven = claimsGiven(givenIncome);
                var currentHousehold = Household.builder()
                        .taxes(taxes)
                        .claimed(household.claimed())
                        .dependants(dependants)
                        .build();
                PersonalTax separate = null;
                TaxpayerIncome separateClaims = null;
                for (var claims : SeparateReturnEntitlements.claimOptions(
                        id, deceasedFinal, given, currentHousehold, couple, adultFromAge)) {
                    PersonalTax option;
                    try {
                        option = filing.file(claims, optionLeft, hasClaimsGiven);
                    } catch (ProvincialClaimUnfileable e) {
                        // The household's claims were chosen among options the separate return can file.
                        continue;
                    }
                    if (separate == null || option.totalTax().isLessThan(separate.totalTax())) {
                        separate = option;
                        separateClaims = claims;
                    }
                }
                requireNonNull(separate);
                requireNonNull(separateClaims);
                Money poolDraw = separatePoolDraw(deceasedFinal.credits().ownGifts(), tax, separate);
                built.put(
                        id,
                        SeparateBuilt.builder()
                                .givenIncome(givenIncome)
                                .finalTax(tax)
                                .separate(separate)
                                .separateClaims(separateClaims)
                                .optionLeft(optionLeft)
                                .earlierPoolDraw(poolUsedByEarlierSeparate)
                                .poolDraw(poolDraw)
                                .build());
                poolUsedByEarlierSeparate = poolUsedByEarlierSeparate.plus(poolDraw);
            }
        }
        Money totalSeparatePoolDraw = poolUsedByEarlierSeparate;
        for (var entry : built.entrySet()) {
            var id = entry.getKey();
            var item = entry.getValue();
            boolean validateFiled = validateFiledClaims.contains(id);
            var itemSep = item.givenIncome().separateReturns();
            if (checksClaims
                    && (validateFiled
                            || itemSep.finalReturnClaims() != null
                            || itemSep.rightsOrThingsClaims() != null)) {
                refused.validateSeparateReturnClaims(SeparateReturnLimits.Validation.builder()
                        .year(year)
                        .id(id)
                        .givenIncome(item.givenIncome())
                        .separateClaims(item.separateClaims())
                        .finalReturn(item.finalTax())
                        .separateReturn(item.separate())
                        .household(household)
                        .householdDonations(householdDonations)
                        .poolUsedByEarlierSeparate(item.earlierPoolDraw())
                        .poolUsedByOtherSeparate(totalSeparatePoolDraw.minus(item.poolDraw()))
                        .validateFiled(validateFiled)
                        .sharedLeft(item.optionLeft())
                        .inflation(inflation)
                        .build());
            }
            Money gifts = item.separate().findAllowableDonations().orElse(Money.ZERO);
            Money sepOther = Section110Line.OTHER_PAYMENTS.of(item.separate());
            Money sepTreaty = Section110Line.TREATY_EXEMPT.of(item.separate());
            Money sepUs = Section110Line.US_SOCIAL_SECURITY.of(item.separate());
            taxes.put(
                    id,
                    item.finalTax().toBuilder()
                            .rightsOrThingsTax(item.separate().totalTax())
                            .rightsOrThingsDonations(gifts.isPositive() ? gifts : null)
                            .rightsOrThingsOtherPaymentsDeduction(sepOther.isPositive() ? sepOther : null)
                            .rightsOrThingsTreatyExemptDeduction(sepTreaty.isPositive() ? sepTreaty : null)
                            .rightsOrThingsUsSocialSecurityDeduction(sepUs.isPositive() ? sepUs : null)
                            .rightsOrThingsProvincial(item.separate().provincial())
                            .rightsOrThingsClaims(item.separateClaims().claims())
                            .rightsOrThingsCredits(item.separate().federalCredits())
                            .build());
        }
        return household.toBuilder().taxes(taxes).build();
    }

    @Builder
    private record SeparateBuilt(
            TaxpayerIncome givenIncome,
            PersonalTax finalTax,
            PersonalTax separate,
            TaxpayerIncome separateClaims,
            Shared optionLeft,
            Money earlierPoolDraw,
            Money poolDraw) {}

    /** Extra draw on the household gift pool by a separate return beyond what the final return drew. */
    private static Money separatePoolDraw(Money ownGifts, PersonalTax finalReturn, PersonalTax separateReturn) {
        Money finalGifts = finalReturn.findAllowableDonations().orElse(Money.ZERO);
        Money rotGifts = separateReturn.findAllowableDonations().orElse(Money.ZERO);
        Money totalPool = finalGifts.plus(rotGifts).minus(ownGifts).atLeastZero();
        Money finalPool = finalGifts.minus(ownGifts).atLeastZero();
        return totalPool.minus(finalPool).atLeastZero();
    }

    /**
     * Full gift pool available to {@code id} across final and separate returns (ITA s. 118.1(1)).
     * {@code unclaimedHouseholdDonations} already excludes explicit {@code giftsClaimed} draws past own gifts
     * ({@code DefaultPersonalTaxCalculator}), so add those back to reconstruct the total household pool before
     * subtracting the other spouse's final draw and any earlier dying spouse's separate-return draw.
     */
    static Money maxGiftsAvailable(
            PersonId id,
            Map<PersonId, TaxpayerIncome> claimed,
            Map<PersonId, PersonalTax> finalReturns,
            Money unclaimedHouseholdDonations,
            Money poolUsedByEarlierSeparate) {
        Money totalPool = unclaimedHouseholdDonations;
        for (var income : claimed.values()) {
            totalPool = totalPool.plus(income.findGiftsClaimed()
                    .map(given -> given.minus(income.credits().ownGifts()).atLeastZero())
                    .orElse(Money.ZERO));
        }
        Money spousePoolDraw = Money.ZERO;
        for (var entry : finalReturns.entrySet()) {
            if (!entry.getKey().equals(id)) {
                var spouseClaimed = getRequired(claimed, entry.getKey());
                Money spouseGifts = entry.getValue().findAllowableDonations().orElse(Money.ZERO);
                spousePoolDraw = spousePoolDraw.plus(
                        spouseGifts.minus(spouseClaimed.credits().ownGifts()).atLeastZero());
            }
        }
        var deceasedFinal = getRequired(claimed, id);
        return deceasedFinal
                .credits()
                .ownGifts()
                .plus(totalPool
                        .minus(spousePoolDraw)
                        .minus(poolUsedByEarlierSeparate)
                        .atLeastZero());
    }

    /**
     * One deceased filer's separate return of rights or things (s. 70(2)), holding the year and final-return context
     * fixed across every claim option tried for it.
     */
    @RequiredArgsConstructor
    private final class SeparateReturnFiling {

        private final Year year;
        private final InflationIndex inflation;
        private final Money amount;
        private final TaxpayerIncome finalIncome;
        private final PersonalTax finalReturn;
        private final PersonalTaxRequest.@Nullable SeparateReturnClaims rc;
        private final Money availableGifts;

        /**
         * The separate return of {@code amount} on {@code deceased}'s claims, an option of the final return's; {@code
         * claimsGiven}: the request gives either return's s. 118.93 claims, so what the separate return's leave out is
         * theirs to default ({@link #restOfTheTotal}).
         */
        PersonalTax file(TaxpayerIncome deceased, Shared left, boolean claimsGiven) {
            var fedCaps = SeparateReturnEntitlements.separateFederalCaps(left, rc);
            var provCaps = SeparateReturnEntitlements.separateProvincialCaps(left, rc);
            var s110Caps = separateSection110Caps(claimsGiven);
            Claim giftsClaimed =
                    Claim.of(rc == null ? null : rc.findGiftsClaimed().orElse(null));
            boolean giftsGiven = giftsClaimed.isGiven();
            Money giftsLeft = switch (giftsClaimed) {
                case Claim.Given(var given) -> given;
                case Claim.LeftOut _ ->
                    availableGifts
                            .minus(finalReturn.findAllowableDonations().orElse(Money.ZERO))
                            .atLeastZero();
            };
            if (claimsGiven && !giftsClaimed.isGiven() && giftsLeft.isPositive()) {
                giftsLeft = separateGiftsWithinTheTotal(giftsLeft, fedCaps, provCaps);
                // Then what its federal tax can use, its listed lines left out coming after the gifts (Conventions, s.
                // 118.93's one total, (iii)): claimed so, they take the rest of the total beside the gifts.
                var beforeTheLines = work.tax(
                        year,
                        separateReturnIncome(
                                amount,
                                deceased,
                                finalIncome,
                                finalReturn,
                                SeparateCaps.builder()
                                        .federal(ListedLine.caps(
                                                ListedLine.leftOutNil(ListedLine.given(rc, true)), fedCaps))
                                        .provincial(ListedLine.caps(
                                                ListedLine.leftOutNil(ListedLine.given(rc, false)), provCaps))
                                        .section110(s110Caps)
                                        .build(),
                                SeparateGifts.builder()
                                        .donations(giftsLeft)
                                        .claimed(Claim.LeftOut.LEFT_OUT)
                                        .creditLeft(donationCreditLeft(
                                                year, amount, finalIncome, finalReturn, availableGifts, inflation))
                                        .build()),
                        inflation);
                giftsLeft = beforeTheLines.findAllowableDonations().orElse(Money.ZERO);
                giftsClaimed = Claim.of(giftsLeft);
            }
            // What the separate return's gifts deduct: a claim given past line 9's limit deducts to the limit, of the
            // gifts the final return leaves, up to its net income (s. 70(2)).
            Money giftsDeducted = giftsLeft
                    .min(availableGifts
                            .minus(finalReturn.findAllowableDonations().orElse(Money.ZERO))
                            .atLeastZero())
                    .min(finalReturn.netIncome().atLeastZero());
            if (claimsGiven) {
                fedCaps = restOfTheTotal(deceased, giftsDeducted, fedCaps, s110Caps, true);
                provCaps = restOfTheTotal(deceased, giftsDeducted, provCaps, s110Caps, false);
            }
            Money donationCap = !giftsGiven && giftsLeft.isPositive()
                    ? donationCreditLeft(year, amount, finalIncome, finalReturn, availableGifts, inflation)
                    : null;
            return work.tax(
                    year,
                    separateReturnIncome(
                            amount,
                            deceased,
                            finalIncome,
                            finalReturn,
                            SeparateCaps.builder()
                                    .federal(fedCaps)
                                    .provincial(provCaps)
                                    .section110(s110Caps)
                                    .build(),
                            SeparateGifts.builder()
                                    .donations(giftsLeft)
                                    .claimed(giftsClaimed)
                                    .creditLeft(donationCap)
                                    .build()),
                    inflation);
        }

        /**
         * The separate return's caps ({@code caps}, federal or the province's) with each listed line its claims leave
         * out taking the rest of s. 118.93's one-return total that the final return's claims and the separate return's
         * given lines leave ("the total of all deductions claimed in all those returns ... shall not exceed the total
         * that could be deducted ... if no separate returns were filed"), in {@link ListedLine#ORDER}, each within the
         * deceased's entitlement on the line (s. 70(2)(c)) and, but line 33200, one return's: as the calculator's own
         * split fills the separate return ({@link #listedOnTheReturns}). The total takes the gifts' credit room the
         * two returns leave ({@link #giftsRoom}: of {@code availableGifts}, the separate return's at most {@code
         * separateGifts}). The tuition lines keep their caps.
         */
        private TaxpayerIncome.LineCaps restOfTheTotal(
                TaxpayerIncome deceased,
                Money separateGifts,
                TaxpayerIncome.LineCaps caps,
                TaxpayerIncome.Section110Caps s110Caps,
                boolean federal) {
            var given = ListedLine.given(rc, federal);
            if (given.size() == ListedLine.ORDER.size()) {
                return caps;
            }
            var one = oneReturn(year, amount, finalIncome, finalReturn, inflation);
            var uncapped = ListedLine.uncapped(caps, given);
            if (federal && !given.containsKey(ListedLine.CANADA_EMPLOYMENT)) {
                uncapped = uncapped.toBuilder()
                        .canadaEmployment(canadaEmploymentEntitled(year, finalIncome, inflation))
                        .build();
            }
            var own = work.tax(
                    year,
                    separateReturnIncome(
                            amount,
                            deceased,
                            finalIncome,
                            finalReturn,
                            SeparateCaps.builder()
                                    .federal(federal ? uncapped : TaxpayerIncome.LineCaps.NONE)
                                    .provincial(federal ? TaxpayerIncome.LineCaps.NONE : uncapped)
                                    .section110(s110Caps)
                                    .build(),
                            SeparateGifts.NONE),
                    inflation);
            Money room = totalLeft(one, separateGifts, federal)
                    .minus(Money.sum(given.values()))
                    .minus(ListedLine.tuition(caps));
            return ListedLine.caps(
                    ListedLine.withGiven(
                            room, ListedLine.amounts(own, federal), ListedLine.amounts(one, federal), given),
                    caps);
        }

        /**
         * The separate return's gifts left out, at most {@code giftsLeft} (all the gifts the final return leaves) and
         * within what s. 118.93's one total leaves after the final return as filed (its lines left out claimed first,
         * {@link #finalReturnCaps}) and the separate return's lines given and tuition ({@code fedCaps}' and {@code
         * provCaps}'): the most whose credit fits what is left, federal and the province's. Its lines left out take
         * what the gifts then leave ({@link #restOfTheTotal}).
         */
        private Money separateGiftsWithinTheTotal(
                Money giftsLeft, TaxpayerIncome.LineCaps fedCaps, TaxpayerIncome.LineCaps provCaps) {
            var one = oneReturn(year, amount, finalIncome, finalReturn, inflation);
            var federal = federalTables.forYear(year, inflation);
            var province = provinces.get(finalIncome.province());
            // Credits compared unrounded with the total's room unrounded (Conventions, s. 118.93's one total).
            var giftsCredits = giftsCredits(
                    year,
                    inflation,
                    province,
                    GiftsCompare.builder()
                            .one(one)
                            .finalReturn(finalReturn)
                            .available(availableGifts)
                            .finalGifts(finalReturn.findAllowableDonations().orElse(Money.ZERO))
                            .separateGifts(Money.ZERO)
                            .build());
            WorkingMoney federalLeft = listedLeft(province, one, finalReturn, true)
                    .minus(Money.sum(ListedLine.given(rc, true).values()))
                    .minus(ListedLine.tuition(fedCaps))
                    .toWorking()
                    .times(federal.getCreditRate())
                    .plus(giftsCredits.federal());
            WorkingMoney provincialLeft = listedLeft(province, one, finalReturn, false)
                    .minus(Money.sum(ListedLine.given(rc, false).values()))
                    .minus(ListedLine.tuition(provCaps))
                    .toWorking()
                    .times(province.tables(year, inflation).getCreditRate())
                    .plus(giftsCredits.provincial());
            Money taxable = finalReturn.taxableIncome();
            Predicate<Money> fits = gifts -> !SeparateReturnLimits.federalGiftsCredit(federal, gifts, taxable)
                            .isGreaterThan(federalLeft)
                    && !province.separateReturnGiftsCredit(year, inflation, gifts)
                            .isGreaterThan(provincialLeft);
            if (fits.test(giftsLeft)) {
                return giftsLeft;
            }
            if (!fits.test(Money.ZERO)) {
                return Money.ZERO;
            }
            return Threshold.greatest(Money.ZERO, giftsLeft, fits, Threshold.EVERY_HALVING)
                    .value();
        }

        private TaxpayerIncome.Section110Caps separateSection110Caps(boolean claimsGiven) {
            var separateGiven = Section110Line.given(rc);
            if (!claimsGiven && separateGiven.isEmpty()) {
                return TaxpayerIncome.Section110Caps.NONE;
            }
            boolean hasAnyS110 = !separateGiven.isEmpty()
                    || finalIncome.lines().netFederalSupplements().isPositive()
                    || finalIncome.usSocialSecurity().benefits().isPositive()
                    || Section110Line.total(finalReturn).isPositive();
            if (!hasAnyS110) {
                return TaxpayerIncome.Section110Caps.NONE;
            }
            if (separateGiven.size() == Section110Line.ORDER.size()) {
                return Section110Line.toCaps(separateGiven);
            }
            var one = oneReturn(year, amount, finalIncome, finalReturn, inflation);
            var base = withFiledForeignTaxDeduction(finalIncome, finalReturn);
            var fullFinal = work.returns(year, inflation)
                    .of(base.withSeparateReturns(base.separateReturns().toBuilder()
                            .federalLineCaps(TaxpayerIncome.LineCaps.NONE)
                            .provincialLineCaps(TaxpayerIncome.LineCaps.NONE)
                            .section110Caps(TaxpayerIncome.Section110Caps.NONE)
                            .build()));
            return Section110Line.fillSeparate(
                    Section110Line.total(one),
                    Section110Line.amounts(fullFinal),
                    Section110Line.amounts(finalReturn),
                    separateGiven);
        }

        /**
         * What s. 118.93's one total ({@code one}'s listed amounts and the gifts' credit room, {@link #giftsRoom}, the
         * separate return's gifts at {@code separateGifts}) leaves after the final return as filed, as amounts at the
         * lowest rate, federal or the province's.
         */
        private Money totalLeft(PersonalTax one, Money separateGifts, boolean federal) {
            var province = provinces.get(finalIncome.province());
            Money gifts = giftsRoom(
                            year,
                            inflation,
                            province,
                            GiftsCompare.builder()
                                    .one(one)
                                    .finalReturn(finalReturn)
                                    .available(availableGifts)
                                    .finalGifts(
                                            finalReturn.findAllowableDonations().orElse(Money.ZERO))
                                    .separateGifts(separateGifts)
                                    .build())
                    .of(federal);
            return listedLeft(province, one, finalReturn, federal).plus(gifts);
        }
    }

    /** Whether the request gives either return's s. 118.93 claims (the pure path's, or a candidate's written). */
    private static boolean claimsGiven(TaxpayerIncome given) {
        var sep = given.separateReturns();
        return sep.finalReturnClaims() != null || sep.rightsOrThingsClaims() != null;
    }

    /**
     * The deceased's one return "if no separate returns were filed" (s. 118.93): the final return ({@code finalIncome},
     * filed as {@code finalReturn}, its s. 20(12) deduction held) with the rights or things ({@code amount}) in its
     * income, none of its own caps (its claims aren't one return's).
     */
    private PersonalTax oneReturn(
            Year year, Money amount, TaxpayerIncome finalIncome, PersonalTax finalReturn, InflationIndex inflation) {
        var oneBase = withFiledForeignTaxDeduction(finalIncome, finalReturn);
        return work.returns(year, inflation)
                .of(oneBase.toBuilder()
                        .separateReturns(oneBase.separateReturns().toBuilder()
                                .federalLineCaps(TaxpayerIncome.LineCaps.NONE)
                                .provincialLineCaps(TaxpayerIncome.LineCaps.NONE)
                                .section110Caps(TaxpayerIncome.Section110Caps.NONE)
                                .build())
                        .lines(oneBase.lines().toBuilder()
                                .employmentIncome(
                                        oneBase.lines().employmentIncome().plus(amount))
                                .build())
                        .build());
    }

    /** One return's listed amounts ({@code one}'s) less the final return's as filed, federal or the province's. */
    private static Money listedLeft(ProvincialTax province, PersonalTax one, PersonalTax finalReturn, boolean federal) {
        Money total = federal
                ? one.federalCredits().sum(CreditAmounts.SEPARATE_RETURN_LISTED)
                : province.separateReturnListedAmounts(one.provincial());
        Money onFinal = federal
                ? finalReturn.federalCredits().sum(CreditAmounts.SEPARATE_RETURN_LISTED)
                : province.separateReturnListedAmounts(finalReturn.provincial());
        return total.minus(onFinal);
    }

    /** A final return's line caps, T1's, the province's, and Division C s. 110's. */
    @Builder
    record FinalCaps(
            TaxpayerIncome.LineCaps federal,
            TaxpayerIncome.LineCaps provincial,
            TaxpayerIncome.Section110Caps section110) {

        FinalCaps {
            section110 = section110 == null ? TaxpayerIncome.Section110Caps.NONE : section110;
        }
    }

    /** Inputs to {@link RightsOrThingsReturns#finalReturnCaps}. */
    @Builder(toBuilder = true)
    record FinalCapsInputs(
            Money amount,
            TaxpayerIncome deceased,
            PersonalTax finalTax,
            DeceasedGifts gifts,
            PersonalTaxRequest.SeparateReturnClaims finalClaims,
            PersonalTaxRequest.@Nullable SeparateReturnClaims separateClaims) {

        FinalCapsInputs {
            requireNonNull(amount);
            requireNonNull(deceased);
            requireNonNull(finalTax);
            requireNonNull(gifts);
            requireNonNull(finalClaims);
        }
    }

    /**
     * The final return's caps from its claims given ({@code fc}), the request's own default for the lines they leave
     * out (Conventions, s. 118.93's one total): each line given as given; each listed line left out the
     * deceased's own in full ({@code deceased} filed with them uncapped), but all of them together never past what s.
     * 118.93's one total (the province's counterpart, apart) leaves after every claim given on either return (the final
     * return's lines and the separate return's, {@code rc}, the tuition among them) and the tuition the final return
     * claims, taken in {@link ListedLine#ORDER}. The tuition counted is the final return's as it claims it beside the
     * lines so filled; where it then claims more (its tax left for it), the lines are filled again beside the tuition
     * it claims with none of them, which no fill of them can raise. The total takes the gifts' credit room ({@link
     * #giftsRoom}) the gifts claims leave: the final return's given (as the request gives it, {@code gifts}), or left
     * out the most it can claim; the separate return's given, or left out none (it takes the rest after these lines,
     * {@link SeparateReturnFiling#separateGiftsWithinTheTotal}); of the gifts the deceased's one return could claim ({@code gifts}: their
     * own and what the household's pool leaves after the other's return, as {@link SeparateReturnLimits} counts the
     * total).
     */
    FinalCaps finalReturnCaps(Year year, InflationIndex inflation, FinalCapsInputs inputs) {
        Money amount = inputs.amount();
        TaxpayerIncome deceased = inputs.deceased();
        PersonalTax finalTax = inputs.finalTax();
        DeceasedGifts gifts = inputs.gifts();
        var fc = inputs.finalClaims();
        var rc = inputs.separateClaims();
        var federalCaps = TaxpayerIncome.LineCaps.federal(fc);
        var provincialCaps = TaxpayerIncome.LineCaps.provincial(fc);
        var federalGiven = ListedLine.given(fc, true);
        var provincialGiven = ListedLine.given(fc, false);
        var s110FinalGiven = Section110Line.given(fc);
        var s110SepGiven = Section110Line.given(rc);
        boolean hasAnyS110 =
                Section110Line.total(finalTax).isPositive() || !s110FinalGiven.isEmpty() || !s110SepGiven.isEmpty();
        boolean allListedGiven =
                federalGiven.size() == ListedLine.ORDER.size() && provincialGiven.size() == ListedLine.ORDER.size();
        boolean allS110Given = !hasAnyS110 || s110FinalGiven.size() == Section110Line.ORDER.size();
        if (allListedGiven && allS110Given) {
            return FinalCaps.builder()
                    .federal(federalCaps)
                    .provincial(provincialCaps)
                    .section110(hasAnyS110 ? Section110Line.toCaps(s110FinalGiven) : TaxpayerIncome.Section110Caps.NONE)
                    .build();
        }
        var returns = work.returns(year, inflation);
        var province = provinces.get(deceased.province());
        var oneBase = withFiledForeignTaxDeduction(deceased, finalTax);
        var one = returns.of(oneBase.toBuilder()
                .separateReturns(oneBase.separateReturns().toBuilder()
                        .federalLineCaps(TaxpayerIncome.LineCaps.NONE)
                        .provincialLineCaps(TaxpayerIncome.LineCaps.NONE)
                        .section110Caps(TaxpayerIncome.Section110Caps.NONE)
                        .build())
                .lines(deceased.lines().toBuilder()
                        .employmentIncome(deceased.lines().employmentIncome().plus(amount))
                        .build())
                .build());
        TaxpayerIncome.Section110Caps section110Caps = hasAnyS110
                ? Section110Line.fillFinal(
                        Section110Line.total(one), Section110Line.amounts(finalTax), s110FinalGiven, s110SepGiven)
                : TaxpayerIncome.Section110Caps.NONE;
        if (allListedGiven) {
            return FinalCaps.builder()
                    .federal(federalCaps)
                    .provincial(provincialCaps)
                    .section110(section110Caps)
                    .build();
        }
        var deceasedAtS110 = section110Caps.isNone()
                ? deceased
                : deceased.withSeparateReturns(deceased.separateReturns().withSection110Caps(section110Caps));
        var finalTaxAtS110 = section110Caps.isNone() ? finalTax : returns.of(deceasedAtS110);
        // Every claim given on either return comes first, each at what it deducts (a claim past line 9's limit deducts
        // to the limit): the final return's of the deceased's gifts up to its net income (s. 118.1(1) "total gifts"
        // (a)(ii)), left out the most it can claim; the separate return's of what the final return's leave, up to the
        // same limit (s. 70(2)), left out none (it takes the rest, after these lines).
        Money available = gifts.available();
        Money limit = finalTaxAtS110.netIncome().atLeastZero();
        Money finalGifts =
                requireNonNullElse(gifts.finalGiven(), available).min(available).min(limit);
        Money separateGifts = rc == null
                ? Money.ZERO
                : rc.findGiftsClaimed()
                        .orElse(Money.ZERO)
                        .min(available.minus(finalGifts).atLeastZero())
                        .min(limit);
        var room = giftsRoom(
                year,
                inflation,
                province,
                GiftsCompare.builder()
                        .one(one)
                        .finalReturn(finalTaxAtS110)
                        .available(available)
                        .finalGifts(finalGifts)
                        .separateGifts(separateGifts)
                        .build());
        Money federalTotal = one.federalCredits()
                .sum(CreditAmounts.SEPARATE_RETURN_LISTED)
                .plus(room.federal())
                .minus(separateGiven(rc, true));
        Money provincialTotal = province.separateReturnListedAmounts(one.provincial())
                .plus(room.provincial())
                .minus(separateGiven(rc, false));
        var sepAtS110 = deceasedAtS110.separateReturns();
        var full = returns.of(deceasedAtS110.withSeparateReturns(sepAtS110.toBuilder()
                .federalLineCaps(federalCaps)
                .provincialLineCaps(provincialCaps)
                .build()));
        var filler = new JurisdictionFill(province, full, one);
        var filled = FinalCaps.builder()
                .federal(filler.fill(full, federalTotal, federalGiven, federalCaps, true))
                .provincial(filler.fill(full, provincialTotal, provincialGiven, provincialCaps, false))
                .section110(section110Caps)
                .build();
        var filed = returns.of(deceasedAtS110.withSeparateReturns(sepAtS110.toBuilder()
                .federalLineCaps(filled.federal())
                .provincialLineCaps(filled.provincial())
                .build()));
        boolean fedOver =
                filed.federalCredits().sum(CreditAmounts.SEPARATE_RETURN_LISTED).isGreaterThan(federalTotal);
        boolean provOver =
                province.separateReturnListedAmounts(filed.provincial()).isGreaterThan(provincialTotal);
        if (!fedOver && !provOver) {
            return filled;
        }
        var withNone = returns.of(deceasedAtS110.withSeparateReturns(sepAtS110.toBuilder()
                .federalLineCaps(
                        fedOver ? ListedLine.caps(ListedLine.leftOutNil(federalGiven), federalCaps) : filled.federal())
                .provincialLineCaps(
                        provOver
                                ? ListedLine.caps(ListedLine.leftOutNil(provincialGiven), provincialCaps)
                                : filled.provincial())
                .build()));
        return FinalCaps.builder()
                .federal(
                        fedOver
                                ? filler.fill(withNone, federalTotal, federalGiven, federalCaps, true)
                                : filled.federal())
                .provincial(
                        provOver
                                ? filler.fill(withNone, provincialTotal, provincialGiven, provincialCaps, false)
                                : filled.provincial())
                .section110(section110Caps)
                .build();
    }

    /**
     * The amounts s. 118.93 counts that the separate return's claims ({@code rc}) give, federal or the province's: its
     * listed lines and its tuition lines given.
     */
    private static Money separateGiven(PersonalTaxRequest.@Nullable SeparateReturnClaims rc, boolean federal) {
        if (rc == null) {
            return Money.ZERO;
        }
        return Money.sum(ListedLine.given(rc, federal).values())
                .plus(ListedLine.tuition(
                        federal ? TaxpayerIncome.LineCaps.federal(rc) : TaxpayerIncome.LineCaps.provincial(rc)));
    }

    /**
     * One jurisdiction's final-return caps ({@code caps}, its claims given), each listed line given as given and each
     * left out its own ({@code full}'s, at most one return's but the s. 118.2 amount) within what one return's total
     * leaves after the lines given and the other amounts it counts that {@code others} claims (the tuition), in {@link
     * ListedLine#ORDER}.
     */
    @RequiredArgsConstructor
    private static final class JurisdictionFill {

        private final ProvincialTax province;
        private final PersonalTax full;
        private final PersonalTax one;

        TaxpayerIncome.LineCaps fill(
                PersonalTax others,
                Money total,
                Map<ListedLine, Money> given,
                TaxpayerIncome.LineCaps caps,
                boolean federal) {
            Money othersAmount = othersCounted(province, others, federal);
            Money room = total.minus(Money.sum(given.values())).minus(othersAmount);
            return ListedLine.caps(
                    ListedLine.withGiven(
                            room, ListedLine.amounts(full, federal), ListedLine.amounts(one, federal), given),
                    caps);
        }
    }

    /**
     * s. 118(10) as the deceased was entitled to it (s. 70(2)(c)): on the final return's employment income ({@code
     * finalIncome}'s), whatever the final return claims of it; s. 118.93 holds it with the other listed lines to one
     * return's total, not line by line.
     */
    private Money canadaEmploymentEntitled(Year year, TaxpayerIncome finalIncome, InflationIndex inflation) {
        return Schedule1.canadaEmploymentEntitled(federalTables.forYear(year, inflation), finalIncome);
    }

    /** A separate return's federal, provincial, and Division C s. 110 line caps. */
    @Builder(toBuilder = true)
    record SeparateCaps(
            TaxpayerIncome.LineCaps federal,
            TaxpayerIncome.LineCaps provincial,
            TaxpayerIncome.Section110Caps section110) {

        static final SeparateCaps NONE = SeparateCaps.builder()
                .federal(TaxpayerIncome.LineCaps.NONE)
                .provincial(TaxpayerIncome.LineCaps.NONE)
                .section110(TaxpayerIncome.Section110Caps.NONE)
                .build();

        SeparateCaps {
            federal = federal == null ? TaxpayerIncome.LineCaps.NONE : federal;
            provincial = provincial == null ? TaxpayerIncome.LineCaps.NONE : provincial;
            section110 = section110 == null ? TaxpayerIncome.Section110Caps.NONE : section110;
        }
    }

    /** A separate return's gifts inputs for {@link RightsOrThingsReturns#separateReturnIncome}. */
    @Builder(toBuilder = true)
    record SeparateGifts(
            Money donations, Claim claimed, @Nullable Money creditLeft) {

        static final SeparateGifts NONE = SeparateGifts.builder()
                .donations(Money.ZERO)
                .claimed(Claim.LeftOut.LEFT_OUT)
                .build();

        SeparateGifts {
            requireNonNull(donations);
            requireNonNull(claimed);
        }
    }

    /**
     * The separate return of {@code amount} on {@code deceased}'s claims, its credits worked on the final return's
     * figures ({@code finalIncome}'s lines, filed as {@code finalReturn}).
     */
    static TaxpayerIncome separateReturnIncome(
            Money amount,
            TaxpayerIncome deceased,
            TaxpayerIncome finalIncome,
            PersonalTax finalReturn,
            SeparateCaps caps,
            SeparateGifts gifts) {
        Money donations = gifts.donations();
        Claim giftsClaimed = gifts.claimed();
        Money donationCreditLeft = gifts.creditLeft();
        var deceasedPension = deceased.pension();
        var deceasedDeductions = deceased.deductions();
        var deceasedCredits = deceased.credits();
        var deceasedTuition = deceased.tuition();
        var deceasedSep = deceased.separateReturns();
        return TaxpayerIncome.builder()
                .lawChanges(deceased.lawChanges())
                .rules(deceased.rules())
                .province(deceased.province())
                .age(deceased.age())
                .status(TaxpayerIncome.Status.builder()
                        .diesThisYear(true)
                        .diesThisYearOrNext(true)
                        .build())
                .lines(T1Income.builder().employmentIncome(amount).build())
                .pension(
                        deceasedPension.eligible().isZero()
                                        && deceasedPension.qualified().isZero()
                                ? TaxpayerIncome.Pension.NONE
                                : TaxpayerIncome.Pension.builder()
                                        .eligible(deceasedPension.eligible())
                                        .qualified(deceasedPension.qualified())
                                        .build())
                .deductions(TaxpayerIncome.Deductions.builder()
                        .baseCppContributions(deceasedDeductions.baseCppContributions())
                        .selfEmployedCpp(TaxpayerIncome.SelfEmployedCpp.NONE.toBuilder()
                                .credit(deceasedDeductions.selfEmployedCpp().credit())
                                .build())
                        .eiPremiums(deceasedDeductions.eiPremiums())
                        .build())
                .tuition(
                        deceasedTuition.fees().isZero()
                                        && deceasedTuition.carriedForward().isZero()
                                        && deceasedTuition
                                                .provincialCarriedForward()
                                                .isZero()
                                        && deceasedTuition.fromChildren().isEmpty()
                                ? TaxpayerIncome.Tuition.NONE
                                : TaxpayerIncome.Tuition.builder()
                                        .fees(deceasedTuition.fees())
                                        .carriedForward(deceasedTuition.carriedForward())
                                        .provincialCarriedForward(deceasedTuition.provincialCarriedForward())
                                        .fromChildren(deceasedTuition.fromChildren())
                                        .build())
                .credits(TaxpayerIncome.Credits.builder()
                        .disability(deceasedCredits.disability())
                        .claimsDisabilityAmount(deceasedCredits.claimsDisabilityAmount())
                        .disabilityCareExpenses(deceasedCredits.disabilityCareExpenses())
                        .adoptionExpenses(deceasedCredits.adoptionExpenses())
                        .homeBuyersAmount(deceasedCredits.homeBuyersAmount())
                        .build())
                .separateReturns(TaxpayerIncome.SeparateReturns.builder()
                        .federalLineCaps(caps.federal())
                        .provincialLineCaps(caps.provincial())
                        .section110Caps(caps.section110())
                        .separateReturn(true)
                        .build())
                .elections(
                        giftsClaimed instanceof Claim.LeftOut
                                ? TaxpayerIncome.Elections.NONE
                                : TaxpayerIncome.Elections.builder()
                                        .gifts(giftsClaimed)
                                        .build())
                .claims(TaxpayerIncome.Claims.builder()
                        .spouseIncome(deceased.claims().spouseIncome())
                        .infirmSpouseIncome(deceased.claims().infirmSpouseIncome())
                        .eligibleDependant(deceased.claims().eligibleDependant())
                        .entitledSpouseIncome(deceased.claims().entitledSpouseIncome())
                        .entitledInfirmSpouseIncome(deceased.claims().entitledInfirmSpouseIncome())
                        .entitledEligibleDependants(deceased.claims().entitledEligibleDependants())
                        .dependants(deceased.claims().dependants())
                        .barredCaregivers(deceased.claims().barredCaregivers())
                        .federalMedical(deceased.claims().federalMedical())
                        .provincialMedical(deceased.claims().provincialMedical())
                        .employmentAmountClaimed(finalReturn.federalCredits().canadaEmployment())
                        .employmentAmountEntitled(
                                finalIncome.lines().employmentIncome().plus(amount))
                        .taxpayersFigures(TaxpayerIncome.TaxpayersFigures.builder()
                                .netIncome(finalReturn.netIncome())
                                .adjustedIncome(finalReturn.adjustedIncome())
                                .employmentIncome(finalIncome.lines().employmentIncome())
                                .taxableIncome(finalReturn.taxableIncome())
                                .federalTuitionRoom(
                                        finalReturn.schedule11() == null
                                                ? null
                                                : finalReturn.schedule11().room())
                                .provincialTuitionRoom(finalReturn.provincial().tuitionRoom())
                                .build())
                        .provincialClaim(deceasedSep.rightsOrThingsProvincialClaim())
                        .donations(donations)
                        .donationCreditLeft(donationCreditLeft)
                        .build())
                .build();
    }

    /** The s. 118.3 amounts (own and dependant separately) and the s. 118.2 amount, federal and provincial. */
    @Builder
    record Shared(
            Money federalOwnDisability,
            Money federalDependantDisability,
            Money provincialOwnDisability,
            Money provincialDependantDisability,
            Money federalMedical,
            Money provincialMedical) {

        static final Shared NONE = Shared.builder()
                .federalOwnDisability(Money.ZERO)
                .federalDependantDisability(Money.ZERO)
                .provincialOwnDisability(Money.ZERO)
                .provincialDependantDisability(Money.ZERO)
                .federalMedical(Money.ZERO)
                .provincialMedical(Money.ZERO)
                .build();

        Shared less(PersonalTaxRequest.SeparateReturnClaims fc) {
            return Shared.builder()
                    .federalOwnDisability(fc.findDisabilityAmount()
                            .map(c -> federalOwnDisability.minus(c).atLeastZero())
                            .orElse(Money.ZERO))
                    .federalDependantDisability(fc.findDisabilityAmountTransferredFromDependant()
                            .map(c -> federalDependantDisability.minus(c).atLeastZero())
                            .orElse(Money.ZERO))
                    .provincialOwnDisability(fc.findProvincialDisabilityAmount()
                            .map(c -> provincialOwnDisability.minus(c).atLeastZero())
                            .orElse(Money.ZERO))
                    .provincialDependantDisability(fc.findProvincialDisabilityAmountTransferredFromDependant()
                            .map(c -> provincialDependantDisability.minus(c).atLeastZero())
                            .orElse(Money.ZERO))
                    .federalMedical(fc.findAllowableMedicalExpenses()
                            .map(c -> federalMedical.minus(c).atLeastZero())
                            .orElse(Money.ZERO))
                    .provincialMedical(fc.findProvincialAllowableMedicalExpenses()
                            .map(c -> provincialMedical.minus(c).atLeastZero())
                            .orElse(Money.ZERO))
                    .build();
        }
    }

    /**
     * Holds the final return's filed s. 20(12) deduction on a s. 118.93 one-return counterfactual ("if no separate
     * returns were filed"): the deduction is the taxpayer's claim for the year, not re-optimized on the
     * counterfactual.
     */
    static TaxpayerIncome withFiledForeignTaxDeduction(TaxpayerIncome income, PersonalTax filed) {
        var elections = income.elections();
        if (elections.foreignTaxDeduction() != null
                || !income.lines().foreignNonBusinessTaxPaid().isPositive()) {
            return income;
        }
        return income.withElections(elections.withForeignTaxDeduction(
                filed.findForeignNonBusinessIncomeTaxDeducted().orElse(Money.ZERO)));
    }

    /**
     * What the final return and the separate return share (s. 118.93): the s. 118.3 amounts as the final return has
     * them (own and dependant apart), and the s. 118.2 amount one return would have with no separate return filed, its
     * D on the income with the rights or things (holding the filed s. 20(12) deduction). Null where there are
     * none and no medical expenses (a nil cap still caps the final return).
     */
    private @Nullable Shared sharedAmounts(
            Year year, Money amount, TaxpayerIncome deceased, PersonalTax finalReturn, InflationIndex inflation) {
        Money federalMedical = Money.ZERO;
        Money provincialMedical = Money.ZERO;
        if (deceased.claims().hasMedicalExpenses()) {
            var together = work.returns(year, inflation)
                    .of(withFiledForeignTaxDeduction(deceased, finalReturn)
                            .withLines(deceased.lines().toBuilder()
                                    .employmentIncome(
                                            deceased.lines().employmentIncome().plus(amount))
                                    .build()));
            federalMedical = together.federalCredits().medicalExpenses();
            provincialMedical = together.provincial().medicalExpenseAmount();
        }
        var all = Shared.builder()
                .federalOwnDisability(finalReturn.federalCredits().disability())
                .federalDependantDisability(finalReturn.federalCredits().dependantDisability())
                .provincialOwnDisability(finalReturn.provincial().ownDisabilityAmount())
                .provincialDependantDisability(finalReturn.provincial().dependantDisabilityAmount())
                .federalMedical(federalMedical)
                .provincialMedical(provincialMedical)
                .build();
        return all.equals(Shared.NONE) && !deceased.claims().hasMedicalExpenses() ? null : all;
    }

    /**
     * What the final return claims of the shared amounts where the rights or things go on a separate return: own
     * disability (31600) first, then dependant disability (31800), then s. 118.2 medical expenses (33200), federally
     * and provincially; with {@code allDisability}, all s. 118.3 amounts on the final return (to transfer to a
     * survivor, s. 118.8) and the least of s. 118.2.
     */
    private Shared sharedOnFinalReturn(
            Year year, TaxpayerIncome deceased, Shared all, boolean allDisability, InflationIndex inflation) {
        var returns = work.returns(year, inflation);
        var zeroCaps = TaxpayerIncome.LineCaps.builder()
                .disability(Money.ZERO)
                .dependantDisability(Money.ZERO)
                .medicalExpenses(Money.ZERO)
                .build();
        var base = deceased.toBuilder()
                .claims(deceased.claims().withDonations(Money.ZERO))
                .separateReturns(deceased.separateReturns().toBuilder()
                        .federalLineCaps(zeroCaps)
                        .provincialLineCaps(zeroCaps)
                        .build())
                .build();
        var fed = leastInOrder(
                all.federalOwnDisability(),
                all.federalDependantDisability(),
                all.federalMedical(),
                allDisability,
                (own, dep, med) -> returns.of(base.withSeparateReturns(base.separateReturns()
                                .withFederalLineCaps(TaxpayerIncome.LineCaps.builder()
                                        .disability(own)
                                        .dependantDisability(dep)
                                        .medicalExpenses(med)
                                        .build())))
                        .netFederalTax());
        var withFed = base.withSeparateReturns(base.separateReturns()
                .withFederalLineCaps(TaxpayerIncome.LineCaps.builder()
                        .disability(fed.own())
                        .dependantDisability(fed.dependant())
                        .medicalExpenses(fed.medical())
                        .build()));
        var prov = leastInOrder(
                all.provincialOwnDisability(),
                all.provincialDependantDisability(),
                all.provincialMedical(),
                allDisability,
                (own, dep, med) -> returns.of(withFed.withSeparateReturns(withFed.separateReturns()
                                .withProvincialLineCaps(TaxpayerIncome.LineCaps.builder()
                                        .disability(own)
                                        .dependantDisability(dep)
                                        .medicalExpenses(med)
                                        .build())))
                        .provincial()
                        .total());
        return Shared.builder()
                .federalOwnDisability(fed.own())
                .federalDependantDisability(fed.dependant())
                .provincialOwnDisability(prov.own())
                .provincialDependantDisability(prov.dependant())
                .federalMedical(fed.medical())
                .provincialMedical(prov.medical())
                .build();
    }

    @Builder
    private record SharedPortions(Money own, Money dependant, Money medical) {}

    @FunctionalInterface
    private interface SharedTax {
        Money apply(Money own, Money dependant, Money medical);
    }

    /**
     * Claims own disability, then dependant disability, then medical expenses in order, stopping as soon as the final
     * return's tax reaches what claiming all three would give (or holding both disability amounts in full when
     * {@code allDisability} is set).
     */
    private static SharedPortions leastInOrder(
            Money allOwn, Money allDep, Money allMed, boolean allDisability, SharedTax tax) {
        if (allDisability || (!allOwn.isPositive() && !allDep.isPositive())) {
            Money med = leastClaimed(allMed, x -> tax.apply(allOwn, allDep, x));
            return SharedPortions.builder()
                    .own(allOwn)
                    .dependant(allDep)
                    .medical(med)
                    .build();
        }
        Money target = tax.apply(allOwn, allDep, allMed);
        Money own;
        if (allOwn.isPositive() && tax.apply(allOwn, Money.ZERO, Money.ZERO).isGreaterThan(target)) {
            own = allOwn;
        } else if (allOwn.isPositive()) {
            return SharedPortions.builder()
                    .own(leastClaimed(allOwn, x -> tax.apply(x, Money.ZERO, Money.ZERO)))
                    .dependant(Money.ZERO)
                    .medical(Money.ZERO)
                    .build();
        } else {
            own = Money.ZERO;
        }
        Money dep;
        if (allDep.isPositive() && tax.apply(own, allDep, Money.ZERO).isGreaterThan(target)) {
            dep = allDep;
        } else if (allDep.isPositive()) {
            return SharedPortions.builder()
                    .own(own)
                    .dependant(leastClaimed(allDep, x -> tax.apply(own, x, Money.ZERO)))
                    .medical(Money.ZERO)
                    .build();
        } else {
            dep = Money.ZERO;
        }
        Money med = leastClaimed(allMed, x -> tax.apply(own, dep, x));
        return SharedPortions.builder().own(own).dependant(dep).medical(med).build();
    }

    private static final int LEAST_CLAIMED_LIMIT = 64;

    /** The least amount, to the cent, whose tax is no more than all of {@code amount}'s (it never rises with it). */
    private static Money leastClaimed(Money amount, Function<Money, Money> tax) {
        if (!amount.isPositive()) {
            return Money.ZERO;
        }
        Money target = tax.apply(amount);
        return Threshold.least(Money.ZERO, amount, x -> !tax.apply(x).isGreaterThan(target), LEAST_CLAIMED_LIMIT)
                .value();
    }

    /**
     * s. 118.93: the gifts' credit "that could be deducted ... if no separate returns were filed", all the final
     * return's gifts on it with the rights or things in its income (holding the filed s. 20(12) deduction), less
     * what the final return deducted. The final return's own claims ({@code finalIncome}): no separate return filed,
     * none of its claims is made.
     */
    private Money donationCreditLeft(
            Year year,
            Money amount,
            TaxpayerIncome finalIncome,
            PersonalTax finalReturn,
            Money availableGifts,
            InflationIndex inflation) {
        var togetherBase = withFiledForeignTaxDeduction(finalIncome, finalReturn);
        var together = work.returns(year, inflation)
                .of(togetherBase.toBuilder()
                        .elections(togetherBase.elections().withGifts(Claim.LeftOut.LEFT_OUT))
                        // "Could be deducted": the most the gifts' rule claims, on the pure path too.
                        .rules(Objects.requireNonNullElse(finalIncome.rules(), ReturnRules.DEFAULT))
                        .claims(finalIncome.claims().withDonations(availableGifts))
                        .lines(finalIncome.lines().toBuilder()
                                .employmentIncome(
                                        finalIncome.lines().employmentIncome().plus(amount))
                                .build())
                        .build());
        Money oneReturn = Schedule9.lines(
                        federalTables.forYear(year, inflation),
                        availableGifts,
                        together.taxableIncome(),
                        together.netIncome(),
                        true)
                .credit();
        return oneReturn.minus(finalReturn.federalDonationCredit()).atLeastZero();
    }

    /** Gifts figures compared between one return and final + separate returns under s. 118.93. */
    @Builder(toBuilder = true)
    private record GiftsCompare(
            PersonalTax one, PersonalTax finalReturn, Money available, Money finalGifts, Money separateGifts) {

        GiftsCompare {
            requireNonNull(one);
            requireNonNull(finalReturn);
            requireNonNull(available);
            requireNonNull(finalGifts);
            requireNonNull(separateGifts);
        }
    }

    /**
     * What s. 118.93's one total leaves the other listed lines from the gifts (s. 118.1 is among "sections 118.01 to
     * 118.7"; the province's counterpart lists its s. 9(21)): the gifts' credit one return could deduct ({@code
     * available} up to {@code one}'s income, s. 118.1(1) "total gifts" (a)(ii)) less what the final return's gifts
     * ({@code finalGifts}) and the separate return's ({@code separateGifts}, at most) may deduct, the separate return's
     * tiers on the final return's amount taxable as {@link SeparateReturnLimits} works them. The total is of the
     * deductions, the credits, and a listed amount's credit is the amount at the lowest rate, so the room is that
     * credit at the lowest rate, rounded down (negative where the claims counted pass one return's credit, lowering
     * the total): claimed, it keeps the two returns within the total. Federal and the province's.
     */
    private GiftsRoom giftsRoom(Year year, InflationIndex inflation, ProvincialTax province, GiftsCompare gifts) {
        var credits = giftsCredits(year, inflation, province, gifts);
        return GiftsRoom.builder()
                .federal(atLowestRate(credits.federal(), federalTables.forYear(year, inflation)))
                .provincial(atLowestRate(credits.provincial(), province.tables(year, inflation)))
                .build();
    }

    /** {@link #giftsRoom} as credits, unrounded: T1's and the province's. */
    private GiftsCredits giftsCredits(Year year, InflationIndex inflation, ProvincialTax province, GiftsCompare gifts) {
        var federal = federalTables.forYear(year, inflation);
        Money oneGifts = gifts.available().min(gifts.one().netIncome().atLeastZero());
        Money finalTaxable = gifts.finalReturn().taxableIncome();
        return GiftsCredits.builder()
                .federal(SeparateReturnLimits.federalGiftsCredit(
                                federal, oneGifts, gifts.one().taxableIncome())
                        .minus(SeparateReturnLimits.federalGiftsCredit(federal, gifts.finalGifts(), finalTaxable))
                        .minus(SeparateReturnLimits.federalGiftsCredit(federal, gifts.separateGifts(), finalTaxable)))
                .provincial(province.separateReturnGiftsCredit(year, inflation, oneGifts)
                        .minus(province.separateReturnGiftsCredit(year, inflation, gifts.finalGifts()))
                        .minus(province.separateReturnGiftsCredit(year, inflation, gifts.separateGifts())))
                .build();
    }

    @Builder
    private record GiftsCredits(WorkingMoney federal, WorkingMoney provincial) {}

    /**
     * A credit as an amount at the lowest rate, rounded down to the cent once (Conventions, s. 118.93's one total): a
     * negative room lowers the total, never floored at nil.
     */
    private static Money atLowestRate(WorkingMoney credit, TaxTables tables) {
        return credit.dividedBy(tables.getCreditRate()).toMoney(Precision.CENTS, RoundingMode.FLOOR);
    }

    /** {@link #giftsRoom}: amounts at the lowest rate, T1's and the province's. */
    @Builder
    record GiftsRoom(Money federal, Money provincial) {
        static final GiftsRoom NONE =
                GiftsRoom.builder().federal(Money.ZERO).provincial(Money.ZERO).build();

        Money of(boolean federal) {
            return federal ? this.federal : provincial;
        }
    }
}
