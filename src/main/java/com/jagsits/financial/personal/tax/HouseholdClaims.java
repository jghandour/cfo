package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;
import static java.util.stream.Collectors.toSet;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.common.solver.Choice;
import java.io.Serial;
import java.time.Year;
import java.util.*;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.apache.commons.collections4.ListUtils;
import org.jspecify.annotations.Nullable;

/**
 * The household's claims, which no form holds: who claims the spouse amount, the donations and each dependant's
 * amounts, and the spouse's unused amounts each receives (Schedule 2), tried on the returns for each option. A medical
 * expense's claimant is no choice: its payer, a fact of the request (s. 118.2(1) B(d): paid by the individual).
 */
@RequiredArgsConstructor
final class HouseholdClaims {

    private static final int SPOUSE_INCOME_ROUNDS = 200;

    /** A province's like credit for a spouse or an eligible dependant claimed past the return's federal entitlements. */
    static final String PROVINCIAL_CLAIM_UNFILEABLE =
            "must be a claim the return's federal entitlements leave the province's credits: the spouse amount or an"
                    + " amount for an eligible dependant it is entitled to federally, one of them for one person (s."
                    + " 118(4)(a)), or neither";

    /**
     * s. 118(4)(a): no one deducts the amount for an eligible dependant for more than one, so one named for it on two
     * dependants is refused on each (both fields, as the request names them).
     */
    static final String ONE_DEPENDANT_ONLY = "must claim it for one dependant only (s. 118(4)(a))";

    /**
     * s. 118(4)(b): where more than one is entitled to (b) for the same person or domestic establishment, one only may
     * claim it, and none where they fail to agree; so each naming in conflict is refused, a final return's or a separate
     * return's (s. 70(2)(c) gives that return the deductions the person was entitled to).
     */
    static final String ONE_CLAIMANT_ONLY =
            "only one person in the household may claim it for the dependant or home (s. 118(4)(b))";

    private final IndexedByYear<TaxTables.Federal> federalTables;
    private final ByProvince<ProvincialTax> provinces;

    /**
     * The tax of the separate returns of rights or things (ITA s. 70(2)) an option's final returns leave: s. 70(2)(c)
     * gives them the deceased's s. 118 amounts, so the claims lower their tax too.
     */
    interface SeparateReturns {
        SeparateReturns NONE = new SeparateReturns() {
            @Override
            public Set<PersonId> filers() {
                return Set.of();
            }

            @Override
            public Money tax(Map<PersonId, TaxpayerIncome> option, Map<PersonId, PersonalTax> finalReturns) {
                return Money.ZERO;
            }
        };

        /** Those filing one. */
        Set<PersonId> filers();

        /** Their tax beside the option's final returns; null where the option leaves one none of the claims given it. */
        @Nullable
        Money tax(Map<PersonId, TaxpayerIncome> option, Map<PersonId, PersonalTax> finalReturns);
    }

    /**
     * Explicit {@code finalReturnClaims} dependant disability (31800 / provincial) exceeds an option's entitlement:
     * the household's search skips the option, and if every option exceeds it, {@link DefaultPersonalTaxEngine}
     * refiles with clamped caps so {@code validateSeparateReturnClaims} reports every violation as
     * {@link FinalReturnClaimsPastEntitlement}.
     */
    static final class DependantDisabilityPastEntitlement extends RuntimeException {

        @Serial
        private static final long serialVersionUID = 1L;

        DependantDisabilityPastEntitlement() {
            super("finalReturnClaims dependant disability past entitlement", null, false, false);
        }
    }

    /** The returns with an option's claims, and who claims what in it. */
    @Builder
    record Claimed(
            Map<PersonId, TaxpayerIncome> incomes, @Nullable Claimants claimants) {

        Claimed {
            incomes = Maps.copyOf(incomes);
        }
    }

    /**
     * The returns with the claimants the returns' and the dependants' given claims leave, as the pure engine files
     * them: the one way they leave that the returns can file, refused as the search refuses it where none is.
     *
     * @throws IllegalArgumentException where the given claims leave more than one such way: an election not given
     */
    Claimed asGiven(
            YearReturns returns,
            Map<PersonId, TaxpayerIncome> incomes,
            boolean couple,
            Money donations,
            List<ClaimedDependant> dependants,
            SeparateReturns separate) {
        if (incomes.isEmpty()) {
            return Claimed.builder().incomes(incomes).build();
        }
        return claimed(returns, prepare(returns, incomes, couple, donations, dependants), separate, true);
    }

    /**
     * {@link PersonalTaxPolicy.HouseholdClaims#LEAST_TAX}, the electing engine's rule ({@link
     * ElectingPersonalTaxEngine}): whichever option gives the lowest household tax, the separate returns' with the
     * final returns', each weighed on the household's figures before the claims.
     */
    Claimed leastTax(
            YearReturns returns,
            Map<PersonId, TaxpayerIncome> incomes,
            boolean couple,
            Money donations,
            List<ClaimedDependant> dependants,
            SeparateReturns separate) {
        if (incomes.isEmpty()) {
            return Claimed.builder().incomes(incomes).build();
        }
        return claimed(returns, prepare(returns, incomes, couple, donations, dependants), separate, false);
    }

    /**
     * One way of claiming the household's amounts before ungiven gifts: who claims the spouse amount, each
     * dependant's caregiver and disability amounts (by index in the dependants list), the amount for an eligible
     * dependant, and any s. 118(4)(b) agreement. Gifts' claimant is left out because the tax before ungiven gifts
     * doesn't read it.
     */
    @Builder(toBuilder = true)
    record Way(
            Set<PersonId> spouseClaim,
            Map<PersonId, List<Integer>> caregiverClaimedBy,
            Map<PersonId, List<Integer>> disabilityClaimedBy,
            Map<PersonId, Integer> eligibleClaim,
            Map<PersonId, Integer> agreement) {

        Way {
            spouseClaim = Set.copyOf(spouseClaim);
            caregiverClaimedBy = copyIndexLists(caregiverClaimedBy);
            disabilityClaimedBy = copyIndexLists(disabilityClaimedBy);
            eligibleClaim = unmodifiableMap(new LinkedHashMap<>(eligibleClaim));
            agreement = unmodifiableMap(new LinkedHashMap<>(agreement));
        }

        private static Map<PersonId, List<Integer>> copyIndexLists(Map<PersonId, List<Integer>> map) {
            var copy = new LinkedHashMap<PersonId, List<Integer>>();
            map.forEach((id, indices) -> copy.put(id, List.copyOf(indices)));
            return unmodifiableMap(copy);
        }
    }

    /** One way's returns at a split's incomes before ungiven gifts (given gifts stand), with any separate returns' tax. */
    @Builder(toBuilder = true)
    record BeforeGifts(
            Map<PersonId, TaxpayerIncome> incomes, Map<PersonId, PersonalTax> taxes, Money separateTax, Money tax) {

        BeforeGifts {
            incomes = unmodifiableMap(new LinkedHashMap<>(incomes));
            taxes = unmodifiableMap(new LinkedHashMap<>(taxes));
            requireNonNull(separateTax);
            requireNonNull(tax);
        }
    }

    /**
     * Every fileable way of claiming at {@code rawIncomes}, before ungiven gifts: in the order {@link #leastTax} tries
     * them, deduplicated without the gifts' claimant.
     */
    List<Way> ways(
            YearReturns returns,
            Map<PersonId, TaxpayerIncome> rawIncomes,
            boolean couple,
            List<ClaimedDependant> rawDependants,
            SeparateReturns separate) {
        if (rawIncomes.isEmpty()) {
            return List.of();
        }
        var prepared = prepare(returns, rawIncomes, couple, Money.ZERO, rawDependants);
        var ways = new LinkedHashSet<Way>();
        for (var claimants : claimantOptions(prepared, separate)) {
            var way = wayOf(prepared.index(), claimants);
            if (!ways.contains(way)
                    && beforeGifts(returns, prepared.context(), separate, claimants)
                            .isPresent()) {
                ways.add(way);
            }
        }
        return List.copyOf(ways);
    }

    /**
     * One way's returns and tax before ungiven gifts at {@code rawIncomes}; empty where the way is barred or leaves an
     * explicit claim unfileable there.
     */
    Optional<BeforeGifts> beforeGifts(
            YearReturns returns,
            Map<PersonId, TaxpayerIncome> rawIncomes,
            boolean couple,
            List<ClaimedDependant> rawDependants,
            SeparateReturns separate,
            Way way) {
        if (rawIncomes.isEmpty()) {
            return Optional.empty();
        }
        var prepared = context(returns, rawIncomes, couple, Money.ZERO, rawDependants);
        return beforeGifts(returns, prepared, separate, claimantsOf(prepared, way));
    }

    /** Context prepared once for one split across all ways searched there. */
    Context contextAt(
            YearReturns returns,
            Map<PersonId, TaxpayerIncome> rawIncomes,
            boolean couple,
            List<ClaimedDependant> rawDependants) {
        return context(returns, rawIncomes, couple, Money.ZERO, rawDependants);
    }

    /** One way's returns and tax before ungiven gifts, reusing a {@link #contextAt} shared across ways. */
    Optional<BeforeGifts> beforeGifts(YearReturns returns, Context context, SeparateReturns separate, Way way) {
        return beforeGifts(returns, context, separate, claimantsOf(context, way));
    }

    /**
     * When nothing in the household's claims couples the two returns across {@code [0, maxSplit]}, each spouse's
     * own-return claims (medical expenses alone when {@code hasClaims} is true, or none) can be applied once and the
     * split searched on the two returns directly without re-running {@link #beforeGifts} per split.
     */
    @Builder
    record IndependentClaims(TaxpayerIncome giver, TaxpayerIncome receiver, boolean hasClaims) {
        IndependentClaims {
            requireNonNull(giver);
            requireNonNull(receiver);
        }
    }

    /** A couple splitting pension income: the giver and receiver and their returns before claims. */
    @Builder(toBuilder = true)
    record Couple(PersonId giverId, TaxpayerIncome giver, PersonId receiverId, TaxpayerIncome receiver) {

        Couple {
            requireNonNull(giverId);
            requireNonNull(giver);
            requireNonNull(receiverId);
            requireNonNull(receiver);
        }
    }

