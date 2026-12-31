package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.PersonId;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The Canada workers benefit (Schedule 6, T1 line 45300): the basic amount (ITA s. 122.7(2)) and the disability
 * supplement (s. 122.7(3)), each deemed paid at the end of the year, worked on the household's returns once they are
 * done (nothing on them depends on it). Everyone is taken as resident in Canada throughout the year, and no one as
 * exempt from tax or confined to a prison (s. 122.7(1) "ineligible individual" (a), (c); docs/model/README.md, Scope);
 * a full-time student for more than 13 weeks without an eligible dependant is ineligible ((b)).
 */
final class Schedule6 {

    private Schedule6() {}

    /**
     * Each person's benefit and supplement; none for one who gets neither. Of two people not a couple, a child who'd be
     * the eligible dependant of both is the one's the household's benefit is greater with (s. 122.7(10), "the agreed
     * upon individual"); of a couple, the one with the greater working income claims the basic amount, which is the
     * same on either return (s. 122.7(5)).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "122.7(2)", name = "Canada workers benefit")
    static Map<PersonId, Schedule6Lines> benefits(
            TaxTables.CanadaWorkersBenefit cwb,
            Map<PersonId, PersonalTax> taxes,
            Map<PersonId, TaxpayerIncome> incomes,
            boolean couple,
            List<ClaimedDependant> dependants) {
        if (!mayReach(cwb, taxes, incomes, couple)) {
            return Map.of();
        }
        var people = new ArrayList<Person>();
        incomes.forEach((id, income) -> {
            var tax = taxes.get(id);
            if (tax != null && !income.status().diesBeforeJuly()) {
                people.add(Person.builder()
                        .id(id)
                        .income(income)
                        .workingIncome(workingIncome(tax, income))
                        .adjustedNetIncome(tax.adjustedIncome())
                        .first(people.isEmpty())
                        .build());
            }
        });
        boolean spouses = couple && people.size() == 2;
        var available = new LinkedHashMap<PersonId, Set<Integer>>();
        for (var p : people) {
            available.put(p.id(), childrenOf(p.id(), dependants, spouses, cwb));
        }
        Map<PersonId, Schedule6Lines> best = Map.of();
        Money bestTotal = Money.ZERO;
        for (var withDependant : assignable(available)) {
            var benefits = benefits(cwb, people, spouses, withDependant, available);
            Money total =
                    benefits.values().stream().map(Schedule6Lines::totalBenefit).collect(Money.summing());
            if (total.isGreaterThan(bestTotal)) {
                best = benefits;
                bestTotal = total;
            }
        }
        return best;
    }

    /**
     * ITA s. 117(2.1)(b), Schedule 6 Step 4: each person's upper bound on the ACWB add-back (T1 line 41500) from the
     * advances on their RC210 slips ({@code advances}). Of a couple cohabiting at year-end (including where a spouse
     * died after June 30, s. 122.7(12)(c)), an eligible individual for s. 122.7(2) (the one claiming basic CWB under s.
     * 122.7(5) when both are eligible, or the sole eligible spouse when the other is an ineligible individual) has
     * (b)(i): their own advances, box 10 and 11 (lines 44 and 47), and the cohabiting spouse's basic, box 10 (line 45);
     * anyone else (b)(ii): their own disability supplement, box 11 (line 47). One alone has their own when eligible, else
     * their own box 11; anyone dying before July 1 nil (s. 122.7(12)(d)).
     */
    private static Map<PersonId, Money> advancedWorkersBenefitLimits(
            TaxTables.CanadaWorkersBenefit cwb,
            Map<PersonId, PersonalTax> taxes,
            Map<PersonId, TaxpayerIncome> incomes,
            boolean couple,
            List<ClaimedDependant> dependants,
            Map<PersonId, WorkersBenefitAdvancesPaid> advances) {
        var limits = new LinkedHashMap<PersonId, Money>();
        var alive = new ArrayList<Person>();
        incomes.forEach((id, income) -> {
            var tax = taxes.get(id);
            if (tax != null && !income.status().diesBeforeJuly()) {
                alive.add(Person.builder()
                        .id(id)
                        .income(income)
                        .workingIncome(workingIncome(tax, income))
                        .adjustedNetIncome(tax.adjustedIncome())
                        .first(alive.isEmpty())
                        .build());
            } else {
                limits.put(id, Money.ZERO);
            }
        });
        if (couple && alive.size() == 2) {
            var first = alive.get(0);
            var second = alive.get(1);
            boolean firstEligible =
                    isEligibleIndividual(cwb, first, true, childrenOf(first.id(), dependants, true, cwb));
            boolean secondEligible =
                    isEligibleIndividual(cwb, second, true, childrenOf(second.id(), dependants, true, cwb));
            if (firstEligible || secondEligible) {
                boolean firstClaims = firstEligible && (!secondEligible || claimsBasic(first, second));
                var claimant = firstClaims ? first : second;
                var other = firstClaims ? second : first;
                var claimantPaid = advances.getOrDefault(claimant.id(), WorkersBenefitAdvancesPaid.NONE);
                var otherPaid = advances.getOrDefault(other.id(), WorkersBenefitAdvancesPaid.NONE);
                limits.put(
                        claimant.id(),
                        totalAdvances(
                                totalBasicAdvances(claimantPaid, otherPaid), claimantPaid.disabilitySupplement()));
                limits.put(other.id(), otherPaid.disabilitySupplement());
                return limits;
            }
            for (var p : alive) {
                limits.put(
                        p.id(),
                        advances.getOrDefault(p.id(), WorkersBenefitAdvancesPaid.NONE)
                                .disabilitySupplement());
            }
            return limits;
        }
        for (var p : alive) {
            boolean eligible = isEligibleIndividual(cwb, p, false, childrenOf(p.id(), dependants, false, cwb));
            var paid = advances.getOrDefault(p.id(), WorkersBenefitAdvancesPaid.NONE);
            limits.put(p.id(), eligible ? paid.total() : paid.disabilitySupplement());
        }
        return limits;
    }

