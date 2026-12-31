package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import jakarta.validation.constraints.*;
import lombok.*;
import lombok.extern.jackson.Jacksonized;

/**
 * Interest paid or payable by an associated corporation that the payer deducts (or may deduct) in computing its
 * active business income carried on in Canada (ITA s. 129(6)).
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class IncomeFromAssociatedCorporation {
    @NotNull
    @NotBlank
    CorporationId payerId;

    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "129(6)",
            name = "Investment income from associated corporation deemed to be active business income")
    @NotNull
    @PositiveOrZero
    Money deductiblePortion;

    /** Of investmentIncome.expenses, those made or incurred to gain or produce the deductible portion (s. 129(6)(a)(ii)). */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "129(6)",
            name = "Investment income from associated corporation deemed to be active business income")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money expenses = Money.ZERO;

    /** s. 125(1)(a)(i)(C): the payer isn't a CCPC, or elected under s. 256(2) for its year it was payable in. */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "125(1)(a)(i)(C)",
            name = "Income from associated non-CCPC or elected corporation")
    boolean payerNotACcpcOrElected;
}
