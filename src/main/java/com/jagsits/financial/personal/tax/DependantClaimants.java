package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static com.jagsits.financial.personal.tax.HouseholdClaims.PROVINCIAL_CLAIM_UNFILEABLE;

import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.HouseholdClaims.Claimants;
import com.jagsits.financial.personal.tax.HouseholdClaims.Context;
import com.jagsits.financial.personal.tax.HouseholdClaims.SeparateReturns;
import java.util.*;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;

/**
 * Who of the household may claim each dependant's amounts, and who is entitled to them, as the law settles it before
 * any choice: the amount for an eligible dependant (s. 118(1)(b), (4)), the caregiver amount (s. 118(1)(b.1), (d)), a
 * dependant's disability amount transferred (s. 118.3(2)), and the agreements s. 118(4)(b) lets the claimants make;
 * with the refusals of the given claims these rules bar. {@link HouseholdClaims} chooses among them, each option's
 * claimants a {@link HouseholdClaims.Claimants}.
 */
final class DependantClaimants {

    private DependantClaimants() {}

    /**
     * Household facts shared across dependant-entitlement checks, allocated once per household or refusal pass.
     */
    @RequiredArgsConstructor
    static final class Scope {

        private final List<PersonId> ids;
        private final Map<PersonId, TaxpayerIncome> incomes;
        private final boolean couple;
        private final List<ClaimedDependant> dependants;
        private final int adultFromAge;

        static Scope of(Context context) {
            return new Scope(
                    context.ids(), context.incomes(), context.couple(), context.dependants(), context.adultFromAge());
        }

        /**
         * s. 118(1)(b), (4): the one claiming it; else, of those who may ({@link
         * DependantClaimants#withoutSpouseAtSomeTime}), don't
         * claim the spouse amount ((b)'s opening words), and haven't claimed (b) for another dependant (s. 118(4)(a),
         * confirmed by s. 118(1)(b.1)(ii)(B)(I) and Folio S1-F4-C2 ¶2.69: claiming (b) for one person ends entitlement
         * to deduct (b) for another), the one for whom they qualify where only one does (s. 118(4)(b): two or more who
         * would be are allowed it only by agreeing, which the search tries as either one's claim).
         */
        Map<Integer, PersonId> eligibleDependantEntitlement(
                Set<PersonId> spouseClaim, Map<PersonId, Integer> eligibleClaim) {
            var entitled = new HashMap<Integer, PersonId>();
            eligibleClaim.forEach((id, i) -> entitled.put(i, id));
            for (int i = 0; i < dependants.size(); i++) {
                if (entitled.containsKey(i)) {
                    continue;
                }
                var dependant = dependants.get(i);
                var may = ids.stream()
                        .filter(id -> !spouseClaim.contains(id)
                                && !eligibleClaim.containsKey(id)
                                && withoutSpouseAtSomeTime(getRequired(incomes, id), couple)
                                && qualifies(dependant, id, adultFromAge))
                        .toList();
                if (may.size() == 1) {
                    entitled.put(i, may.getFirst());
                }
            }
            return entitled;
        }

        /**
         * {@link #eligibleDependantEntitlement} as s. 118(1)(b.1)(ii)(B) reads it, for a child's caregiver amount: s.
         * 118(4)(a) set aside, so one claiming (b) for another person may still be the one entitled to (b) for the
         * child, and two who may are allowed it only by agreeing (s. 118(4)(b), which (ii)(B) leaves standing).
         */
        Map<Integer, PersonId> entitlementSettingAsideFourA(
                Set<PersonId> spouseClaim, Map<PersonId, Integer> eligibleClaim) {
            var entitled = new HashMap<Integer, PersonId>();
            eligibleClaim.forEach((id, i) -> entitled.put(i, id));
            for (int i = 0; i < dependants.size(); i++) {
                if (entitled.containsKey(i)) {
                    continue;
                }
                var dependant = dependants.get(i);
                var may = ids.stream()
                        .filter(id -> !spouseClaim.contains(id)
                                && withoutSpouseAtSomeTime(getRequired(incomes, id), couple)
                                && qualifies(dependant, id, adultFromAge))
                        .toList();
                if (may.size() == 1) {
                    entitled.put(i, may.getFirst());
                }
            }
            return entitled;
        }

