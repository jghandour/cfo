package com.jagsits.financial.planning.corporation.model;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Statute;
import lombok.Builder;

/**
 * An inter-corporate loan's year: principal movements, simple daily interest accrued (ITA s. 12(3)), settled amounts,
 * borrower interest deduction (s. 20(1)(c)(i)), and the lender's deductible portion deemed active business income
 * (s. 129(6)).
 */
@Builder(toBuilder = true)
public record InterCorporateLoanYear(
        @Planner Money openingBalance,
        @Planner Money principalAdvanced,
        @Planner Money principalRepaid,
        @Planner Money closingBalance,

        @Statute(act = Act.INCOME_TAX_ACT, section = "20(1)(c)(i)", name = "Interest")
        Rate interestRate,

        @Statute(act = Act.INCOME_TAX_ACT, section = "12(3)", name = "Interest income")
        Money interestIncluded,

        @Statute(act = Act.INCOME_TAX_ACT, section = "20(1)(c)(i)", name = "Interest")
        Money interestDeductible,

        @Planner Money interestPaid,
        @Planner Money interestOwing,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "129(6)",
                name = "Investment income from associated corporation deemed to be active business income")
        Money deductiblePortion)
        implements Deflatable<InterCorporateLoanYear> {

    public InterCorporateLoanYear {
        requireNonNull(openingBalance);
        requireNonNull(principalAdvanced);
        requireNonNull(principalRepaid);
        requireNonNull(closingBalance);
        requireNonNull(interestRate);
        requireNonNull(interestIncluded);
        requireNonNull(interestDeductible);
        requireNonNull(interestPaid);
        requireNonNull(interestOwing);
        requireNonNull(deductiblePortion);
    }

    @Override
    public InterCorporateLoanYear deflate(Factor inflationFactor) {
        return toBuilder()
                .openingBalance(openingBalance.deflate(inflationFactor))
                .principalAdvanced(principalAdvanced.deflate(inflationFactor))
                .principalRepaid(principalRepaid.deflate(inflationFactor))
                .closingBalance(closingBalance.deflate(inflationFactor))
                .interestIncluded(interestIncluded.deflate(inflationFactor))
                .interestDeductible(interestDeductible.deflate(inflationFactor))
                .interestPaid(interestPaid.deflate(inflationFactor))
                .interestOwing(interestOwing.deflate(inflationFactor))
                .deductiblePortion(deductiblePortion.deflate(inflationFactor))
                .build();
    }
}
