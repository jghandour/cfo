package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Fraction;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PersonId;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import lombok.Builder;

/**
 * Each one's line 21400 (ITA s. 63): the household's child care expenses for its eligible children (s. 63(3): under 16
 * at some time in the year, or infirm), up to the lesser of 2/3 of the claimant's earned income and the children's
 * annual amounts ($11,000 with the disability credit, $8,000 under 7 at year end, $5,000 otherwise). Of two who are
 * each other's supporting person (s. 63(3)), the expenses either paid are the household's (s. 63(1)(b)): the higher
 * income (without s. 63 and s. 60(w): net income before the recovery) deducts them only for the periodic amounts (1/40
 * each) × the weeks the other couldn't care for them (s. 63(2)), the lower the rest less that (s. 63(1)(e), (f)); equal
 * incomes, as the two elect which is the higher, else neither (s. 63(2.1)). Anyone else deducts only what they paid.
 */
final class ChildCareDeductions {

    /** The relatives who may be a child, not the taxpayer's own: an uncle or aunt, or a parent, isn't. */
    private static final Set<PersonalTaxRequest.Dependant.Type> DEPENDENT_CHILDREN = EnumSet.of(
            PersonalTaxRequest.Dependant.Type.GRANDCHILD,
            PersonalTaxRequest.Dependant.Type.BROTHER_OR_SISTER,
            PersonalTaxRequest.Dependant.Type.NIECE_OR_NEPHEW);

    private ChildCareDeductions() {}

    /** The child care deductions, Form T778 working lines per claimant, and total s. 63 payments per eligible child. */
    @Builder
    record Result(Map<PersonId, Money> deductions, Map<PersonId, T778Lines> lines, Map<PersonId, Money> paidForChild) {

        Result {
            deductions = Maps.copyOf(deductions);
            lines = Maps.copyOf(lines);
            paidForChild = Maps.copyOf(paidForChild);
        }
    }

