package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.form.Form.T778;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import lombok.Builder;

/** Form T778 working lines for the child care expenses deduction (ITA s. 63). */
@Builder(toBuilder = true)
public record T778Lines(
        @FormLine(form = T778, line = "67950", name = "Total child care expenses paid", precision = Precision.CENTS)
        @FormLine(
                form = T778,
                line = "5",
                name = "Total child care expenses paid (Part B)",
                precision = Precision.CENTS)
        Money totalExpensesPaid,

        @FormLine(form = T778, line = "4", name = "Annual limit for eligible children", precision = Precision.CENTS)
        Money annualLimit,

        @FormLine(form = T778, line = "6", name = "Two-thirds of earned income", precision = Precision.CENTS)
        Money earnedIncomeLimit,

        @FormLine(form = T778, line = "7", name = "Basic limit for child care expenses", precision = Precision.CENTS)
        Money basicLimit,

        @FormLine(
                form = T778,
                line = "8",
                name = "Child care expenses deducted by the higher-income supporting person",
                precision = Precision.CENTS)
        Money otherPersonsClaim,

        @FormLine(
                form = T778,
                line = "67980",
                name = "Periodic limit for the higher-income supporting person",
                precision = Precision.CENTS)
        @FormLine(form = T778, line = "11", name = "Periodic limit for weeks", precision = Precision.CENTS)
        Money higherIncomeLimit,

        @FormLine(form = T778, line = "9", name = "Allowable deduction", precision = Precision.CENTS)
        @FormLine(form = T778, line = "14", name = "Allowable deduction (Part C)", precision = Precision.CENTS)
        Money allowableDeduction)
        implements Deflatable<T778Lines> {

    public T778Lines {
        requireNonNull(totalExpensesPaid);
        requireNonNull(annualLimit);
        requireNonNull(earnedIncomeLimit);
        requireNonNull(basicLimit);
        requireNonNull(otherPersonsClaim);
        requireNonNull(higherIncomeLimit);
        requireNonNull(allowableDeduction);
    }

    @Override
    public T778Lines deflate(Factor inflationFactor) {
        return toBuilder()
                .totalExpensesPaid(totalExpensesPaid.deflate(inflationFactor))
                .annualLimit(annualLimit.deflate(inflationFactor))
                .earnedIncomeLimit(earnedIncomeLimit.deflate(inflationFactor))
                .basicLimit(basicLimit.deflate(inflationFactor))
                .otherPersonsClaim(otherPersonsClaim.deflate(inflationFactor))
                .higherIncomeLimit(higherIncomeLimit.deflate(inflationFactor))
                .allowableDeduction(allowableDeduction.deflate(inflationFactor))
                .build();
    }
}
