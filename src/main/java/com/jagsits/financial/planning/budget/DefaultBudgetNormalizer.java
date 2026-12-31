package com.jagsits.financial.planning.budget;

import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.common.Growth;
import com.jagsits.financial.planning.event.PlanDate;
import java.time.LocalDate;
import java.util.function.BiPredicate;
import java.util.function.UnaryOperator;

class DefaultBudgetNormalizer implements BudgetNormalizer {

    @Override
    public Budget normalize(
            Budget budget,
            LocalDate startDate,
            AccountId cashFlowAccountId,
            UnaryOperator<AccountId> cashFlowAccountOf,
            BiPredicate<CorporationId, PersonId> employs) {
        return budget.withExpenses(budget.getExpenses().stream()
                        .map(e -> e.withStarts(e.findStarts().orElse(PlanDate.of(startDate)))
                                .withPaidBy(e.findPaidBy()
                                        .map(p -> paidBy(p, employs))
                                        .orElse(null))
                                .withSurvivorFactor(e.findSurvivorFactor().orElse(budget.getSurvivorFactor()))
                                .withFromAccountId(e.findFromAccountId().orElse(cashFlowAccountId))
                                .withAmount(e.getAmount().normalized(Growth.inflation())))
                        .toList())
                .withGroupShares(budget.getGroupShares().stream()
                        .map(s -> s.withPaidBy(paidBy(s.getPaidBy(), employs)))
                        .toList())
                .withTransfers(budget.getTransfers().stream()
                        .map(t -> t.withStarts(t.findStarts().orElse(PlanDate.of(startDate)))
                                .withFromAccountId(t.findFromAccountId()
                                        .orElseGet(() -> cashFlowAccountOf.apply(t.getToAccountId())))
                                .withAmount(t.getAmount().normalized(Growth.inflation())))
                        .toList());
    }

    private static Expense.PaidBy paidBy(Expense.PaidBy paidBy, BiPredicate<CorporationId, PersonId> employs) {
        var corporation = paidBy.getCorporationId();
        return paidBy.withTaxableBenefitAs(paidBy.findTaxableBenefitTo()
                .map(person -> paidBy.findTaxableBenefitAs()
                        .orElse(
                                employs.test(corporation, person)
                                        ? Expense.PaidBy.BenefitType.EMPLOYEE
                                        : Expense.PaidBy.BenefitType.SHAREHOLDER))
                .orElse(null));
    }
}
