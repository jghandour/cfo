package com.jagsits.financial.planning.trust;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.SimpleInterest;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.time.Year;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;

/**
 * Lent to the trust at interest, not repaid in the plan: a genuine loan isn't property held on s. 75(2)'s conditions,
 * but s. 74.3 (a designated person beneficiary) and s. 56(4.1) (another not dealing at arm's length) reach its income
 * unless it's lent for value.
 */
@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
@Jacksonized
public final class LoanContribution extends Contribution {

    /** Simple interest a year, from the day it's made (docs/model/trusts.md, Conventions). */
    @NotNull
    @DecimalMin("0")
    @DecimalMax("1")
    @Given
    Rate interestRate;

    /**
     * Each year's interest is paid, by the trust on December 31, within s. 74.5(2)(b)'s and s. 56(4.2)(b)'s 30 days.
     * False, none is paid: the lender includes none and the trust deducts none.
     */
    @Builder.Default
    boolean interestPaid = true;

    /**
     * One of the main reasons for making it was to reduce tax by having its income taxed in a beneficiary's hands (s.
     * 56(4.1)(b)), a fact of the lender's purposes.
     */
    @Builder.Default
    @Statute(act = Act.INCOME_TAX_ACT, section = "56(4.1)(b)", name = "Main reasons for the loan")
    boolean mainReasons = true;

    /**
     * Its interest rate is what parties dealing at arm's length would have agreed when it was made, having regard to
     * all the circumstances (s. 74.5(2)(a)(ii), s. 56(4.2)(a)(ii)): lent for value at it, with its interest paid, even
     * below the prescribed rate.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "74.5(2)(a)(ii)", name = "Arm's length rate")
    boolean interestAtArmsLength;

    @Override
    public Money interest(Year year) {
        LocalDate end = year.atDay(year.length());
        if (!interestPaid || getDate().isAfter(end)) {
            return Money.ZERO;
        }
        LocalDate from = getDate().isBefore(year.atDay(1)) ? year.atDay(1) : getDate();
        return SimpleInterest.inCalendarYear(getAmount(), interestRate, from, end.plusDays(1), year);
    }

    @Override
    public Type getType() {
        return Type.LOAN;
    }
}
