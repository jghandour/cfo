package com.jagsits.financial.common;

import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Given;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * An investment's distributions, each a share of its value a year (empty: zero). A fund's annual tax breakdown gives
 * each per unit: divide by the unit price. Foreign income is before the foreign tax withheld, which is credited against
 * the owner's tax; eligible dividends are from Canadian public companies; capital gains are those its funds distribute,
 * realized without a sale; return of capital isn't taxed and lowers the cost base when paid out.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class Yields {

    public static final Yields NONE = Yields.builder().build();

    @FormLine(form = Form.T5, line = "13", name = "Interest from Canadian sources")
    @NotNull
    @PositiveOrZero
    @DecimalMax("1")
    @Builder.Default
    Rate interestRate = Rate.ZERO;

    @FormLine(form = Form.T5, line = "15", name = "Foreign income")
    @NotNull
    @PositiveOrZero
    @DecimalMax("1")
    @Builder.Default
    Rate foreignIncomeRate = Rate.ZERO;

    @FormLine(form = Form.T5, line = "16", name = "Foreign tax paid")
    @NotNull
    @PositiveOrZero
    @DecimalMax("1")
    @Builder.Default
    Rate foreignTaxRate = Rate.ZERO;

    @FormLine(form = Form.T5, line = "24", name = "Actual amount of eligible dividends")
    @NotNull
    @PositiveOrZero
    @DecimalMax("1")
    @Builder.Default
    Rate eligibleDividendRate = Rate.ZERO;

    @FormLine(form = Form.T5, line = "10", name = "Actual amount of dividends other than eligible dividends")
    @NotNull
    @PositiveOrZero
    @DecimalMax("1")
    @Builder.Default
    Rate nonEligibleDividendRate = Rate.ZERO;

    @FormLine(form = Form.T3_SLIP, line = "21", name = "Capital gains")
    @NotNull
    @PositiveOrZero
    @DecimalMax("1")
    @Builder.Default
    Rate capitalGainsRate = Rate.ZERO;

    @NotNull
    @PositiveOrZero
    @DecimalMax("1")
    @Builder.Default
    @Given
    Rate returnOfCapitalRate = Rate.ZERO;
}
