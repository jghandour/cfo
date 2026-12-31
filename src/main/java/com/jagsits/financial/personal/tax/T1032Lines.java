package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.form.Form.T1032;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import lombok.Builder;

/**
 * Form T1032 working lines for the transferring pensioner: eligible pension income, marital-period proration, maximum
 * split-pension amount and elected split-pension amount (ITA s. 60.03).
 */
@Builder(toBuilder = true)
public record T1032Lines(
        @FormLine(form = T1032, line = "68020", name = "Eligible pension income", precision = Precision.CENTS)
        @FormLine(form = T1032, line = "23", name = "Amount from line 1", precision = Precision.CENTS)
        Money eligiblePensionIncome,

        @FormLine(
                form = T1032,
                line = "68030",
                name = "Eligible pension income adjusted for marital status change",
                precision = Precision.CENTS)
        @FormLine(
                form = T1032,
                line = "19",
                name = "Eligible pension income after marital status adjustment",
                precision = Precision.CENTS)
        Money proratedEligiblePensionIncome,

        @FormLine(form = T1032, line = "21", name = "Maximum split-pension amount", precision = Precision.CENTS)
        Money maximumSplitPensionAmount,

        @FormLine(form = T1032, line = "22", name = "Elected split-pension amount", precision = Precision.CENTS)
        @FormLine(
                form = T1032,
                line = "30",
                name = "Split-pension amount for pension income amount",
                precision = Precision.CENTS)
        Money electedSplitPensionAmount)
        implements Deflatable<T1032Lines> {

    public T1032Lines {
        requireNonNull(eligiblePensionIncome);
        requireNonNull(proratedEligiblePensionIncome);
        requireNonNull(maximumSplitPensionAmount);
        requireNonNull(electedSplitPensionAmount);
    }

    @Override
    public T1032Lines deflate(Factor inflationFactor) {
        return toBuilder()
                .eligiblePensionIncome(eligiblePensionIncome.deflate(inflationFactor))
                .proratedEligiblePensionIncome(proratedEligiblePensionIncome.deflate(inflationFactor))
                .maximumSplitPensionAmount(maximumSplitPensionAmount.deflate(inflationFactor))
                .electedSplitPensionAmount(electedSplitPensionAmount.deflate(inflationFactor))
                .build();
    }
}