        /**
         * The agreements s. 118(4)(b) allows two or more otherwise entitled to the amount for an eligible dependant for
         * the same person, neither claiming it on a final return, that it is the one filing a separate return of rights
         * or things', for that return to claim it (s. 70(2)(c)): none, or for each such filer one such dependant, each
         * dependant agreed once. One claiming the spouse amount, or one of a couple whose spouse claims an eligible
         * dependant (the same domestic establishment), isn't entitled. The agreement makes the filer the one entitled,
         * so it bars the others' amounts that entitlement bars (s. 118(4)(c), (1)(b.1)(ii)), which the option's returns
         * work.
         */
        List<Map<PersonId, Integer>> agreements(
                Set<PersonId> spouseClaim, Map<PersonId, Integer> eligibleClaim, SeparateReturns separate) {
            var agreements = new ArrayList<Map<PersonId, Integer>>();
            agreements.add(Map.of());
            for (var id : separate.filers()) {
                if (!incomes.containsKey(id)
                        || spouseClaim.contains(id)
                        || !withoutSpouseAtSomeTime(getRequired(incomes, id), couple)
                        || (couple && eligibleClaim.keySet().stream().anyMatch(o -> !o.equals(id)))) {
                    continue;
                }
                var withAgreement = new ArrayList<Map<PersonId, Integer>>();
                for (var agreed : agreements) {
                    for (int i = 0; i < dependants.size(); i++) {
                        var dependant = dependants.get(i);
                        int index = i;
                        if (eligibleClaim.containsValue(i)
                                || agreed.containsValue(i)
                                || !qualifies(dependant, id, adultFromAge)
                                || ids.stream()
                                        .noneMatch(o -> !o.equals(id)
                                                && !spouseClaim.contains(o)
                                                && withoutSpouseAtSomeTime(getRequired(incomes, o), couple)
                                                && qualifies(dependants.get(index), o, adultFromAge))) {
                            continue;
                        }
                        var more = new HashMap<>(agreed);
                        more.put(id, i);
                        withAgreement.add(more);
                    }
                }
                agreements.addAll(withAgreement);
            }
            var given = agreements.stream()
                    .filter(agreement -> asGiven(agreement, incomes, dependants))
                    .toList();
            // A separate return's given claim for a dependant another may claim is its agreement (s. 118(4)(b)): where
            // it can be made, the ways without it are not the claim given.
            return given.stream()
                    .filter(agreement -> separate.filers().stream().allMatch(id -> {
                        var named = namedOnSeparateReturn(id, incomes, dependants);
                        return named < 0
                                || Integer.valueOf(named).equals(agreement.get(id))
                                || given.stream()
                                        .noneMatch(a -> Integer.valueOf(named).equals(a.get(id)));
                    }))
                    .toList();
        }

        /**
         * Someone entitled to the amount for an eligible dependant for the dependant at {@code index} (s. 118(1)(b):
         * claiming it for them, or without a spouse at some time, not claiming the spouse amount, not claiming (b) for
         * another person under s. 118(4)(a), and qualifying for them): an entitlement for any one person bars every s.
         * 118(1)(d) for them (s. 118(4)(c)).
         */
        boolean mayClaimEligible(
                ClaimedDependant dependant,
                int index,
                Set<PersonId> spouseClaim,
                Map<PersonId, Integer> eligibleClaim) {
            return eligibleClaim.containsValue(index)
                    || ids.stream()
                            .anyMatch(id -> !spouseClaim.contains(id)
                                    && !eligibleClaim.containsKey(id)
                                    && withoutSpouseAtSomeTime(getRequired(incomes, id), couple)
                                    && qualifies(dependant, id, adultFromAge));
        }

        /**
         * Whether {@code id}'s separate return of rights or things is entitled to (b) for the dependant at {@code
         * index} in the option (s. 70(2)(c) gives it the deductions "to which the taxpayer was entitled"): it claims
         * (b) for them, or, no one else claiming it for them, {@code id} may, as the one who may or by s. 118(4)(b)'s
         * agreement ({@link #agreements}): without a spouse at some time, claiming the spouse amount on neither return,
         * qualifying for them, deducting (b) for no other person (s. 118(4)(a): the separate return's own where it
         * makes a claim of (a) or (b), else the final return's), and, of a couple, their spouse claiming (b) for no one
         * (the same domestic establishment).
         */
        private boolean separateReturnEntitled(
                int index, PersonId id, Set<PersonId> spouseClaim, Map<PersonId, Integer> eligibleClaim) {
            var dependant = dependants.get(index);
            if (id.equals(dependant.rightsOrThingsClaimant())) {
                return true;
            }
            var income = getRequired(incomes, id);
            boolean claimsBForAnother = IntStream.range(0, dependants.size())
                    .anyMatch(i -> i != index && id.equals(dependants.get(i).rightsOrThingsClaimant()));
            boolean separateClaims =
                    claimsBForAnother || income.separateReturns().claimsSpouseAmount() != null;
            var finalClaim = eligibleClaim.get(id);
            boolean finalClaimsThem = finalClaim != null && finalClaim == index;
            boolean claimedByAnother = eligibleClaim.entrySet().stream()
                    .anyMatch(e -> e.getValue() == index && !e.getKey().equals(id));
            return !claimedByAnother
                    && dependant.rightsOrThingsClaimant() == null
                    && !spouseClaim.contains(id)
                    && !Boolean.TRUE.equals(income.separateReturns().claimsSpouseAmount())
                    && (separateClaims ? !claimsBForAnother : finalClaim == null || finalClaimsThem)
                    && withoutSpouseAtSomeTime(income, couple)
                    && qualifies(dependant, id, adultFromAge)
                    && !(couple && eligibleClaim.keySet().stream().anyMatch(o -> !o.equals(id)));
        }

