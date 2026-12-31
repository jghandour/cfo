package com.jagsits.financial.planning.optimization;

import static java.util.Comparator.naturalOrder;
import static java.util.stream.Collectors.toSet;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.ExpenseId;
import com.jagsits.financial.planning.budget.Expense;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.optimization.DecisionVariable.Variant;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import java.math.BigDecimal;
import java.util.List;

/**
 * The highest sustainable spending's extra expense: an amount a year in startDate dollars, growing with inflation as
 * the budget's do, from when the household is fully retired (its last taxpayer's retirement) to the end of the plan,
 * with the budget's survivor share after a first death.
 */
final class ExtraSpending {

    /**
     * The search's precision, a year.
     */
    static final BigDecimal STEP = BigDecimal.valueOf(1_000);

    static final BigDecimal FIRST_GUESS = BigDecimal.valueOf(16_000);
    /**
     * Where the search stops looking higher, a year.
     */
    static final BigDecimal MOST = BigDecimal.valueOf(4_096_000);

    private static final String ID = "optimization-extra-spending";

    private ExtraSpending() {}

    public enum From {
        RETIREMENT,
        START
    }

    /**
     * The variant whose runs add the extra expense to its budget ({@code Decisions.addedExpenses}: the plan stays the
     * same request, so its guesses share its preparation); none for zero.
     */
    static Variant added(Variant variant, BigDecimal perYear, From from) {
        if (perYear.signum() == 0) {
            return variant;
        }
        var plan = variant.decided();
        var expense = Expense.builder()
                .id(unusedId(plan))
                .name("Extra spending")
                .amount(PlanAmount.Fixed.builder().value(Money.of(perYear)).build())
                .starts(
                        switch (from) {
                            case RETIREMENT ->
                                PlanDate.of(plan.getTaxpayers().stream()
                                        .map(Taxpayer::getRetirementDate)
                                        .max(naturalOrder())
                                        .orElseThrow());
                            case START -> null;
                        })
                .build();
        return variant.toBuilder()
                .decisions(variant.decisions().toBuilder()
                        .addedExpenses(List.of(expense))
                        .build())
                .build();
    }

    /**
     * An id none of the plan's expenses has: the plan was validated without it, so one the user gave it isn't unique.
     */
    private static ExpenseId unusedId(ProjectionRequest plan) {
        var used = plan.getBudget().getExpenses().stream().map(Expense::getId).collect(toSet());
        var id = ExpenseId.of(ID);
        for (int n = 2; used.contains(id); n++) {
            id = ExpenseId.of(ID + "-" + n);
        }
        return id;
    }
}
