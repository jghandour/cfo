package com.jagsits.financial.planning.business;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * A business's income and expenses in its owner's year that includes the start, before the start (s. 9): a
 * corporation's taxation year.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class BeforeStart {

    /**
     * Its gross business income (s. 9(1)), before its expenses and the salaries it paid; without a corporation's
     * interest on a loan to another of the plan's corporations, which the plan works out from the loan for those days
     * (s. 12(3)) and adds itself.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "9(1)", name = "Income")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money businessIncome = Money.ZERO;

    /**
     * What it spent to earn it, deductible from it (s. 9(1), 18(1)(a)); the salaries it paid aren't among them, nor a
     * corporation's interest on a loan from another of the plan's corporations, which the plan works out from the loan
     * for those days (s. 20(1)(c)) and deducts itself.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "18(1)(a)", name = "General limitations")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money expenses = Money.ZERO;
}