    /**
     * Returns each spouse's pre-claimed income when no cross-return claim can move with the split over {@code [0,
     * maxSplit]}: no separate return, no claimable dependants, no infirm spouse, no given gifts or provincial claim,
     * nil spouse amount each way, nil Schedule 2 transfer each way (even at the least income and most pension income
     * over the range), and no provincial credit reading the partner's income on either return. Own-return medical
     * expenses are allowed and applied once ({@code hasClaims = true}), keeping the search to 2 return filings per
     * split instead of 4.
     */
    Optional<IndependentClaims> independentClaims(
            YearReturns returns,
            Couple spouses,
            Money maxSplit,
            List<ClaimedDependant> dependants,
            SeparateReturns separate) {
        var giverId = spouses.giverId();
        var giver = spouses.giver();
        var receiverId = spouses.receiverId();
        var receiver = spouses.receiver();
        if (!separate.filers().isEmpty()
                || giver.credits().infirm()
                || receiver.credits().infirm()
                || giver.separateReturns().provincialClaim() != null
                || receiver.separateReturns().provincialClaim() != null
                || giver.findGiftsClaimed().filter(Money::isPositive).isPresent()
                || receiver.findGiftsClaimed().filter(Money::isPositive).isPresent()) {
            return Optional.empty();
        }
        Year year = returns.year();
        var inflation = returns.inflation();
        var federal = federalTables.forYear(year, inflation);
        var giverProvince = provinces.get(giver.province());
        var receiverProvince = provinces.get(receiver.province());
        if (anyClaimableDependant(year, federal, spouses, dependants)) {
            return Optional.empty();
        }
        boolean hasMedical = !giver.credits().medicalExpenses().isEmpty()
                || !receiver.credits().medicalExpenses().isEmpty();
        var giverPrepared = giver;
        var receiverPrepared = receiver;
        if (hasMedical) {
            var rawIncomes = new LinkedHashMap<PersonId, TaxpayerIncome>();
            rawIncomes.put(giverId, giver);
            rawIncomes.put(receiverId, receiver);
            var medical = medicalExpenses(federal, returns, rawIncomes, true, dependants);
            var cared = withCare(rawIncomes, medical);
            giverPrepared = getRequired(cared, giverId)
                    .withClaims(TaxpayerIncome.Claims.NONE.toBuilder()
                            .federalMedical(medical.federalFor(giverId))
                            .provincialMedical(medical.provincialFor(giverId))
                            .build());
            receiverPrepared = getRequired(cared, receiverId)
                    .withClaims(TaxpayerIncome.Claims.NONE.toBuilder()
                            .federalMedical(medical.federalFor(receiverId))
                            .provincialMedical(medical.provincialFor(receiverId))
                            .build());
        }
        Money qualifiedMax = T1032.qualifiedSplit(federal, giverPrepared, maxSplit);
        var giverAtMax = T1032.withSplit(giverPrepared, maxSplit.negate(), qualifiedMax.negate());
        var receiverAtMax = T1032.withSplit(receiverPrepared, maxSplit, qualifiedMax);
        var giverMinTax = returns.of(giverAtMax);
        var receiverMinTax = returns.of(receiverPrepared);
        Money giverLeastAdjusted = leastAdjusted(giverAtMax, giverMinTax);
        Money receiverLeastAdjusted = leastAdjusted(receiverPrepared, receiverMinTax);
        if (giverProvince.readsPartnerIncome(year, inflation, giverAtMax, giverLeastAdjusted)
                || receiverProvince.readsPartnerIncome(year, inflation, receiverPrepared, receiverLeastAdjusted)) {
            return Optional.empty();
        }
        if (giverPrepared.credits().supportsSpouse()
                && spouseClaim(
                                year,
                                inflation,
                                giverPrepared.province(),
                                giverLeastAdjusted,
                                receiverLeastAdjusted,
                                null)
                        .isPositive()) {
            return Optional.empty();
        }
        if (receiverPrepared.credits().supportsSpouse()
                && spouseClaim(
                                year,
                                inflation,
                                receiverPrepared.province(),
                                receiverLeastAdjusted,
                                giverLeastAdjusted,
                                null)
                        .isPositive()) {
            return Optional.empty();
        }
        // Bound Schedule 2 over [0, maxSplit]: least taxable/net/adjusted income paired with greatest pension income.
        var giverMaxPension = giverAtMax.withPension(giverAtMax.pension().toBuilder()
                .eligible(giverPrepared.pension().eligible())
                .qualified(giverPrepared.pension().qualified())
                .build());
        var receiverMaxPension = receiverPrepared.withPension(receiverPrepared.pension().toBuilder()
                .eligible(receiverAtMax.pension().eligible())
                .qualified(receiverAtMax.pension().qualified())
                .build());
        if (hasSchedule2Transfer(returns, federal, receiverProvince, giverMaxPension, giverMinTax)
                || hasSchedule2Transfer(returns, federal, giverProvince, receiverMaxPension, receiverMinTax)) {
            return Optional.empty();
        }
        return Optional.of(IndependentClaims.builder()
                .giver(giverPrepared)
                .receiver(receiverPrepared)
                .hasClaims(hasMedical)
                .build());
    }

    /**
     * Whether nothing the household's claims add can move with the split over {@code [0, maxSplit]}, so the couple's
     * tax before ungiven gifts is identical to the tax with {@link TaxpayerIncome.Claims#NONE} at every cent.
     */
    boolean searchedBeforeClaims(
            YearReturns returns,
            Couple spouses,
            Money maxSplit,
            List<ClaimedDependant> dependants,
            SeparateReturns separate) {
        return independentClaims(returns, spouses, maxSplit, dependants, separate)
                .map(ic -> !ic.hasClaims())
                .orElse(false);
    }

    private boolean anyClaimableDependant(
            Year year, TaxTables.Federal federal, Couple spouses, List<ClaimedDependant> dependants) {
        if (dependants.isEmpty()) {
            return false;
        }
        int adultFromAge = federal.getCredits().getCaregiver().getAdultFromAge();
        if (DependantClaimants.mayBeEntitled(spouses.giver(), spouses.giverId(), true, dependants, adultFromAge)
                || DependantClaimants.mayBeEntitled(
                        spouses.receiver(), spouses.receiverId(), true, dependants, adultFromAge)) {
            return true;
        }
        var giverProvince = provinces.get(spouses.giver().province());
        var receiverProvince = provinces.get(spouses.receiver().province());
        for (var d : dependants) {
            if (d.infirm()
                    || d.disabilityTaxCredit()
                    || !d.medicalExpenses().isEmpty()
                    || d.claimsGiven()
                    || giverProvince.countsDependant(year, d)
                    || receiverProvince.countsDependant(year, d)) {
                return true;
            }
        }
        return false;
    }

    private static Money leastAdjusted(TaxpayerIncome income, PersonalTax tax) {
        return tax.adjustedIncome()
                .plus(tax.findForeignTaxDeduction().orElse(Money.ZERO))
                .minus(income.lines().foreignNonBusinessTaxPaid())
                .atLeastZero();
    }

    private static boolean hasSchedule2Transfer(
            YearReturns returns,
            TaxTables.Federal federal,
            ProvincialTax receiverProvince,
            TaxpayerIncome income,
            PersonalTax tax) {
        Money extraDeduction = income.lines()
                .foreignNonBusinessTaxPaid()
                .minus(tax.findForeignTaxDeduction().orElse(Money.ZERO))
                .atLeastZero();
        Money t = tax.taxableIncome().minus(extraDeduction).atLeastZero();
        Money net = tax.netIncome().minus(extraDeduction).atLeastZero();
        Money adjusted = tax.adjustedIncome().minus(extraDeduction).atLeastZero();
        var transfer = Schedule2.of(
                returns,
                federal,
                receiverProvince,
                income,
                Schedule2.SpouseFigures.builder()
                        .taxableIncome(t)
                        .netIncome(net)
                        .adjustedIncome(adjusted)
                        .splitIncome(requireNonNull(tax.splitIncome()))
                        .build());
        return transfer.federal().isPositive() || transfer.provincial().isPositive();
    }

    private Optional<BeforeGifts> beforeGifts(
            YearReturns returns, Context context, SeparateReturns separate, Claimants claimants) {
        Map<PersonId, TaxpayerIncome> option;
        try {
            var built = optionFor(returns, context, claimants, true);
            if (built.isEmpty()) {
                return Optional.empty();
            }
            option = built.get();
        } catch (ProvincialClaimUnfileable | DependantDisabilityPastEntitlement _) {
            return Optional.empty();
        }
        var finalReturns = new LinkedHashMap<PersonId, PersonalTax>();
        option.forEach((id, income) -> finalReturns.put(id, returns.of(income)));
        Money separateTax;
        try {
            separateTax = separate.tax(option, finalReturns);
        } catch (ProvincialClaimUnfileable | DependantDisabilityPastEntitlement _) {
            return Optional.empty();
        }
        if (separateTax == null) {
            return Optional.empty();
        }
        Money tax = finalReturns.values().stream()
                .map(PersonalTax::totalTax)
                .collect(Money.summing())
                .plus(separateTax);
        return Optional.of(BeforeGifts.builder()
                .incomes(option)
                .taxes(finalReturns)
                .separateTax(separateTax)
                .tax(tax)
                .build());
    }

    private static Way wayOf(Map<ClaimedDependant, Integer> index, Claimants claimants) {
        var caregiver = new LinkedHashMap<PersonId, List<Integer>>();
        claimants
                .caregiverClaimedBy()
                .forEach((id, deps) -> caregiver.put(
                        id, deps.stream().map(d -> getRequired(index, d)).toList()));
        var disability = new LinkedHashMap<PersonId, List<Integer>>();
        claimants
                .disabilityClaimedBy()
                .forEach((id, deps) -> disability.put(
                        id, deps.stream().map(d -> getRequired(index, d)).toList()));
        return Way.builder()
                .spouseClaim(claimants.spouseClaim())
                .caregiverClaimedBy(caregiver)
                .disabilityClaimedBy(disability)
                .eligibleClaim(claimants.eligibleClaim())
                .agreement(claimants.agreement())
                .build();
    }

    private static Claimants claimantsOf(Context context, Way way) {
        var dependants = context.dependants();
        var caregiver = new LinkedHashMap<PersonId, List<ClaimedDependant>>();
        way.caregiverClaimedBy()
                .forEach((id, indices) ->
                        caregiver.put(id, indices.stream().map(dependants::get).toList()));
        var disability = new LinkedHashMap<PersonId, List<ClaimedDependant>>();
        way.disabilityClaimedBy()
                .forEach((id, indices) ->
                        disability.put(id, indices.stream().map(dependants::get).toList()));
        return Claimants.builder()
                .spouseClaim(way.spouseClaim())
                .donationClaimant(context.ids().getFirst())
                .caregiverClaimedBy(caregiver)
                .disabilityClaimedBy(disability)
                .eligibleClaim(way.eligibleClaim())
                .agreement(way.agreement())
                .dependants(List.of())
                .build();
    }