    /**
     * T1 line 41500, each person's ACWB add-back (ITA s. 117(2.1)): the lesser of their benefit ({@code benefits}, from
     * {@link #benefits}) and the advances s. 117(2.1)(b) attributes to them from the RC210 slips their incomes carry; none
     * for one with neither.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "117(2.1)", name = "Canada workers benefit advances")
    static Map<PersonId, Money> addBacks(
            TaxTables.CanadaWorkersBenefit cwb,
            Map<PersonId, Schedule6Lines> benefits,
            Map<PersonId, PersonalTax> taxes,
            Map<PersonId, TaxpayerIncome> incomes,
            boolean couple,
            List<ClaimedDependant> dependants) {
        if (benefits.isEmpty()
                || incomes.values().stream()
                        .noneMatch(i ->
                                i.credits().workersBenefitAdvancesPaid().total().isPositive())) {
            return Map.of();
        }
        var advances = new LinkedHashMap<PersonId, WorkersBenefitAdvancesPaid>();
        incomes.forEach((id, income) -> advances.put(id, income.credits().workersBenefitAdvancesPaid()));
        var limits = advancedWorkersBenefitLimits(cwb, taxes, incomes, couple, dependants, advances);
        var addBacks = new LinkedHashMap<PersonId, Money>();
        benefits.forEach((id, lines) -> {
            Money addBack = limits.getOrDefault(id, Money.ZERO).min(lines.totalBenefit());
            if (addBack.isPositive()) {
                addBacks.put(id, addBack);
            }
        });
        return addBacks;
    }

    /**
     * A couple's benefit and supplements together, less what their line 41500 takes back of them ({@link
     * Schedule6#addBacks}):
     * what the pension split's search compares, the returns' tax with line 41500 less the payments they deem.
     */
    @RequiredArgsConstructor
    static final class Couple {

        private final TaxTables.CanadaWorkersBenefit cwb;
        private final PersonId firstId;
        private final PersonId secondId;
        private final List<ClaimedDependant> dependants;

