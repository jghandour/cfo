package com.jagsits.financial.corporate.tax;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.constraints.NotNull;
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
 * A corporation's income from serving a private corporation it or its shareholders hold an interest in (Schedule 7
 * Part 7, a row of columns EE to GG), keyed by that corporation's id. A payer in the request gives what it assigns on
 * its own return (businessLimitAssignments); one outside it, here.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class IncomeFromPrivateCorporation {

    /**
     * The part of its business income from services or property provided to the payer, directly or indirectly (s.
     * 125(7) "specified corporate income" (a)(i)), not eligible for the small business deduction but for the business
     * limit the payer assigns it.
     */
    // At the cent: income earned, part of its business income; Schedule 7 writes it in dollars.
    @FormLine(
            form = Form.T2_SCHEDULE_7,
            line = "610",
            name = "Income described under clause 125(1)(a)(i)(B) from the corporation identified in column EE",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    Money income;

    /** What a payer outside the request assigns it of its business limit (s. 125(3.2)). Left out: none. */
    @FormLine(
            form = Form.T2_SCHEDULE_7,
            line = "620",
            name = "Business limit assigned from the corporation identified in column EE",
            precision = Precision.DOLLARS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money businessLimitAssigned;

    /** Of income, the part for services or property provided directly to the payer (s. 125(3.2)(a), A). */
    @Statute(act = Act.INCOME_TAX_ACT, section = "125(3.2)(a)", name = "Income from services provided directly")
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money incomeProvidedDirectly;

    /**
     * Of incomeProvidedDirectly, the part the payer deducts in computing its own income referred to in clause
     * 125(1)(a)(i)(A) or (B) (s. 125(3.2)(c), B). Left out: none.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "125(3.2)(c)", name = "Assignment within income less deductible part")
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money deductibleAgainstSpecifiedIncome;

    /** The last day of the payer's taxation year it assigns for (s. 125(3.2)(b): it must end in this year). */
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    LocalDate taxYearEnd;

    public Optional<Money> findBusinessLimitAssigned() {
        return Optional.ofNullable(businessLimitAssigned);
    }

    public Optional<Money> findIncomeProvidedDirectly() {
        return Optional.ofNullable(incomeProvidedDirectly);
    }

    public Optional<Money> findDeductibleAgainstSpecifiedIncome() {
        return Optional.ofNullable(deductibleAgainstSpecifiedIncome);
    }

    public Optional<LocalDate> findTaxYearEnd() {
        return Optional.ofNullable(taxYearEnd);
    }
}