    /**
     * Every valid {@code HouseholdClaims} option's incomes for the household (without weighing them), used by the joint
     * weighing to derive each claims option's own s. 118.93 split.
     */
    List<Map<PersonId, TaxpayerIncome>> validOptions(
            YearReturns returns,
            Map<PersonId, TaxpayerIncome> rawIncomes,
            boolean couple,
            Money donations,
            List<ClaimedDependant> rawDependants,
            SeparateReturns separate) {
        if (rawIncomes.isEmpty()) {
            return List.of();
        }
        var prepared = prepare(returns, rawIncomes, couple, donations, rawDependants);
        var options = new ArrayList<Map<PersonId, TaxpayerIncome>>();
        for (var claimants : claimantOptions(prepared, separate)) {
            try {
                optionFor(returns, prepared.context(), claimants).ifPresent(options::add);
            } catch (ProvincialClaimUnfileable _) {
                // Unfileable provincial claim skipped while gathering valid options.
            }
        }
        return options;
    }

    @Builder
    private record Prepared(
            List<PersonId> ids,
            Map<PersonId, TaxpayerIncome> incomes,
            List<ClaimedDependant> dependants,
            Map<ClaimedDependant, Integer> index,
            int adultFromAge,
            List<Set<PersonId>> spouseClaims,
            List<PersonId> donationClaimants,
            List<Map<PersonId, List<ClaimedDependant>>> caregiverClaims,
            List<Map<PersonId, List<ClaimedDependant>>> disabilityClaims,
            List<Map<PersonId, Integer>> eligibleClaims,
            Context context) {

        Prepared {
            ids = List.copyOf(ids);
            incomes = Maps.copyOf(incomes);
            dependants = List.copyOf(dependants);
            index = Maps.copyOfIdentity(index);
            spouseClaims = List.copyOf(spouseClaims);
            donationClaimants = List.copyOf(donationClaimants);
            caregiverClaims = List.copyOf(caregiverClaims);
            disabilityClaims = List.copyOf(disabilityClaims);
            eligibleClaims = List.copyOf(eligibleClaims);
        }
    }

    private Prepared prepare(
            YearReturns returns,
            Map<PersonId, TaxpayerIncome> rawIncomes,
            boolean couple,
            Money donations,
            List<ClaimedDependant> rawDependants) {
        var prepared = preparedBase(returns, rawIncomes, couple, donations, rawDependants);
        var context = prepared.context();
        var spouseClaims = spouseClaims(returns, context, prepared.filed());
        return Prepared.builder()
                .ids(context.ids())
                .incomes(context.incomes())
                .dependants(context.dependants())
                .index(context.index())
                .adultFromAge(context.adultFromAge())
                .spouseClaims(spouseClaims)
                .donationClaimants(donationClaimants(context.ids(), context.incomes(), donations))
                .caregiverClaims(caregiverClaims(context.ids(), context.dependants(), context.adultFromAge()))
                .disabilityClaims(disabilityClaims(context.ids(), context.dependants()))
                .eligibleClaims(DependantClaimants.eligibleDependantClaims(
                        context.incomes(), couple, context.dependants(), context.adultFromAge()))
                .context(context)
                .build();
    }

    private Context context(
            YearReturns returns,
            Map<PersonId, TaxpayerIncome> rawIncomes,
            boolean couple,
            Money donations,
            List<ClaimedDependant> rawDependants) {
        return preparedBase(returns, rawIncomes, couple, donations, rawDependants)
                .context();
    }

    @Builder
    private record PreparedBase(Context context, AsFiled filed) {}

    private PreparedBase preparedBase(
            YearReturns returns,
            Map<PersonId, TaxpayerIncome> rawIncomes,
            boolean couple,
            Money donations,
            List<ClaimedDependant> rawDependants) {
        var federal = federalTables.forYear(returns.year(), returns.inflation());
        var medical = medicalExpenses(federal, returns, rawIncomes, couple, rawDependants);
        var incomes = withCare(rawIncomes, medical);
        var dependants = withCare(rawDependants, medical);
        var ids = List.copyOf(incomes.keySet());
        var filed = AsFiled.of(returns, incomes);
        var transferOf = transferOf(returns, federal, ids, incomes, filed);
        int adultFromAge = federal.getCredits().getCaregiver().getAdultFromAge();
        // What a province gives per dependant goes on the return its rule says, on who lives together on December 31
        // (at any time of it: a death that day leaves them together on it, and a couple is together until a death, so
        // all the year), who died when, and who claims what for them. The workers benefit's cohabiting spouse is at the
        // year's end.
        boolean togetherOnDecember31 =
                couple && incomes.values().stream().noneMatch(i -> i.status().diesBeforeYearEnd());
        boolean cohabiting =
                couple && incomes.values().stream().noneMatch(i -> i.status().diesThisYear());
        var readsPartner = new HashSet<PersonId>();
        if (cohabiting) {
            incomes.forEach((id, income) -> {
                if (provinces
                        .get(income.province())
                        .readsPartnerIncome(returns.year(), returns.inflation(), income, Money.ZERO)) {
                    readsPartner.add(id);
                }
            });
        }
        var spouseIncome = spouseIncome(incomes, couple, filed);
        var spouseEntitled = spouseEntitled(ids, incomes, couple, filed, spouseIncome);
        var context = Context.builder()
                .ids(ids)
                .incomes(incomes)
                .couple(couple)
                .dependants(dependants)
                .index(index(dependants))
                .adultFromAge(adultFromAge)
                .medical(medical)
                .donations(donations)
                .cohabiting(cohabiting)
                .readsPartnerIncome(Set.copyOf(readsPartner))
                .togetherOnDecember31(togetherOnDecember31)
                .childWithBothParentsAllYear(
                        DependantClaimants.childWithBothParentsAllYear(incomes, togetherOnDecember31))
                .household(household(incomes, filed))
                .netIncome(filed.netIncome())
                .adjustedIncome(filed.adjustedIncome())
                .beforeChildCare(filed.beforeChildCare())
                .spouseIncome(spouseIncome)
                .infirmIncome(infirmIncome(incomes, filed))
                .spouseEntitled(spouseEntitled)
                .unusedBy(unusedBy(couple, transferOf))
                .transferOf(transferOf)
                .build();
        return PreparedBase.builder().context(context).filed(filed).build();
    }

    private static Set<PersonId> spouseEntitled(
            List<PersonId> ids,
            Map<PersonId, TaxpayerIncome> incomes,
            boolean couple,
            AsFiled filed,
            Function<PersonId, Optional<Money>> spouseIncome) {
        var entitled = new HashSet<PersonId>();
        if (ids.size() != 2) {
            return entitled;
        }
        Function<PersonId, Optional<Money>> leastSpouseIncome = spouse ->
                couple ? Optional.of(getRequired(filed.leastAdjustedIncome(), spouse)) : spouseIncome.apply(spouse);
        for (var id : ids) {
            if (!getRequired(incomes, id).credits().supportsSpouse()) {
                continue;
            }
            for (var spouse : ids) {
                if (!spouse.equals(id) && leastSpouseIncome.apply(spouse).isPresent()) {
                    entitled.add(id);
                }
            }
        }
        return entitled;
    }

    /** The household's medical expenses, and the attendant care among them each return and dependant claims. */
    private MedicalExpenses.Summary medicalExpenses(
            TaxTables.Federal federal,
            YearReturns returns,
            Map<PersonId, TaxpayerIncome> incomes,
            boolean couple,
            List<ClaimedDependant> dependants) {
        var provincialTables = new LinkedHashMap<PersonId, TaxTables>();
        incomes.forEach((id, income) ->
                provincialTables.put(id, provinces.get(income.province()).tables(returns.year(), returns.inflation())));
        return MedicalExpenses.compute(federal, provincialTables, incomes, couple, dependants);
    }

    /** Each return with the attendant care its medical expenses leave it. */
    private static Map<PersonId, TaxpayerIncome> withCare(
            Map<PersonId, TaxpayerIncome> incomes, MedicalExpenses.Summary medical) {
        if (medical.equals(MedicalExpenses.Summary.NONE)
                || medical.taxpayerCare().isEmpty()) {
            return incomes;
        }
        var withCare = new LinkedHashMap<PersonId, TaxpayerIncome>();
        incomes.forEach((id, income) -> {
            Money care = medical.taxpayerCareFor(id);
            withCare.put(
                    id,
                    care.isPositive()
                            ? income.withCredits(income.credits()
                                    .withDisabilityCareExpenses(income.credits()
                                            .disabilityCareExpenses()
                                            .plus(care)))
                            : income);
        });
        return withCare;
    }

    /** Each dependant with the attendant care the medical expenses leave them. */
    private static List<ClaimedDependant> withCare(List<ClaimedDependant> dependants, MedicalExpenses.Summary medical) {
        if (medical.equals(MedicalExpenses.Summary.NONE)) {
            return dependants;
        }
        var updated = new ArrayList<ClaimedDependant>(dependants.size());
        boolean anyCare = false;
        for (int j = 0; j < dependants.size(); j++) {
            var d = dependants.get(j);
            Money care = medical.dependantCareFor(j);
            if (care.isPositive()) {
                updated.add(d.withCareExpenses(d.careExpenses().plus(care)));
                anyCare = true;
            } else {
                updated.add(d);
            }
        }
        return anyCare ? List.copyOf(updated) : dependants;
    }