        /**
         * {@link #eligibleDependantEntitlement} with the agreements the dependants' given caregiver amounts for a child
         * make ({@link DependantClaimants#agreedByCaregiverAmount}): who is entitled to (b) for each, as a province's
         * amount for an
         * eligible dependant reads it.
         */
        private Map<Integer, PersonId> entitlement(Set<PersonId> spouseClaim, Map<PersonId, Integer> eligibleClaim) {
            var entitled = eligibleDependantEntitlement(spouseClaim, eligibleClaim);
            boolean togetherOnDecember31 = couple
                    && incomes.values().stream().noneMatch(i -> i.status().diesBeforeYearEnd());
            boolean bothParentsAllYear = childWithBothParentsAllYear(incomes, togetherOnDecember31);
            CaregiverAgreement agreement = null;
            for (int i = 0; i < dependants.size(); i++) {
                var dependant = dependants.get(i);
                var claimant = dependant.caregiverClaimant();
                if (claimant != null) {
                    if (agreement == null) {
                        agreement = new CaregiverAgreement(
                                incomes,
                                couple,
                                bothParentsAllYear,
                                adultFromAge,
                                spouseClaim,
                                eligibleClaim,
                                Map.of());
                    }
                    agreement.record(entitled, i, dependant, claimant);
                }
            }
            return entitled;
        }

