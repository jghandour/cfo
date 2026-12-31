package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import lombok.Builder;

/**
 * Schedule 53's Part 1, the general rate income pool at the year end (s. 89(1) "general rate income pool").
 *
 * @param smallBusinessIncome       130: the least of T2 lines 400, 405, 410 and 428
 * @param aggregateInvestmentIncome 140: the lesser of aggregate investment income and taxable income
 * @param firstPreviousYear         500: H times what the losses carried back took off the first previous year's full
 *                                  rate taxable income, signed, in dollars. s. 89(1) "general rate income pool" B nets
 *                                  the three years (H × (I − J)); the form's floor on each year's line (K, "if
 *                                  negative, enter 0") departs from the Act, which binds (docs/model/corporate-tax.md)
 * @param secondPreviousYear        520: the second previous year's, as line 500
 * @param thirdPreviousYear         540: the third previous year's, as line 500
 * @param futureTaxConsequences     560: the sum of lines 500, 520 and 540, nil at least (s. 257): B
 */
@Builder(toBuilder = true)
public record T2Schedule53Lines(
        @FormLine(
                form = Form.T2_SCHEDULE_53,
                line = "100",
                name = "GRIP at the end of the previous tax year",
                precision = Precision.DOLLARS)
        Money gripAtPreviousYearEnd,

        @FormLine(
                form = Form.T2_SCHEDULE_53,
                line = "110",
                name = "Taxable income for the year",
                precision = Precision.DOLLARS)
        Money taxableIncome,

        @FormLine(
                form = Form.T2_SCHEDULE_53,
                line = "130",
                name = "Amount on line 400, 405, 410, or 428 of the T2 return, whichever is the least",
                precision = Precision.DOLLARS)
        Money smallBusinessIncome,

        @FormLine(
                form = Form.T2_SCHEDULE_53,
                line = "140",
                name = "The lesser of aggregate investment income and taxable income",
                precision = Precision.DOLLARS)
        Money aggregateInvestmentIncome,

        @FormLine(
                form = Form.T2_SCHEDULE_53,
                line = "150",
                name = "Income taxable at the general corporate rate",
                precision = Precision.DOLLARS)
        Money incomeTaxableAtTheGeneralRate,

        @FormLine(form = Form.T2_SCHEDULE_53, line = "190", name = "After-tax income", precision = Precision.DOLLARS)
        Money afterTaxIncome,

        @FormLine(
                form = Form.T2_SCHEDULE_53,
                line = "200",
                name = "Eligible dividends received",
                precision = Precision.DOLLARS)
        Money eligibleDividendsReceived,

        @FormLine(
                form = Form.T2_SCHEDULE_53,
                line = "210",
                name = "Dividends deductible under section 113 received in the tax year",
                precision = Precision.DOLLARS)
        Money section113Dividends,

        @FormLine(form = Form.T2_SCHEDULE_53, line = "240", name = "Post-wind-up", precision = Precision.DOLLARS)
        Money postWindUp,

        @FormLine(
                form = Form.T2_SCHEDULE_53,
                line = "300",
                name = "Eligible dividends paid in the previous tax year",
                precision = Precision.DOLLARS)
        Money eligibleDividendsPaidLastYear,

        @FormLine(
                form = Form.T2_SCHEDULE_53,
                line = "310",
                name = "Excessive eligible dividend designations made in the previous tax year",
                precision = Precision.DOLLARS)
        Money excessiveDesignationsLastYear,

        @FormLine(
                form = Form.T2_SCHEDULE_53,
                line = "490",
                name = "GRIP before adjustment for specified future tax consequences",
                precision = Precision.DOLLARS)
        Money gripBeforeAdjustment,

        @FormLine(
                form = Form.T2_SCHEDULE_53,
                line = "500",
                name = "GRIP adjustment for specified future tax consequences to the first previous tax year",
                precision = Precision.DOLLARS)
        Money firstPreviousYear,

        @FormLine(
                form = Form.T2_SCHEDULE_53,
                line = "520",
                name = "GRIP adjustment for specified future tax consequences to the second previous tax year",
                precision = Precision.DOLLARS)
        Money secondPreviousYear,

        @FormLine(
                form = Form.T2_SCHEDULE_53,
                line = "540",
                name = "GRIP adjustment for specified future tax consequences to the third previous tax year",
                precision = Precision.DOLLARS)
        Money thirdPreviousYear,

        @FormLine(
                form = Form.T2_SCHEDULE_53,
                line = "560",
                name = "Total GRIP adjustment for specified future tax consequences to previous tax years",
                precision = Precision.DOLLARS)
        Money futureTaxConsequences,

        @FormLine(
                form = Form.T2_SCHEDULE_53,
                line = "590",
                name = "GRIP at the end of the tax year",
                precision = Precision.DOLLARS)
        Money grip)
        implements Deflatable<T2Schedule53Lines> {

    public T2Schedule53Lines {
        requireNonNull(gripAtPreviousYearEnd);
        requireNonNull(taxableIncome);
        requireNonNull(smallBusinessIncome);
        requireNonNull(aggregateInvestmentIncome);
        requireNonNull(incomeTaxableAtTheGeneralRate);
        requireNonNull(afterTaxIncome);
        requireNonNull(eligibleDividendsReceived);
        requireNonNull(postWindUp);
        requireNonNull(section113Dividends);
        requireNonNull(eligibleDividendsPaidLastYear);
        requireNonNull(excessiveDesignationsLastYear);
        requireNonNull(gripBeforeAdjustment);
        requireNonNull(firstPreviousYear);
        requireNonNull(secondPreviousYear);
        requireNonNull(thirdPreviousYear);
        requireNonNull(futureTaxConsequences);
        requireNonNull(grip);
    }

    @Override
    public T2Schedule53Lines deflate(Factor inflationFactor) {
        return builder()
                .gripAtPreviousYearEnd(gripAtPreviousYearEnd.deflate(inflationFactor))
                .taxableIncome(taxableIncome.deflate(inflationFactor))
                .smallBusinessIncome(smallBusinessIncome.deflate(inflationFactor))
                .aggregateInvestmentIncome(aggregateInvestmentIncome.deflate(inflationFactor))
                .incomeTaxableAtTheGeneralRate(incomeTaxableAtTheGeneralRate.deflate(inflationFactor))
                .afterTaxIncome(afterTaxIncome.deflate(inflationFactor))
                .eligibleDividendsReceived(eligibleDividendsReceived.deflate(inflationFactor))
                .postWindUp(postWindUp.deflate(inflationFactor))
                .section113Dividends(section113Dividends.deflate(inflationFactor))
                .eligibleDividendsPaidLastYear(eligibleDividendsPaidLastYear.deflate(inflationFactor))
                .excessiveDesignationsLastYear(excessiveDesignationsLastYear.deflate(inflationFactor))
                .gripBeforeAdjustment(gripBeforeAdjustment.deflate(inflationFactor))
                .firstPreviousYear(firstPreviousYear.deflate(inflationFactor))
                .secondPreviousYear(secondPreviousYear.deflate(inflationFactor))
                .thirdPreviousYear(thirdPreviousYear.deflate(inflationFactor))
                .futureTaxConsequences(futureTaxConsequences.deflate(inflationFactor))
                .grip(grip.deflate(inflationFactor))
                .build();
    }

    /** Lines 500, 520 and 540 and their sum (560), nil at least (s. 257). */
    @Builder
    record FutureTaxConsequences(Money first, Money second, Money third) {
        Money total() {
            return first.plus(second).plus(third).atLeastZero();
        }
    }
}