    /**
     * Each return's figures before the claims, as the return files them.
     *
     * @param leastAdjustedIncome the least each one's income could be with the claims: the s. 20(12) deduction grows
     *     as the credits claimed leave less tax to credit the foreign tax against, at most to the whole of it
     */
    @Builder
    private record AsFiled(
            Map<PersonId, Money> taxable,
            Map<PersonId, Money> splitIncome,
            Map<PersonId, Money> netIncome,
            Map<PersonId, Money> adjustedIncome,
            Map<PersonId, Money> oasRecovery,
            Map<PersonId, Money> beforeChildCare,
            Map<PersonId, Money> leastAdjustedIncome) {

        AsFiled {
            taxable = Maps.copyOf(taxable);
            splitIncome = Maps.copyOf(splitIncome);
            netIncome = Maps.copyOf(netIncome);
            adjustedIncome = Maps.copyOf(adjustedIncome);
            oasRecovery = Maps.copyOf(oasRecovery);
            beforeChildCare = Maps.copyOf(beforeChildCare);
            leastAdjustedIncome = Maps.copyOf(leastAdjustedIncome);
        }

        static AsFiled of(YearReturns returns, Map<PersonId, TaxpayerIncome> incomes) {
            var taxable = new LinkedHashMap<PersonId, Money>();
            var splitIncome = new LinkedHashMap<PersonId, Money>();
            var netIncome = new LinkedHashMap<PersonId, Money>();
            var adjustedIncome = new LinkedHashMap<PersonId, Money>();
            var oasRecovery = new LinkedHashMap<PersonId, Money>();
            var beforeChildCare = new LinkedHashMap<PersonId, Money>();
            var leastAdjustedIncome = new LinkedHashMap<PersonId, Money>();
            incomes.forEach((id, income) -> {
                var tax = returns.of(income);
                taxable.put(id, tax.taxableIncome());
                splitIncome.put(id, requireNonNull(tax.splitIncome()));
                netIncome.put(id, tax.netIncome());
                adjustedIncome.put(id, tax.adjustedIncome());
                oasRecovery.put(id, tax.oasRecovery());
                beforeChildCare.put(id, tax.incomeBeforeChildCare());
                leastAdjustedIncome.put(
                        id,
                        tax.adjustedIncome()
                                .plus(tax.findForeignTaxDeduction().orElse(Money.ZERO))
                                .minus(income.lines().foreignNonBusinessTaxPaid())
                                .atLeastZero());
            });
            return AsFiled.builder()
                    .taxable(taxable)
                    .splitIncome(splitIncome)
                    .netIncome(netIncome)
                    .adjustedIncome(adjustedIncome)
                    .oasRecovery(oasRecovery)
                    .beforeChildCare(beforeChildCare)
                    .leastAdjustedIncome(leastAdjustedIncome)
                    .build();
        }
    }

    /**
     * Each person's unused amounts to transfer (Schedule 2), by the claims their own return makes ({@link #ownClaims}):
     * an infirm child's caregiver amount is among what they transfer, and their own spouse and eligible dependant
     * amounts among the credits s. 118.8 C(b)(ii) ("any of sections 118 to 118.07") and s. 118.61(2)(b) ("subsections
     * 118(1) to (10)") take off before the tuition. A spouse's provincial amounts are on the receiver's province's.
     * s. 118.8 C(a) takes away only Division E's deductions: the income is as the person's return computes it, with the
     * s. 20(12) deduction its claims leave (the return as filed, where it's given).
     */
    private TransferOf transferOf(
            YearReturns returns,
            TaxTables.Federal federal,
            List<PersonId> ids,
            Map<PersonId, TaxpayerIncome> incomes,
            AsFiled asFiled) {
        return (id, claims, filed) -> {
            var income = getRequired(incomes, id).withClaims(claims);
            var own = filed != null
                    ? filed
                    : income.lines().foreignNonBusinessTaxPaid().isPositive() ? returns.of(income) : null;
            Money t = (own == null ? getRequired(asFiled.taxable(), id) : own.taxableIncome()).atLeastZero();
            Money net = (own == null ? getRequired(asFiled.netIncome(), id) : own.netIncome()).atLeastZero();
            Money adjusted = own == null ? getRequired(asFiled.adjustedIncome(), id) : own.adjustedIncome();
            Money split = getRequired(asFiled.splitIncome(), id);
            var receiver = ids.stream()
                    .filter(x -> !x.equals(id))
                    .findFirst()
                    .map(o -> getRequired(incomes, o).province())
                    .orElse(income.province());
            return Schedule2.of(
                    returns,
                    federal,
                    provinces.get(receiver),
                    income,
                    Schedule2.SpouseFigures.builder()
                            .taxableIncome(t)
                            .netIncome(net)
                            .adjustedIncome(adjusted)
                            .splitIncome(split)
                            .build());
        };
    }

    /** A spouse's unused amounts by the claims their return makes in an option, each worked once; none outside a couple. */
    private static Function<Function<PersonId, TaxpayerIncome.Claims>, Function<PersonId, Schedule2>> unusedBy(
            boolean couple, TransferOf transferOf) {
        var unusedCache = new HashMap<TaxpayerIncome.Claims, Map<PersonId, Schedule2>>();
        return claimsOf -> {
            var optionCache = new HashMap<PersonId, Schedule2>();
            return id -> optionCache.computeIfAbsent(id, _ -> {
                if (!couple) {
                    return Schedule2.NONE;
                }
                var claims = claimsOf.apply(id);
                return unusedCache
                        .computeIfAbsent(claims, _ -> new HashMap<>())
                        .computeIfAbsent(id, _ -> transferOf.of(id, claims, null));
            });
        };
    }

    /** Each member as a province's rules for its dependants read them. */
    private static Map<PersonId, ProvincialTax.Member> household(Map<PersonId, TaxpayerIncome> incomes, AsFiled filed) {
        var household = new LinkedHashMap<PersonId, ProvincialTax.Member>();
        filed.netIncome()
                .forEach((id, net) -> household.put(
                        id,
                        ProvincialTax.Member.builder()
                                .netIncome(net)
                                .foreignTaxPaid(getRequired(incomes, id).lines().foreignNonBusinessTaxPaid())
                                .diesThisYear(getRequired(incomes, id).status().diesThisYear())
                                .outlivedSpouse(
                                        getRequired(incomes, id).status().widowed())
                                .build()));
        return household;
    }

    /** Each dependant's place, by instance: two with the same facts are two people. */
    private static Map<ClaimedDependant, Integer> index(List<ClaimedDependant> dependants) {
        var index = new IdentityHashMap<ClaimedDependant, Integer>();
        for (int i = 0; i < dependants.size(); i++) {
            index.put(dependants.get(i), i);
        }
        return index;
    }

    /**
     * The spouse's income the spouse amount reads: in a couple the spouse's, in the year two separated the spouse's
     * while married and not separated (s. 118(1)(a) C.1), where it's given; nothing else a couple shares is theirs that
     * year. Income there, and the claimant's for its basic personal amount, is as if nothing were deductible under s.
     * 20(1)(ww) (s. 118(4)(a.2)).
     */
    private static Function<PersonId, Optional<Money>> spouseIncome(
            Map<PersonId, TaxpayerIncome> incomes, boolean couple, AsFiled filed) {
        return spouse -> couple
                ? Optional.of(getRequired(filed.adjustedIncome(), spouse))
                : getRequired(incomes, spouse).findNetIncomeBeforeSeparation(getRequired(filed.oasRecovery(), spouse));
    }

    /**
     * A spouse dependent on the other by reason of infirmity: the caregiver amount's E reads their income for the year
     * (s. 118(1)(d)), the whole year's in the year two separated.
     */
    private static Function<PersonId, @Nullable Money> infirmIncome(
            Map<PersonId, TaxpayerIncome> incomes, AsFiled filed) {
        return spouse ->
                getRequired(incomes, spouse).credits().infirm() ? getRequired(filed.adjustedIncome(), spouse) : null;
    }

    /**
     * Nobody claims the spouse amount, or either one does, on the spouse's income. A claim that comes to nothing on
     * both returns gives the no-claim option's returns, which a tie keeps; but it is still a claim because of (a),
     * whose amount is the basic personal amount plus (ii) and so never nil: it bars (b) for a dependant the claimant
     * could otherwise be entitled to (b) for, lifting (4)(c)'s bar on (d) for an infirm one and leaving the other one
     * who may the one entitled (s. 118(4)(b), the province's 9(4) reading the entitlement). Only a spouse named as
     * supporting (supportsSpouse) is entitled to s. 118(1)(a).
     */
    private List<Set<PersonId>> spouseClaims(YearReturns returns, Context context, AsFiled filed) {
        var ids = context.ids();
        var incomes = context.incomes();
        boolean couple = context.couple();
        var dependants = context.dependants();
        int adultFromAge = context.adultFromAge();
        var spouseIncome = context.spouseIncome();
        var options = new ArrayList<Set<PersonId>>();
        options.add(Set.of());
        if (ids.size() != 2) {
            return options;
        }
        Function<PersonId, Optional<Money>> leastSpouseIncome = spouse ->
                couple ? Optional.of(getRequired(filed.leastAdjustedIncome(), spouse)) : spouseIncome.apply(spouse);
        for (var id : ids) {
            if (!getRequired(incomes, id).credits().supportsSpouse()) {
                continue;
            }
            for (var spouse : ids) {
                if (spouse.equals(id)) {
                    continue;
                }
                var otherIncome = leastSpouseIncome.apply(spouse);
                if (otherIncome.isEmpty()) {
                    continue;
                }
                Money income = otherIncome.get();
                if (DependantClaimants.mayBeEntitled(getRequired(incomes, id), id, couple, dependants, adultFromAge)
                        || spouseClaim(
                                        returns.year(),
                                        returns.inflation(),
                                        getRequired(incomes, id).province(),
                                        getRequired(filed.leastAdjustedIncome(), id),
                                        income,
                                        getRequired(incomes, spouse).credits().infirm() ? income : null)
                                .isGreaterThan(Money.ZERO)) {
                    options.add(Set.of(id));
                }
            }
        }
        return options;
    }

    /** A return whose claim is given claims it (Schedule 9 line 34000); the household's gifts left go to the others. */
    private static List<PersonId> donationClaimants(
            List<PersonId> ids, Map<PersonId, TaxpayerIncome> incomes, Money donations) {
        var choosing = ids.stream()
                .filter(id -> !getRequired(incomes, id).elections().gifts().isGiven())
                .toList();
        return donations.isPositive() && !choosing.isEmpty() ? choosing : List.of(ids.getFirst());
    }