        /**
         * The caregiver and disability amounts given as claimed that no option can file (s. 118(4)(c), (1)(b.1)(ii), s.
         * 118.3(2)(a)(ii)).
         */
        List<Refusal> dependantClaimsBarred(
                List<Set<PersonId>> spouseClaims, List<Map<PersonId, Integer>> eligibleClaims) {
            var errors = new ArrayList<Refusal>();
            boolean togetherOnDecember31 = couple
                    && incomes.values().stream().noneMatch(i -> i.status().diesBeforeYearEnd());
            boolean bothParentsAllYear = childWithBothParentsAllYear(incomes, togetherOnDecember31);
            var spouseOptions = HouseholdClaims.asClaimed(ids, incomes, spouseClaims);
            for (int j = 0; j < dependants.size(); j++) {
                var dependant = dependants.get(j);
                if (!dependant.claimsGiven()) {
                    continue;
                }
                int idx = j;
                var cg = dependant.caregiverClaimant();
                if (cg != null) {
                    boolean anyAllowed = false;
                    for (var spouseClaim : spouseOptions) {
                        for (var eligibleClaim : eligibleClaims) {
                            if (eligibleClaim.keySet().stream().anyMatch(spouseClaim::contains)) {
                                continue;
                            }
                            boolean adult = dependant.age() >= adultFromAge;
                            var entitled = (adult
                                            ? eligibleDependantEntitlement(spouseClaim, eligibleClaim)
                                            : entitlementSettingAsideFourA(spouseClaim, eligibleClaim))
                                    .get(idx);
                            boolean barred = adult
                                    ? entitled != null
                                    : !bothParentsAllYear
                                            && ((entitled != null && !entitled.equals(cg))
                                                    || spouseClaim.contains(cg)
                                                    || !withoutSpouseAtSomeTime(getRequired(incomes, cg), couple)
                                                    || !qualifies(dependant, cg, adultFromAge));
                            if (!barred) {
                                anyAllowed = true;
                                break;
                            }
                        }
                        if (anyAllowed) {
                            break;
                        }
                    }
                    if (!anyAllowed) {
                        errors.add(Refusal.of(
                                RefusedField.dependant(j, RefusedField.DependantClaim.CAREGIVER_CLAIMANT_ID),
                                "must be one the amount for an eligible dependant's entitlement doesn't bar from the"
                                        + " caregiver amount (s. 118(4)(c), (1)(b.1)(ii)): the one entitled has line 30425"
                                        + " instead"));
                    }
                }
                var dis = dependant.disabilityClaimant();
                if (dis != null) {
                    boolean anyAllowed = false;
                    for (var spouseClaim : spouseOptions) {
                        for (var eligibleClaim : eligibleClaims) {
                            if (eligibleClaim.keySet().stream().anyMatch(spouseClaim::contains)) {
                                continue;
                            }
                            boolean otherB = eligibleClaim.entrySet().stream()
                                            .anyMatch(e -> e.getValue() == idx
                                                    && !e.getKey().equals(dis))
                                    || (dependant.rightsOrThingsClaimant() != null
                                            && !dependant
                                                    .rightsOrThingsClaimant()
                                                    .equals(dis));
                            boolean adultIneligible = dependant.age() > adultFromAge
                                    && !dependant.type().isEligibleDependantAtAnyAge()
                                    && !dependant.infirm();
                            boolean canViaB = dependant.claimants().contains(dis)
                                    && dependant.type().isRelated()
                                    && (dependant.type().isEligibleDependantAtAnyAge()
                                            || dependant.age() <= adultFromAge
                                            || dependant.infirm());
                            boolean canViaD =
                                    dependant.infirm() && !mayClaimEligible(dependant, idx, spouseClaim, eligibleClaim);
                            if (!otherB && !adultIneligible && (canViaB || canViaD)) {
                                anyAllowed = true;
                                break;
                            }
                        }
                        if (anyAllowed) {
                            break;
                        }
                    }
                    if (!anyAllowed) {
                        errors.add(Refusal.of(
                                RefusedField.dependant(j, RefusedField.DependantClaim.DISABILITY_CLAIMANT_ID),
                                "must be a claimant who claimed or could have claimed s. 118(1)(b) or (d) for them (s."
                                        + " 118.3(2)(a)(ii), read with s. 118(4)(b) and (c))"));
                    }
                }
            }
            return errors;
        }
    }

    /** The dependant whose claims name {@code id}'s separate return's amount for them, given; -1 where none. */
    private static int namedOnSeparateReturn(
            PersonId id, Map<PersonId, TaxpayerIncome> incomes, List<ClaimedDependant> dependants) {
        if (!incomes.containsKey(id)
                || getRequired(incomes, id).separateReturns().claimsSpouseAmount() == null) {
            return -1;
        }
        for (int i = 0; i < dependants.size(); i++) {
            if (id.equals(dependants.get(i).rightsOrThingsClaimant())) {
                return i;
            }
        }
        return -1;
    }

    /**
     * An agreement as the separate returns' given claims have it: one whose claim is given agrees only to the
     * dependant it claims the amount for (s. 118(4)(b)).
     */
    private static boolean asGiven(
            Map<PersonId, Integer> agreement,
            Map<PersonId, TaxpayerIncome> incomes,
            List<ClaimedDependant> dependants) {
        for (var agreed : agreement.entrySet()) {
            var id = agreed.getKey();
            if (getRequired(incomes, id).separateReturns().claimsSpouseAmount() != null
                    && !id.equals(dependants.get(agreed.getValue()).rightsOrThingsClaimant())) {
                return false;
            }
        }
        return true;
    }

    /**
     * Whether {@code id} could be entitled to the amount for an eligible dependant (s. 118(1)(b)) for a dependant, were
     * they not to claim the spouse amount: the entitlement a claim of nil ends ((b)'s opening words), lifting its bar
     * on another's caregiver amount for an infirm one (s. 118(4)(c)) and leaving another who may claim (b) for the same
     * person the one entitled to it, with no agreement needed (s. 118(4)(b)).
     */
    static boolean mayBeEntitled(
            TaxpayerIncome income, PersonId id, boolean couple, List<ClaimedDependant> dependants, int adultFromAge) {
        return withoutSpouseAtSomeTime(income, couple)
                && dependants.stream().anyMatch(d -> qualifies(d, id, adultFromAge));
    }

    /** ITA s. 118(1)(b)(ii): one of their claimants, who may be an eligible dependant ({@link #mayBeEligibleDependant}). */
    static boolean qualifies(ClaimedDependant dependant, PersonId id, int adultFromAge) {
        var eligible = dependant.eligibleDependantClaimants();
        return (eligible == null ? dependant.claimants() : eligible).contains(id)
                && mayBeEligibleDependant(dependant, adultFromAge);
    }

