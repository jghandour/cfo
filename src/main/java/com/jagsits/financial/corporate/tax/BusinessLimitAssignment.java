package com.jagsits.financial.corporate.tax;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.LocalDate;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * What a corporation assigns of its business limit to a CCPC it serves (ITA s. 125(3.2); T2 page 5, a row of columns L
 * to N), keyed by that corporation's id.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class BusinessLimitAssignment {

    /** What it paid the recipient for services or property, income of the recipient's under clause 125(1)(a)(i)(B). */
    // At the cent: an amount paid; the T2 writes it in dollars.
    @FormLine(
            form = Form.T2,
            line = "500",
            name = "Income paid under clause 125(1)(a)(i)(B) to the corporation identified in column L",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    Money incomePaid;

    /** Of incomePaid, the part for services or property the recipient provided directly to it (s. 125(3.2)(a), A). */
    @Statute(act = Act.INCOME_TAX_ACT, section = "125(3.2)(a)", name = "Income from services provided directly")
    @NotNull
    @PositiveOrZero
    Money incomeProvidedDirectly;

    /**
     * Of incomeProvidedDirectly, the part it deducts in computing its own income referred to in clause 125(1)(a)(i)(A)
     * or (B) (s. 125(3.2)(c), B). Left out: none.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "125(3.2)(c)", name = "Assignment within income less deductible part")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money deductibleAgainstSpecifiedIncome = Money.ZERO;

    @FormLine(
            form = Form.T2,
            line = "505",
            name = "Business limit assigned to corporation identified in column L",
            precision = Precision.DOLLARS)
    @NotNull
    @Positive
    Money amount;

    /**
     * The first day of the recipient's taxation year it's assigned for, where the recipient isn't in the request (s.
     * 125(3.2)(b): the assigner's year must end in it); one in the request gives its own.
     */
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    LocalDate taxYearStart;

    /** The last day of that taxation year, given with taxYearStart. */
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    LocalDate taxYearEnd;

    public Optional<LocalDate> findTaxYearStart() {
        return Optional.ofNullable(taxYearStart);
    }

    public Optional<LocalDate> findTaxYearEnd() {
        return Optional.ofNullable(taxYearEnd);
    }
}