    private Claimed claimed(YearReturns returns, Prepared prepared, SeparateReturns separate, boolean asGiven) {
        var incomes = prepared.incomes();
        var dependants = prepared.dependants();
        var candidates = new ArrayList<Tried>();
        ProvincialClaimUnfileable unfileableProvincialClaim = null;
        DependantDisabilityPastEntitlement dependantDisabilityPast = null;
        // The tax before the gifts' credits is the same whoever claims the gifts.
        var beforeGiftsOf = new HashMap<Way, Money>();
        for (var claimants : claimantOptions(prepared, separate)) {
            try {
                optionFor(returns, prepared.context(), claimants)
                        .flatMap(option ->
                                weighed(returns, separate, prepared.index(), beforeGiftsOf, claimants, option))
                        .ifPresent(candidates::add);
            } catch (ProvincialClaimUnfileable e) {
                unfileableProvincialClaim = e;
            } catch (DependantDisabilityPastEntitlement e) {
                dependantDisabilityPast = e;
            }
        }
        // Every claimant list has at least one choice, so some option was tried, unless a caregiver or disability
        // amount given as claimed is barred in every one, or a return's given claim (a separate return's, a province's)
        // is left it in none.
        if (candidates.isEmpty()) {
            if (dependantDisabilityPast != null) {
                throw dependantDisabilityPast;
            }
            if (unfileableProvincialClaim != null) {
                throw unfileableProvincialClaim;
            }
            // A dependant's claim barred in every option leaves none whatever the separate return claims, so it, not
            // the separate return's given claim, is refused.
            var barred = DependantClaimants.Scope.of(prepared.context())
                    .dependantClaimsBarred(prepared.spouseClaims(), prepared.eligibleClaims());
            var unfileable = separate.filers().stream()
                    .filter(id -> incomes.containsKey(id)
                            && getRequired(incomes, id).separateReturns().claimsSpouseAmount() != null)
                    .toList();
            if (barred.isEmpty() && !unfileable.isEmpty()) {
                throw new RightsOrThingsClaimUnfileable(unfileable);
            }
            throw new RefusedRequest(barred);
        }
        if (asGiven && candidates.size() > 1) {
            throw new ElectionNotGiven(ElectingPersonalTaxEngine.HOUSEHOLD_CLAIMS);
        }
        Tried best = candidates.size() == 1
                ? candidates.getFirst()
                : candidates.get(Choice.best(
                                IntStream.range(0, candidates.size()).boxed().toList(),
                                i -> candidates.get(i).score(),
                                (a, b) -> compareOrder(
                                        candidates.get(a).order(),
                                        candidates.get(b).order()))
                        .value());
        return Claimed.builder()
                .incomes(best.option())
                .claimants(best.claimants().toBuilder().dependants(dependants).build())
                .build();
    }

    /**
     * Every way of claiming the household's options leave, in the order they are tried: the spouse amount, the gifts,
     * the caregiver and disability amounts, the amount for an eligible dependant (for one who doesn't claim the spouse
     * amount, s. 118(1)(b), (4)(a)) and the separate returns' agreements, which read only the spouse amount's claim and
     * the eligible dependant's.
     */
    private static List<Claimants> claimantOptions(Prepared prepared, SeparateReturns separate) {
        var options = new ArrayList<Claimants>();
        var eligibleClaims = prepared.eligibleClaims();
        var scope = DependantClaimants.Scope.of(prepared.context());
        for (var spouseClaim : asClaimed(prepared.ids(), prepared.incomes(), prepared.spouseClaims())) {
            var agreementsByEligible = new ArrayList<List<Map<PersonId, Integer>>>(eligibleClaims.size());
            for (var eligibleClaim : eligibleClaims) {
                agreementsByEligible.add(
                        eligibleClaim.keySet().stream().anyMatch(spouseClaim::contains)
                                ? List.of()
                                : scope.agreements(spouseClaim, eligibleClaim, separate));
            }
            for (var donationClaimant : prepared.donationClaimants()) {
                for (var caregiverClaimedBy : prepared.caregiverClaims()) {
                    for (var disabilityClaimedBy : prepared.disabilityClaims()) {
                        for (int e = 0; e < eligibleClaims.size(); e++) {
                            for (var agreement : agreementsByEligible.get(e)) {
                                options.add(Claimants.builder()
                                        .spouseClaim(spouseClaim)
                                        .donationClaimant(donationClaimant)
                                        .caregiverClaimedBy(caregiverClaimedBy)
                                        .disabilityClaimedBy(disabilityClaimedBy)
                                        .eligibleClaim(eligibleClaims.get(e))
                                        .agreement(agreement)
                                        .dependants(List.of())
                                        .build());
                            }
                        }
                    }
                }
            }
        }
        return options;
    }

    /** What the household fixes for every option: its returns' figures and what it has to claim. */
    @Builder
    record Context(
            List<PersonId> ids,
            Map<PersonId, TaxpayerIncome> incomes,
            boolean couple,
            List<ClaimedDependant> dependants,
            Map<ClaimedDependant, Integer> index,
            int adultFromAge,
            MedicalExpenses.Summary medical,
            Money donations,
            boolean cohabiting,
            Set<PersonId> readsPartnerIncome,
            boolean togetherOnDecember31,
            boolean childWithBothParentsAllYear,
            Map<PersonId, ProvincialTax.Member> household,
            Map<PersonId, Money> netIncome,
            Map<PersonId, Money> adjustedIncome,
            Map<PersonId, Money> beforeChildCare,
            Function<PersonId, Optional<Money>> spouseIncome,
            Function<PersonId, @Nullable Money> infirmIncome,
            Set<PersonId> spouseEntitled,
            Function<Function<PersonId, TaxpayerIncome.Claims>, Function<PersonId, Schedule2>> unusedBy,
            TransferOf transferOf) {

        Context {
            ids = List.copyOf(ids);
            incomes = Maps.copyOf(incomes);
            dependants = List.copyOf(dependants);
            index = Maps.copyOfIdentity(index);
            readsPartnerIncome = Set.copyOf(readsPartnerIncome);
            household = Maps.copyOf(household);
            netIncome = Maps.copyOf(netIncome);
            adjustedIncome = Maps.copyOf(adjustedIncome);
            beforeChildCare = Maps.copyOf(beforeChildCare);
            spouseEntitled = Set.copyOf(spouseEntitled);
        }
    }

    /**
     * Who claims what in one option the search tries, before the bars their entitlements put on the returns; who may
     * claim each dependant's amounts at all is {@link DependantClaimants}' rules.
     */
    @Builder(toBuilder = true)
    record Claimants(
            Set<PersonId> spouseClaim,
            PersonId donationClaimant,
            Map<PersonId, List<ClaimedDependant>> caregiverClaimedBy,
            Map<PersonId, List<ClaimedDependant>> disabilityClaimedBy,
            Map<PersonId, Integer> eligibleClaim,
            Map<PersonId, Integer> agreement,
            List<ClaimedDependant> dependants) {

        Claimants {
            spouseClaim = Set.copyOf(spouseClaim);
            caregiverClaimedBy = Maps.copyOf(caregiverClaimedBy);
            disabilityClaimedBy = Maps.copyOf(disabilityClaimedBy);
            eligibleClaim = Maps.copyOf(eligibleClaim);
            agreement = Maps.copyOf(agreement);
            dependants = List.copyOf(dependants);
        }
    }

    /** One option's choices: who claims what. */
    @Builder
    private record ClaimSelection(
            Set<PersonId> spouseClaim,
            PersonId donationClaimant,
            Map<PersonId, List<ClaimedDependant>> claimable,
            Map<PersonId, Integer> eligibleClaim,
            Map<PersonId, Integer> agreement,
            Map<Integer, PersonId> entitledBy) {

        ClaimSelection {
            spouseClaim = Set.copyOf(spouseClaim);
            claimable = Maps.copyOf(claimable);
            eligibleClaim = Maps.copyOf(eligibleClaim);
            agreement = Maps.copyOf(agreement);
            entitledBy = Maps.copyOf(entitledBy);
        }
    }

    /**
     * Exact objective for {@link Choice#best} (docs/model/personal-tax.md, Conventions): less tax before ungiven
     * gifts' credits, then less total tax with them, then larger federal spouse / eligible dependant / excess caregiver
     * amounts (lines 30300, 30400, 30425), negated so least wins.
     */
    @Builder
    private record Score(Money beforeGifts, Money total, Money negativeClaims) implements Comparable<Score> {

        @Override
        public int compareTo(Score other) {
            int c = beforeGifts.compareTo(other.beforeGifts);
            if (c != 0) {
                return c;
            }
            c = total.compareTo(other.total);
            if (c != 0) {
                return c;
            }
            return negativeClaims.compareTo(other.negativeClaims);
        }
    }

    /** An option weighed: what {@link Choice#best} compares. */
    @Builder
    private record Tried(
            Map<PersonId, TaxpayerIncome> option,
            Claimants claimants,
            Money total,
            Money beforeGifts,
            Money claims,
            List<Integer> order) {

        Tried {
            option = Maps.copyOf(option);
            order = List.copyOf(order);
        }

        Score score() {
            return Score.builder()
                    .beforeGifts(beforeGifts)
                    .total(total)
                    .negativeClaims(claims.negate())
                    .build();
        }
    }

    /**
     * Each return's claims with the claimants given; none where a dependant would go on a return barred from every
     * amount for them while another claimant may claim them, the claim then that one's (a survivor's s. 118(1)(b.1) in
     * the year the other parent dies, or s. 118.3(2)(a)(ii) read with s. 118(4)(b) and (c)).
     */
    private Optional<Map<PersonId, TaxpayerIncome>> optionFor(
            YearReturns returns, Context context, Claimants claimants) {
        return optionFor(returns, context, claimants, false);
    }

    private Optional<Map<PersonId, TaxpayerIncome>> optionFor(
            YearReturns returns, Context context, Claimants claimants, boolean beforeGifts) {
        var bars = bars(context, claimants);
        if (givenClaimBarred(context, claimants, bars) || claimLeftToAnother(context, claimants, bars)) {
            return Optional.empty();
        }
        var claimable = claimable(context, claimants, bars);
        var householdCandidates = candidates(context, claimants, bars);
        var choice = ClaimSelection.builder()
                .spouseClaim(claimants.spouseClaim())
                .donationClaimant(claimants.donationClaimant())
                .claimable(claimable)
                .eligibleClaim(claimants.eligibleClaim())
                .agreement(claimants.agreement())
                .entitledBy(bars.entitledBy())
                .build();
        var option = returnsWith(returns, context, choice, householdCandidates, beforeGifts);
        if (context.couple()) {
            withSpouseIncomesAsFiled(returns, option, claimants.spouseClaim(), context.transferOf());
        }
        return Optional.of(option);
    }

    /**
     * What bars a return from a dependant's amounts in one option.
     *
     * @param entitledBy by dependant, who is entitled to (b) for them: the eligible dependant's claimant, an agreement,
     *     or the caregiver amount's
     * @param caregiver whether a return is barred from the caregiver amount for a dependant
     * @param disability whether a return is barred from the disability amount transferred for a dependant
     */
    @Builder
    private record Bars(
            Map<Integer, PersonId> entitledBy,
            BiPredicate<ClaimedDependant, PersonId> caregiver,
            BiPredicate<ClaimedDependant, PersonId> disability) {

        Bars {
            entitledBy = Maps.copyOf(entitledBy);
        }
    }