    /**
     * ITA s. 118(1)(b)(ii)(C), (D): related, and a parent or grandparent, under 18 at some time in the year (their age
     * reached in it 18 or less) or infirm.
     */
    static boolean mayBeEligibleDependant(ClaimedDependant dependant, int adultFromAge) {
        return dependant.type().isRelated()
                && (dependant.type().isEligibleDependantAtAnyAge()
                        || dependant.age() <= adultFromAge
                        || dependant.infirm());
    }

    /**
     * Barred on {@code id}'s return by the entitlements to the amount for an eligible dependant: an adult's caregiver
     * amount wherever anyone is entitled to (b) for them (s. 118(4)(c); the one entitled has s. 118(1)(e)'s excess
     * instead). A child's (s. 118(1)(b.1)) wherever (i) fails ({@link #childWithBothParentsAllYear}), (ii) being only
     * through (b): for one who neither may nor could deduct (b) for the child (claiming the spouse amount, (b)'s opening
     * words; never without a spouse they live with in the year; not qualifying), and for anyone but the one entitled to
     * (b) for them, by claim or agreement (s. 118(4)(b)'s "the same person", which (ii)(B)(I) leaves standing).
     */
    static boolean caregiverBarred(
            ClaimedDependant dependant,
            PersonId id,
            Context context,
            Set<PersonId> spouseClaim,
            Map<Integer, PersonId> entitledBy,
            Map<Integer, PersonId> entitledAsIfNoFourA) {
        int index = getRequired(context.index(), dependant);
        int adultFromAge = context.adultFromAge();
        if (dependant.age() >= adultFromAge) {
            return entitledBy.get(index) != null;
        }
        if (context.childWithBothParentsAllYear()) {
            return false;
        }
        var entitled = entitledAsIfNoFourA.get(index);
        return (entitled != null && !entitled.equals(id))
                || spouseClaim.contains(id)
                || !withoutSpouseAtSomeTime(getRequired(context.incomes(), id), context.couple())
                || !qualifies(dependant, id, adultFromAge);
    }

    /**
     * The agreements of s. 118(4)(b) the option's caregiver amounts for a child claimed through s. 118(1)(b.1)(ii) make,
     * read into {@code entitledBy}: (ii) is open only to one who could deduct (b) for the child, s. 118(4)(a) and (b)'s
     * same-home words set aside ((ii)(B)), so where (i) fails and no one claims (b) for the child, by claim or
     * agreement, the claim of one who could is the agreement, and no one else is entitled to (b) for the child, for
     * every provision reading the entitlement (the province's amount for an eligible dependant). The claimant is the one
     * entitled, unless they claim (b) for another person: s. 118(4)(a) then leaves no one entitled for the child. Who
     * claims (b) is the claims' own: the agreement claims nothing. A caregiver amount (ii) refuses (by one who
     * couldn't) is no agreement.
     */
    static void agreedByCaregiverAmount(Context context, Claimants claimants, Map<Integer, PersonId> entitledBy) {
        if (claimants.caregiverClaimedBy().isEmpty()) {
            return;
        }
        var agreement = new CaregiverAgreement(
                context.incomes(),
                context.couple(),
                context.childWithBothParentsAllYear(),
                context.adultFromAge(),
                claimants.spouseClaim(),
                claimants.eligibleClaim(),
                claimants.agreement());
        claimants.caregiverClaimedBy().forEach((id, claimed) -> {
            for (var dependant : claimed) {
                agreement.record(entitledBy, getRequired(context.index(), dependant), dependant, id);
            }
        });
    }

    @RequiredArgsConstructor
    private static final class CaregiverAgreement {

        private final Map<PersonId, TaxpayerIncome> incomes;
        private final boolean couple;
        private final boolean childWithBothParentsAllYear;
        private final int adultFromAge;
        private final Set<PersonId> spouseClaim;
        private final Map<PersonId, Integer> eligibleClaim;
        private final Map<PersonId, Integer> agreement;

        void record(Map<Integer, PersonId> entitledBy, int index, ClaimedDependant dependant, PersonId claimant) {
            if (childWithBothParentsAllYear
                    || !dependant.infirm()
                    || dependant.age() >= adultFromAge
                    || !incomes.containsKey(claimant)
                    || eligibleClaim.containsValue(index)
                    || agreement.containsValue(index)
                    || spouseClaim.contains(claimant)
                    || !withoutSpouseAtSomeTime(getRequired(incomes, claimant), couple)
                    || !qualifies(dependant, claimant, adultFromAge)) {
                return;
            }
            if (eligibleClaim.containsKey(claimant)) {
                entitledBy.remove(index);
            } else {
                entitledBy.put(index, claimant);
            }
        }
    }