    /**
     * Of the dependants, the eligible children (s. 63(3)): (a)'s own, and (b)'s "child dependent on the taxpayer ... whose income
     * for the year does not exceed the amount determined for F in subsection 118(1.1)", a grandchild, brother or sister,
     * niece or nephew with that income, of any age: the definition's age is (c)'s and (d)'s, and (d) admits an infirm
     * dependant of any age.
     *
     * @param earned    each one's earned income (s. 63(3)): salaries and wages, the businesses' incomes and the CPP
     *     disability pension
     * @param withoutIt each one's income without the deduction (s. 63(2)'s comparison: {@link #income})
     */
    static Result of(
            TaxTables.Federal federal,
            PersonalTaxEngine.ChildCare householdChildCare,
            List<ClaimedDependant> dependants,
            boolean supportingPersons,
            Map<PersonId, Money> earned,
            Map<PersonId, Money> withoutIt) {
        var childCare = federal.getChildCare();
        var payments = householdChildCare.payments();
        var electedHigher = householdChildCare.electedHigherIncome();
        var weeks = householdChildCare.weeks();
        Money basicPersonalMax = federal.getCredits().getBasicPersonal().at(Money.ZERO, federal.getBrackets());
        Predicate<ClaimedDependant> eligibleChild = d -> d.type().isChild()
                || (DEPENDENT_CHILDREN.contains(d.type()) && !d.netIncome().isGreaterThan(basicPersonalMax));
        var eligibleIds = new java.util.HashSet<PersonId>();
        Money annual = Money.ZERO;
        for (var d : dependants) {
            // d.age() is the year-end age, so one turning eligibleThroughAge in the year was under it earlier in the
            // year.
            if (eligibleChild.test(d)
                    && (d.age() <= childCare.getEligibleThroughAge() || d.infirm() || d.disabilityTaxCredit())) {
                if (d.id() != null) {
                    eligibleIds.add(d.id());
                }
                // s. 63(3) "annual child care expense amount" (a): disabledAmount only if an amount may be deducted
                // under s. 118.3 (not barred by s. 118.3(1)(c)/(2)(b)).
                boolean dtcAllowed = d.disabilityTaxCredit() && !d.hasAttendantMedical();
                if (!dtcAllowed) {
                    annual = annual.plus(
                            d.age() < childCare.getYoungChildUnderAge()
                                    ? childCare.getYoungChildAmount()
                                    : childCare.getOtherChildAmount());
                }
            }
        }
        annual = annual.plus(childCare.getDisabledAmount().times(dtcEligibleChildrenCount(dependants, eligibleChild)));
        var paid = new LinkedHashMap<PersonId, Money>();
        var paidForChild = new LinkedHashMap<PersonId, Money>();
        payments.forEach((payer, list) -> {
            Money sum = Money.ZERO;
            for (var cp : list) {
                if (eligibleIds.contains(cp.getDependantId()) && cp.getAmount().isPositive()) {
                    sum = sum.plus(cp.getAmount());
                    paidForChild.merge(cp.getDependantId(), cp.getAmount(), Money::plus);
                }
            }
            if (sum.isPositive()) {
                paid.put(payer, sum);
            }
        });
        var deductions = new LinkedHashMap<PersonId, Money>();
        var lines = new LinkedHashMap<PersonId, T778Lines>();
        Money expenses = paid.values().stream().collect(Money.summing());
        if (!expenses.isPositive() || !annual.isPositive()) {
            return Result.builder()
                    .deductions(deductions)
                    .lines(lines)
                    .paidForChild(Map.of())
                    .build();
        }
        Money annualLimit = annual;
        var ids = List.copyOf(earned.keySet());
        if (ids.size() == 1 || !supportingPersons) {
            var claimedForChild = new LinkedHashMap<PersonId, Money>();
            ids.forEach(id -> {
                Money ownPaid = paid.getOrDefault(id, Money.ZERO);
                Money earnedLimit = earnedLimit(getRequired(earned, id), childCare.getEarnedIncomeLimitShare());
                Money basicLimit = annualLimit.min(ownPaid).min(earnedLimit);
                deductions.put(id, basicLimit);
                if (basicLimit.isPositive()) {
                    var ownPaidByChild = new LinkedHashMap<PersonId, Money>();
                    for (var cp : payments.getOrDefault(id, List.of())) {
                        if (eligibleIds.contains(cp.getDependantId())
                                && cp.getAmount().isPositive()) {
                            ownPaidByChild.merge(cp.getDependantId(), cp.getAmount(), Money::plus);
                        }
                    }
                    allocateClaimed(basicLimit, ownPaidByChild)
                            .forEach((childId, amount) -> claimedForChild.merge(childId, amount, Money::plus));
                    lines.put(
                            id,
                            T778Lines.builder()
                                    .totalExpensesPaid(ownPaid)
                                    .annualLimit(annualLimit)
                                    .earnedIncomeLimit(earnedLimit)
                                    .basicLimit(basicLimit)
                                    .otherPersonsClaim(Money.ZERO)
                                    .higherIncomeLimit(Money.ZERO)
                                    .allowableDeduction(basicLimit)
                                    .build());
                }
            });
            return Result.builder()
                    .deductions(deductions)
                    .lines(lines)
                    .paidForChild(claimedForChild)
                    .build();
        }
        var a = ids.get(0);
        var b = ids.get(1);
        int order = getRequired(withoutIt, a).compareTo(getRequired(withoutIt, b));
        if (order == 0) {
            if (electedHigher == null) {
                return Result.builder()
                        .deductions(deductions)
                        .lines(lines)
                        .paidForChild(Map.of())
                        .build();
            }
            order = electedHigher.equals(a) ? 1 : -1;
        }
        var higher = order > 0 ? a : b;
        var lower = order > 0 ? b : a;
        Money higherEarnedLimit = earnedLimit(getRequired(earned, higher), childCare.getEarnedIncomeLimitShare());
        Money higherBasic = expenses.min(annual).min(higherEarnedLimit);
        Money periodicLimit = weeklyLimit(annual, childCare.getPeriodicWeeksDivisor())
                .times(Factor.of(weeks.getOrDefault(higher, 0)))
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money higherDeduction = higherBasic.min(periodicLimit);
        Money lowerEarnedLimit = earnedLimit(getRequired(earned, lower), childCare.getEarnedIncomeLimitShare());
        Money lowerBasic = expenses.min(annual).min(lowerEarnedLimit);
        Money lowerDeduction = lowerBasic.minus(higherDeduction).atLeastZero();
        deductions.put(higher, higherDeduction);
        deductions.put(lower, lowerDeduction);
        if (higherDeduction.isPositive()) {
            lines.put(
                    higher,
                    T778Lines.builder()
                            .totalExpensesPaid(expenses)
                            .annualLimit(annual)
                            .earnedIncomeLimit(higherEarnedLimit)
                            .basicLimit(higherBasic)
                            .otherPersonsClaim(Money.ZERO)
                            .higherIncomeLimit(periodicLimit)
                            .allowableDeduction(higherDeduction)
                            .build());
        }
        if (lowerDeduction.isPositive()) {
            lines.put(
                    lower,
                    T778Lines.builder()
                            .totalExpensesPaid(expenses)
                            .annualLimit(annual)
                            .earnedIncomeLimit(lowerEarnedLimit)
                            .basicLimit(lowerBasic)
                            .otherPersonsClaim(higherDeduction)
                            .higherIncomeLimit(Money.ZERO)
                            .allowableDeduction(lowerDeduction)
                            .build());
        }
        Money totalDeduction = higherDeduction.plus(lowerDeduction);
        return Result.builder()
                .deductions(deductions)
                .lines(lines)
                .paidForChild(allocateClaimed(totalDeduction, paidForChild))
                .build();
    }