    private static Bars bars(Context context, Claimants claimants) {
        var scope = DependantClaimants.Scope.of(context);
        var entitledBy = scope.eligibleDependantEntitlement(claimants.spouseClaim(), claimants.eligibleClaim());
        claimants.agreement().forEach((id, i) -> entitledBy.put(i, id));
        DependantClaimants.agreedByCaregiverAmount(context, claimants, entitledBy);
        // (b.1)(ii)(B)'s entitlement, s. 118(4)(a) set aside.
        var entitledAsIfNoFourA =
                scope.entitlementSettingAsideFourA(claimants.spouseClaim(), claimants.eligibleClaim());
        claimants.agreement().forEach((id, i) -> entitledAsIfNoFourA.put(i, id));
        return Bars.builder()
                .entitledBy(entitledBy)
                .caregiver((d, claimant) -> DependantClaimants.caregiverBarred(
                        d, claimant, context, claimants.spouseClaim(), entitledBy, entitledAsIfNoFourA))
                .disability((d, claimant) -> DependantClaimants.disabilityBarred(
                        d, getRequired(context.index(), d), claimant, context, claimants))
                .build();
    }

    /**
     * Whether a caregiver or disability amount given as claimed is barred on its return: it is filed only where the
     * return isn't barred from it, or where the bar is the claimant's own entitlement to (b) for an infirm adult that
     * declining a spouse amount left open gives them: s. 118(1)(e)'s excess is their caregiver amount then.
     */
    private static boolean givenClaimBarred(Context context, Claimants claimants, Bars bars) {
        return claimants.caregiverClaimedBy().entrySet().stream()
                        .anyMatch(e -> e.getValue().stream()
                                .anyMatch(d -> d.claimsGiven()
                                        && e.getKey().equals(d.caregiverClaimant())
                                        && bars.caregiver().test(d, e.getKey())
                                        && !DependantClaimants.excessForDeclinedSpouseAmount(
                                                context, claimants, d, e.getKey(), bars.entitledBy())))
                || claimants.disabilityClaimedBy().entrySet().stream()
                        .anyMatch(e -> e.getValue().stream()
                                .anyMatch(d -> d.claimsGiven()
                                        && e.getKey().equals(d.disabilityClaimant())
                                        && bars.disability().test(d, e.getKey())));
    }

    /** Whether a dependant not given would go on a return barred from the amount while another may claim it. */
    private static boolean claimLeftToAnother(Context context, Claimants claimants, Bars bars) {
        return leftToAnother(context, claimants.caregiverClaimedBy(), bars.caregiver())
                || leftToAnother(context, claimants.disabilityClaimedBy(), bars.disability());
    }

    private static boolean leftToAnother(
            Context context,
            Map<PersonId, List<ClaimedDependant>> claimedBy,
            BiPredicate<ClaimedDependant, PersonId> barred) {
        return claimedBy.entrySet().stream()
                .anyMatch(e -> e.getValue().stream()
                        .anyMatch(d -> !d.claimsGiven()
                                && barred.test(d, e.getKey())
                                && context.ids().stream()
                                        .anyMatch(o -> !o.equals(e.getKey())
                                                && d.claimants().contains(o)
                                                && !barred.test(d, o))));
    }

    /** Each return's dependants as it may claim them: its unused amounts (s. 118.8 B) hold only what it can deduct. */
    private static Map<PersonId, List<ClaimedDependant>> claimable(Context context, Claimants claimants, Bars bars) {
        var claimable = new HashMap<PersonId, List<ClaimedDependant>>();
        for (var id : context.ids()) {
            var caregiverSet = Collections.<ClaimedDependant>newSetFromMap(new IdentityHashMap<>());
            caregiverSet.addAll(claimants.caregiverClaimedBy().getOrDefault(id, List.of()));
            var disabilitySet = Collections.<ClaimedDependant>newSetFromMap(new IdentityHashMap<>());
            disabilitySet.addAll(claimants.disabilityClaimedBy().getOrDefault(id, List.of()));
            if (caregiverSet.isEmpty() && disabilitySet.isEmpty()) {
                continue;
            }
            var list = new ArrayList<ClaimedDependant>();
            for (var d : context.dependants()) {
                boolean wantsCaregiver = caregiverSet.contains(d);
                boolean wantsDisability = disabilitySet.contains(d);
                if (!wantsCaregiver && !wantsDisability) {
                    continue;
                }
                list.add(d.toBuilder()
                        .caregiverBarred(!wantsCaregiver || bars.caregiver().test(d, id))
                        .disabilityBarred(!wantsDisability || bars.disability().test(d, id))
                        .build());
            }
            claimable.put(id, list);
        }
        return claimable;
    }

    /** Each return with the option's claims, its province's per-dependant amounts on the returns its rule says. */
    private Map<PersonId, TaxpayerIncome> returnsWith(
            YearReturns returns,
            Context context,
            ClaimSelection choice,
            List<ProvincialTax.Candidate> householdCandidates,
            boolean beforeGifts) {
        var option = new LinkedHashMap<PersonId, TaxpayerIncome>();
        var unusedOf = context.unusedBy().apply(id -> ownClaims(context, choice, id));
        for (var id : context.ids()) {
            var other = context.ids().stream().filter(x -> !x.equals(id)).findFirst();
            var province = provinces.get(getRequired(context.incomes(), id).province());
            var candidates = ListUtils.union(
                    householdCandidates,
                    other
                            .flatMap(o -> spouseCandidate(id, o, context.incomes(), context.netIncome(), unusedOf))
                            .stream()
                            .toList());
            var provincialDependants = province.dependants(
                    returns.year(), id, context.household(), context.togetherOnDecember31(), candidates);
            option.put(id, claimsFor(context, choice, unusedOf, id, provincialDependants, beforeGifts));
        }
        return option;
    }

    /**
     * The option's returns worked, final and separate, with what a tie between options is settled on; none where it
     * leaves a separate return none of the claims given it.
     */
    private static Optional<Tried> weighed(
            YearReturns returns,
            SeparateReturns separate,
            Map<ClaimedDependant, Integer> index,
            Map<Way, Money> beforeGiftsOf,
            Claimants claimants,
            Map<PersonId, TaxpayerIncome> option) {
        var finalReturns = new LinkedHashMap<PersonId, PersonalTax>();
        option.forEach((id, income) -> finalReturns.put(id, returns.of(income)));
        var taxes = List.copyOf(finalReturns.values());
        Money separateTax = separate.tax(option, finalReturns);
        if (separateTax == null) {
            return Optional.empty();
        }
        Money total = taxes.stream()
                .map(PersonalTax::totalTax)
                .collect(Money.summing())
                .plus(separateTax);
        // Rank by total tax with given gifts; only strip ungiven gifts (chosen by LEAST_TAX)
        // when comparing tax before gifts.
        boolean anyUngivenGifts = option.values().stream()
                .anyMatch(i -> !i.elections().gifts().isGiven()
                        && i.claims().donations().isPositive());
        Money beforeGifts = anyUngivenGifts
                ? beforeGiftsOf
                        .computeIfAbsent(wayOf(index, claimants), _ -> withoutGifts(returns, option))
                        .plus(separateTax)
                : total;
        // The federal spouse and eligible dependant amounts claimed, with the caregiver amount's excess over them
        // (lines 30300, 30400 and 30425): an infirm spouse's (d) amount where (a) is nil is all line 30425 (s.
        // 118(1)(e)).
        Money claims = taxes.stream()
                .map(t -> t.federalCredits()
                        .spouse()
                        .plus(t.federalCredits().eligibleDependant())
                        .plus(t.federalCredits().caregiverEligibleDependant()))
                .collect(Money.summing());
        return Optional.of(Tried.builder()
                .option(option)
                .claimants(claimants)
                .total(total)
                .beforeGifts(beforeGifts)
                .claims(claims)
                .order(claimantOrder(List.copyOf(option.keySet()), claimants))
                .build());
    }

    /**
     * The spouse amount's options a given claim (line 30300) leaves: each given return claims it or doesn't as given,
     * the others as the options have them; a given claim no option makes is made.
     */
    static List<Set<PersonId>> asClaimed(
            List<PersonId> ids, Map<PersonId, TaxpayerIncome> incomes, List<Set<PersonId>> options) {
        if (ids.stream().allMatch(id -> getRequired(incomes, id).elections().claimsSpouseAmount() == null)) {
            return options;
        }
        Predicate<Set<PersonId>> allowed = option -> ids.stream().allMatch(id -> {
            var given = getRequired(incomes, id).elections().claimsSpouseAmount();
            return given == null || given == option.contains(id);
        });
        var kept = options.stream().filter(allowed).toList();
        if (!kept.isEmpty()) {
            return kept;
        }
        return List.of(ids.stream()
                .filter(id ->
                        Boolean.TRUE.equals(getRequired(incomes, id).elections().claimsSpouseAmount()))
                .collect(toSet()));
    }

    /** One person's return with an option's claims. */
    private static TaxpayerIncome claimsFor(
            Context context,
            ClaimSelection choice,
            Function<PersonId, Schedule2> unusedOf,
            PersonId id,
            TaxpayerIncome.ProvincialDependants provincialDependants,
            boolean beforeGifts) {
        var other = context.ids().stream().filter(x -> !x.equals(id)).findFirst();
        var income = getRequired(context.incomes(), id);
        Money donations = beforeGifts
                ? income.findGiftsClaimed().orElse(Money.ZERO)
                : income.findGiftsClaimed()
                        .orElseGet(() -> (id.equals(choice.donationClaimant()) ? context.donations() : Money.ZERO)
                                .plus(income.credits().ownGifts()));
        return income.withClaims(ownClaims(context, choice, id).toBuilder()
                .federalMedical(context.medical().federalFor(id))
                .provincialMedical(context.medical().provincialFor(id))
                .donations(donations)
                .claimsHouseholdDonations(
                        income.elections().gifts().isGiven() || (!beforeGifts && id.equals(choice.donationClaimant())))
                .provincialDependants(provincialDependants)
                .transferFromSpouseFederal(
                        other.map(o -> unusedOf.apply(o).federal()).orElse(Money.ZERO))
                .schedule2(other.map(o -> unusedOf.apply(o).federalLines()).orElse(null))
                .transferFromSpouseProvincial(
                        other.map(o -> unusedOf.apply(o).provincial()).orElse(Money.ZERO))
                .provincialSchedule2(
                        other.map(o -> unusedOf.apply(o).provincialLines()).orElse(null))
                // s. 122.6's cohabiting spouse at the end of the year, which s. 122.7(12)'s deeming keeps a deceased
                // one as for the workers benefit alone. Only set when the return's province can read it (e.g. a
                // provincial low-income credit), so returns without such a credit keep Claims.NONE and reuse
                // YearReturns' cache.
                .partnerAdjustedIncome(
                        context.readsPartnerIncome().contains(id)
                                ? other.map(context.adjustedIncome()::get).orElse(null)
                                : null)
                .partnerIncomeBeforeChildCare(
                        income.credits().childCareSupportingPerson()
                                ? other.map(context.beforeChildCare()::get).orElse(null)
                                : null)
                .build());
    }