    /**
     * A caregiver amount given as claimed for an infirm adult (line 30450, s. 118(1)(d)) whose claimant, declining the
     * spouse amount the request leaves open ((a) "may be deducted"), is the one entitled to (b) for them by (b)'s
     * opening words, neither claiming (b): s. 118(4)(c) bars (d), and s. 118(1)(e) gives the claimant its excess over
     * (b) (line 30425) in its place, so the option stands. Given as declined, the bar refuses the claim.
     */
    static boolean excessForDeclinedSpouseAmount(
            Context context,
            Claimants claimants,
            ClaimedDependant dependant,
            PersonId id,
            Map<Integer, PersonId> entitledBy) {
        return dependant.age() >= context.adultFromAge()
                && id.equals(entitledBy.get(getRequired(context.index(), dependant)))
                && !claimants.spouseClaim().contains(id)
                && !claimants.eligibleClaim().containsKey(id)
                && context.spouseEntitled().contains(id)
                && getRequired(context.incomes(), id).elections().claimsSpouseAmount() == null;
    }

    /**
     * s. 118(1)(b.1)(i): a couple's child resides throughout the taxation year (the calendar year, s. 249(1)(c), a
     * deceased's too) with both parents only where neither dies before December 31 and their union didn't begin after
     * January 1 (the two kept separate homes before it); s. 118(9.1) shortens "throughout" only for the child's birth,
     * adoption or death. A death on December 31 leaves (i): the child lived with both all year. Two not a couple keep
     * separate homes.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "249(1)", name = "Definition of taxation year")
    static boolean childWithBothParentsAllYear(Map<PersonId, TaxpayerIncome> incomes, boolean togetherOnDecember31) {
        return togetherOnDecember31
                && incomes.values().stream().noneMatch(i -> i.status().unmarriedBeforeUnion());
    }

    /**
     * Barred on {@code id}'s return from claiming line 31800 (s. 118.3(2)(a)(ii), read with s. 118(4)(b) and (c); Folio
     * S1-F1-C2 ¶2.35.1): if anyone else claims (b) for the dependant (on a final or separate return), no one else
     * may claim 31800; else the claimant must qualify under (b) (ignoring marriage) or under (d) (infirm and not barred
     * by (4)(c)).
     */
    static boolean disabilityBarred(
            ClaimedDependant dependant, int index, PersonId id, Context context, Claimants claimants) {
        if (dependant.hasAttendantMedical()) {
            return true;
        }
        var eligibleClaim = claimants.eligibleClaim();
        for (var entry : eligibleClaim.entrySet()) {
            if (entry.getValue() == index && !entry.getKey().equals(id)) {
                return true;
            }
        }
        for (var entry : claimants.agreement().entrySet()) {
            if (entry.getValue() == index && !entry.getKey().equals(id)) {
                return true;
            }
        }
        if (dependant.rightsOrThingsClaimant() != null
                && !dependant.rightsOrThingsClaimant().equals(id)) {
            return true;
        }
        int adultFromAge = context.adultFromAge();
        // s. 118.3(2)(a)(ii)(B) hypothesizes away marriage, so check claimants() (not eligibleDependantClaimants,
        // which excludes spouses who lived with the dependant only while married).
        boolean canViaBIfUnmarried = dependant.claimants().contains(id)
                && dependant.type().isRelated()
                && (dependant.type().isEligibleDependantAtAnyAge()
                        || dependant.age() <= adultFromAge
                        || dependant.infirm());
        boolean canViaD = dependant.claimants().contains(id)
                && dependant.infirm()
                && !Scope.of(context).mayClaimEligible(dependant, index, claimants.spouseClaim(), eligibleClaim);
        return !canViaBIfUnmarried && !canViaD;
    }

