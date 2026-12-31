package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.jagsits.financial.common.CarryBack;
import com.jagsits.financial.common.CarryBackWindow;
import com.jagsits.financial.common.Elected;
import com.jagsits.financial.common.Election;
import com.jagsits.financial.common.ElectionMade;
import com.jagsits.financial.common.LossesCarriedBack;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.NetCapitalLosses;
import com.jagsits.financial.common.OptimizingCalculator;
import com.jagsits.financial.common.OptimizingCalculator.Optimized;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.solver.Convergence;
import com.jagsits.financial.common.solver.Root;
import com.jagsits.financial.common.solver.Solver;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Predicate;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The calculator the endpoint, the MCP tools and shares at death use: every election the request leaves out chosen by
 * the electing engine ({@link ElectingPersonalTaxEngine}), each by its policy, written into the request ({@link
 * #optimized}), and that request filed by the pure calculator ({@link DefaultPersonalTaxCalculator}), each from its
 * field alone; each person's named in the response with the policy that chose it ({@code people[].elections[]},
 * docs/model/personal-tax.md, How it works).
 */
@RequiredArgsConstructor
final class ElectingPersonalTaxCalculator implements PersonalTaxCalculator {

    static final String SPLIT_PENSION_AMOUNT = "T1032 line 22";
    static final String FOREIGN_TAX_DEDUCTION = "ITA s. 20(12)";
    static final String RIGHTS_OR_THINGS = "ITA s. 70(2)";
    static final String SHARED_AMOUNTS = "ITA s. 118.93";
    static final String SPOUSE_AMOUNT = "T1 line 30300";
    static final String ELIGIBLE_DEPENDANT_AMOUNT = "T1 line 30400";
    static final String CAREGIVER_AMOUNT_FOR_CHILDREN = "T1 line 30500";
    static final String CAREGIVER_AMOUNT_FOR_ADULTS = "T1 line 30450";
    static final String DISABILITY_AMOUNT_TRANSFERRED = "T1 line 31800";
    static final String CLAIMED = "CLAIMED";
    static final String NOT_CLAIMED = "NOT_CLAIMED";
    static final String NET_CAPITAL_LOSSES = "T1 line 25300";
    static final String NET_CAPITAL_LOSS_FOR_YEAR = "T1 line 25300, the year's own net capital loss";
    static final String NON_CAPITAL_LOSSES = "T1 line 25200";
    static final String MINIMUM_TAX_CARRYOVER = "T1 line 40427";
    static final String FOREIGN_TAX_CREDIT = "T1 line 40500";
    static final String GIFTS = "Schedule 9 line 34000";
    static final String GIFTS_CARRIED_BACK = "Schedule 9 line 34000, the year before";
    static final List<String> NON_CAPITAL_CARRY_BACKS = List.of("T1A line 66270", "T1A line 66260", "T1A line 66250");
    static final List<String> NET_CAPITAL_CARRY_BACKS = List.of("T1A line 66380", "T1A line 66370", "T1A line 66360");

    /** T1032 line 22: each of a couple's split-pension amount, given where either gives theirs. */
    static final HouseholdElection PENSION_SPLIT = election(
            SPLIT_PENSION_AMOUNT,
            r -> !r.twoOfACouple()
                    || r.getPeople().stream().anyMatch(p -> p.findT1032().isPresent()),
            policy -> ElectingPersonalTaxEngine.policyName(policy.getPensionSplit()));

    /** s. 70(2): each legal representative's election of a separate return of the rights or things owed at death. */
    static final HouseholdElection RIGHTS_OR_THINGS_RETURN = election(
            RIGHTS_OR_THINGS,
            r -> r.getPeople().stream()
                    .allMatch(p -> !p.getEmploymentIncomeOwedAtDeath().isPositive()
                            || p.findRightsOrThingsReturn().isPresent()),
            policy -> policy.getRightsOrThingsReturn().name());

    /** s. 118.93: what each final return claims of what it shares with the separate return elected. */
    static final HouseholdElection FINAL_RETURN_CLAIMS = election(
            SHARED_AMOUNTS,
            r -> r.getPeople().stream()
                    .allMatch(p -> !separateReturn(p)
                            || p.findFinalReturnClaims().isPresent()
                            || p.findRightsOrThingsReturn()
                                    .flatMap(PersonalTaxRequest.RightsOrThingsReturn::findClaims)
                                    .isPresent()),
            policy -> policy.getFinalReturnClaims().name());

    /** s. 20(12): each return's deduction of the foreign non-business-income tax it paid. */
    static final HouseholdElection FOREIGN_TAX_DEDUCTIONS = election(
            FOREIGN_TAX_DEDUCTION,
            r -> r.getPeople().stream()
                    .allMatch(p -> !p.getTotalForeignNonBusinessTaxPaid().isPositive()
                            || p.findForeignNonBusinessIncomeTaxDeducted().isPresent()),
            policy -> policy.getForeignTaxDeduction().name());

    /**
     * Form T1A: each person's losses carried back to the preceding years they filed in, both kinds given where the
     * request has preceding years.
     */
    static final HouseholdElection CARRY_BACK = election(
            "T1A lines 66250 to 66270 and 66360 to 66380",
            r -> carryingBack(r).isEmpty(),
            policy -> policy.getLossCarryBack().name());

    /** The household's elections the request holds: what the pure calculator takes given. */
    static final List<HouseholdElection> ELECTIONS =
            List.of(FOREIGN_TAX_DEDUCTIONS, FINAL_RETURN_CLAIMS, PENSION_SPLIT, RIGHTS_OR_THINGS_RETURN, CARRY_BACK);

    private final DefaultPersonalTaxCalculator pure;

    /** The electing engine, which chooses the household's elections as each pass is filed. */
    private final PersonalTaxEngine electing;

    private final PersonalTaxRules rules;

    /** {@link #optimized}'s response. */
    @Override
    public PersonalTaxResponse calculate(PersonalTaxRequest request) {
        return optimized(request).result();
    }

    /**
     * The elections the request leaves out chosen, written into it, and the complete request filed on the pure path,
     * so the response is what the request returned files (OptimizedRoundTripTest).
     */
    @Override
    public Optimized<PersonalTaxRequest, PersonalTaxResponse> optimized(PersonalTaxRequest request) {
        return optimized(request, Map.of());
    }

    @Override
    public Optimized<PersonalTaxRequest, PersonalTaxResponse> optimized(
            PersonalTaxRequest request, Map<PersonId, Money> estateGiftsClaimedByEstate) {
        var kept = validatedEstateClaims(request, estateGiftsClaimedByEstate);
        return RefusedRequest.asInvalidRequest(() -> chosenAndFiled(request, kept));
    }

    @Override
    public Money pensionSplitMargin(Province giver, Province receiver) {
        return PensionSplitSearch.margin(pure.lineNoiseWithClaims(giver).plus(pure.lineNoiseWithClaims(receiver)))
                .toMoney(Precision.CENTS, RoundingMode.CEILING);
    }

    @Override
    public ProvincialSolverBounds solverBounds(Province province) {
        return pure.solverBounds(province);
    }

    @Override
    public OptimizedAndGiven optimizedAndGiven(PersonalTaxRequest request) {
        return optimizedAndGiven(request, Map.of());
    }

    @Override
    public OptimizedAndGiven optimizedAndGiven(
            PersonalTaxRequest request, Map<PersonId, Money> estateGiftsClaimedByEstate) {
        var kept = validatedEstateClaims(request, estateGiftsClaimedByEstate);
        return RefusedRequest.asInvalidRequest(() -> chosenAndGiven(request, kept, false));
    }

    @Override
    public OptimizedAndGiven optimizedAndGivenForTrial(
            PersonalTaxRequest request, Map<PersonId, Money> estateGiftsClaimedByEstate) {
        var kept = validatedEstateClaims(request, estateGiftsClaimedByEstate);
        return RefusedRequest.asInvalidRequest(() -> chosenAndGiven(request, kept, true));
    }

    private static Map<PersonId, Money> validatedEstateClaims(
            PersonalTaxRequest request, Map<PersonId, Money> estateGiftsClaimedByEstate) {
        var copied = Map.copyOf(requireNonNull(estateGiftsClaimedByEstate));
        if (copied.isEmpty()) {
            return copied;
        }
        Set<PersonId> dying = new HashSet<>();
        for (var p : request.getPeople()) {
            if (p.findDateOfDeath().isPresent() && !PrecedingYears.diedBefore(request, p.getId())) {
                dying.add(p.getId());
            }
        }
        copied.forEach((id, amount) -> {
            if (!dying.contains(id)) {
                throw new IllegalArgumentException(
                        "estateGiftsClaimedByEstate names " + id + ", who is not dying in " + request.getYear());
            }
            if (amount.isNegative()) {
                throw new IllegalArgumentException("estateGiftsClaimedByEstate for " + id + " must not be negative");
            }
        });
        return copied;
    }

    /** {@link #optimized}, its refusals typed: how a loss year's session files a preceding year. */
    private Optimized<PersonalTaxRequest, PersonalTaxResponse> chosenAndFiled(
            PersonalTaxRequest request, Map<PersonId, Money> estateGiftsClaimedByEstate) {
        var session = session(request);
        var written = written(request, session, estateGiftsClaimedByEstate, true);
        var filed = written.request().request().equals(request) || sameFiledAsPure(request, written)
                ? written.calculated()
                : pure.calculated(written.request(), session);
        return optimizedOf(request, written, filed);
    }

    /**
     * {@link #optimizedAndGiven}, its refusals typed; for a {@code trial} ({@link #optimizedAndGivenForTrial}),
     * marginal rates are omitted (no trial reads them) and the choosing run's own filing is reused directly where it
     * already has the pure path's exact returns ({@link #sameFiledAsPure}): a proof's trials are a household's returns
     * filed hundreds of thousands of times.
     */
    private OptimizedAndGiven chosenAndGiven(
            PersonalTaxRequest request, Map<PersonId, Money> estateGiftsClaimedByEstate, boolean trial) {
        var session = session(request);
        var written = written(request, session, estateGiftsClaimedByEstate, !trial);
        // Nothing chosen, the choosing run filed every election from its field: it is the pure path's filing.
        boolean asChosen =
                written.request().request().equals(request) || (trial && sameFiledAsPure(request, written, true));
        var filed = asChosen
                ? written.calculated()
                : trial
                        ? pure.calculatedWithoutMarginalRates(written.request(), session)
                        : pure.calculated(written.request(), session);
        var both = OptimizedAndGiven.builder()
                .optimized(optimizedOf(request, written, filed))
                .given(filed.response())
                .build();
        return both;
    }

    private Optimized<PersonalTaxRequest, PersonalTaxResponse> optimizedOf(
            PersonalTaxRequest request, Written written, DefaultPersonalTaxCalculator.Calculated filed) {
        var elections = new ArrayList<OptimizingCalculator.Chosen<PersonalTaxRequest>>();
        for (var election : ELECTIONS) {
            elections.add(OptimizingCalculator.Chosen.<PersonalTaxRequest>builder()
                    .election(election)
                    .policy(election.given(request) ? null : election.policyName(request.getPolicy()))
                    .build());
        }
        return Optimized.<PersonalTaxRequest, PersonalTaxResponse>builder()
                .request(Elected.of(listedFilledIn(written.request().request(), filed.response()), ELECTIONS))
                .result(reported(request, written, filed))
                .elections(elections)
                .build();
    }

    /**
     * Whether {@code written.calculated()} already has the exact returns the pure path files on {@code
     * written.request()} (every figure other than each return's marginal rate, which {@link #reported} takes from the
     * choosing run anyway): no preceding years, no child care, no separate return of rights or things, no provincial
     * spouse-or-dependant choice kept on the choosing response, and every search settled cleanly.
     */
    private static boolean sameFiledAsPure(PersonalTaxRequest request, Written written) {
        return sameFiledAsPure(request, written, false);
    }

    private static boolean sameFiledAsPure(PersonalTaxRequest request, Written written, boolean allowSettledSearches) {
        if (!written.warnings().isEmpty()
                || !request.getPrecedingYears().isEmpty()
                || DefaultPersonalTaxCalculator.childCare(request) != null) {
            return false;
        }
        for (var p : request.getPeople()) {
            if (p.getEmploymentIncomeOwedAtDeath().isPositive()) {
                return false;
            }
        }
        for (var person : written.calculated().response().people().values()) {
            var tax = person.tax();
            if (tax.provincial().spouseOrDependantChosen() != null) {
                return false;
            }
            if (allowSettledSearches) {
                if (!tax.pensionSplitSearch().settled()
                        || !tax.foreignTaxSearch().settled()
                        || !tax.workersBenefitAddBackSearch().settled()) {
                    return false;
                }
            } else if (!tax.pensionSplitSearch().equals(Convergence.NONE)
                    || !tax.foreignTaxSearch().equals(Convergence.NONE)
                    || !tax.workersBenefitAddBackSearch().equals(Convergence.NONE)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Each election the request gives filed as given, on the pure path: one the request's elections leave out is
     * refused ({@link ElectionNotGiven}), filing finding it as {@link Elected} can't.
     */
    @Override
    public PersonalTaxResponse calculate(Elected<PersonalTaxRequest> request) {
        return RefusedRequest.asInvalidRequest(
                () -> pure.calculated(request, session(request.request())).response());
    }

    /**
     * One of the household's elections the request holds, and the policy that chooses it where the request leaves it
     * out.
     *
     * @param isGiven whether the request gives it ({@link #given})
     * @param policy the name of the policy, of those the request names, that chooses it
     */
    @Builder
    record HouseholdElection(
            String formLine, Predicate<PersonalTaxRequest> isGiven, Function<PersonalTaxPolicy, String> policy)
            implements Election<PersonalTaxRequest> {

        HouseholdElection {
            requireNonNull(formLine);
            requireNonNull(isGiven);
            requireNonNull(policy);
        }

        @Override
        public boolean given(PersonalTaxRequest request) {
            return isGiven.test(request);
        }

        String policyName(PersonalTaxPolicy policies) {
            return policy.apply(policies);
        }
    }

    /** Bounded cache of preceding-year filings (pure function of the preceding-year request). */
    private static final int PRECEDING_CACHE_SIZE = 256;

    private final Cache<PersonalTaxRequest, PersonalTaxResponse> precedingCache =
            Caffeine.newBuilder().maximumSize(PRECEDING_CACHE_SIZE).build();

    /** The preceding years' filings, shared by every pass of this request; none without preceding years. */
    private PrecedingYears.@Nullable Session session(PersonalTaxRequest request) {
        return request.getPrecedingYears().isEmpty()
                ? null
                : new PrecedingYears.Session(request, this::precedingYearFiled, rules);
    }

    private PersonalTaxResponse precedingYearFiled(PersonalTaxRequest year) {
        var cached = precedingCache.getIfPresent(year);
        if (cached != null) {
            return cached;
        }
        var result = chosenAndFiled(year, Map.of()).result();
        precedingCache.put(year, result);
        return result;
    }

    /**
     * The request with every election it leaves out written in as the electing engine chose them, and the calculation
     * they were read from.
     *
     * @param preceding the preceding years' filings the calculation read; none without preceding years
     * @param warnings how choosing them ended, where it stopped short
     */
    @Builder
    record Written(
            Elected<PersonalTaxRequest> request,
            DefaultPersonalTaxCalculator.Calculated calculated,
            PrecedingYears.@Nullable Session preceding,
            List<Warning> warnings) {

        Written {
            warnings = List.copyOf(warnings);
        }
    }

    Written written(PersonalTaxRequest given) {
        return RefusedRequest.asInvalidRequest(() -> written(given, session(given), Map.of(), true));
    }

    /**
     * Child care's first pass (s. 63(2): the supporting person's incomes as filed, without the deduction) chooses its
     * own elections where the year's leave them out; filed again with those the year then chose, at most twice, the
     * year's elections settle, or else those last chosen are written, the pure path filing both passes with them, and
     * the response warns ({@link Solver#CHILD_CARE}).
     */
    private static final int CHILD_CARE_ROUNDS = 2;

    /**
     * Trial filings before {@link #lostGiftsClaimed} when no preceding year is present: shared across {@code
     * estateGiftsClaimedByEstate} probes for the same final-return request.
     */
    private final Cache<PersonalTaxRequest, PreLostGifts> preLostGiftsCache =
            Caffeine.newBuilder().maximumSize(512).build();

    @Builder
    private record PreLostGifts(
            PersonalTaxRequest request,
            PersonalTaxRequest written,
            DefaultPersonalTaxCalculator.Calculated calculated,
            List<Warning> warnings) {

        PreLostGifts {
            warnings = List.copyOf(warnings);
        }
    }

    private Written written(
            PersonalTaxRequest given,
            PrecedingYears.@Nullable Session session,
            Map<PersonId, Money> estateGiftsClaimedByEstate,
            boolean computeMarginalRates) {
        PersonalTaxRequest request;
        DefaultPersonalTaxCalculator.Calculated calculated;
        PersonalTaxRequest written;
        List<Warning> warnings;
        if (!computeMarginalRates) {
            var base = preLostGiftsCache.get(given, g -> computePreLostGifts(g, session));
            request = base.request();
            calculated = base.calculated();
            written = base.written();
            warnings = new ArrayList<>(base.warnings());
        } else {
            var base = computePreLostGifts(given, session);
            request = base.request();
            calculated = base.calculated();
            written = base.written();
            warnings = new ArrayList<>(base.warnings());
        }
        var giftsBack = giftsCarriedBack(request, written, calculated, session, estateGiftsClaimedByEstate);
        if (giftsBack != null) {
            if (giftsBack.refile()) {
                // The year of death filed again with what the year before leaves it, its claims of gifts held and its
                // minimum tax carryover chosen again (s. 120.2(1)): its tax can only fall.
                calculated = pure.chosenWithoutMarginalRates(giftsBack.request(), electing, null, session);
                written = writtenIn(giftsBack.request(), calculated);
            } else {
                written = giftsBack.request();
            }
        }
        var lost = lostGiftsClaimed(
                request, written, calculated, session, estateGiftsClaimedByEstate, !computeMarginalRates);
        if (lost != null) {
            warnings.addAll(lost.warnings());
            calculated = lost.calculated();
            written = lost.request();
        }
        return Written.builder()
                .request(Elected.of(written, ELECTIONS))
                .calculated(computeMarginalRates ? pure.withMarginalRates(calculated, electing) : calculated)
                .preceding(session)
                .warnings(warnings)
                .build();
    }

    private PreLostGifts computePreLostGifts(PersonalTaxRequest given, PrecedingYears.@Nullable Session session) {
        var request = carriedBack(given, session);
        var calculated = pure.chosenWithoutMarginalRates(request, electing, null, session);
        var written = writtenIn(request, calculated);
        var warnings = new ArrayList<Warning>();
        var childCare = DefaultPersonalTaxCalculator.childCare(request);
        if (childCare != null
                && childCare.supportingPersons()
                && request.getPeople().size() == 2) {
            boolean settled = false;
            Money taxChange = Money.ZERO;
            for (int round = 0; round < CHILD_CARE_ROUNDS && !settled; round++) {
                var again = pure.chosenWithoutMarginalRates(request, electing, written, session);
                var rewritten = writtenIn(request, again);
                settled = PersonalTaxElections.of(rewritten).equals(PersonalTaxElections.of(written));
                taxChange = PrecedingYears.payable(again.response())
                        .minus(PrecedingYears.payable(calculated.response()))
                        .abs();
                calculated = again;
                written = rewritten;
            }
            if (!settled) {
                warnings.add(childCareNotSettled(request, taxChange));
            }
        }
        return PreLostGifts.builder()
                .request(request)
                .written(written)
                .calculated(calculated)
                .warnings(List.copyOf(warnings))
                .build();
    }

    private static Warning childCareNotSettled(PersonalTaxRequest request, Money taxChange) {
        return Solver.CHILD_CARE.notSettled(
                request.getYear(),
                request.getPeople().stream()
                        .map(PersonalTaxRequest.Taxpayer::getId)
                        .toList(),
                Convergence.builder()
                        .measure(Convergence.Measure.NO_CHANGE)
                        .steps(CHILD_CARE_ROUNDS)
                        .limit(CHILD_CARE_ROUNDS)
                        .missed(taxChange)
                        .build());
    }

    /** {@code request} with every election it leaves out as {@code calculated} filed it. */
    private PersonalTaxRequest writtenIn(
            PersonalTaxRequest request, DefaultPersonalTaxCalculator.Calculated calculated) {
        var chosen = calculated.year();
        boolean split = !PENSION_SPLIT.given(request);
        var people = new ArrayList<PersonalTaxRequest.Taxpayer>();
        var dependants = new ArrayList<DependantClaims>();
        request.getDependants()
                .forEach(d -> dependants.add(new DependantClaims(d.findClaims().orElse(null))));
        for (var p : request.getPeople()) {
            var income = getRequired(chosen.incomes(), p.getId());
            var tax = getRequired(calculated.response().people(), p.getId()).tax();
            var set = p.toBuilder();
            if (split) {
                set.t1032(PersonalTaxRequest.PensionSplitElection.builder()
                        .splitPensionAmount(income.findSplitPensionAmount().orElse(Money.ZERO))
                        .build());
            }
            boolean owed = p.getEmploymentIncomeOwedAtDeath().isPositive();
            // s. 118.93: the split chosen, where the request gives neither return's claims, every listed line of both
            // as
            // the returns filed it; beside claims given, the lines they leave out are the request's own convention's.
            boolean chosenSplit = owed
                    && Boolean.TRUE.equals(income.separateReturns().elected())
                    && p.findFinalReturnClaims().isEmpty()
                    && p.findRightsOrThingsReturn()
                            .flatMap(PersonalTaxRequest.RightsOrThingsReturn::findClaims)
                            .isEmpty();
            // Beside claims given, the final return's gifts claim left out counts in s. 118.93's total at the most the
            // final return can claim (Conventions, s. 118.93's one total); written in as it claimed them, it would
            // count at that, leaving its lines left out other room: so they are written as the convention filled them.
            boolean giftsWrittenBesideClaims = owed
                    && Boolean.TRUE.equals(income.separateReturns().elected())
                    && !chosenSplit
                    && p.findGiftsClaimed().isEmpty()
                    && (chosen.donations().isPositive()
                            || getRequired(calculated.claimed(), p.getId())
                                    .claims()
                                    .donations()
                                    .isPositive());
            if (chosenSplit || giftsWrittenBesideClaims) {
                set.finalReturnClaims(withSection110(
                        ListedLine.asFiled(tax.federalCredits(), tax.provincial()),
                        tax,
                        false,
                        p.findFinalReturnClaims().orElse(null)));
            }
            if (owed) {
                var separate = p.findRightsOrThingsReturn()
                        .orElseGet(() -> PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .elected(requireNonNull(income.separateReturns().elected()))
                                .build());
                if (chosenSplit) {
                    separate = separate.toBuilder()
                            .claims(withSection110(
                                    ListedLine.asFiled(
                                            tax.findRightsOrThingsCredits().orElseThrow(),
                                            requireNonNull(tax.rightsOrThingsProvincial())),
                                    tax,
                                    true,
                                    // A chosen split is the calculator's only where neither return's claims are given.
                                    null))
                            .build();
                }
                // Any gifts the year has for the deceased, as the pure engine asks the separate return's claim of them
                // (FilingYear.givesSeparateReturnGifts): the household's, their own, a claim given; and those of the
                // year as given, which the pure path files before the gifts carried back leave it.
                boolean gifts = pure.hasGiftsAsGiven(request, p)
                        || chosen.donations()
                                .plus(income.credits().ownGifts())
                                .plus(income.findGiftsClaimed().orElse(Money.ZERO))
                                .isPositive()
                        || getRequired(calculated.claimed(), p.getId())
                                .claims()
                                .donations()
                                .isPositive();
                set.rightsOrThingsReturn(separateReturnClaims(
                        separate, p.getId(), tax, calculatedDependants(calculated), dependants, gifts));
            }
            if (p.getTotalForeignNonBusinessTaxPaid().isPositive()
                    && p.findForeignNonBusinessIncomeTaxDeducted().isEmpty()) {
                set.foreignNonBusinessIncomeTaxDeducted(
                        tax.findForeignNonBusinessIncomeTaxDeducted().orElse(Money.ZERO));
            }
            returnRulesWritten(p, tax, getRequired(calculated.claimed(), p.getId()), chosen.donations(), set);
            provincialChoiceWritten(p, tax.provincial(), calculatedDependants(calculated), dependants, set);
            people.add(set.build());
        }
        claimantsWritten(request, calculated, dependants, people);
        var dependantsSet = new ArrayList<PersonalTaxRequest.Dependant>();
        for (int i = 0; i < request.getDependants().size(); i++) {
            var d = request.getDependants().get(i);
            var claims = dependants.get(i).claims();
            dependantsSet.add(d.findClaims().filter(claims::equals).isPresent() ? d : d.withClaims(claims));
        }
        return request.withPeople(people).withDependants(dependantsSet);
    }

    /**
     * A dependant's claims as chosen: those given kept, the federal claimants written where the request leaves the
     * claims out (each nobody until written), a province's and a separate return's where their return leaves its own
     * claim out.
     */
    private static final class DependantClaims {
        private final PersonalTaxRequest.Dependant.Claims.ClaimsBuilder claims;
        private final boolean federalGiven;

        DependantClaims(PersonalTaxRequest.Dependant.@Nullable Claims given) {
            claims = given == null ? PersonalTaxRequest.Dependant.Claims.builder() : given.toBuilder();
            federalGiven = given != null;
        }

        PersonalTaxRequest.Dependant.Claims claims() {
            return claims.build();
        }
    }

    /**
     * Each return's own elections it leaves out, as filed (the losses of other years and the minimum tax carryover,
     * the foreign tax credit, the gifts: every return's where the household has gifts left to claim, so none goes to a
     * return by default).
     */
    private static void returnRulesWritten(
            PersonalTaxRequest.Taxpayer p,
            PersonalTax tax,
            TaxpayerIncome claimed,
            Money householdGifts,
            PersonalTaxRequest.Taxpayer.TaxpayerBuilder set) {
        if (!NetCapitalLosses.of(p.getNetCapitalLosses()).isNone()
                && p.findNetCapitalLossesClaimed().isEmpty()) {
            set.netCapitalLossesClaimed(tax.netCapitalLossesClaimed());
        }
        if (Money.sum(claimed.taxableDeductions().nonCapitalLosses().values()).isPositive()
                && p.findNonCapitalLossesClaimed().isEmpty()) {
            set.nonCapitalLossesClaimed(tax.findNonCapitalLossDeduction().orElse(Money.ZERO));
        }
        if (!p.getMinimumTaxCarriedForward().isEmpty()
                && p.findMinimumTaxCarryoverClaimed().isEmpty()) {
            set.minimumTaxCarryoverClaimed(tax.findMinimumTaxCarryoverApplied().orElse(Money.ZERO));
        }
        if (p.paysForeignNonBusinessTax() && p.findForeignTaxCreditClaimed().isEmpty()) {
            set.foreignTaxCreditClaimed(tax.federalForeignTaxCredit());
        }
        if (p.findGiftsClaimed().isEmpty()
                && (householdGifts.isPositive() || claimed.claims().donations().isPositive())) {
            set.giftsClaimed(tax.findAllowableDonations().orElse(Money.ZERO));
        }
    }

    /**
     * The province's own choice between its like credits, where the return had one: its spouse amount claimed or not,
     * and the dependant its amount for an eligible dependant is for.
     */
    private static void provincialChoiceWritten(
            PersonalTaxRequest.Taxpayer p,
            PersonalTax.Provincial provincial,
            List<ClaimedDependant> yearDependants,
            List<DependantClaims> dependants,
            PersonalTaxRequest.Taxpayer.TaxpayerBuilder set) {
        var claims = provincial.spouseOrDependantChosen();
        if (claims == null || p.findClaimsProvincialSpouseAmount().isPresent()) {
            return;
        }
        set.claimsProvincialSpouseAmount(claims.spouseIncome() != null);
        var eligible = claims.eligibleDependant();
        int i = eligible == null ? -1 : indexOf(yearDependants, eligible);
        if (i >= 0) {
            dependants.get(i).claims.provincialEligibleDependantClaimantId(p.getId());
        }
    }

    /** The separate return of rights or things' own claims it leaves out, as filed (s. 70(2)(c)). */
    private static PersonalTaxRequest.RightsOrThingsReturn separateReturnClaims(
            PersonalTaxRequest.RightsOrThingsReturn separate,
            PersonId id,
            PersonalTax tax,
            List<ClaimedDependant> yearDependants,
            List<DependantClaims> dependants,
            boolean gifts) {
        if (!separate.isElected()) {
            return separate;
        }
        var set = separate.toBuilder();
        var given = separate.findClaims();
        if (gifts
                && given.flatMap(PersonalTaxRequest.SeparateReturnClaims::findGiftsClaimed)
                        .isEmpty()) {
            // Schedule 9 line 34000 of the separate return, as it claimed them.
            set.claims(given
                    .orElseGet(() ->
                            PersonalTaxRequest.SeparateReturnClaims.builder().build())
                    .toBuilder()
                    .giftsClaimed(tax.findRightsOrThingsDonations().orElse(Money.ZERO))
                    .build());
        }
        var claims = tax.rightsOrThingsClaims();
        if (claims != null && separate.findClaimsSpouseAmount().isEmpty()) {
            set.claimsSpouseAmount(claims.spouseIncome() != null);
            var eligible = claims.eligibleDependant();
            int i = eligible == null ? -1 : indexOf(yearDependants, eligible);
            if (i >= 0) {
                dependants.get(i).claims.rightsOrThingsEligibleDependantClaimantId(id);
            }
        }
        var provincial = tax.rightsOrThingsProvincial();
        var choice = provincial == null ? null : provincial.spouseOrDependantChosen();
        if (choice != null && separate.findClaimsProvincialSpouseAmount().isEmpty()) {
            set.claimsProvincialSpouseAmount(choice.spouseIncome() != null);
            var eligible = choice.eligibleDependant();
            int i = eligible == null ? -1 : indexOf(yearDependants, eligible);
            if (i >= 0) {
                dependants.get(i).claims.rightsOrThingsProvincialEligibleDependantClaimantId(id);
            }
        }
        return set.build();
    }

    /**
     * Who of the household claims what its filing chose: the spouse amount, claimed or not, on each return of two
     * leaving it out; each dependant's amounts whose claims the request leaves out, by who claims them, nobody where
     * none does or the claim is barred.
     */
    private void claimantsWritten(
            PersonalTaxRequest request,
            DefaultPersonalTaxCalculator.Calculated calculated,
            List<DependantClaims> dependants,
            List<PersonalTaxRequest.Taxpayer> people) {
        var claimants = calculated.claimants();
        if (claimants == null) {
            return;
        }
        if (people.size() == 2) {
            for (int i = 0; i < people.size(); i++) {
                var p = people.get(i);
                if (request.spouseInTheYear(p.getId())
                        && p.findClaimsSpouseAmount().isEmpty()) {
                    people.set(
                            i, p.withClaimsSpouseAmount(claimants.spouseClaim().contains(p.getId())));
                }
            }
        }
        var year = calculatedDependants(calculated);
        claimants.eligibleClaim().forEach((id, i) -> {
            if (i >= 0 && i < dependants.size() && !dependants.get(i).federalGiven) {
                dependants.get(i).claims.eligibleDependantClaimantId(id);
            }
        });
        claimants.caregiverClaimedBy().forEach((id, claimed) -> {
            var filed = calculated.claimed().get(id);
            var byIndex = filedByIndex(
                    year,
                    claimants,
                    id,
                    filed == null ? List.of() : filed.claims().dependants());
            for (var d : claimed) {
                int i = indexOf(year, d);
                if (i >= 0
                        && !dependants.get(i).federalGiven
                        && !barred(byIndex, i, d, ClaimedDependant::caregiverBarred)) {
                    dependants.get(i).claims.caregiverClaimantId(id);
                }
            }
        });
        claimants.disabilityClaimedBy().forEach((id, claimed) -> {
            var filed = calculated.claimed().get(id);
            var byIndex = filedByIndex(
                    year,
                    claimants,
                    id,
                    filed == null ? List.of() : filed.claims().dependants());
            for (var d : claimed) {
                int i = indexOf(year, d);
                if (i >= 0
                        && !dependants.get(i).federalGiven
                        && !barred(byIndex, i, d, ClaimedDependant::disabilityBarred)) {
                    dependants.get(i).claims.disabilityClaimantId(id);
                }
            }
        });
    }

    /**
     * Each dependant claimed by {@code id} (caregiver or disability), keyed by its index in {@code yearDependants}:
     * {@code HouseholdClaims.claimable} writes {@code asFiled} in {@code yearDependants}'s order, one entry per
     * dependant in {@code caregiverClaimedBy} or {@code disabilityClaimedBy}, so matching by index distinguishes
     * identical-fact unnamed dependants (e.g. twins).
     */
    private static Map<Integer, ClaimedDependant> filedByIndex(
            List<ClaimedDependant> yearDependants,
            HouseholdClaims.Claimants claimants,
            PersonId id,
            List<ClaimedDependant> asFiled) {
        if (asFiled.isEmpty()) {
            return Map.of();
        }
        var indices = new TreeSet<Integer>();
        for (var d : claimants.caregiverClaimedBy().getOrDefault(id, List.of())) {
            int i = indexOf(yearDependants, d);
            if (i >= 0) {
                indices.add(i);
            }
        }
        for (var d : claimants.disabilityClaimedBy().getOrDefault(id, List.of())) {
            int i = indexOf(yearDependants, d);
            if (i >= 0) {
                indices.add(i);
            }
        }
        var byIndex = new HashMap<Integer, ClaimedDependant>();
        int pos = 0;
        for (int i : indices) {
            if (pos < asFiled.size()) {
                byIndex.put(i, asFiled.get(pos++));
            }
        }
        return byIndex;
    }

    /** Whether the claimant's return, as filed, was barred from the amount for the dependant at {@code index}. */
    private static boolean barred(
            Map<Integer, ClaimedDependant> byIndex, int index, ClaimedDependant d, Predicate<ClaimedDependant> bar) {
        var asFiled = byIndex.get(index);
        return bar.test(asFiled == null ? d : asFiled);
    }

    /**
     * The people who filed in a preceding year, and didn't die in one, whose T1A leaves a kind's lines out: the losses
     * of that kind are chosen for them.
     */
    private static List<PersonId> carryingBack(PersonalTaxRequest request) {
        var ids = new ArrayList<PersonId>();
        for (var p : request.getPeople()) {
            var carryback = p.findLossCarryback().orElse(T1ALossCarryback.NONE);
            if (!(carryback.isNetCapitalGiven() && carryback.isNonCapitalGiven())
                    && PrecedingYears.filedAny(request, p.getId())
                    && !PrecedingYears.diedBefore(request, p.getId())) {
                ids.add(p.getId());
            }
        }
        return ids;
    }

    /**
     * The request with each kind of loss its people leave out of their T1A carried back as {@link
     * PersonalTaxPolicy.LossCarryBack#MOST_TAX_A_DOLLAR_FIRST} chooses: person by person in the request's order, the
     * net capital loss before the non-capital, each time to the preceding year returning the household the most tax a
     * dollar of the loss it deducts there, with what the request gives and what is chosen before it carried back.
     */
    private PersonalTaxRequest carriedBack(PersonalTaxRequest request, PrecedingYears.@Nullable Session session) {
        var ids = session == null ? List.<PersonId>of() : carryingBack(request);
        // The year's own net capital loss in full, from income alone, its claim read as nil.
        var leavingOut = leavingYearsLossOut(request);
        var yearsLosses = leavingOut.isEmpty()
                ? Map.<PersonId, DefaultPersonalTaxEngine.YearsLosses>of()
                : pure.yearsLosses(request);
        var owning = leavingOut.stream()
                .filter(id -> getRequired(yearsLosses, id).netCapitalLoss().isPositive())
                .toList();
        if (ids.isEmpty() && owning.isEmpty()) {
            return request;
        }
        // Filed with each year's own claim left out: the choosing copy's rule claims what the room the balances leave
        // it takes.
        var calculated = pure.chosen(request, electing, null, session);
        var laterTaken = owning.isEmpty() ? Set.<PersonId>of() : pure.takingLaterYearsBalances(request);
        var given = lossCarrybacks(request);
        var state = session == null ? null : session.seed(given);
        var people = new ArrayList<>(request.getPeople());
        for (int i = 0; i < people.size(); i++) {
            var p = people.get(i);
            if (!ids.contains(p.getId()) && !owning.contains(p.getId())) {
                continue;
            }
            var tax = getRequired(calculated.response().people(), p.getId()).tax();
            var asked = getRequired(given, p.getId());
            var chosen = asked;
            boolean searched = ids.contains(p.getId()) && !asked.isNetCapitalGiven();
            if (owning.contains(p.getId())) {
                var yearsLoss = getRequired(yearsLosses, p.getId());
                Money loss = yearsLoss.netCapitalLoss();
                Money room = loss.minus(tax.netCapitalLossForYear());
                Money own;
                if (laterTaken.contains(p.getId())) {
                    // Beside a carried-in claim given taking a later year's balance, the only claim s. 111(3)(b)(ii)
                    // allows is all of the year's own: nothing is left to carry back.
                    own = loss;
                    if (searched) {
                        chosen = chosen.givingNetCapital(lines(request.getYear(), List.of()));
                    }
                } else if (searched) {
                    // The lines never past the loss without the capital losses an estate transfers (s. 164(6)(f)).
                    var year = new YearsOwnClaim(request, i, room, yearsLoss.netCapitalLossLimit(), session);
                    var lines = search(
                            request.getYear(), p.getId(), loss, requireNonNull(session), requireNonNull(state), year);
                    chosen = chosen.givingNetCapital(lines);
                    // What no destination gives tax back for, the year claims up to its room.
                    Money left = loss.minus(Money.sum(lines)).minus(year.claimed());
                    own = year.claimed().plus(left.min(room.minus(year.claimed())));
                } else {
                    // The lines given carried back first: the claim chosen never takes from them.
                    own = loss.minus(asked.netCapitalLoss()).atLeastZero().min(room);
                }
                p = p.withNetCapitalLossForYearClaimed(own);
            } else if (searched) {
                chosen = chosen.givingNetCapital(search(
                        request.getYear(),
                        p.getId(),
                        LossesCarriedBack.Type.NET_CAPITAL,
                        tax.netCapitalLossCarryBackLimit(),
                        requireNonNull(session),
                        requireNonNull(state)));
            }
            if (ids.contains(p.getId()) && !asked.isNonCapitalGiven()) {
                chosen = chosen.givingNonCapital(search(
                        request.getYear(),
                        p.getId(),
                        LossesCarriedBack.Type.NON_CAPITAL,
                        tax.nonCapitalLossCarryBackLimit(),
                        requireNonNull(session),
                        requireNonNull(state)));
            }
            people.set(i, ids.contains(p.getId()) ? p.withLossCarryback(chosen) : p);
        }
        return request.withPeople(people);
    }

    /**
     * The people in their year of death or the year before who leave the claim of the year's own net capital loss
     * (netCapitalLossForYearClaimed) out and didn't die in a preceding year: where the year has one, it is chosen.
     */
    private static List<PersonId> leavingYearsLossOut(PersonalTaxRequest request) {
        var ids = new ArrayList<PersonId>();
        for (var p : request.getPeople()) {
            if (p.findNetCapitalLossForYearClaimed().isEmpty()
                    && (p.findDateOfDeath().isPresent() || p.isDiesNextYear())
                    && !PrecedingYears.diedBefore(request, p.getId())) {
                ids.add(p.getId());
            }
        }
        return ids;
    }

    /**
     * The year itself as one more destination of its own net capital loss (s. 111(2)): what a claim of more of it
     * gives the household back, up to the room the balances leave it ({@code room}), each claim filed once; and what
     * the preceding years may still take of it, their lines in all no more than {@code backLimit} (s. 164(6)(f)).
     */
    private final class YearsOwnClaim {

        private final PersonalTaxRequest request;
        private final int index;
        private final Money room;
        private final Money backLimit;
        private final PrecedingYears.@Nullable Session session;
        private final Map<Money, Money> taxes = new HashMap<>();
        private Money claimed = Money.ZERO;
        private Money back = Money.ZERO;

        YearsOwnClaim(
                PersonalTaxRequest request,
                int index,
                Money room,
                Money backLimit,
                PrecedingYears.@Nullable Session session) {
            this.request = request;
            this.index = index;
            this.room = room;
            this.backLimit = backLimit;
            this.session = session;
        }

        Money claimed() {
            return claimed;
        }

        /** Of {@code left}, what a preceding year may take: what the lines chosen leave of {@code backLimit}. */
        Money backLeft(Money left) {
            return left.min(backLimit.minus(back)).atLeastZero();
        }

        void carryBack(Money used) {
            back = back.plus(used);
        }

        CarryBack.Trial trial(Money left) {
            Money tried = left.min(room.minus(claimed)).atLeastZero();
            if (!tried.isPositive()) {
                return CarryBack.Trial.builder()
                        .used(Money.ZERO)
                        .saving(Money.ZERO)
                        .build();
            }
            return CarryBack.Trial.builder()
                    .used(tried)
                    .saving(tax(claimed).minus(tax(claimed.plus(tried))))
                    .build();
        }

        void claim(Money used) {
            claimed = claimed.plus(used);
        }

        /** The tax on every return of the household's year, the year's own claim {@code claim}. */
        private Money tax(Money claim) {
            return taxes.computeIfAbsent(claim, c -> {
                var people = new ArrayList<>(request.getPeople());
                people.set(index, people.get(index).withNetCapitalLossForYearClaimed(c));
                return pure
                        .chosen(request.withPeople(people), electing, null, session)
                        .response()
                        .people()
                        .values()
                        .stream()
                        .map(person -> person.tax().everyReturnsTax())
                        .collect(Money.summing());
            });
        }
    }

    /**
     * The request with the year before's claims of the final returns' gifts written in, and whether the year of death
     * is to be filed again with what they take ({@code refile}): none carried back where it isn't.
     */
    @Builder
    private record GiftsBackWritten(PersonalTaxRequest request, boolean refile) {}

    /**
     * Each dying person's year before claim the request leaves out (giftsClaimedInYearBefore), where they filed it and
     * have gifts of the year, as {@link PersonalTaxPolicy.GiftsCarriedBack#YEAR_OF_DEATH_FIRST} chooses it:
     * of their gifts the year of death's returns ({@code calculated}, their claims as {@code written}) leave, their
     * own first, then those of the household's they made (docs/model/personal-tax.md, Conventions, Gifts ordering), the
     * year before's line 34000 as its filer chooses it, as much as its federal tax can use, the losses carried back to
     * it first; never below its claim as last assessed (s. 152(6)(c)); and where that takes gifts the year of death's
     * claims took (earlier years' first, s. 118.1(2.1)), less by them, so the year of death's claims stand. The minimum
     * tax carryover the year of death leaves out is chosen again where a claim rises. None where no person's is left
     * out.
     */
    private @Nullable GiftsBackWritten giftsCarriedBack(
            PersonalTaxRequest asked,
            PersonalTaxRequest written,
            DefaultPersonalTaxCalculator.Calculated calculated,
            PrecedingYears.@Nullable Session session,
            Map<PersonId, Money> estateGiftsClaimedByEstate) {
        if (session == null) {
            return null;
        }
        Year year = written.getYear();
        var losses = lossCarrybacks(written);
        var carried = calculated.response().carriedForward();
        var people = new ArrayList<>(written.getPeople());
        var assessed = new LinkedHashMap<Integer, Money>();
        boolean any = false;
        for (int i = 0; i < people.size(); i++) {
            var p = people.get(i);
            if (!leavesGiftsCarriedBackOut(asked, asked.getPeople().get(i), session, year)) {
                continue;
            }
            any = true;
            Money claimed = session.yearBeforeClaim(p.getId());
            Money ownLeft = carried.ownDonations()
                    .getOrDefault(p.getId(), Map.of())
                    .getOrDefault(year, Money.ZERO)
                    .min(p.getOwnGifts());
            Money madeLeft = p.getGiftsMadeByThem().min(carried.donations().getOrDefault(year, Money.ZERO));
            Money keptForT3 = estateGiftsClaimedByEstate.getOrDefault(p.getId(), Money.ZERO);
            Money estateLeft = carried.estateGifts()
                    .getOrDefault(p.getId(), Money.ZERO)
                    .minus(keptForT3)
                    .atLeastZero();
            Money claim = claimed;
            if (ownLeft.plus(madeLeft).plus(estateLeft).isPositive()) {
                claim = session.yearBeforeChosen(
                                p.getId(),
                                PrecedingYears.GiftsBack.builder()
                                        .ownGifts(ownLeft)
                                        .madeByThem(madeLeft)
                                        .estateGifts(estateLeft)
                                        .build(),
                                losses)
                        .max(claimed);
            }
            if (claim.isGreaterThan(claimed)) {
                assessed.put(i, claimed);
                people.set(
                        i,
                        p.withGiftsClaimedInYearBefore(claim)
                                .withMinimumTaxCarryoverClaimed(asked.getPeople()
                                        .get(i)
                                        .findMinimumTaxCarryoverClaimed()
                                        .orElse(null)));
            } else {
                people.set(i, p.withGiftsClaimedInYearBefore(claim));
            }
        }
        if (!any) {
            return null;
        }
        // Each raise less what it would take of the gifts the year of death's claims took (as its returns filed them)
        // and what it can't take, its own alone; where a claim given after it then falls short, none: any raise takes
        // the earlier gifts that claim falls short of first (s. 118.1(2.1)), so only the line as last assessed leaves
        // them (a chosen claim never refuses a given one). The plan worked again until no raise takes any: a lower
        // raise of one can leave another's more.
        boolean lowered = !assessed.isEmpty();
        while (lowered) {
            lowered = false;
            var plan = giftsPlan(session, written.withPeople(people), calculated, losses);
            if (plan == null) {
                break;
            }
            for (var raised : assessed.entrySet()) {
                var p = people.get(raised.getKey());
                Money givenAfter = Money.ZERO;
                for (int j = raised.getKey() + 1; j < people.size(); j++) {
                    if (!assessed.containsKey(j)) {
                        givenAfter = givenAfter.plus(
                                plan.shortfall().getOrDefault(people.get(j).getId(), Money.ZERO));
                    }
                }
                Money over = plan.cut()
                        .getOrDefault(p.getId(), Money.ZERO)
                        .plus(plan.shortfall().getOrDefault(p.getId(), Money.ZERO));
                Money claim = p.getGiftsClaimedInYearBefore();
                Money rise = claim.minus(raised.getValue());
                Money less = givenAfter.isPositive() ? rise : over.min(rise);
                if (less.isPositive()) {
                    people.set(raised.getKey(), p.withGiftsClaimedInYearBefore(claim.minus(less)));
                    lowered = true;
                }
            }
        }
        // A rise within the earlier gifts carries none of the year of death's back (s. 118.1(2.1)), so is no
        // carry-back (s. 152(6)(c)): the claim stays as last assessed.
        var plan = giftsPlan(session, written.withPeople(people), calculated, losses);
        if (plan != null) {
            for (var raised : List.copyOf(assessed.entrySet())) {
                var p = written.getPeople().get(raised.getKey());
                if (!plan.carriesBack(p.getId())) {
                    people.set(raised.getKey(), p.withGiftsClaimedInYearBefore(raised.getValue()));
                    assessed.remove(raised.getKey());
                }
            }
        }
        return GiftsBackWritten.builder()
                .request(written.withPeople(people))
                .refile(!assessed.isEmpty())
                .build();
    }

    /**
     * The least year before claim from {@code from} that carries any of the year of death's gifts back: a rise takes
     * the earlier gifts no return claims first (s. 118.1(2.1)), so one within them carries none back and isn't a
     * carry-back (s. 152(6)(c)); its claim as last assessed, those gifts and a cent, or {@code from} where it's past
     * them. The earlier gifts don't depend on the rise, so they're read from a rise of a cent.
     */
    private static Money yearBeforeFloor(
            PrecedingYears.Session session,
            PersonalTaxRequest request,
            int index,
            DefaultPersonalTaxCalculator.Calculated filed,
            Money from) {
        var people = new ArrayList<>(request.getPeople());
        var id = people.get(index).getId();
        people.set(index, people.get(index).withGiftsClaimedInYearBefore(from.plus(Money.CENT)));
        var plan = giftsPlan(session, request.withPeople(people), filed, lossCarrybacks(request));
        if (plan == null || !plan.earlier().containsKey(id)) {
            return from;
        }
        return session.yearBeforeClaim(id)
                .plus(getRequired(plan.earlier(), id))
                .plus(Money.CENT)
                .max(from);
    }

    /** The carry-back the request's year before claims make, the year of death's claims as {@code calculated} filed. */
    private static YearBeforeGifts.@Nullable Plan giftsPlan(
            PrecedingYears.Session session,
            PersonalTaxRequest request,
            DefaultPersonalTaxCalculator.Calculated calculated,
            Map<PersonId, T1ALossCarryback> losses) {
        return session.gifts(
                session.lossYear(request, session.reassess(losses, null)),
                YearBeforeGifts.Claims.of(calculated.response()),
                losses);
    }

    /**
     * Whether a person's year before claim of their gifts of the year is chosen: they die in the year (and in no
     * preceding year), filed the year before, have gifts of the year, and leave it out.
     */
    private static boolean leavesGiftsCarriedBackOut(
            PersonalTaxRequest request, PersonalTaxRequest.Taxpayer p, PrecedingYears.Session session, Year year) {
        return p.findGiftsClaimedInYearBefore().isEmpty()
                && p.findDateOfDeath().isPresent()
                && !PrecedingYears.diedBefore(request, p.getId())
                && session.filed(year.minusYears(1), p.getId())
                && p.getOwnGifts()
                        .plus(p.getGiftsMadeByThem())
                        .plus(p.getEstateGifts())
                        .isPositive();
    }

    /**
     * The request with the final returns' claims raised past the federal tax's need, and its filing.
     *
     * @param warnings each raise whose search stopped short ({@link Solver#LOST_GIFTS})
     */
    @Builder
    private record LostGiftsClaimed(
            PersonalTaxRequest request, DefaultPersonalTaxCalculator.Calculated calculated, List<Warning> warnings) {

        LostGiftsClaimed {
            warnings = List.copyOf(warnings);
        }
    }

    /** The rounds a raise is lowered by what it drew of the gifts a later return takes before it's given up. */
    private static final int LOST_GIFTS_ROUNDS = 4;

    /**
     * The filings a raise's search of the least claim may make, its two ends among them: Root's Illinois bisects
     * whenever a step fails to halve the bracket, so twice the halvings of a range of cents, 29 for one under $5
     * million, settle it however the tax bends.
     */
    private static final int LOST_GIFTS_SEARCH_LIMIT = 60;

    private static final WorkingMoney HALF_A_CENT = WorkingMoney.of(new BigDecimal("0.005"));

    /**
     * Each dying person's claims of gifts left out, raised past what the federal tax can use where the gifts they leave
     * are lost (docs/model/personal-tax.md, Conventions, Gifts claimed at a death): s. 118.1(3) deducts "such amount as
     * the individual claims", and the province's credit is on the gifts the federal claim used (its own rule's), so a
     * claim past the federal tax still cuts the provincial. Raised where the person dies in the year and either the
     * request gives the year before they filed (so the carry-back, s. 118.1(1) "total charitable gifts" (c)(i)(B), is
     * decided here, before it) or {@code estateGiftsClaimedByEstate} names what their estate's T3 claims of their
     * estate's gifts (leaving the rest of those left lost even without a year before): the final return's line 34000
     * first, then the separate return of rights or things', then the year before's ({@link ClaimRaised}), each as far
     * as gifts nothing later can claim reach, as the returns leave them to carry forward; never the estate's gifts
     * reserved for its T3s ((c)(ii)) or, with a survivor, the household's they carry forward. Each the least claim
     * leaving the household's tax least, the years before's reassessments in it: none raised where nothing is lost or
     * the tax doesn't fall.
     */
    private @Nullable LostGiftsClaimed lostGiftsClaimed(
            PersonalTaxRequest asked,
            PersonalTaxRequest written,
            DefaultPersonalTaxCalculator.Calculated calculated,
            PrecedingYears.@Nullable Session session,
            Map<PersonId, Money> estateGiftsClaimedByEstate,
            boolean trial) {
        if ((session == null && estateGiftsClaimedByEstate.isEmpty())
                || !asked.getPolicy().getGiftsClaimed().pastTheFederalTaxWhereLost()) {
            return null;
        }
        Year year = written.getYear();
        boolean survivor = asked.getPeople().stream()
                .anyMatch(p -> p.findDateOfDeath().isEmpty() && !PrecedingYears.diedBefore(asked, p.getId()));
        var request = written;
        var filed = calculated;
        var warnings = new ArrayList<Warning>();
        boolean any = false;
        for (var line : ClaimRaised.values()) {
            for (int i = 0; i < asked.getPeople().size(); i++) {
                var p = asked.getPeople().get(i);
                var id = p.getId();
                var claim = line.claim(request.getPeople().get(i));
                boolean hasYearBefore = session != null && session.filed(year.minusYears(1), id);
                Money estateKeptForT3 = estateGiftsClaimedByEstate.get(id);
                if (line.given(p)
                        || claim.isEmpty()
                        || p.findDateOfDeath().isEmpty()
                        || PrecedingYears.diedBefore(asked, id)
                        || (!hasYearBefore && (line == ClaimRaised.YEAR_BEFORE || estateKeptForT3 == null))) {
                    continue;
                }
                Money floor = line == ClaimRaised.YEAR_BEFORE
                        ? yearBeforeFloor(requireNonNull(session), request, i, filed, claim.get())
                        : claim.get();
                // The separate return's claim is raised within what the total leaves once the final return's lines left
                // out are filled (Conventions, s. 118.93's one total, (ii) then (iii)): those lines stand as filed, so
                // a claim past it is refused, not made room for by filling them again beside it.
                var raisedIn =
                        line == ClaimRaised.SEPARATE_RETURN ? withFinalReturnClaimsAsFiled(request, i, filed) : request;
                var raised = new LostGiftsRaise(
                                line,
                                raisedIn,
                                i,
                                survivor,
                                hasYearBefore,
                                estateKeptForT3,
                                session,
                                filed,
                                claim.get(),
                                floor,
                                trial)
                        .least();
                if (raised != null) {
                    request = raised.request();
                    filed = raised.calculated();
                    warnings.addAll(raised.warnings());
                    any = true;
                }
            }
        }
        return any
                ? LostGiftsClaimed.builder()
                        .request(request)
                        .calculated(filed)
                        .warnings(warnings)
                        .build()
                : null;
    }

    /** {@code request} with the final return's listed lines of the person at {@code index} as {@code filed} claims them. */
    private static PersonalTaxRequest withFinalReturnClaimsAsFiled(
            PersonalTaxRequest request, int index, DefaultPersonalTaxCalculator.Calculated filed) {
        var people = new ArrayList<>(request.getPeople());
        var p = people.get(index);
        var tax = getRequired(filed.response().people(), p.getId()).tax();
        people.set(
                index,
                p.withFinalReturnClaims(withSection110(
                        ListedLine.asFiled(tax.federalCredits(), tax.provincial()),
                        tax,
                        false,
                        p.findFinalReturnClaims().orElse(null))));
        return request.withPeople(people);
    }

    /** The claims of gifts {@link #lostGiftsClaimed} raises, in its order. */
    private enum ClaimRaised {
        /** The final return's Schedule 9 line 34000 (giftsClaimed). */
        FINAL_RETURN {
            @Override
            boolean given(PersonalTaxRequest.Taxpayer asked) {
                return asked.findGiftsClaimed().isPresent();
            }

            @Override
            Optional<Money> claim(PersonalTaxRequest.Taxpayer written) {
                return written.findGiftsClaimed();
            }

            @Override
            PersonalTaxRequest.Taxpayer with(PersonalTaxRequest.Taxpayer written, Money claim) {
                return written.withGiftsClaimed(claim);
            }

            @Override
            Money deducted(PersonalTaxResponse response, PersonId id) {
                return getRequired(response.people(), id)
                        .tax()
                        .findAllowableDonations()
                        .orElse(Money.ZERO);
            }

            @Override
            Money pool(CarriedForward carried, PersonalTaxRequest.Taxpayer written, Year year) {
                return Money.sum(carried.donations().values());
            }

            @Override
            RefusedField field(int index) {
                return RefusedField.person(index, RefusedField.TaxpayerField.GIFTS_CLAIMED);
            }
        },
        /**
         * The separate return of rights or things' Schedule 9 line 34000 (s. 70(2), rightsOrThingsReturn.claims): the
         * two returns' claims together within what one return could deduct (s. 118.93, and the province's like rule),
         * the gifts the final return leaves being no more than the year's.
         */
        SEPARATE_RETURN {
            @Override
            boolean given(PersonalTaxRequest.Taxpayer asked) {
                return separateClaims(asked)
                        .flatMap(PersonalTaxRequest.SeparateReturnClaims::findGiftsClaimed)
                        .isPresent();
            }

            @Override
            Optional<Money> claim(PersonalTaxRequest.Taxpayer written) {
                return written.findRightsOrThingsReturn()
                        .filter(PersonalTaxRequest.RightsOrThingsReturn::isElected)
                        .flatMap(PersonalTaxRequest.RightsOrThingsReturn::findClaims)
                        .flatMap(PersonalTaxRequest.SeparateReturnClaims::findGiftsClaimed);
            }

            @Override
            PersonalTaxRequest.Taxpayer with(PersonalTaxRequest.Taxpayer written, Money claim) {
                var separate = written.getRightsOrThingsReturn();
                return written.toBuilder()
                        .rightsOrThingsReturn(separate.toBuilder()
                                .claims(separate.getClaims().toBuilder()
                                        .giftsClaimed(claim)
                                        .build())
                                .build())
                        .build();
            }

            @Override
            Money deducted(PersonalTaxResponse response, PersonId id) {
                return getRequired(response.people(), id)
                        .tax()
                        .findRightsOrThingsDonations()
                        .orElse(Money.ZERO);
            }

            @Override
            Money pool(CarriedForward carried, PersonalTaxRequest.Taxpayer written, Year year) {
                return Money.sum(carried.donations().values());
            }

            @Override
            RefusedField field(int index) {
                return RefusedField.person(
                        index,
                        RefusedField.ReturnLine.of(
                                RefusedField.ClaimsReturn.RIGHTS_OR_THINGS_RETURN,
                                RefusedField.ClaimsLine.GIFTS_CLAIMED));
            }
        },
        /**
         * The year before's line 34000 as reassessed (giftsClaimedInYearBefore): of the household's gifts of the year
         * of death only those the person made (giftsMadeByThem), a pooled gift the other made can't go back (s.
         * 118.1(1) "total charitable gifts" (c)(i)(B), "by the individual"); its earlier ones are within its own five
         * years ((c)(i)(A)).
         */
        YEAR_BEFORE {
            @Override
            boolean given(PersonalTaxRequest.Taxpayer asked) {
                return asked.findGiftsClaimedInYearBefore().isPresent();
            }

            @Override
            Optional<Money> claim(PersonalTaxRequest.Taxpayer written) {
                return written.findGiftsClaimedInYearBefore();
            }

            @Override
            PersonalTaxRequest.Taxpayer with(PersonalTaxRequest.Taxpayer written, Money claim) {
                return written.withGiftsClaimedInYearBefore(claim);
            }

            @Override
            Money deducted(PersonalTaxResponse response, PersonId id) {
                Year before = response.year().minusYears(1);
                return response.precedingYears().stream()
                        .filter(y -> y.year().equals(before))
                        .map(y -> y.people().get(id))
                        .filter(Objects::nonNull)
                        .map(PersonalTaxResponse.Reassessed::giftsClaimedAfter)
                        .findFirst()
                        .orElse(Money.ZERO);
            }

            @Override
            Money pool(CarriedForward carried, PersonalTaxRequest.Taxpayer written, Year year) {
                Money earlier = Money.sum(carried.donations().entrySet().stream()
                        .filter(e -> e.getKey().isBefore(year))
                        .map(Map.Entry::getValue)
                        .toList());
                Money ofTheYear = carried.donations().getOrDefault(year, Money.ZERO);
                return earlier.plus(ofTheYear.min(written.getGiftsMadeByThem()));
            }

            @Override
            RefusedField field(int index) {
                return RefusedField.person(index, RefusedField.TaxpayerField.GIFTS_CLAIMED_IN_YEAR_BEFORE);
            }
        };

        private static Optional<PersonalTaxRequest.SeparateReturnClaims> separateClaims(PersonalTaxRequest.Taxpayer p) {
            return p.findRightsOrThingsReturn().flatMap(PersonalTaxRequest.RightsOrThingsReturn::findClaims);
        }

        /** Whether the request gives it, so it isn't chosen. */
        abstract boolean given(PersonalTaxRequest.Taxpayer asked);

        /** As written, chosen to the federal tax. */
        abstract Optional<Money> claim(PersonalTaxRequest.Taxpayer written);

        abstract PersonalTaxRequest.Taxpayer with(PersonalTaxRequest.Taxpayer written, Money claim);

        /** What the return claiming it deducts. */
        abstract Money deducted(PersonalTaxResponse response, PersonId id);

        /**
         * Of the household's gifts the returns carry forward, those the claim may take, which are lost where no one
         * survives the year.
         */
        abstract Money pool(CarriedForward carried, PersonalTaxRequest.Taxpayer written, Year year);

        /** Where a refusal of the claim of the person at {@code index} is reported. */
        abstract RefusedField field(int index);
    }

    /** One claim's raise ({@link #lostGiftsClaimed}), its filings kept by claim. */
    private final class LostGiftsRaise {
        private final ClaimRaised line;
        private final PersonalTaxRequest request;
        private final int index;
        private final PersonId id;
        private final boolean survivor;
        private final boolean hasYearBefore;

        /**
         * What the estate's T3 claims of {@code id}'s left {@code estateGifts} (the rest lost), or null where no T3
         * claim is known (all left {@code estateGifts} kept for the T3).
         */
        private final @Nullable Money estateKeptForT3;

        private final PrecedingYears.@Nullable Session session;
        private final DefaultPersonalTaxCalculator.Calculated base;
        private final Money from;

        /**
         * The least claim past {@code from} it may make: for the year before, one that carries some of the year of
         * death's gifts back (s. 118.1(2.1), s. 152(6)(c)); the claims between are refused.
         */
        private final Money floor;

        private final boolean trial;

        private final Map<Money, DefaultPersonalTaxCalculator.Calculated> filings = new LinkedHashMap<>();
        private final Map<Money, Money> taxes = new LinkedHashMap<>();

        LostGiftsRaise(
                ClaimRaised line,
                PersonalTaxRequest request,
                int index,
                boolean survivor,
                boolean hasYearBefore,
                @Nullable Money estateKeptForT3,
                PrecedingYears.@Nullable Session session,
                DefaultPersonalTaxCalculator.Calculated base,
                Money from,
                Money floor,
                boolean trial) {
            this.line = line;
            this.request = request;
            this.index = index;
            this.id = request.getPeople().get(index).getId();
            this.survivor = survivor;
            this.hasYearBefore = hasYearBefore;
            this.estateKeptForT3 = estateKeptForT3;
            this.session = session;
            this.base = base;
            this.from = from;
            this.floor = floor;
            this.trial = trial;
            filings.put(from, base);
        }

        /**
         * The highest claim drawing only lost gifts, lowered by what each try drew of those a later return takes; then
         * the least claim at or below it leaving the household's tax as low.
         */
        @Nullable
        LostGiftsClaimed least() {
            var carried = base.response().carriedForward();
            // What the returns leave to carry forward, and what expires at the year's end that may be the person's.
            Money ownAndPoolLost = hasYearBefore
                    ? Money.sum(carried.ownDonations()
                                    .getOrDefault(id, Map.of())
                                    .values())
                            .plus(
                                    survivor
                                            ? Money.ZERO
                                            : line.pool(
                                                    carried, request.getPeople().get(index), request.getYear()))
                            .plus(expiring(carried))
                    : Money.ZERO;
            Money lost = ownAndPoolLost.plus(estateLost(carried));
            Money most = from.plus(lost);
            boolean drawsOnlyLost = false;
            for (int round = 0; round < LOST_GIFTS_ROUNDS && most.isGreaterThan(from); round++) {
                DefaultPersonalTaxCalculator.Calculated tried;
                try {
                    tried = filed(most);
                } catch (RefusedRequest refused) {
                    var lowered = lowered(refused, most);
                    if (lowered == null) {
                        return null;
                    }
                    most = lowered.max(from);
                    continue;
                }
                Money drawn = drawnOfOthers(tried);
                if (!drawn.isPositive()) {
                    drawsOnlyLost = true;
                    break;
                }
                most = most.minus(drawn).max(from);
            }
            if (!drawsOnlyLost || !most.isGreaterThan(from)) {
                return null;
            }
            // A claim past what the return deducts (line 9's limit, the gifts it has) deducts no more.
            most = most.min(line.deducted(filed(most).response(), id)).max(from);
            if (most.isLessThan(floor)) {
                return null;
            }
            Money least = tax(most);
            if (!least.isLessThan(tax(from))) {
                return null;
            }
            // On trial runs (which only read total tax, never the minimized claim or LOST_GIFTS convergence warnings),
            // raising straight to `most` produces the exact same minimum tax without running Root.reaching.
            if (trial
                    && !request.getPeople()
                            .get(index)
                            .getTotalForeignNonBusinessTaxPaid()
                            .isPositive()
                    && ((line == ClaimRaised.YEAR_BEFORE
                                    && (!ownAndPoolLost.isPositive()
                                            || index == request.getPeople().size() - 1))
                            || (line == ClaimRaised.FINAL_RETURN
                                    && !ownAndPoolLost.isPositive()
                                    && request.getPeople()
                                            .get(index)
                                            .findRightsOrThingsReturn()
                                            .isEmpty()
                                    && (!hasYearBefore || yearBeforeTaxSettledZero(base.response(), id))))) {
                return LostGiftsClaimed.builder()
                        .request(raised(most))
                        .calculated(filed(most))
                        .warnings(List.of())
                        .build();
            }
            if (floor.isGreaterThan(from) && !tax(floor).isGreaterThan(least)) {
                return LostGiftsClaimed.builder()
                        .request(raised(floor))
                        .calculated(filed(floor))
                        .warnings(List.of())
                        .build();
            }
            // The least claim leaving the tax at the least: where the tax, piecewise linear in the claim (the credits'
            // rates, bent where the provinces' own rules on the tax after credits change their slope), falls past half
            // a cent above it, the claim at or below that the tax's cents put on the least; settled once a cent less
            // leaves more.
            var solved = Root.reaching(
                    c -> tax(c).toWorking(),
                    least.toWorking().plus(HALF_A_CENT),
                    floor,
                    most,
                    Root.Side.AT_OR_BELOW,
                    LOST_GIFTS_SEARCH_LIMIT);
            Money claim = solved.value();
            var warnings = tax(claim.minus(Money.CENT)).isGreaterThan(least)
                    ? List.<Warning>of()
                    : List.of(Solver.LOST_GIFTS.notSettled(
                            request.getYear(),
                            List.of(id),
                            solved.convergence().toBuilder()
                                    .missed(claim.minus(floor))
                                    .build()));
            return LostGiftsClaimed.builder()
                    .request(raised(claim))
                    .calculated(filed(claim))
                    .warnings(warnings)
                    .build();
        }

        /**
         * Of the gifts that expire at the year's end (s. 118.1(1) "total charitable gifts": the year or the five
         * before), which no one can claim later, survivor or not, at most those the claim may take: the person's own
         * and the household's of the year five before (within the year before's five too), and for the year before's
         * reassessment those of the year six before that it leaves unclaimed (within its five years and no later
         * return's, drawn first under s. 118.1(2.1)). The returns' figure (donationsExpired) doesn't say whose they
         * are, the survivor's own among them, so this may be more than the claim can take: a claim past the gifts the
         * return has is refused and lowered to them.
         */
        private static boolean yearBeforeTaxSettledZero(PersonalTaxResponse response, PersonId id) {
            Year before = response.year().minusYears(1);
            for (var py : response.precedingYears()) {
                if (py.year().equals(before)) {
                    var reassessed = py.people().get(id);
                    return reassessed != null && !reassessed.totalTaxAfter().isPositive();
                }
            }
            return false;
        }

        private Money expiring(CarriedForward carried) {
            Money ofTheYear = fiveBackExpired(carried);
            if (line != ClaimRaised.YEAR_BEFORE) {
                return ofTheYear;
            }
            return ofTheYear.plus(requireNonNull(session)
                    .yearBeforeExpired(
                            id, request, YearBeforeGifts.Claims.of(base.response()), lossCarrybacks(request)));
        }

        private Money fiveBackExpired(CarriedForward carried) {
            Year fiveBack = request.getYear().minusYears(rules.donationCarryForwardYears(request.getYear()));
            var p = request.getPeople().get(index);
            Money own = p.getOwnGiftsCarriedForward().getOrDefault(fiveBack, Money.ZERO);
            Money household = request.getDonationsCarriedForward().getOrDefault(fiveBack, Money.ZERO);
            return carried.donationsExpired().min(own.plus(household));
        }

        /**
         * Of the estate's gifts left unclaimed by the returns, those no T3 claims (lost): nil where no T3 claim is
         * known, or where gifts ahead of them in the return's order can't be drawn (a survivor's pool, or own, pooled,
         * or five-years-back expiring gifts when no year before is given), since estate gifts are taken last.
         */
        private Money estateLost(CarriedForward carried) {
            if (estateKeptForT3 == null) {
                return Money.ZERO;
            }
            Money beforeEstate = carried.estateGifts().getOrDefault(id, Money.ZERO);
            Money available = beforeEstate.minus(estateKeptForT3).atLeastZero();
            if (!available.isPositive()) {
                return Money.ZERO;
            }
            Money pool = line.pool(carried, request.getPeople().get(index), request.getYear());
            if ((survivor || !hasYearBefore) && pool.isPositive()) {
                return Money.ZERO;
            }
            if (!hasYearBefore
                    && (Money.sum(carried.ownDonations()
                                            .getOrDefault(id, Map.of())
                                            .values())
                                    .isPositive()
                            || fiveBackExpired(carried).isPositive())) {
                return Money.ZERO;
            }
            return available;
        }

        /**
         * A raise the request can't make lowered to what its refusals name: its own line to the most it may claim (the
         * gifts the return has, what it may deduct, what the year before may claim or take), and a return of the year
         * of death's by what the year before's claim, as written, passes the most it may then take (the raise took
         * gifts the carry-back had; only {@code mayTake}'s refusal moves with the raise, so another refusal on the
         * year before's line returns none at once). None where a refusal names no such figure, the claim chosen to the
         * federal tax standing.
         */
        private @Nullable Money lowered(RefusedRequest refused, Money most) {
            var raisedAt = line.field(index);
            var yearBeforeAt = ClaimRaised.YEAR_BEFORE.field(index);
            Money lowered = most;
            for (var refusal : refused.refusals()) {
                var bound = refusal.findMost();
                if (bound.isEmpty()) {
                    return null;
                }
                if (refusal.field().equals(raisedAt)) {
                    lowered = lowered.min(bound.get());
                } else if (refusal.field().equals(yearBeforeAt) && refusal.yearBeforeMayTake()) {
                    Money carriedBack = request.getPeople().get(index).getGiftsClaimedInYearBefore();
                    lowered = lowered.minus(carriedBack.minus(bound.get()).atLeastZero());
                } else {
                    return null;
                }
            }
            return lowered.isLessThan(most) ? lowered : null;
        }

        /**
         * What the claim drew of the gifts a later return takes: the estate's reserved for its T3, the survivor's pool,
         * and (where no year before is given) own, pooled, or five-years-back expiring gifts not known lost.
         */
        private Money drawnOfOthers(DefaultPersonalTaxCalculator.Calculated raised) {
            var before = base.response().carriedForward();
            var after = raised.response().carriedForward();
            Money beforeEstate = before.estateGifts().getOrDefault(id, Money.ZERO);
            Money reservedEstate = estateKeptForT3 == null ? beforeEstate : beforeEstate.min(estateKeptForT3);
            Money estate = reservedEstate
                    .minus(after.estateGifts().getOrDefault(id, Money.ZERO))
                    .atLeastZero();
            Money own = hasYearBefore
                    ? Money.ZERO
                    : Money.sum(before.ownDonations().getOrDefault(id, Map.of()).values())
                            .minus(Money.sum(after.ownDonations()
                                    .getOrDefault(id, Map.of())
                                    .values()))
                            .atLeastZero();
            Money pool = (survivor || !hasYearBefore)
                    ? Money.sum(before.donations().values())
                            .minus(Money.sum(after.donations().values()))
                            .atLeastZero()
                    : Money.ZERO;
            Money expired = hasYearBefore
                    ? Money.ZERO
                    : before.donationsExpired().minus(after.donationsExpired()).atLeastZero();
            return estate.plus(own).plus(pool).plus(expired);
        }

        /** The tax on every return of the household's year, and the change to the years before it reassesses. */
        private Money tax(Money claim) {
            var knownTax = taxes.get(claim);
            if (knownTax != null) {
                return knownTax;
            }
            var knownFiling = filings.get(claim);
            Money total;
            if (knownFiling != null) {
                var response = knownFiling.response();
                Money year = Money.ZERO;
                for (var person : response.people().values()) {
                    year = year.plus(person.tax().everyReturnsTax());
                }
                for (var precedingYear : response.precedingYears()) {
                    for (var reassessed : precedingYear.people().values()) {
                        year = year.plus(reassessed.taxChange());
                    }
                }
                total = year;
            } else {
                total = pure.chosenTax(raised(claim), electing, session);
            }
            taxes.put(claim, total);
            return total;
        }

        private DefaultPersonalTaxCalculator.Calculated filed(Money claim) {
            var known = filings.get(claim);
            if (known == null) {
                known = pure.chosenWithoutMarginalRates(raised(claim), electing, null, session);
                filings.put(claim, known);
            }
            return known;
        }

        private PersonalTaxRequest raised(Money claim) {
            var people = new ArrayList<>(request.getPeople());
            people.set(index, line.with(people.get(index), claim));
            return request.withPeople(people);
        }
    }

    private static Map<PersonId, T1ALossCarryback> lossCarrybacks(PersonalTaxRequest request) {
        var carrybacks = new LinkedHashMap<PersonId, T1ALossCarryback>();
        request.getPeople()
                .forEach(p -> carrybacks.put(p.getId(), p.findLossCarryback().orElse(T1ALossCarryback.NONE)));
        return carrybacks;
    }

    /** The lines of one kind of one person's loss, the first previous year's first. */
    private static List<Money> search(
            Year year,
            PersonId id,
            LossesCarriedBack.Type type,
            Money loss,
            PrecedingYears.Session session,
            PrecedingYears.State state) {
        var applied = CarryBack.search(
                year,
                earlier -> session.filed(earlier, id),
                loss,
                (earlier, left) -> session.trial(earlier, id, type, left, state),
                chosen -> state.add(chosen.year(), id, type, chosen.used()));
        return lines(year, applied);
    }

    /**
     * The net capital lines of one person's loss in their year of death or the year before, the first previous year's
     * first, the year itself one more destination beside the preceding years filed (s. 111(2)): what it takes is
     * {@code own}'s claim.
     */
    private static List<Money> search(
            Year year,
            PersonId id,
            Money loss,
            PrecedingYears.Session session,
            PrecedingYears.State state,
            YearsOwnClaim own) {
        var destinations = new ArrayList<Year>();
        for (int offset = CarryBackWindow.YEARS; offset >= 1; offset--) {
            if (session.filed(year.minusYears(offset), id)) {
                destinations.add(year.minusYears(offset));
            }
        }
        destinations.add(year);
        var type = LossesCarriedBack.Type.NET_CAPITAL;
        var applied = CarryBack.searchAmong(
                destinations,
                loss,
                (to, left) -> to.equals(year) ? own.trial(left) : backTrial(to, id, own.backLeft(left), session, state),
                chosen -> {
                    if (chosen.year().equals(year)) {
                        own.claim(chosen.used());
                    } else {
                        own.carryBack(chosen.used());
                        state.add(chosen.year(), id, type, chosen.used());
                    }
                });
        return lines(year, applied.stream().filter(a -> !a.year().equals(year)).toList());
    }

    /** A preceding year's trial of a net capital loss of which {@code left} may still go back: none where nothing may. */
    private static CarryBack.Trial backTrial(
            Year to, PersonId id, Money left, PrecedingYears.Session session, PrecedingYears.State state) {
        if (!left.isPositive()) {
            return CarryBack.Trial.builder().used(Money.ZERO).saving(Money.ZERO).build();
        }
        return session.trial(to, id, LossesCarriedBack.Type.NET_CAPITAL, left, state);
    }

    /** The T1A's lines of a kind as the search applied them, the first previous year's first. */
    private static List<Money> lines(Year year, List<CarryBack.Applied<Year>> applied) {
        var lines = new ArrayList<Money>();
        for (int offset = 1; offset <= CarryBackWindow.YEARS; offset++) {
            Year earlier = year.minusYears(offset);
            lines.add(applied.stream()
                    .filter(a -> a.year().equals(earlier))
                    .map(CarryBack.Applied::used)
                    .findFirst()
                    .orElse(Money.ZERO));
        }
        return lines;
    }

    /** Each line chosen of the person's T1A that the request left out, for each preceding year they filed in. */
    private static List<ElectionMade> carryBacksMade(
            PersonalTaxRequest request,
            PersonalTaxRequest.Taxpayer asked,
            PersonalTaxRequest.Taxpayer filed,
            PersonalTax tax) {
        if (!carryingBack(request).contains(asked.getId())) {
            return List.of();
        }
        var given = asked.findLossCarryback().orElse(T1ALossCarryback.NONE);
        var lines = filed.findLossCarryback().orElse(T1ALossCarryback.NONE);
        String policy = CARRY_BACK.policyName(request.getPolicy());
        var made = new ArrayList<ElectionMade>();
        for (int offset = 1; offset <= CarryBackWindow.YEARS; offset++) {
            if (!PrecedingYears.filed(request, offset, asked.getId())) {
                continue;
            }
            if (!given.isNonCapitalGiven() && tax.nonCapitalLossCarryBackLimit().isPositive()) {
                made.add(amount(
                        NON_CAPITAL_CARRY_BACKS.get(offset - 1),
                        lines.nonCapitalLosses().get(offset - 1),
                        policy));
            }
        }
        for (int offset = 1; offset <= CarryBackWindow.YEARS; offset++) {
            if (!PrecedingYears.filed(request, offset, asked.getId())) {
                continue;
            }
            if (!given.isNetCapitalGiven() && tax.netCapitalLossCarryBackLimit().isPositive()) {
                made.add(amount(
                        NET_CAPITAL_CARRY_BACKS.get(offset - 1),
                        lines.netCapitalLosses().get(offset - 1),
                        policy));
            }
        }
        return made;
    }

    /**
     * {@code written} with every line s. 118.93 lists that a return's claims given leave out written in as {@code filed}
     * filed it (the request's convention's fill, beside claims given: Conventions), so the request returned gives every
     * line its elections report; filed on the request as given, so a refusal reads the claims given alone.
     */
    private static PersonalTaxRequest listedFilledIn(PersonalTaxRequest written, PersonalTaxResponse filed) {
        var people = new ArrayList<PersonalTaxRequest.Taxpayer>();
        for (var p : written.getPeople()) {
            var tax = getRequired(filed.people(), p.getId()).tax();
            var separateCredits = tax.findRightsOrThingsCredits();
            var separateProvincial = tax.rightsOrThingsProvincial();
            var separate = p.findRightsOrThingsReturn().filter(PersonalTaxRequest.RightsOrThingsReturn::isElected);
            if (separate.isEmpty() || separateCredits.isEmpty() || separateProvincial == null) {
                people.add(p);
                continue;
            }
            people.add(p.toBuilder()
                    .finalReturnClaims(filledIn(
                            p.findFinalReturnClaims().orElse(null),
                            withSection110(
                                    ListedLine.asFiled(tax.federalCredits(), tax.provincial()), tax, false, null)))
                    .rightsOrThingsReturn(separate.get().toBuilder()
                            .claims(filledIn(
                                    separate.get().findClaims().orElse(null),
                                    withSection110(
                                            ListedLine.asFiled(separateCredits.get(), separateProvincial),
                                            tax,
                                            true,
                                            null)))
                            .build())
                    .build());
        }
        return written.withPeople(people);
    }

    /**
     * {@code claims} with each s. 110 line set as {@code tax} filed it: each active one (positive across the two
     * returns), and each the request's own claims ({@code given}) state, nil included: s. 110(1)'s "there may be
     * deducted" is the taxpayer's, so a nil claimed is filed nil, never left out for the return to fill again.
     */
    private static PersonalTaxRequest.SeparateReturnClaims withSection110(
            PersonalTaxRequest.SeparateReturnClaims claims,
            PersonalTax tax,
            boolean separate,
            PersonalTaxRequest.@Nullable SeparateReturnClaims given) {
        var b = claims.toBuilder();
        for (var line : Section110Line.ORDER) {
            if (line.of(tax).plus(line.ofSeparate(tax)).isPositive()
                    || (given != null && line.get(given).isPresent())) {
                line.set(b, separate ? line.ofSeparate(tax) : line.of(tax));
            }
        }
        return b.build();
    }

    /** {@code given} with each line s. 118.93 or s. 114.2 lists that it leaves out {@code filed}'s. */
    private static PersonalTaxRequest.SeparateReturnClaims filledIn(
            PersonalTaxRequest.@Nullable SeparateReturnClaims given, PersonalTaxRequest.SeparateReturnClaims filed) {
        if (given == null) {
            return filed;
        }
        var g = given;
        var claims = given.toBuilder();
        for (var line : ListedLine.values()) {
            if (line.federal(g).isEmpty()) {
                line.federal(filed).ifPresent(amount -> line.setFederal(claims, amount));
            }
            if (line.provincial(g).isEmpty()) {
                line.provincial(filed).ifPresent(amount -> line.setProvincial(claims, amount));
            }
        }
        for (var line : Section110Line.ORDER) {
            if (line.get(g).isEmpty()) {
                line.get(filed).ifPresent(amount -> line.set(claims, amount));
            }
        }
        return claims.build();
    }

    private static boolean separateReturn(PersonalTaxRequest.Taxpayer p) {
        return p.getEmploymentIncomeOwedAtDeath().isPositive()
                && p.findRightsOrThingsReturn()
                        .map(PersonalTaxRequest.RightsOrThingsReturn::isElected)
                        .orElse(false);
    }

    private static HouseholdElection election(
            String formLine, Predicate<PersonalTaxRequest> given, Function<PersonalTaxPolicy, String> policy) {
        return HouseholdElection.builder()
                .formLine(formLine)
                .isGiven(given)
                .policy(policy)
                .build();
    }

    /**
     * The response {@code filed} with what {@code chosen} says of how its elections were chosen: each one the request
     * leaves out, the marginal rates and how the searches ended.
     */
    private PersonalTaxResponse reported(
            PersonalTaxRequest request, Written chosen, DefaultPersonalTaxCalculator.Calculated filed) {
        var written = chosen.request().request();
        var calculated = chosen.calculated();
        var response = filed.response();
        var claimants = claimantsChosen(request, calculated);
        var dependants = calculatedDependants(calculated);
        var people = new LinkedHashMap<PersonId, PersonalTaxResponse.Person>();
        for (int i = 0; i < request.getPeople().size(); i++) {
            var p = request.getPeople().get(i);
            var person = getRequired(response.people(), p.getId());
            boolean hasDonationPool = getRequired(calculated.claimed(), p.getId())
                    .claims()
                    .donations()
                    .isPositive();
            var chosenTax =
                    getRequired(calculated.response().people(), p.getId()).tax();
            var made = elections(request, p, written.getPeople().get(i), chosenTax, hasDonationPool);
            made.addAll(carryBacksMade(request, p, written.getPeople().get(i), chosenTax));
            var filedTax = person.tax();
            var separateCredits = filedTax.findRightsOrThingsCredits();
            var separateProvincial = filedTax.rightsOrThingsProvincial();
            if (separateCredits.isPresent() && separateProvincial != null) {
                // s. 118.93: every listed line of both returns the request leaves out, as the returns filed it, however
                // it was filled: the split chosen, or the request's convention beside claims given.
                made.addAll(listedClaimed(
                        request,
                        p.getProvince(),
                        "",
                        p.findFinalReturnClaims().orElse(null),
                        withSection110(
                                ListedLine.asFiled(filedTax.federalCredits(), filedTax.provincial()),
                                filedTax,
                                false,
                                null)));
                made.addAll(listedClaimed(
                        request,
                        p.getProvince(),
                        RIGHTS_OR_THINGS + ", ",
                        p.findRightsOrThingsReturn()
                                .flatMap(PersonalTaxRequest.RightsOrThingsReturn::findClaims)
                                .orElse(null),
                        withSection110(
                                ListedLine.asFiled(separateCredits.get(), separateProvincial), filedTax, true, null)));
            }
            made.addAll(claimants.getOrDefault(p.getId(), List.of()));
            provincialChoice(request, p.getProvince(), "", chosenTax.provincial(), dependants)
                    .ifPresent(made::addAll);
            var separate = chosenTax.rightsOrThingsProvincial();
            if (separate != null) {
                provincialChoice(request, p.getProvince(), RIGHTS_OR_THINGS + ", ", separate, dependants)
                        .ifPresent(made::addAll);
            }
            // The marginal rate's return a hundred dollars richer chooses its own elections again where the request
            // left them out: the choosing run's, the pure path holding those written in.
            people.put(
                    p.getId(),
                    person.withElections(made).withTax(person.tax().withMarginalRate(chosenTax.marginalRate())));
        }
        // How the split's search, the s. 20(12) deduction's rounds and B's that follow them ended is the choosing
        // run's: the pure path given the split and the deduction searches for neither.
        var warnings = new ArrayList<Warning>();
        calculated.response().warnings().stream()
                .filter(w -> Solver.PENSION_SPLIT.warned(w)
                        || Solver.FOREIGN_TAX_DEDUCTION.warned(w)
                        || Solver.WORKERS_BENEFIT_ADD_BACK.warned(w))
                .forEach(warnings::add);
        warnings.addAll(chosen.warnings());
        response.warnings().stream().filter(w -> !warnings.contains(w)).forEach(warnings::add);
        return response.withPeople(people).withWarnings(warnings);
    }

    private static List<ClaimedDependant> calculatedDependants(DefaultPersonalTaxCalculator.Calculated calculated) {
        var claimants = calculated.claimants();
        return claimants != null && !claimants.dependants().isEmpty()
                ? claimants.dependants()
                : calculated.year().dependants();
    }

    /**
     * Who of the household claims what its filing chose ({@link PersonalTaxPolicy.HouseholdClaims#LEAST_TAX}), on
     * each claimant's own entries: the spouse amount, claimed or not, where the request leaves a return's out; the
     * amount for an eligible dependant, the caregiver amount and the disability amount transferred, for each dependant
     * whose claims it leaves out, by the dependant claimed ({@code dependants[i]}).
     */
    private Map<PersonId, List<ElectionMade>> claimantsChosen(
            PersonalTaxRequest request, DefaultPersonalTaxCalculator.Calculated calculated) {
        var year = calculated.year();
        var claimants = calculated.claimants();
        if (claimants == null) {
            return Map.of();
        }
        String policy = request.getPolicy().getHouseholdClaims().name();
        var made = new LinkedHashMap<PersonId, List<ElectionMade>>();
        if (year.couple()) {
            for (var p : request.getPeople()) {
                if (p.findClaimsSpouseAmount().isEmpty()) {
                    made.computeIfAbsent(p.getId(), id -> new ArrayList<>())
                            .add(option(
                                    SPOUSE_AMOUNT,
                                    claimants.spouseClaim().contains(p.getId()) ? CLAIMED : NOT_CLAIMED,
                                    policy));
                }
            }
        }
        var dependants = calculatedDependants(calculated);
        Predicate<Integer> chosen = i -> i >= 0
                && i < request.getDependants().size()
                && request.getDependants().get(i).findClaims().isEmpty();
        claimants.eligibleClaim().forEach((id, i) -> {
            if (chosen.test(i)) {
                made.computeIfAbsent(id, k -> new ArrayList<>())
                        .add(option(ELIGIBLE_DEPENDANT_AMOUNT, dependant(i), policy));
            }
        });
        int adultFromAge = rules.adultFromAge(request.getYear());
        claimants.caregiverClaimedBy().forEach((id, claimed) -> {
            var filed = calculated.claimed().get(id);
            var byIndex = filedByIndex(
                    dependants,
                    claimants,
                    id,
                    filed == null ? List.of() : filed.claims().dependants());
            for (var d : claimed) {
                int i = indexOf(dependants, d);
                if (!chosen.test(i)) {
                    continue;
                }
                if (d.infirm() && !barred(byIndex, i, d, ClaimedDependant::caregiverBarred)) {
                    made.computeIfAbsent(id, key -> new ArrayList<>())
                            .add(option(
                                    d.age() < adultFromAge
                                            ? CAREGIVER_AMOUNT_FOR_CHILDREN
                                            : CAREGIVER_AMOUNT_FOR_ADULTS,
                                    dependant(i),
                                    policy));
                }
            }
        });
        claimants.disabilityClaimedBy().forEach((id, claimed) -> {
            var filed = calculated.claimed().get(id);
            var byIndex = filedByIndex(
                    dependants,
                    claimants,
                    id,
                    filed == null ? List.of() : filed.claims().dependants());
            for (var d : claimed) {
                int i = indexOf(dependants, d);
                if (!chosen.test(i)) {
                    continue;
                }
                if (d.disabilityTaxCredit() && !barred(byIndex, i, d, ClaimedDependant::disabilityBarred)) {
                    made.computeIfAbsent(id, key -> new ArrayList<>())
                            .add(option(DISABILITY_AMOUNT_TRANSFERRED, dependant(i), policy));
                }
            }
        });
        return made;
    }

    private static boolean sameDependantFields(ClaimedDependant a, ClaimedDependant b) {
        if (a.id() != null && b.id() != null) {
            return a.id().equals(b.id());
        }
        return Objects.equals(a.id(), b.id())
                && a.age() == b.age()
                && a.type() == b.type()
                && a.disabilityTaxCredit() == b.disabilityTaxCredit()
                && a.infirm() == b.infirm()
                && a.netIncome().equals(b.netIncome())
                && a.medicalExpenses().equals(b.medicalExpenses())
                && a.claimants().equals(b.claimants())
                && Objects.equals(a.eligibleDependantClaimants(), b.eligibleDependantClaimants())
                && Objects.equals(a.eligibleIndividual(), b.eligibleIndividual());
    }

    /**
     * The province's own choice between its like credits for a spouse or an eligible dependant, where the return had
     * one ({@link PersonalTax.Provincial#spouseOrDependantChosen}): its spouse amount claimed or not, and the dependant
     * its amount for an eligible dependant is for.
     */
    private Optional<List<ElectionMade>> provincialChoice(
            PersonalTaxRequest request,
            Province province,
            String prefix,
            PersonalTax.Provincial tax,
            List<ClaimedDependant> dependants) {
        var claims = tax.spouseOrDependantChosen();
        if (claims == null) {
            return Optional.empty();
        }
        String policy = request.getPolicy().getProvincialChoice().name();
        var made = new ArrayList<ElectionMade>();
        made.add(option(
                prefix + rules.provincialFormLines(province, PersonalTaxRules.LikeCredit.SPOUSE_AMOUNT),
                claims.spouseIncome() != null ? CLAIMED : NOT_CLAIMED,
                policy));
        var eligible = claims.eligibleDependant();
        if (eligible != null && indexOf(dependants, eligible) >= 0) {
            made.add(option(
                    prefix + rules.provincialFormLines(province, PersonalTaxRules.LikeCredit.ELIGIBLE_DEPENDANT_AMOUNT),
                    dependant(indexOf(dependants, eligible)),
                    policy));
        }
        return Optional.of(made);
    }

    /** The dependant's place among the year's, by instance first: two with the same facts are two people. */
    @SuppressWarnings("ReferenceEquality")
    private static int indexOf(List<ClaimedDependant> dependants, ClaimedDependant dependant) {
        for (int i = 0; i < dependants.size(); i++) {
            if (dependants.get(i) == dependant) {
                return i;
            }
        }
        for (int i = 0; i < dependants.size(); i++) {
            if (sameDependantFields(dependants.get(i), dependant)) {
                return i;
            }
        }
        return -1;
    }

    private static String dependant(int index) {
        return "dependants[" + index + "]";
    }

    private static ElectionMade option(String election, String option, String policy) {
        return ElectionMade.builder()
                .election(election)
                .option(option)
                .policy(policy)
                .build();
    }

    /**
     * Each election the person's part of the request leaves out that their returns make, as written back ({@code
     * filed}), so what elections[] reports is what the request returned files.
     */
    private static List<ElectionMade> elections(
            PersonalTaxRequest request,
            PersonalTaxRequest.Taxpayer p,
            PersonalTaxRequest.Taxpayer filed,
            PersonalTax tax,
            boolean hasDonationPool) {
        var policy = request.getPolicy();
        var made = new ArrayList<ElectionMade>();
        if (p.findT1032().isEmpty() && tax.t1032() != null) {
            made.add(amount(
                    SPLIT_PENSION_AMOUNT,
                    filed.findT1032()
                            .map(PersonalTaxRequest.PensionSplitElection::getSplitPensionAmount)
                            .orElseThrow(() -> notWrittenBack(SPLIT_PENSION_AMOUNT)),
                    PENSION_SPLIT.policyName(policy)));
        }
        boolean foreignTax = p.getTotalForeignNonBusinessTaxPaid().isPositive();
        if (foreignTax && p.findForeignNonBusinessIncomeTaxDeducted().isEmpty()) {
            made.add(amount(
                    FOREIGN_TAX_DEDUCTION,
                    filed.findForeignNonBusinessIncomeTaxDeducted()
                            .orElseThrow(() -> notWrittenBack(FOREIGN_TAX_DEDUCTION)),
                    FOREIGN_TAX_DEDUCTIONS.policyName(policy)));
        }
        if (p.getEmploymentIncomeOwedAtDeath().isPositive()
                && p.findRightsOrThingsReturn().isEmpty()) {
            boolean elected = filed.findRightsOrThingsReturn()
                    .orElseThrow(() -> notWrittenBack(RIGHTS_OR_THINGS))
                    .isElected();
            made.add(ElectionMade.builder()
                    .election(RIGHTS_OR_THINGS)
                    .option(elected ? "ELECTED" : "NOT_ELECTED")
                    .policy(RIGHTS_OR_THINGS_RETURN.policyName(policy))
                    .build());
        }
        String losses = policy.getLossesClaimed().name();
        if (!NetCapitalLosses.of(p.getNetCapitalLosses()).isNone()
                && p.findNetCapitalLossesClaimed().isEmpty()) {
            made.add(amount(
                    NET_CAPITAL_LOSSES,
                    filed.findNetCapitalLossesClaimed().orElseThrow(() -> notWrittenBack(NET_CAPITAL_LOSSES)),
                    losses));
        }
        if (p.findNetCapitalLossForYearClaimed().isEmpty()) {
            // Chosen with the T1A (s. 111(2)), where the year has a loss of its own.
            filed.findNetCapitalLossForYearClaimed()
                    .ifPresent(
                            claim -> made.add(amount(NET_CAPITAL_LOSS_FOR_YEAR, claim, CARRY_BACK.policyName(policy))));
        }
        if (Money.sum(NonCapitalLosses.claimable(request.getYear(), p.getNonCapitalLosses())
                                .values())
                        .isPositive()
                && p.findNonCapitalLossesClaimed().isEmpty()) {
            made.add(amount(
                    NON_CAPITAL_LOSSES,
                    filed.findNonCapitalLossesClaimed().orElseThrow(() -> notWrittenBack(NON_CAPITAL_LOSSES)),
                    losses));
        }
        if (!p.getMinimumTaxCarriedForward().isEmpty()
                && p.findMinimumTaxCarryoverClaimed().isEmpty()) {
            made.add(amount(
                    MINIMUM_TAX_CARRYOVER,
                    filed.findMinimumTaxCarryoverClaimed().orElseThrow(() -> notWrittenBack(MINIMUM_TAX_CARRYOVER)),
                    losses));
        }
        if (p.paysForeignNonBusinessTax() && p.findForeignTaxCreditClaimed().isEmpty()) {
            made.add(amount(
                    FOREIGN_TAX_CREDIT,
                    filed.findForeignTaxCreditClaimed().orElseThrow(() -> notWrittenBack(FOREIGN_TAX_CREDIT)),
                    policy.getForeignTaxCredit().name()));
        }
        if (hasDonationPool && p.findGiftsClaimed().isEmpty()) {
            made.add(amount(
                    GIFTS,
                    filed.findGiftsClaimed().orElseThrow(() -> notWrittenBack(GIFTS)),
                    policy.getGiftsClaimed().name()));
        }
        if (p.findGiftsClaimedInYearBefore().isEmpty()) {
            filed.findGiftsClaimedInYearBefore()
                    .ifPresent(claim -> made.add(amount(
                            GIFTS_CARRIED_BACK,
                            claim,
                            policy.getGiftsCarriedBack().name())));
        }
        // The separate return's Schedule 9 line 34000, written back where it claims the gifts the final return leaves
        // (s. 118.93: the split is the legal representative's, so it's an election as the final return's is).
        var separateGifts = filed.findRightsOrThingsReturn()
                .filter(PersonalTaxRequest.RightsOrThingsReturn::isElected)
                .flatMap(PersonalTaxRequest.RightsOrThingsReturn::findClaims)
                .flatMap(PersonalTaxRequest.SeparateReturnClaims::findGiftsClaimed);
        if (separateGifts.isPresent()
                && p.findRightsOrThingsReturn()
                        .flatMap(PersonalTaxRequest.RightsOrThingsReturn::findClaims)
                        .flatMap(PersonalTaxRequest.SeparateReturnClaims::findGiftsClaimed)
                        .isEmpty()) {
            made.add(amount(
                    ReturnRules.SEPARATE_RETURN_GIFTS,
                    separateGifts.get(),
                    policy.getGiftsClaimed().name()));
        }
        return made;
    }

    /** An election reported whose field the request returned leaves out: every one is written back. */
    private static IllegalStateException notWrittenBack(String election) {
        return new IllegalStateException("Not written back: " + election);
    }

    /**
     * What a return ({@code prefix}: the final return's none, a separate return of rights or things' its s. 70(2))
     * claims of each line s. 118.93 lists that the request ({@code given}) leaves out, as filed ({@code filed}, read
     * from the return's lines): an election a line, federal and the province's, however the calculator filled it.
     */
    private List<ElectionMade> listedClaimed(
            PersonalTaxRequest request,
            Province province,
            String prefix,
            PersonalTaxRequest.@Nullable SeparateReturnClaims given,
            PersonalTaxRequest.SeparateReturnClaims filed) {
        String policy = FINAL_RETURN_CLAIMS.policyName(request.getPolicy());
        var made = new ArrayList<ElectionMade>();
        for (var line : ListedLine.values()) {
            if (given == null || line.federal(given).isEmpty()) {
                made.add(amount(
                        prefix + line.federalName(),
                        line.federal(filed).orElseThrow(() -> notWrittenBack(line.federalName())),
                        policy));
            }
        }
        for (var line : ListedLine.values()) {
            listedProvincial(province, line).ifPresent(name -> {
                if (given == null || line.provincial(given).isEmpty()) {
                    made.add(amount(
                            prefix + name, line.provincial(filed).orElseThrow(() -> notWrittenBack(name)), policy));
                }
            });
        }
        for (var line : Section110Line.ORDER) {
            line.get(filed).ifPresent(filedAmount -> {
                if (given == null || line.get(given).isEmpty()) {
                    made.add(amount(prefix + line.electionName(), filedAmount, policy));
                }
            });
        }
        return made;
    }

    /**
     * A return's claim of the province's like credit of {@code line}, named after the province's own form lines; none
     * where no province has one.
     */
    Optional<String> listedProvincial(Province province, ListedLine line) {
        return Optional.ofNullable(line.likeCredit())
                .map(credit -> SHARED_AMOUNTS + ", " + rules.provincialFormLines(province, credit));
    }

    private static ElectionMade amount(String election, Money amount, String policy) {
        return ElectionMade.builder()
                .election(election)
                .amount(amount)
                .policy(policy)
                .build();
    }

    @Override
    public MarginalRates marginalRates(Year year, Province province, int age) {
        return pure.marginalRates(year, province, age);
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return pure.tablesUsed(year);
    }
}