    /**
     * ITA s. 118.3(1) C(a)(ii)(A): caps child care attributed to each eligible child at the actual s. 63 deduction
     * allowed. When the deduction is below total eligible payments across multiple children, allocates the deduction
     * pro-rata by eligible payments per child (largest-remainder cent rounding; see docs/model/personal-tax.md).
     */
    private static Map<PersonId, Money> allocateClaimed(Money deduction, Map<PersonId, Money> paidByChild) {
        if (!deduction.isPositive() || paidByChild.isEmpty()) {
            return Map.of();
        }
        Money totalPaid = paidByChild.values().stream().collect(Money.summing());
        if (!deduction.isLessThan(totalPaid)) {
            return paidByChild;
        }
        var figures = new LinkedHashMap<PersonId, WorkingMoney>(paidByChild.size());
        paidByChild.entrySet().stream()
                .sorted(Map.Entry.comparingByKey(Comparator.comparing(PersonId::value)))
                .forEach(entry -> figures.put(entry.getKey(), entry.getValue().toWorking()));
        return deduction.sharedAmongByFigures(figures);
    }

    /**
     * A person's earned income (s. 63(3)): salaries and wages (line 10100 and the like, (a)), the incomes from the
     * businesses carried on alone, a loss not netted ((c)), and the CPP disability pension ((d)).
     */
    static Money earnedIncome(Money employmentIncome, Money businessIncomes, Money cppDisabilityBenefits) {
        return employmentIncome.plus(businessIncomes).plus(cppDisabilityBenefits);
    }

    /** Form T778 Part B line 6: earned-income limit share of earned income, written to the cent. */
    private static Money earnedLimit(Money earned, Fraction earnedIncomeLimitShare) {
        return earned.times(earnedIncomeLimitShare).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    @FormLine(
            form = Form.T778,
            line = "67960",
            name = "Number of eligible children whom the disability amount can be claimed for")
    private static int dtcEligibleChildrenCount(
            List<ClaimedDependant> dependants, Predicate<ClaimedDependant> eligibleChild) {
        int count = 0;
        for (var d : dependants) {
            if (eligibleChild.test(d) && d.disabilityTaxCredit() && !d.hasAttendantMedical()) {
                count++;
            }
        }
        return count;
    }

    @FormLine(
            form = Form.T778,
            line = "10",
            name = "Weekly limit for the higher-income supporting person",
            precision = Precision.CENTS)
    private static WorkingMoney weeklyLimit(Money annual, int periodicWeeksDivisor) {
        return annual.dividedBy(periodicWeeksDivisor);
    }

    /** The income s. 63(2) compares, off a return worked without the deduction: its net income before s. 60(w). */
    static Money income(PersonalTax withoutIt) {
        return withoutIt.netIncome().plus(withoutIt.oasRecovery());
    }

    /** {@link #income} of each return. */
    static Map<PersonId, Money> incomes(Map<PersonId, PersonalTax> withoutIt) {
        var incomes = new LinkedHashMap<PersonId, Money>();
        withoutIt.forEach((id, tax) -> incomes.put(id, income(tax)));
        return incomes;
    }
}
