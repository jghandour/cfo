package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.constraints.*;
import lombok.*;
import lombok.extern.jackson.Jacksonized;

/**
 * One of the three years before, as Schedule 53's Part 2 has it: its taxable income, the least of its lines 400 to
 * 428 and its aggregate investment income, before the year's losses carried back to it (A to C) and after (F to H).
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class T2Schedule53PriorYear {
    /** 1 for the first previous tax year, to 3. */
    @Min(1)
    @Max(CarryBackWindow.YEARS)
    int yearsBefore;

    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "248(1) \"specified future tax consequence\"",
            name = "Specified future tax consequence")
    @NotNull
    @Builder.Default
    Money taxableIncomeBefore = Money.ZERO;

    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "248(1) \"specified future tax consequence\"",
            name = "Specified future tax consequence")
    @NotNull
    @Builder.Default
    Money smallBusinessIncomeBefore = Money.ZERO;

    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "248(1) \"specified future tax consequence\"",
            name = "Specified future tax consequence")
    @NotNull
    @Builder.Default
    Money aggregateInvestmentIncomeBefore = Money.ZERO;

    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "248(1) \"specified future tax consequence\"",
            name = "Specified future tax consequence")
    @NotNull
    @Builder.Default
    Money taxableIncomeAfter = Money.ZERO;

    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "248(1) \"specified future tax consequence\"",
            name = "Specified future tax consequence")
    @NotNull
    @Builder.Default
    Money smallBusinessIncomeAfter = Money.ZERO;

    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "248(1) \"specified future tax consequence\"",
            name = "Specified future tax consequence")
    @NotNull
    @Builder.Default
    Money aggregateInvestmentIncomeAfter = Money.ZERO;
}