        Money benefit(PersonalTax firstTax, TaxpayerIncome first, PersonalTax secondTax, TaxpayerIncome second) {
            boolean firstAlive = !first.status().diesBeforeJuly();
            boolean secondAlive = !second.status().diesBeforeJuly();
            Money firstWorking = firstAlive ? workingIncome(firstTax, first) : Money.ZERO;
            Money secondWorking = secondAlive ? workingIncome(secondTax, second) : Money.ZERO;
            Money firstAdjusted = firstAlive ? firstTax.adjustedIncome() : Money.ZERO;
            Money secondAdjusted = secondAlive ? secondTax.adjustedIncome() : Money.ZERO;
            boolean firstDisabled = firstAlive && first.entitledToDisabilityAmount();
            boolean secondDisabled = secondAlive && second.entitledToDisabilityAmount();
            Money working = firstWorking.plus(secondWorking);
            Money adjusted = firstAdjusted.plus(secondAdjusted);
            boolean disabled = firstDisabled || secondDisabled;
            boolean anyStudent = (firstAlive && first.status().fullTimeStudentOver13Weeks())
                    || (secondAlive && second.status().fullTimeStudentOver13Weeks());
            boolean reaches = reaches(cwb, working, adjusted.minus(cwb.getSecondaryEarnerExemption()), disabled)
                    || (anyStudent
                            && ((firstAlive && reaches(cwb, firstWorking, firstAdjusted, firstDisabled))
                                    || (secondAlive && reaches(cwb, secondWorking, secondAdjusted, secondDisabled))));
            if (!reaches) {
                return Money.ZERO;
            }
            var incomes = new LinkedHashMap<PersonId, TaxpayerIncome>();
            incomes.put(firstId, first);
            incomes.put(secondId, second);
            var taxes = Map.of(firstId, firstTax, secondId, secondTax);
            var benefits = benefits(cwb, taxes, incomes, true, dependants);
            Money total =
                    benefits.values().stream().map(Schedule6Lines::totalBenefit).collect(Money.summing());
            return total.minus(Money.sum(
                    addBacks(cwb, benefits, taxes, incomes, true, dependants).values()));
        }
    }

    /**
     * Whether anyone could have a benefit or a supplement: someone alive past June 30 with working income past a
     * phase-in's threshold (their couple's, for the basic amount) and adjusted net income short of where the widest
     * phase-out ends, before the secondary earner exemption (or either spouse alone where one may be an ineligible
     * full-time student). Where no one could, nothing is worked out.
     */
    private static boolean mayReach(
            TaxTables.CanadaWorkersBenefit cwb,
            Map<PersonId, PersonalTax> taxes,
            Map<PersonId, TaxpayerIncome> incomes,
            boolean couple) {
        Money working = Money.ZERO;
        Money adjusted = Money.ZERO;
        boolean supplement = false;
        boolean anyStudent = false;
        int alive = 0;
        for (var entry : incomes.entrySet()) {
            var tax = taxes.get(entry.getKey());
            var income = entry.getValue();
            if (tax == null || income.status().diesBeforeJuly()) {
                continue;
            }
            alive++;
            Money own = workingIncome(tax, income);
            Money ownAdjusted = tax.adjustedIncome();
            if (!couple) {
                if (reaches(cwb, own, ownAdjusted, income.entitledToDisabilityAmount())) {
                    return true;
                }
                continue;
            }
            anyStudent |= income.status().fullTimeStudentOver13Weeks();
            working = working.plus(own);
            adjusted = adjusted.plus(ownAdjusted);
            supplement |=
                    income.entitledToDisabilityAmount() && own.isGreaterThan(cwb.getDisabilityWorkingIncomeThreshold());
        }
        if (!couple || alive == 0) {
            return false;
        }
        if (reaches(cwb, working, adjusted.minus(cwb.getSecondaryEarnerExemption()), supplement)) {
            return true;
        }
        if (!anyStudent) {
            return false;
        }
        for (var entry : incomes.entrySet()) {
            var tax = taxes.get(entry.getKey());
            var income = entry.getValue();
            if (tax != null
                    && !income.status().diesBeforeJuly()
                    && reaches(
                            cwb,
                            workingIncome(tax, income),
                            tax.adjustedIncome(),
                            income.entitledToDisabilityAmount())) {
                return true;
            }
        }
        return false;
    }