    /**
     * An option's claims on a person's return for their spouse and dependants: what the credits before a transfer from
     * the spouse read, so what the person's own Schedule 2 is worked with ({@link #transferOf}).
     */
    private static TaxpayerIncome.Claims ownClaims(Context context, ClaimSelection choice, PersonId id) {
        var income = getRequired(context.incomes(), id);
        var provincialClaim = income.separateReturns().provincialClaim();
        boolean claimsSpouse = choice.spouseClaim().contains(id);
        Integer claimsEligible = choice.eligibleClaim().get(id);
        Integer agreedEligible = choice.agreement().get(id);
        // Claiming (b) or neither, the entitlement to (a) stands on its facts (supportsSpouse): a province's like
        // credits, asking only the entitlements, may take it under provincial tax law, and s. 118(1)(e) reads it.
        boolean entitledToSpouse = !claimsSpouse && context.spouseEntitled().contains(id);
        var dependants = choice.claimable().getOrDefault(id, List.of());
        var entitledBy = choice.entitledBy();
        if (provincialClaim == null
                && !claimsSpouse
                && claimsEligible == null
                && agreedEligible == null
                && !entitledToSpouse
                && dependants.isEmpty()
                && entitledBy.isEmpty()) {
            return TaxpayerIncome.Claims.NONE;
        }
        PersonId other = null;
        var ids = context.ids();
        for (int i = 0; i < ids.size(); i++) {
            var candidate = ids.get(i);
            if (!candidate.equals(id)) {
                other = candidate;
                break;
            }
        }
        List<ClaimedDependant> entitledEligibleDependants;
        List<ClaimedDependant> barredCaregivers;
        if (entitledBy.isEmpty()) {
            entitledEligibleDependants = List.of();
            barredCaregivers = List.of();
        } else {
            entitledEligibleDependants = entitledBy.entrySet().stream()
                    .filter(e -> e.getValue().equals(id) && !e.getKey().equals(claimsEligible))
                    .sorted(Map.Entry.comparingByKey())
                    .map(e -> context.dependants().get(e.getKey()))
                    .toList();
            barredCaregivers = entitledBy.entrySet().stream()
                    .filter(e -> e.getValue().equals(id) && !e.getKey().equals(claimsEligible))
                    .map(e -> context.dependants().get(e.getKey()))
                    .filter(d -> d.infirm() && d.age() >= context.adultFromAge())
                    .toList();
        }
        return TaxpayerIncome.Claims.builder()
                .provincialClaim(provincialClaim)
                .spouseIncome(
                        claimsSpouse && other != null
                                ? context.spouseIncome().apply(other).orElse(null)
                                : null)
                .infirmSpouseIncome(
                        claimsSpouse && other != null ? context.infirmIncome().apply(other) : null)
                .dependants(dependants)
                .eligibleDependant(
                        claimsEligible == null ? null : context.dependants().get(claimsEligible))
                .agreedEligibleDependant(
                        agreedEligible == null ? null : context.dependants().get(agreedEligible))
                .entitledSpouseIncome(
                        entitledToSpouse && other != null
                                ? context.spouseIncome().apply(other).orElse(null)
                                : null)
                .entitledInfirmSpouseIncome(
                        entitledToSpouse && other != null
                                ? context.infirmIncome().apply(other)
                                : null)
                .entitledEligibleDependants(entitledEligibleDependants)
                .barredCaregivers(barredCaregivers)
                .build();
    }

    /**
     * Each infirm dependant's caregiver amount (lines 30500, 30450) goes on one claimant's return, independent of who
     * claims their disability amount; on a tie, the first in the household's order (s. 118(4)(b.1)'s agreement).
     */
    private static List<Map<PersonId, List<ClaimedDependant>>> caregiverClaims(
            List<PersonId> ids, List<ClaimedDependant> dependants, int adultFromAge) {
        List<Map<PersonId, List<ClaimedDependant>>> options = List.of(Map.of());
        for (var dependant : dependants) {
            if (!dependant.infirm()) {
                continue;
            }
            if (!dependant.claimsGiven()
                    && dependant.age() < adultFromAge
                    && !dependant.type().isChild()) {
                continue;
            }
            var claimants = dependant.claimsGiven()
                    ? ids.stream()
                            .filter(id -> id.equals(dependant.caregiverClaimant()))
                            .toList()
                    : ids.stream().filter(dependant.claimants()::contains).toList();
            if (claimants.isEmpty()) {
                continue;
            }
            var next = new ArrayList<Map<PersonId, List<ClaimedDependant>>>();
            for (var claims : options) {
                for (var claimant : claimants) {
                    var claim = new HashMap<>(claims);
                    claim.merge(claimant, List.of(dependant), ListUtils::union);
                    next.add(claim);
                }
            }
            options = next;
        }
        return options;
    }

    /**
     * Each DTC-eligible dependant's transferred disability amount (line 31800, s. 118.3(2)) goes on one claimant's
     * return, independent of who claims their caregiver amount.
     */
    private static List<Map<PersonId, List<ClaimedDependant>>> disabilityClaims(
            List<PersonId> ids, List<ClaimedDependant> dependants) {
        List<Map<PersonId, List<ClaimedDependant>>> options = List.of(Map.of());
        for (var dependant : dependants) {
            if (!dependant.disabilityTaxCredit()) {
                continue;
            }
            var claimants = dependant.claimsGiven()
                    ? ids.stream()
                            .filter(id -> id.equals(dependant.disabilityClaimant()))
                            .toList()
                    : ids.stream().filter(dependant.claimants()::contains).toList();
            if (claimants.isEmpty()) {
                continue;
            }
            var next = new ArrayList<Map<PersonId, List<ClaimedDependant>>>();
            for (var claims : options) {
                for (var claimant : claimants) {
                    var claim = new HashMap<>(claims);
                    claim.merge(claimant, List.of(dependant), ListUtils::union);
                    next.add(claim);
                }
            }
            options = next;
        }
        return options;
    }

    /**
     * The household's dependants, for a province's rule for what it gives per dependant, with who claims for them:
     * each with whether someone in the household is entitled to the amount for an eligible dependant for them, and to
     * their disability amount transferred (s. 118.3(2), {@code disabilityBarred} none's).
     */
    private static List<ProvincialTax.Candidate> candidates(Context context, Claimants claimants, Bars bars) {
        var ids = context.ids();
        var dependants = context.dependants();
        var scope = DependantClaimants.Scope.of(context);
        var candidates = new ArrayList<ProvincialTax.Candidate>();
        for (int i = 0; i < dependants.size(); i++) {
            var dependant = dependants.get(i);
            candidates.add(ProvincialTax.Candidate.builder()
                    .dependant(dependant.toBuilder()
                            .eligibleDependantEntitled(scope.mayClaimEligible(
                                    dependant, i, claimants.spouseClaim(), claimants.eligibleClaim()))
                            .disabilityTransferEntitled(dependant.disabilityTaxCredit()
                                    && ids.stream()
                                            .anyMatch(
                                                    id -> dependant.claimants().contains(id)
                                                            && !bars.disability()
                                                                    .test(dependant, id)))
                            .build())
                    .claiming(DependantClaimants.claiming(
                            context, claimants, dependant, i, bars.caregiver(), bars.disability()))
                    .build());
        }
        return candidates;
    }

    /**
     * A spouse whose disability amount is among what they transfer, for a province that counts them as a dependant
     * of the receiver's.
     */
    private static Optional<ProvincialTax.Candidate> spouseCandidate(
            PersonId receiver,
            PersonId spouse,
            Map<PersonId, TaxpayerIncome> incomes,
            Map<PersonId, Money> netIncome,
            Function<PersonId, Schedule2> unusedOf) {
        var income = getRequired(incomes, spouse);
        if (!claimsOwnDisability(income) || !unusedOf.apply(spouse).provincial().isPositive()) {
            return Optional.empty();
        }
        return Optional.of(ProvincialTax.Candidate.builder()
                .dependant(spouseDependant(receiver, income, getRequired(netIncome, spouse)))
                .claiming(List.of(receiver))
                .build());
    }

    /**
     * What a tie between options is settled on: no s. 118(4)(b) agreement before one, so a tie keeps the plain claims;
     * then who claims the spouse amount, then who claims the amount for an eligible dependant and for which (their
     * places in the household and in the dependants), and who an agreement gives one to.
     */
    private static List<Integer> claimantOrder(List<PersonId> ids, Claimants claimants) {
        var order = new ArrayList<Integer>();
        order.add(claimants.agreement().size());
        ids.stream().filter(claimants.spouseClaim()::contains).forEach(id -> order.add(ids.indexOf(id)));
        order.add(-1);
        for (var claim : List.of(claimants.eligibleClaim(), claimants.agreement())) {
            for (var id : ids) {
                var dependant = claim.get(id);
                if (dependant != null) {
                    order.add(ids.indexOf(id));
                    order.add(dependant);
                }
            }
            order.add(-1);
        }
        return order;
    }

    /** Lexicographic comparator for {@link #claimantOrder}. */
    private static int compareOrder(List<Integer> a, List<Integer> b) {
        int n = Math.min(a.size(), b.size());
        for (int i = 0; i < n; i++) {
            int cmp = Integer.compare(a.get(i), b.get(i));
            if (cmp != 0) {
                return cmp;
            }
        }
        return Integer.compare(a.size(), b.size());
    }