    /**
     * Who claims an amount for the dependant at {@code index}: the one claiming them as an eligible dependant, then
     * whoever claims a non-barred caregiver or disability amount for them.
     */
    static List<PersonId> claiming(
            Context context,
            Claimants claimants,
            ClaimedDependant dependant,
            int index,
            BiPredicate<ClaimedDependant, PersonId> caregiverBarred,
            BiPredicate<ClaimedDependant, PersonId> disabilityBarred) {
        var claiming = new ArrayList<PersonId>();
        claimants.eligibleClaim().forEach((id, i) -> {
            if (i == index) {
                claiming.add(id);
            }
        });
        for (var id : context.ids()) {
            if (claiming.contains(id)) {
                continue;
            }
            boolean caregiver = dependant.infirm()
                    && containsInstance(claimants.caregiverClaimedBy().getOrDefault(id, List.of()), dependant)
                    && !caregiverBarred.test(dependant, id);
            boolean disability = dependant.disabilityTaxCredit()
                    && containsInstance(claimants.disabilityClaimedBy().getOrDefault(id, List.of()), dependant)
                    && !disabilityBarred.test(dependant, id);
            if (caregiver || disability) {
                claiming.add(id);
            }
        }
        return claiming;
    }

    @SuppressWarnings("ReferenceEquality") // Two identical-fact dependants (e.g. twins) are distinct people.
    private static boolean containsInstance(List<ClaimedDependant> list, ClaimedDependant target) {
        for (var d : list) {
            if (d == target) {
                return true;
            }
        }
        return false;
    }

    /**
     * Who may claim the amount for an eligible dependant for whom (ITA s. 118(1)(b)), by
     * the index of the dependant each claims: none, or for each one who at some time in the year has no spouse they
     * live with ({@link #withoutSpouseAtSomeTime}), one of the dependants they may claim ({@link #qualifies}); a
     * dependant claimed once (s. 118(4)(a), (b)). Claimants are taken to keep the home the dependant lives in and to
     * support them, and two who aren't a couple to keep separate homes.
     */
    static List<Map<PersonId, Integer>> eligibleDependantClaims(
            Map<PersonId, TaxpayerIncome> incomes,
            boolean couple,
            List<ClaimedDependant> dependants,
            int adultFromAge) {
        var claims = new ArrayList<Map<PersonId, Integer>>();
        claims.add(Map.of());
        incomes.forEach((id, _) -> {
            if (!withoutSpouseAtSomeTime(getRequired(incomes, id), couple)) {
                return;
            }
            var withClaim = new ArrayList<Map<PersonId, Integer>>();
            for (var claim : claims) {
                for (int i = 0; i < dependants.size(); i++) {
                    var dependant = dependants.get(i);
                    if (qualifies(dependant, id, adultFromAge) && !claim.containsValue(i)) {
                        var more = new HashMap<>(claim);
                        more.put(id, i);
                        withClaim.add(more);
                    }
                }
            }
            claims.addAll(withClaim);
        });
        return claims.stream().filter(claim -> asGiven(claim, dependants)).toList();
    }