    private static boolean reaches(
            TaxTables.CanadaWorkersBenefit cwb, Money working, Money adjusted, boolean disabled) {
        Money basicEnd = cwb.getFamilyThreshold()
                .max(cwb.getSingleThreshold())
                .plus(cwb.getFamilyMax()
                        .max(cwb.getSingleMax())
                        .dividedBy(cwb.getPhaseOutRate())
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
        if (working.isGreaterThan(cwb.getWorkingIncomeThreshold()) && adjusted.isLessThan(basicEnd)) {
            return true;
        }
        Money supplementEnd = cwb.getDisabilityFamilyThreshold()
                .max(cwb.getDisabilitySingleThreshold())
                .plus(cwb.getDisabilityMax()
                        .dividedBy(cwb.getDisabilityBothPhaseOutRate())
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
        return disabled
                && working.isGreaterThan(cwb.getDisabilityWorkingIncomeThreshold())
                && adjusted.isLessThan(supplementEnd);
    }

    private static Map<PersonId, Schedule6Lines> benefits(
            TaxTables.CanadaWorkersBenefit cwb,
            List<Person> people,
            boolean spouses,
            Set<PersonId> withDependant,
            Map<PersonId, Set<Integer>> children) {
        var benefits = new LinkedHashMap<PersonId, Schedule6Lines>();
        for (var p : people) {
            var ownChildren = getRequired(children, p.id());
            if (!isEligibleIndividual(cwb, p, spouses, ownChildren)) {
                continue;
            }
            var rawSpouse = spouses ? other(people, p) : null;
            var spouse = rawSpouse != null && !isIneligible(rawSpouse, getRequired(children, rawSpouse.id()))
                    ? rawSpouse
                    : null;
            boolean family = hasEligibleSpouse(spouse) || hasEligibleDependant(p, withDependant);
            Money basicAmount = spouse == null || claimsBasic(p, spouse) ? basic(cwb, p, spouse, family) : Money.ZERO;
            Money supplementAmount =
                    p.income().entitledToDisabilityAmount() ? supplement(cwb, p, spouse, family) : Money.ZERO;
            Money amount = basicAmount.plus(supplementAmount);
            if (amount.isPositive()) {
                Money familyWorking = p.workingIncome().plus(spouse == null ? Money.ZERO : spouse.workingIncome());
                benefits.put(
                        p.id(),
                        Schedule6Lines.builder()
                                .workingIncome(p.workingIncome())
                                .familyWorkingIncome(familyWorking)
                                .adjustedFamilyNetIncome(adjustedNetIncome(cwb, p, spouse))
                                .basicBenefit(basicAmount)
                                .disabilitySupplement(supplementAmount)
                                .totalBenefit(amount)
                                .advancedWorkersBenefit(Money.ZERO)
                                .build());
            }
        }
        return benefits;
    }

    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "122.7(1) \"ineligible individual\"",
            name = "Ineligible individual (Canada workers benefit)")
    private static boolean isIneligible(Person p, Set<Integer> children) {
        return p.income().status().fullTimeStudentOver13Weeks() && children.isEmpty();
    }

    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "122.7(1) \"eligible individual\"",
            name = "Eligible individual (Canada workers benefit)")
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "122.7(12)(b)",
            name = "Deemed age at end of year on death after June 30")
    private static boolean isEligibleIndividual(
            TaxTables.CanadaWorkersBenefit cwb, Person p, boolean spouses, Set<Integer> children) {
        return !isIneligible(p, children)
                && (p.income().ageAtYearEnd() >= cwb.getEligibleFromAge() || spouses || !children.isEmpty());
    }

    /** s. 122.7(2): A − B, nil where B is the greater. */
    private static Money basic(TaxTables.CanadaWorkersBenefit cwb, Person p, @Nullable Person spouse, boolean family) {
        Money working = p.workingIncome().plus(spouse == null ? Money.ZERO : spouse.workingIncome());
        Money a = working.minus(cwb.getWorkingIncomeThreshold())
                .atLeastZero()
                .times(cwb.getPhaseInRate())
                .min(
                        family
                                ? cwb.getFamilyMax().toWorking()
                                : cwb.getSingleMax().toWorking())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money b = adjustedNetIncome(cwb, p, spouse)
                .minus(family ? cwb.getFamilyThreshold() : cwb.getSingleThreshold())
                .atLeastZero()
                .times(cwb.getPhaseOutRate())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        // Line 45300's basic amount, written to the cent.
        return a.minus(b).atLeastZero();
    }

    /**
     * s. 122.7(3): C − D, C on their own working income; D at half the rate where the spouse may deduct the disability
     * amount too, each then getting their own.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "122.7(3)", name = "Canada workers benefit disability supplement")
    private static Money supplement(
            TaxTables.CanadaWorkersBenefit cwb, Person p, @Nullable Person spouse, boolean family) {
        Money c = p.workingIncome()
                .minus(cwb.getDisabilityWorkingIncomeThreshold())
                .atLeastZero()
                .times(cwb.getPhaseInRate())
                .min(cwb.getDisabilityMax().toWorking())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money over = adjustedNetIncome(cwb, p, spouse)
                .minus(family ? cwb.getDisabilityFamilyThreshold() : cwb.getDisabilitySingleThreshold())
                .atLeastZero();
        Money d = over.times(spouseEligibleForDtc(spouse) ? cwb.getDisabilityBothPhaseOutRate() : cwb.getPhaseOutRate())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        // The supplement, written to the cent.
        return c.minus(d).atLeastZero();
    }

    /**
     * Their adjusted net income, a couple's together, the lower working income's less the lesser of it and the
     * secondary earner exemption (s. 122.7(1.3); of two equal, the spouse's, either way the same amount).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "122.7(1.3)", name = "Secondary earner exemption")
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "122.7(1) \"adjusted net income\"",
            name = "Adjusted net income (Canada workers benefit)")
    private static Money adjustedNetIncome(TaxTables.CanadaWorkersBenefit cwb, Person p, @Nullable Person spouse) {
        if (spouse == null) {
            return p.adjustedNetIncome();
        }
        boolean ownLower = p.workingIncome().isLessThan(spouse.workingIncome());
        var lower = ownLower ? p : spouse;
        var higher = ownLower ? spouse : p;
        Money exemption = secondaryEarnerExemption(cwb, lower);
        return higher.adjustedNetIncome()
                .plus(lower.adjustedNetIncome().minus(exemption).atLeastZero());
    }

    @FormLine(form = Form.T1_SCHEDULE_6, line = "14", name = "Secondary earner exemption", precision = Precision.CENTS)
    private static Money secondaryEarnerExemption(TaxTables.CanadaWorkersBenefit cwb, Person lower) {
        return lower.workingIncome().min(cwb.getSecondaryEarnerExemption());
    }

    /** s. 122.7(5): the agreed one, the greater working income (of two equal, the first). */
    @FormLine(form = Form.T1_SCHEDULE_6, line = "38102", name = "Are you claiming the basic CWB?")
    @Statute(act = Act.INCOME_TAX_ACT, section = "122.7(5)", name = "Only one eligible individual")
    private static boolean claimsBasic(Person p, Person spouse) {
        int order = p.workingIncome().compareTo(spouse.workingIncome());
        return order > 0 || (order == 0 && p.first());
    }

    /**
     * s. 122.7(1) "working income": (a) employment income read without s. 8, the T1's line 10100 before its
     * deductions, rights or things on the final return in it; (c) the incomes from the businesses carried on alone, a
     * loss not netted; (b)'s scholarships the request doesn't have.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "122.7(1) \"working income\"", name = "Working income")
    private static Money workingIncome(PersonalTax tax, TaxpayerIncome income) {
        return employmentWorkingIncome(tax, income).plus(income.businessIncomes());
    }

    @FormLine(
            form = Form.T1_SCHEDULE_6,
            line = "1",
            name = "Employment income and other employment income",
            precision = Precision.CENTS)
    private static Money employmentWorkingIncome(PersonalTax tax, TaxpayerIncome income) {
        var lines = tax.income();
        return (lines == null ? income.lines() : lines).employmentIncome().atLeastZero();
    }

    @FormLine(form = Form.T1_SCHEDULE_6, line = "38100", name = "Do you have an eligible dependant?")
    private static boolean hasEligibleDependant(Person p, Set<PersonId> withDependant) {
        return withDependant.contains(p.id());
    }

    @FormLine(form = Form.T1_SCHEDULE_6, line = "38101", name = "Do you have an eligible spouse?")
    private static boolean hasEligibleSpouse(@Nullable Person spouse) {
        return spouse != null;
    }

    @FormLine(
            form = Form.T1_SCHEDULE_6,
            line = "38104",
            name = "Is your eligible spouse eligible for the DTC for themselves?")
    private static boolean spouseEligibleForDtc(@Nullable Person spouse) {
        return spouse != null && spouse.income().entitledToDisabilityAmount();
    }

    @FormLine(
            form = Form.T1_SCHEDULE_6,
            line = "38121",
            name = "Total basic ACWB paid to your spouse or common-law partner",
            precision = Precision.CENTS)
    private static Money spouseBasicAdvances(WorkersBenefitAdvancesPaid otherPaid) {
        return otherPaid.basic();
    }

    @FormLine(form = Form.T1_SCHEDULE_6, line = "46", name = "Total basic ACWB paid", precision = Precision.CENTS)
    private static Money totalBasicAdvances(
            WorkersBenefitAdvancesPaid claimantPaid, WorkersBenefitAdvancesPaid otherPaid) {
        return claimantPaid.basic().plus(spouseBasicAdvances(otherPaid));
    }

    @FormLine(form = Form.T1_SCHEDULE_6, line = "48", name = "Total ACWB paid", precision = Precision.CENTS)
    private static Money totalAdvances(Money basicAdvances, Money disabilityAdvances) {
        return basicAdvances.plus(disabilityAdvances);
    }

    /**
     * The dependants (by their place in the list) who'd be their eligible dependant: a child under 19 they may claim,
     * living with them at the end of the year (between two not a couple, the one the amount for an eligible dependant
     * names, where it names one) and not an eligible individual themselves (s. 122.7(1) "eligible dependant").
     */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "122.7(1) \"eligible dependant\"",
            name = "Eligible dependant (Canada workers benefit)")
    private static Set<Integer> childrenOf(
            PersonId id, List<ClaimedDependant> dependants, boolean spouses, TaxTables.CanadaWorkersBenefit cwb) {
        var children = new HashSet<Integer>();
        for (int i = 0; i < dependants.size(); i++) {
            var d = dependants.get(i);
            var livesWith = d.eligibleDependantClaimants();
            if (d.type() == PersonalTaxRequest.Dependant.Type.CHILD
                    && d.age() < cwb.getDependantUnderAge()
                    && d.claimants().contains(id)
                    && (spouses || livesWith == null || livesWith.contains(id))) {
                children.add(i);
            }
        }
        return children;
    }

    /**
     * Each set of people who may each have an eligible dependant at once, a child being only one's (s. 122.7(10)): with
     * at most two people, both only where each has a child the other doesn't take.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "122.7(10)", name = "Special rules for eligible dependant")
    private static List<Set<PersonId>> assignable(Map<PersonId, Set<Integer>> available) {
        var ids = available.entrySet().stream()
                .filter(e -> !e.getValue().isEmpty())
                .map(Map.Entry::getKey)
                .toList();
        var sets = new ArrayList<Set<PersonId>>();
        sets.add(Set.of());
        for (var id : ids) {
            sets.add(Set.of(id));
        }
        if (ids.size() == 2) {
            var first = getRequired(available, ids.get(0));
            var second = getRequired(available, ids.get(1));
            var union = new HashSet<>(first);
            union.addAll(second);
            if (union.size() >= 2) {
                sets.add(Set.copyOf(ids));
            }
        }
        return sets;
    }

    private static @Nullable Person other(List<Person> people, Person p) {
        for (var q : people) {
            if (!q.id().equals(p.id())) {
                return q;
            }
        }
        return null;
    }

    /** @param first the first in the household's order */
    @Builder
    private record Person(
            PersonId id,
            TaxpayerIncome income,
            Money workingIncome,

            @FormLine(
                    form = Form.T1_SCHEDULE_6,
                    line = "38110",
                    name = "Adjusted net income",
                    precision = Precision.CENTS)
            Money adjustedNetIncome,

            boolean first) {}
}
