package com.jagsits.financial.corporate.tax;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jagsits.financial.common.*;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.constraints.*;
import lombok.*;
import lombok.extern.jackson.Jacksonized;

/**
 * s. 125(7) "personal services business": a business of providing services where an individual performing them
 * for the corporation (an incorporated employee), or a person related to them, is a specified shareholder of it and
 * the incorporated employee would reasonably be regarded as an officer or employee of the one served but for the
 * corporation; unless (c) it employs in the business throughout the year more than five full-time employees, or (d)
 * what it's paid for the services is from a corporation associated with it in the year.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class PersonalServicesBusiness {
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "125(7) \"personal services business\"",
            name = "Personal services business")
    boolean incorporatedEmployee;

    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "125(7) \"personal services business\"",
            name = "Personal services business")
    boolean moreThanFiveFullTimeEmployees;

    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "125(7) \"personal services business\"",
            name = "Personal services business")
    boolean paidByAssociatedCorporation;

    /** Of the business's expenses, those s. 18(1)(p) doesn't allow a personal services business: added back when it is one. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "18(1)(p)", name = "Limitation re personal services business expenses")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money expensesNotAllowed = Money.ZERO;

    @JsonIgnore
    boolean isPersonalServicesBusiness() {
        return incorporatedEmployee && !moreThanFiveFullTimeEmployees && !paidByAssociatedCorporation;
    }
}
