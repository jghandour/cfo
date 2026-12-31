package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PayerId;
import java.time.Year;
import lombok.Builder;

/**
 * A T5 slip as its payer fills it in: interest (box 13), foreign income and foreign tax paid (boxes 15 and 16), capital
 * gains dividends (box 18), and the dividends grossed up with the federal credit on each kind (boxes 24, 25, 26, 10, 11
 * and 12), the response's. The request's is {@link T5Slip}.
 */
@Builder(toBuilder = true)
public record T5SlipLines(
        PayerId payerId,

        @FormLine(form = Form.T5, line = "13", name = "Interest from Canadian sources", precision = Precision.CENTS)
        @FormLine(
                form = Form.T1_FEDERAL_WORKSHEET,
                line = "12100 line 2",
                name = "Boxes 13, 14, 15, and 30 of all T5 slips",
                precision = Precision.CENTS)
        Money interest,

        @FormLine(form = Form.T5, line = "15", name = "Foreign income", precision = Precision.CENTS)
        Money foreignIncome,

        @FormLine(form = Form.T5, line = "16", name = "Foreign tax paid", precision = Precision.CENTS)
        Money foreignTaxPaid,

        @FormLine(form = Form.T5, line = "18", name = "Capital gains dividends", precision = Precision.CENTS)
        Money capitalGainsDividends,

        @FormLine(
                form = Form.T5,
                line = "24",
                name = "Actual amount of eligible dividends",
                precision = Precision.CENTS)
        Money eligibleDividends,

        @FormLine(
                form = Form.T5,
                line = "25",
                name = "Taxable amount of eligible dividends",
                precision = Precision.CENTS)
        Money taxableEligibleDividends,

        @FormLine(
                form = Form.T5,
                line = "26",
                name = "Dividend tax credit for eligible dividends",
                precision = Precision.CENTS)
        Money eligibleDividendTaxCredit,

        @FormLine(
                form = Form.T5,
                line = "10",
                name = "Actual amount of dividends other than eligible dividends",
                precision = Precision.CENTS)
        Money nonEligibleDividends,

        @FormLine(
                form = Form.T5,
                line = "11",
                name = "Taxable amount of dividends other than eligible dividends",
                precision = Precision.CENTS)
        @FormLine(
                form = Form.T1_FEDERAL_WORKSHEET,
                line = "12000 line 3",
                name = "Box 11 of all T5 slips",
                precision = Precision.CENTS)
        Money taxableNonEligibleDividends,

        @FormLine(
                form = Form.T5,
                line = "12",
                name = "Dividend tax credit for dividends other than eligible dividends",
                precision = Precision.CENTS)
        Money nonEligibleDividendTaxCredit)
        implements Deflatable<T5SlipLines> {

    public T5SlipLines {
        requireNonNull(payerId);
        requireNonNull(interest);
        requireNonNull(foreignIncome);
        requireNonNull(foreignTaxPaid);
        requireNonNull(capitalGainsDividends);
        requireNonNull(eligibleDividends);
        requireNonNull(taxableEligibleDividends);
        requireNonNull(eligibleDividendTaxCredit);
        requireNonNull(nonEligibleDividends);
        requireNonNull(taxableNonEligibleDividends);
        requireNonNull(nonEligibleDividendTaxCredit);
    }

    static T5SlipLines of(Year year, TaxTables.Federal federal, T5Slip slip) {
        var worked = DividendSlip.worked(year, federal, slip);
        return T5SlipLines.builder()
                .payerId(slip.getPayerId())
                .interest(slip.getInterest())
                .foreignIncome(slip.getForeignIncome())
                .foreignTaxPaid(slip.getForeignTaxPaid())
                .capitalGainsDividends(slip.getCapitalGainsDividends())
                .eligibleDividends(slip.getEligibleDividends())
                .taxableEligibleDividends(worked.taxableEligible())
                .eligibleDividendTaxCredit(worked.eligibleCredit())
                .nonEligibleDividends(slip.getNonEligibleDividends())
                .taxableNonEligibleDividends(worked.taxableNonEligible())
                .nonEligibleDividendTaxCredit(worked.nonEligibleCredit())
                .build();
    }

    @Override
    public T5SlipLines deflate(Factor inflationFactor) {
        return toBuilder()
                .interest(interest.deflate(inflationFactor))
                .foreignIncome(foreignIncome.deflate(inflationFactor))
                .foreignTaxPaid(foreignTaxPaid.deflate(inflationFactor))
                .capitalGainsDividends(capitalGainsDividends.deflate(inflationFactor))
                .eligibleDividends(eligibleDividends.deflate(inflationFactor))
                .taxableEligibleDividends(taxableEligibleDividends.deflate(inflationFactor))
                .eligibleDividendTaxCredit(eligibleDividendTaxCredit.deflate(inflationFactor))
                .nonEligibleDividends(nonEligibleDividends.deflate(inflationFactor))
                .taxableNonEligibleDividends(taxableNonEligibleDividends.deflate(inflationFactor))
                .nonEligibleDividendTaxCredit(nonEligibleDividendTaxCredit.deflate(inflationFactor))
                .build();
    }
}
