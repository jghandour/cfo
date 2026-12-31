package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.form.Form.T1206;
import static com.jagsits.financial.common.form.Form.T691;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import lombok.Builder;

/**
 * Form T1206 Part 2 working lines for federal tax on split income (ITA s. 120.4(2), (3), s. 121): line 8 (gross tax),
 * lines 19–21 (dividend tax credit on split dividends) and line 22 (floor after disability and dividend tax credits).
 */
@Builder(toBuilder = true)
public record T1206Lines(
        @FormLine(form = T1206, line = "8", name = "Federal tax on split income", precision = Precision.CENTS)
        Money federalTaxOnSplitIncome,

        @FormLine(
                form = T1206,
                line = "19",
                name = "Federal dividend tax credit on non-eligible split dividends",
                precision = Precision.CENTS)
        Money nonEligibleDividendTaxCredit,

        @FormLine(
                form = T1206,
                line = "20",
                name = "Federal dividend tax credit on eligible split dividends",
                precision = Precision.CENTS)
        Money eligibleDividendTaxCredit,

        @FormLine(
                form = T1206,
                line = "21",
                name = "Federal dividend tax credit on split income",
                precision = Precision.CENTS)
        Money dividendTaxCredit,

        @FormLine(
                form = T1206,
                line = "22",
                name = "Federal tax on split income after disability and dividend tax credits",
                precision = Precision.CENTS)
        @FormLine(
                form = T691,
                line = "Part 6 line 2",
                name = "Amount from line 22 of Form T1206",
                precision = Precision.CENTS)
        @FormLine(
                form = T691,
                line = "Part 6 line 6",
                name = "Amount from line 22 of Form T1206 added back",
                precision = Precision.CENTS)
        Money taxFloor)
        implements Deflatable<T1206Lines> {

    public T1206Lines {
        requireNonNull(federalTaxOnSplitIncome);
        requireNonNull(nonEligibleDividendTaxCredit);
        requireNonNull(eligibleDividendTaxCredit);
        requireNonNull(dividendTaxCredit);
        requireNonNull(taxFloor);
    }

    @Override
    public T1206Lines deflate(Factor inflationFactor) {
        return toBuilder()
                .federalTaxOnSplitIncome(federalTaxOnSplitIncome.deflate(inflationFactor))
                .nonEligibleDividendTaxCredit(nonEligibleDividendTaxCredit.deflate(inflationFactor))
                .eligibleDividendTaxCredit(eligibleDividendTaxCredit.deflate(inflationFactor))
                .dividendTaxCredit(dividendTaxCredit.deflate(inflationFactor))
                .taxFloor(taxFloor.deflate(inflationFactor))
                .build();
    }
}
