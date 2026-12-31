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
 * A T3 slip as its trust fills it in: capital gains (box 21), foreign non-business income and tax paid (boxes 25 and
 * 34), other income (box 26), qualifying pension income (box 31), and dividends grossed up (s. 82(1)(b): s. 104(19)
 * makes them taxable dividends the beneficiary received) with the federal credit on each kind (s. 121).
 *
 * <p>The response's (boxes 21, 25, 34, 26, 31, 49, 50, 51, 23, 32 and 39); the request's is {@link T3Slip}.
 *
 * @param payerId the trust
 */
@Builder(toBuilder = true)
public record T3SlipLines(
        PayerId payerId,

        @FormLine(form = Form.T3_SLIP, line = "21", name = "Capital gains", precision = Precision.CENTS)
        Money capitalGains,

        @FormLine(form = Form.T3_SLIP, line = "25", name = "Foreign non-business income", precision = Precision.CENTS)
        Money foreignNonBusinessIncome,

        @FormLine(
                form = Form.T3_SLIP,
                line = "34",
                name = "Foreign non-business income tax paid",
                precision = Precision.CENTS)
        Money foreignNonBusinessIncomeTaxPaid,

        @FormLine(form = Form.T3_SLIP, line = "26", name = "Other income", precision = Precision.CENTS)
        Money otherIncome,

        @FormLine(form = Form.T3_SLIP, line = "31", name = "Qualifying pension income", precision = Precision.CENTS)
        Money qualifyingPensionIncome,

        @FormLine(
                form = Form.T3_SLIP,
                line = "49",
                name = "Actual amount of eligible dividends",
                precision = Precision.CENTS)
        Money eligibleDividends,

        @FormLine(
                form = Form.T3_SLIP,
                line = "50",
                name = "Taxable amount of eligible dividends",
                precision = Precision.CENTS)
        Money taxableEligibleDividends,

        @FormLine(
                form = Form.T3_SLIP,
                line = "51",
                name = "Dividend tax credit for eligible dividends",
                precision = Precision.CENTS)
        Money eligibleDividendTaxCredit,

        @FormLine(
                form = Form.T3_SLIP,
                line = "23",
                name = "Actual amount of dividends other than eligible dividends",
                precision = Precision.CENTS)
        Money nonEligibleDividends,

        @FormLine(
                form = Form.T3_SLIP,
                line = "32",
                name = "Taxable amount of dividends other than eligible dividends",
                precision = Precision.CENTS)
        @FormLine(
                form = Form.T1_FEDERAL_WORKSHEET,
                line = "12000 line 1",
                name = "Box 32 of all T3 slips",
                precision = Precision.CENTS)
        Money taxableNonEligibleDividends,

        @FormLine(
                form = Form.T3_SLIP,
                line = "39",
                name = "Dividend tax credit for dividends other than eligible dividends",
                precision = Precision.CENTS)
        Money nonEligibleDividendTaxCredit)
        implements Deflatable<T3SlipLines> {

    public T3SlipLines {
        requireNonNull(payerId);
        requireNonNull(capitalGains);
        requireNonNull(foreignNonBusinessIncome);
        requireNonNull(foreignNonBusinessIncomeTaxPaid);
        requireNonNull(otherIncome);
        requireNonNull(qualifyingPensionIncome);
        requireNonNull(eligibleDividends);
        requireNonNull(taxableEligibleDividends);
        requireNonNull(eligibleDividendTaxCredit);
        requireNonNull(nonEligibleDividends);
        requireNonNull(taxableNonEligibleDividends);
        requireNonNull(nonEligibleDividendTaxCredit);
    }

    static T3SlipLines of(Year year, TaxTables.Federal federal, T3Slip slip) {
        var worked = DividendSlip.worked(year, federal, slip);
        return T3SlipLines.builder()
                .payerId(slip.getPayerId())
                .capitalGains(slip.getCapitalGains())
                .foreignNonBusinessIncome(slip.getForeignNonBusinessIncome())
                .foreignNonBusinessIncomeTaxPaid(slip.getForeignNonBusinessIncomeTaxPaid())
                .otherIncome(slip.getOtherIncome())
                .qualifyingPensionIncome(slip.getQualifyingPensionIncome())
                .eligibleDividends(slip.getEligibleDividends())
                .taxableEligibleDividends(worked.taxableEligible())
                .eligibleDividendTaxCredit(worked.eligibleCredit())
                .nonEligibleDividends(slip.getNonEligibleDividends())
                .taxableNonEligibleDividends(worked.taxableNonEligible())
                .nonEligibleDividendTaxCredit(worked.nonEligibleCredit())
                .build();
    }

    @Override
    public T3SlipLines deflate(Factor inflationFactor) {
        return toBuilder()
                .capitalGains(capitalGains.deflate(inflationFactor))
                .foreignNonBusinessIncome(foreignNonBusinessIncome.deflate(inflationFactor))
                .foreignNonBusinessIncomeTaxPaid(foreignNonBusinessIncomeTaxPaid.deflate(inflationFactor))
                .otherIncome(otherIncome.deflate(inflationFactor))
                .qualifyingPensionIncome(qualifyingPensionIncome.deflate(inflationFactor))
                .eligibleDividends(eligibleDividends.deflate(inflationFactor))
                .taxableEligibleDividends(taxableEligibleDividends.deflate(inflationFactor))
                .eligibleDividendTaxCredit(eligibleDividendTaxCredit.deflate(inflationFactor))
                .nonEligibleDividends(nonEligibleDividends.deflate(inflationFactor))
                .taxableNonEligibleDividends(taxableNonEligibleDividends.deflate(inflationFactor))
                .nonEligibleDividendTaxCredit(nonEligibleDividendTaxCredit.deflate(inflationFactor))
                .build();
    }
}
