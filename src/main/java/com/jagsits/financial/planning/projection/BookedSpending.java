package com.jagsits.financial.planning.projection;

import static java.util.Comparator.comparing;

import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.ExpenseId;
import com.jagsits.financial.common.id.PolicyId;
import com.jagsits.financial.planning.budget.Expense;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.flow.Spending;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import com.jagsits.financial.planning.insurance.LifeInsurancePolicy;
import java.time.LocalDate;
import java.util.*;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * A year's spending and life insurance from the flows the household and the corporations booked: a corporation pays
 * part of the spending (its share counted once, as its own, even when the household pays it for the corporation) and
 * owns policies, so the household's flows alone can't give them.
 *
 * @param spent         expenseId → what was spent on it (every expense listed, in the plan's order)
 * @param corporatePaid expenseId → the corporations' share of it (every expense listed)
 * @param lifeInsurance policyId → its premiums and death benefit (policies with neither are left out), in the order
 *                      their first flow came, policies the same day in the plan's order
 */
@Builder(toBuilder = true)
record BookedSpending(
        Map<ExpenseId, Money> spent,
        Map<ExpenseId, Money> corporatePaid,
        Map<PolicyId, LifeInsuranceYear> lifeInsurance) {

    BookedSpending {
        spent = Maps.copyOf(spent);
        corporatePaid = Maps.copyOf(corporatePaid);
        lifeInsurance = Maps.copyOf(lifeInsurance);
    }

    static BookedSpending of(
            List<HouseholdFlow> household,
            Collection<List<CorporateFlow>> corporations,
            List<Expense> expenses,
            List<LifeInsurancePolicy> policies) {
        var spent = new LinkedHashMap<ExpenseId, Money>();
        var corporatePaid = new LinkedHashMap<ExpenseId, Money>();
        expenses.forEach(e -> {
            spent.put(e.getId(), Money.ZERO);
            corporatePaid.put(e.getId(), Money.ZERO);
        });
        var insurance = new Insurance();
        var own = new Tally(spent, insurance);
        household.forEach(flow -> flow.tally(own));
        var corporate = new CorporateTally(spent, insurance, corporatePaid);
        corporations.forEach(booked -> booked.forEach(flow -> flow.tally(corporate)));
        return BookedSpending.builder()
                .spent(spent)
                .corporatePaid(corporatePaid)
                .lifeInsurance(insurance.inOrder(policies))
                .build();
    }

    Money totalSpent() {
        return Money.sum(spent.values());
    }

    static Money totalSpent(List<HouseholdFlow> household, Collection<List<CorporateFlow>> corporations) {
        var total = new Total();
        household.forEach(flow -> flow.tally(total));
        corporations.forEach(booked -> booked.forEach(flow -> flow.tally(total)));
        return total.spent;
    }

    Money totalCorporatePaid() {
        return Money.sum(corporatePaid.values());
    }

    @RequiredArgsConstructor
    private static class Tally implements Spending {
        private final Map<ExpenseId, Money> spent;
        private final Insurance insurance;

        @Override
        public void expense(ExpenseId expense, Money amount) {
            spent.merge(expense, amount, Money::plus);
        }

        @Override
        public void premium(PolicyId policy, LocalDate date, Money amount) {
            insurance.add(policy, date, amount, Money.ZERO);
        }

        @Override
        public void deathBenefit(PolicyId policy, LocalDate date, Money amount) {
            insurance.add(policy, date, Money.ZERO, amount);
        }
    }

    private static final class CorporateTally extends Tally {
        private final Map<ExpenseId, Money> corporatePaid;

        CorporateTally(Map<ExpenseId, Money> spent, Insurance insurance, Map<ExpenseId, Money> corporatePaid) {
            super(spent, insurance);
            this.corporatePaid = corporatePaid;
        }

        @Override
        public void expense(ExpenseId expense, Money amount) {
            super.expense(expense, amount);
            corporatePaid.merge(expense, amount, Money::plus);
        }
    }

    private static final class Total implements Spending {
        private Money spent = Money.ZERO;

        @Override
        public void expense(ExpenseId expense, Money amount) {
            spent = spent.plus(amount);
        }

        @Override
        public void premium(PolicyId policy, LocalDate date, Money amount) {}

        @Override
        public void deathBenefit(PolicyId policy, LocalDate date, Money amount) {}
    }

    private static final class Insurance {
        private final Map<PolicyId, LifeInsuranceYear> years = new HashMap<>();
        private final Map<PolicyId, LocalDate> first = new HashMap<>();

        void add(PolicyId policy, LocalDate date, Money premium, Money benefit) {
            var paid = LifeInsuranceYear.builder()
                    .premiums(premium)
                    .benefit(benefit)
                    .build();
            years.merge(
                    policy,
                    paid,
                    (a, b) -> LifeInsuranceYear.builder()
                            .premiums(a.premiums().plus(b.premiums()))
                            .benefit(a.benefit().plus(b.benefit()))
                            .build());
            first.merge(policy, date, (a, b) -> a.isBefore(b) ? a : b);
        }

        Map<PolicyId, LifeInsuranceYear> inOrder(List<LifeInsurancePolicy> policies) {
            var order = new HashMap<PolicyId, Integer>();
            for (int i = 0; i < policies.size(); i++) {
                order.put(policies.get(i).getId(), i);
            }
            var ordered = new LinkedHashMap<PolicyId, LifeInsuranceYear>();
            years.keySet().stream()
                    .sorted(comparing((PolicyId p) -> first.get(p))
                            .thenComparing(p -> order.getOrDefault(p, Integer.MAX_VALUE)))
                    .forEach(p -> ordered.put(p, years.get(p)));
            return ordered;
        }
    }
}