    /**
     * Each one's spouse's income as the spouse's return in the option computes it, with the s. 20(12) deduction its
     * claims leave them, which the return with no claims needn't share: s. 118(1)(a)'s C.1 and (d)'s E for the one
     * claiming the spouse amount, s. 122.6's adjusted income, which a province's credit may read, and the net income a
     * province's rule for dependants orders the two by. Each return reads the other's, so it is found as a fixed point,
     * the returns worked in turn, each on the other's as last worked (two s. 20(12) claims in cents each seeking
     * equality with the other would otherwise swap a cent round after round). What the spouse transfers (s. 118.8) is
     * on their return as filed too.
     *
     * <p>Where both returns' incomes move, the fixed point settles each one's reading of the other's to the cent,
     * which can leave each counting the dependants of an order the incomes as filed don't bear out (each reading itself
     * not above the other, the two equal to the cent). The order is then decided for the two together: each
     * return's dependants fixed at the order the incomes as filed give, then at the reverse, the first whose returns
     * bear it out kept. Where neither is, the incomes as filed may be equal within the rounds' precision, the boundary
     * of the order, the least deduction past the flip the credits' room covers (docs/model/personal-tax.md, Foreign
     * tax s. 20(12) at flips and AMT): the option is kept where each return counts the dependants of equal incomes,
     * else the returns with those fixed where their incomes are equal; otherwise it throws. A fixed order whose rounds
     * don't settle
     * isn't borne out.
     */
    private static void withSpouseIncomesAsFiled(
            YearReturns returns,
            Map<PersonId, TaxpayerIncome> option,
            Set<PersonId> spouseClaim,
            TransferOf transferOf) {
        if (option.values().stream()
                .noneMatch(i -> i.lines().foreignNonBusinessTaxPaid().isPositive())) {
            return;
        }
        if (!settle(returns, option, spouseClaim, transferOf)) {
            throw new IllegalStateException("the spouses' incomes as filed didn't settle in " + SPOUSE_INCOME_ROUNDS
                    + " rounds: " + option.keySet());
        }
        if (readAsFiled(returns, option, option)) {
            return;
        }
        for (var order : List.of(Order.AS_FILED, Order.REVERSED)) {
            var fixed = withDependantsFixed(returns, option, order);
            if (settle(returns, fixed, spouseClaim, transferOf) && readAsFiled(returns, option, fixed)) {
                option.putAll(fixed);
                return;
            }
        }
        if (atEqualIncomes(returns, option) && countsAtEqualIncomes(returns, option)) {
            return;
        }
        var equal = withDependantsFixed(returns, option, Order.EQUAL);
        if (settle(returns, equal, spouseClaim, transferOf) && atEqualIncomes(returns, equal)) {
            option.putAll(equal);
            return;
        }
        throw new IllegalStateException(
                "no order of the spouses' incomes as filed bears out the dependants each return counts: "
                        + option.keySet());
    }

    /** Whether the spouses' incomes as filed are equal, to the fixed point's precision. */
    private static boolean atEqualIncomes(YearReturns returns, Map<PersonId, TaxpayerIncome> option) {
        var incomes = option.values().stream()
                .map(income -> returns.of(income).netIncome())
                .toList();
        return settled(incomes.getFirst(), incomes.getLast());
    }

    /** Whether each return counts the dependants its province's rule gives where the spouse's income equals its own. */
    private static boolean countsAtEqualIncomes(YearReturns returns, Map<PersonId, TaxpayerIncome> option) {
        return option.values().stream().allMatch(income -> {
            var dependants = income.claims().provincialDependants();
            Money own = returns.of(income).netIncome();
            return dependants.at(own).equals(Order.EQUAL.read(dependants, own, own));
        });
    }

    /** At which incomes a return's dependants are read: its own and its spouse's as filed, or as the order puts them. */
    private enum Order {
        AS_FILED,
        REVERSED,
        EQUAL;

        List<ClaimedDependant> read(TaxpayerIncome.ProvincialDependants dependants, Money own, Money spouse) {
            return switch (this) {
                case AS_FILED -> dependants.withSpouseIncome(spouse).at(own);
                case REVERSED -> dependants.withSpouseIncome(own).at(spouse);
                case EQUAL -> dependants.withSpouseIncome(own).at(own);
            };
        }
    }

    /** The option with each return's dependants fixed at the order given, on the returns as {@code option} files them. */
    private static Map<PersonId, TaxpayerIncome> withDependantsFixed(
            YearReturns returns, Map<PersonId, TaxpayerIncome> option, Order order) {
        var ids = List.copyOf(option.keySet());
        var fixed = new LinkedHashMap<PersonId, TaxpayerIncome>();
        for (var id : ids) {
            var income = getRequired(option, id);
            var dependants = income.claims().provincialDependants();
            if (dependants.spouseIncome() == null) {
                fixed.put(id, income);
                continue;
            }
            Money own = returns.of(income).netIncome();
            Money spouse = returns.of(getRequired(option, ids.get(1 - ids.indexOf(id))))
                    .netIncome();
            fixed.put(
                    id,
                    income.withClaims(income.claims()
                            .withProvincialDependants(
                                    TaxpayerIncome.ProvincialDependants.of(order.read(dependants, own, spouse)))));
        }
        return fixed;
    }

    /** The spouses' incomes as filed, as a fixed point (withSpouseIncomesAsFiled); false where the rounds run out. */
    private static boolean settle(
            YearReturns returns,
            Map<PersonId, TaxpayerIncome> option,
            Set<PersonId> spouseClaim,
            TransferOf transferOf) {
        var ids = List.copyOf(option.keySet());
        boolean settled = false;
        for (int round = 0; !settled && round < SPOUSE_INCOME_ROUNDS; round++) {
            settled = true;
            for (var id : ids) {
                var spouse = ids.get(1 - ids.indexOf(id));
                if (!getRequired(option, spouse)
                        .lines()
                        .foreignNonBusinessTaxPaid()
                        .isPositive()) {
                    continue;
                }
                var spouseReturn = returns.of(getRequired(option, spouse));
                Money income = spouseReturn.adjustedIncome();
                var claims = getRequired(option, id).claims();
                Money partner = claims.partnerAdjustedIncome();
                Money spouseIncome = spouseClaim.contains(id) ? claims.spouseIncome() : null;
                Money entitledSpouseIncome = claims.entitledSpouseIncome();
                Money orderedBy = claims.provincialDependants().spouseIncome();
                var transfer = transferOf.of(spouse, getRequired(option, spouse).claims(), spouseReturn);
                if ((partner == null || settled(partner, income))
                        && (spouseIncome == null || settled(spouseIncome, income))
                        && (entitledSpouseIncome == null || settled(entitledSpouseIncome, income))
                        && (orderedBy == null || settled(orderedBy, spouseReturn.netIncome()))
                        && settled(claims.transferFromSpouseFederal(), transfer.federal())
                        && settled(claims.transferFromSpouseProvincial(), transfer.provincial())) {
                    continue;
                }
                settled = false;
                var next = claims.toBuilder()
                        .transferFromSpouseFederal(transfer.federal())
                        .transferFromSpouseProvincial(transfer.provincial())
                        .partnerAdjustedIncome(partner == null ? null : income)
                        .provincialDependants(
                                orderedBy == null
                                        ? claims.provincialDependants()
                                        : claims.provincialDependants().withSpouseIncome(spouseReturn.netIncome()))
                        .partnerIncomeBeforeChildCare(
                                claims.partnerIncomeBeforeChildCare() == null
                                        ? null
                                        : returns.of(getRequired(option, spouse))
                                                .incomeBeforeChildCare());
                if (spouseIncome != null) {
                    next.spouseIncome(income).infirmSpouseIncome(claims.infirmSpouseIncome() == null ? null : income);
                }
                if (entitledSpouseIncome != null) {
                    next.entitledSpouseIncome(income)
                            .entitledInfirmSpouseIncome(claims.entitledInfirmSpouseIncome() == null ? null : income);
                }
                option.put(id, getRequired(option, id).withClaims(next.build()));
            }
        }
        return settled;
    }

    /**
     * Whether each return of {@code filed} counts the dependants its income as filed gives against the spouse's as
     * filed, by the province's rule as {@code asRead} holds it.
     */
    private static boolean readAsFiled(
            YearReturns returns, Map<PersonId, TaxpayerIncome> asRead, Map<PersonId, TaxpayerIncome> filed) {
        var ids = List.copyOf(filed.keySet());
        for (var id : ids) {
            var dependants = getRequired(asRead, id).claims().provincialDependants();
            if (dependants.spouseIncome() == null) {
                continue;
            }
            var income = getRequired(filed, id);
            Money own = returns.of(income).netIncome();
            Money spouse =
                    returns.of(getRequired(filed, ids.get(1 - ids.indexOf(id)))).netIncome();
            var counted = income.claims().provincialDependants().at(own);
            if (!counted.equals(dependants.withSpouseIncome(spouse).at(own))) {
                return false;
            }
        }
        return true;
    }

    /**
     * A spouse's unused amounts (Schedule 2) by the claims their return makes, of which it reads {@link #ownClaims}',
     * on their return as {@code filed} computes it, or with those claims alone where it's null.
     */
    @FunctionalInterface
    interface TransferOf {
        Schedule2 of(PersonId id, TaxpayerIncome.Claims claims, @Nullable PersonalTax filed);
    }

    private static boolean settled(Money read, Money asFiled) {
        return read.equals(asFiled);
    }

    /** The household's tax on the option's returns worked without ungiven gifts claimed (given gifts stand). */
    private static Money withoutGifts(YearReturns returns, Map<PersonId, TaxpayerIncome> option) {
        return option.values().stream()
                .map(i -> returns.of(
                                i.elections().gifts().isGiven()
                                        ? i
                                        : i.withClaims(i.claims().withDonations(Money.ZERO)))
                        .totalTax())
                .collect(Money.summing());
    }

    /**
     * Whether the spouse's return claims some of their own s. 118.3(1) amount in the province (its s. 9(12)): only then
     * can what they transfer hold some of it, as a province's rule for a spouse as its dependant asks. A final return
     * leaving it all to the separate return of rights or things (s. 118.93) claims none.
     */
    private static boolean claimsOwnDisability(TaxpayerIncome spouse) {
        Money claimed = spouse.separateReturns().provincialLineCaps().disability();
        var credits = spouse.credits();
        return credits.disability()
                && !Boolean.FALSE.equals(credits.claimsDisabilityAmount())
                && (claimed == null || claimed.isPositive());
    }

    private static ClaimedDependant spouseDependant(PersonId receiver, TaxpayerIncome spouse, Money spouseNetIncome) {
        return ClaimedDependant.builder()
                .age(spouse.age())
                .disabilityTaxCredit(true)
                .netIncome(spouseNetIncome)
                .claimants(Set.of(receiver))
                .spouse(true)
                .build();
    }

    /**
     * The larger of what claiming the spouse amount gives on the federal credits and on the province's: nothing on
     * both returns, and a claim changes neither.
     */
    private Money spouseClaim(
            Year year,
            InflationIndex inflation,
            Province province,
            Money claimantIncome,
            Money spouseIncome,
            @Nullable Money infirmSpouseIncome) {
        return Schedule1.spouseClaim(
                        federalTables.forYear(year, inflation), claimantIncome, spouseIncome, infirmSpouseIncome)
                .max(provinces
                        .get(province)
                        .spouseClaim(year, inflation, claimantIncome, spouseIncome, infirmSpouseIncome));
    }
}
