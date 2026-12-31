package com.jagsits.financial.planning.household.loan;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import lombok.Builder;

/**
 * A direct spousal loan's year: principal activity, interest settled on December 31, the lender's s. 12(1)(c) inclusion,
 * the borrower's s. 20(1)(c)(i) carrying charge deduction, and whether s. 74.5(2) keeps investment income and capital
 * gains from attributing to the lender.
 */
@Builder(toBuilder = true)
public record SpousalLoanYear(
        @Planner Money openingBalance,
        @Planner Money principalAdvanced,
        @Planner Money principalRepaid,
        @Planner Money closingBalance,

        @Statute(act = Act.INCOME_TAX_ACT, section = "74.5(2)(a)", name = "Rate of interest")
        Rate interestRate,

        @Statute(act = Act.INCOME_TAX_ACT, section = "74.5(2)(a)(i)", name = "Prescribed rate")
        Rate prescribedRate,

        @Statute(act = Act.INCOME_TAX_ACT, section = "74.5(2)(b)", name = "Interest paid within 30 days")
        Money interestPaid,

        @FormLine(
                form = Form.T1,
                line = "12100",
                name = "Interest and other investment income",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "12(1)(c)", name = "Interest")
        Money interestIncluded,

        @FormLine(
                form = Form.T1,
                line = "22100",
                name = "Carrying charges, interest expenses and other expenses",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "20(1)(c)(i)", name = "Interest")
        Money interestDeductible,

        @Statute(act = Act.INCOME_TAX_ACT, section = "74.5(2)", name = "Loans for value")
        boolean qualifies)
        implements Deflatable<SpousalLoanYear> {

    public SpousalLoanYear {
        requireNonNull(openingBalance);
        requireNonNull(principalAdvanced);
        requireNonNull(principalRepaid);
        requireNonNull(closingBalance);
        requireNonNull(interestRate);
        requireNonNull(prescribedRate);
        requireNonNull(interestPaid);
        requireNonNull(interestIncluded);
        requireNonNull(interestDeductible);
    }

    @Override
    public SpousalLoanYear deflate(Factor inflationFactor) {
        return toBuilder()
                .openingBalance(openingBalance.deflate(inflationFactor))
                .principalAdvanced(principalAdvanced.deflate(inflationFactor))
                .principalRepaid(principalRepaid.deflate(inflationFactor))
                .closingBalance(closingBalance.deflate(inflationFactor))
                .interestPaid(interestPaid.deflate(inflationFactor))
                .interestIncluded(interestIncluded.deflate(inflationFactor))
                .interestDeductible(interestDeductible.deflate(inflationFactor))
                .build();
    }
}
