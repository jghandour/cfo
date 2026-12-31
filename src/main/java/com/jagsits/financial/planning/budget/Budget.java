package com.jagsits.financial.planning.budget;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.UniqueIds;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class Budget {

    @NotNull
    @NotBlank
    PersonId ageBasisPersonId;

    /**
     * Fraction of recurring spending that continues once one of a couple has died, e.g. 0.7. Expenses can override it;
     * SINGLE expenses are never reduced.
     */
    @NotNull
    @DecimalMin("0")
    @DecimalMax("1")
    @Builder.Default
    @Given
    Factor survivorFactor = Factor.ONE;

    @UniqueIds
    @Builder.Default
    List<@Valid Expense> expenses = List.of();

    /**
     * Dated corporate shares by expense group: applies to every expense in that group that has no paidBy of its own
     * (and isn't a carrying charge), on payment dates within its span.
     */
    @Builder.Default
    List<@NotNull @Valid GroupShare> groupShares = List.of();

    @UniqueIds
    @Builder.Default
    List<@Valid Transfer> transfers = List.of();
}