    /**
     * The dependants' given claims no option of the household's can file, worked before the returns are, so they gather
     * with the request's other refusals: the caregiver and disability amounts {@link Scope#dependantClaimsBarred}
     * refuses, and a province's amount for an eligible dependant named for one the claimant is in no
     * option entitled to (b) for ("entitled to a deduction under paragraph 118 (1) (b)": by claim, as the one who may,
     * or by s. 118(4)(b)'s agreement a caregiver amount through (b.1)(ii) makes), on the final return or the separate
     * return of rights or things ({@link Scope#separateReturnEntitled}). Every spouse amount the facts allow is
     * tried, a nil one too: one that changes no entitlement bars nothing more; a spouse amount given as claimed by one
     * not entitled to it (refused on its own) claims nothing. None where the given claims of the amount for an eligible
     * dependant leave no option (one named for two, s. 118(4)(a), refused on its own): who may deduct (b), which the
     * bars read, isn't settled by a refused naming.
     */
    static List<Refusal> dependantClaimsRefused(
            Map<PersonId, TaxpayerIncome> given,
            boolean couple,
            Predicate<PersonId> spouseInTheYear,
            List<ClaimedDependant> dependants,
            int adultFromAge) {
        if (dependants.stream().noneMatch(DependantClaimants::namesWhatTheSearchRefuses)) {
            return List.of();
        }
        var ids = List.copyOf(given.keySet());
        var spouseClaims = new ArrayList<Set<PersonId>>();
        spouseClaims.add(Set.of());
        var incomes = new LinkedHashMap<PersonId, TaxpayerIncome>();
        for (var id : ids) {
            var income = getRequired(given, id);
            boolean entitled = income.credits().supportsSpouse() && spouseInTheYear.test(id);
            if (entitled) {
                spouseClaims.add(Set.of(id));
            }
            incomes.put(
                    id,
                    !entitled && Boolean.TRUE.equals(income.elections().claimsSpouseAmount())
                            ? income.toBuilder()
                                    .elections(income.elections().toBuilder()
                                            .claimsSpouseAmount(false)
                                            .build())
                                    .build()
                            : income);
        }
        var eligibleClaims = eligibleDependantClaims(incomes, couple, dependants, adultFromAge);
        if (eligibleClaims.isEmpty()) {
            return List.of();
        }
        var scope = new Scope(ids, incomes, couple, dependants, adultFromAge);
        var errors = new ArrayList<>(scope.dependantClaimsBarred(spouseClaims, eligibleClaims));
        var spouseOptions = HouseholdClaims.asClaimed(ids, incomes, spouseClaims);
        for (int j = 0; j < dependants.size(); j++) {
            var dependant = dependants.get(j);
            var named = dependant.finalReturnProvincialClaimant();
            if (!dependant.claimsGiven() || named == null || !incomes.containsKey(named)) {
                continue;
            }
            int index = j;
            boolean entitled = spouseOptions.stream()
                    .anyMatch(spouseClaim -> eligibleClaims.stream()
                            .filter(claim -> claim.keySet().stream().noneMatch(spouseClaim::contains))
                            .anyMatch(claim -> Integer.valueOf(index).equals(claim.get(named))
                                    || named.equals(scope.entitlement(spouseClaim, claim)
                                            .get(index))));
            if (!entitled) {
                errors.add(Refusal.of(
                        RefusedField.dependant(
                                j, RefusedField.DependantClaim.PROVINCIAL_ELIGIBLE_DEPENDANT_CLAIMANT_ID),
                        PROVINCIAL_CLAIM_UNFILEABLE));
            }
        }
        for (int j = 0; j < dependants.size(); j++) {
            var dependant = dependants.get(j);
            var named = dependant.rightsOrThingsProvincialClaimant();
            if (!dependant.claimsGiven()
                    || named == null
                    || !incomes.containsKey(named)
                    || !getRequired(incomes, named)
                            .separateReturns()
                            .rightsOrThings()
                            .isPositive()) {
                continue;
            }
            int index = j;
            boolean entitled = spouseOptions.stream()
                    .anyMatch(spouseClaim -> eligibleClaims.stream()
                            .filter(claim -> claim.keySet().stream().noneMatch(spouseClaim::contains))
                            .anyMatch(claim -> scope.separateReturnEntitled(index, named, spouseClaim, claim)));
            if (!entitled) {
                errors.add(Refusal.of(
                        RefusedField.dependant(
                                j,
                                RefusedField.DependantClaim.RIGHTS_OR_THINGS_PROVINCIAL_ELIGIBLE_DEPENDANT_CLAIMANT_ID),
                        PROVINCIAL_CLAIM_UNFILEABLE));
            }
        }
        return errors;
    }

    /**
     * Whether the dependant's claims given name what {@link #dependantClaimsRefused} can refuse: a caregiver or disability
     * claimant, or a province's amount for an eligible dependant on either return. Where none does, it refuses nothing,
     * and its search for the options is skipped.
     */
    private static boolean namesWhatTheSearchRefuses(ClaimedDependant dependant) {
        return dependant.claimsGiven()
                && (dependant.caregiverClaimant() != null
                        || dependant.disabilityClaimant() != null
                        || dependant.finalReturnProvincialClaimant() != null
                        || dependant.rightsOrThingsProvincialClaimant() != null);
    }

    /** A claim of the amount for an eligible dependant as the dependants' given claims have it (line 30400). */
    private static boolean asGiven(Map<PersonId, Integer> claim, List<ClaimedDependant> dependants) {
        for (int i = 0; i < dependants.size(); i++) {
            var dependant = dependants.get(i);
            if (!dependant.claimsGiven()) {
                continue;
            }
            var claimant = dependant.eligibleDependantClaimant();
            if (claimant == null ? claim.containsValue(i) : !Integer.valueOf(i).equals(claim.get(claimant))) {
                return false;
            }
        }
        return true;
    }

    /**
     * At some time in the year without a spouse they live with, while keeping the home the dependant lives in (s.
     * 118(1)(b)(i), (ii)): not one of a couple, one who outlived their spouse's death in the year by a day, or one of a
     * couple whose union began after the year's first day (the day before it; who of the dependant's claimants kept
     * their home then is the dependant's eligibleDependantClaimants).
     */
    static boolean withoutSpouseAtSomeTime(TaxpayerIncome income, boolean couple) {
        return !couple || income.status().widowed() || income.status().unmarriedBeforeUnion();
    }
}
