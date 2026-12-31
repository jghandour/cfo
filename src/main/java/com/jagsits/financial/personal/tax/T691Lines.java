package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.form.Form.T691;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import lombok.Builder;
import lombok.With;

/**
 * Form T691 working lines for alternative minimum tax (ITA Division E.1): Part 1 (disallowed deductions, adjusted
 * taxable income, basic exemption excess, gross minimum amount, allowed credits and minimum amount), Part 4 (special
 * foreign tax credit) and Part 7 (the additional taxes carried forward, s. 120.2(3)).
 */
@With
@Builder(toBuilder = true)
public record T691Lines(
        @FormLine(
                form = T691,
                line = "Part 1 line 78",
                name = "Total deductions restricted for minimum tax",
                precision = Precision.CENTS)
        Money disallowedDeductions,

        @FormLine(
                form = T691,
                line = "Part 1 line 80",
                name = "Restricted deductions added back at 50%",
                precision = Precision.CENTS)
        Money disallowedDeductionsAdded,

        @FormLine(form = T691, line = "Part 1 line 93", name = "Adjusted taxable income", precision = Precision.CENTS)
        Money adjustedTaxableIncome,

        @FormLine(
                form = T691,
                line = "Part 1 line 95",
                name = "Net adjusted taxable income",
                precision = Precision.CENTS)
        Money netAdjustedTaxableIncome,

        @FormLine(form = T691, line = "Part 1 line 97", name = "Gross minimum amount", precision = Precision.CENTS)
        Money grossMinimumAmount,

        @FormLine(
                form = T691,
                line = "Part 1 line 98",
                name = "Net non-refundable tax credits × 50%",
                precision = Precision.CENTS)
        Money minimumTaxCreditsAllowed,

        @FormLine(form = T691, line = "Part 1 line 99", name = "Donations and gifts × 80%", precision = Precision.CENTS)
        Money minimumTaxDonationCreditAllowed,

        @FormLine(form = T691, line = "Part 1 line 103", name = "Minimum amount", precision = Precision.CENTS)
        @FormLine(
                form = T691,
                line = "Part 5 line 1",
                name = "Minimum amount from Part 1 (Part 5)",
                precision = Precision.CENTS)
        @FormLine(
                form = T691,
                line = "Part 6 line 4",
                name = "Minimum amount from Part 1 (Part 6)",
                precision = Precision.CENTS)
        @FormLine(
                form = T691,
                line = "Part 7 line 1",
                name = "Minimum amount from Part 1 (Part 7)",
                precision = Precision.CENTS)
        Money minimumAmount,

        @FormLine(
                form = T691,
                line = "Part 4 line 11",
                name = "Special foreign tax credit",
                precision = Precision.CENTS)
        @FormLine(
                form = T691,
                line = "Part 7 line 9",
                name = "Special foreign tax credit from Part 4",
                precision = Precision.CENTS)
        Money specialForeignTaxCredit,

        @FormLine(
                form = T691,
                line = "Part 7 line 14",
                name = "Additional taxes paid for minimum tax carryover",
                precision = Precision.CENTS)
        @FormLine(
                form = T691,
                line = "Part 8 line 14",
                name = "Additional taxes for carryover to later years from Part 7",
                precision = Precision.CENTS)
        Money additionalTaxes)
        implements Deflatable<T691Lines> {

    public T691Lines {
        requireNonNull(disallowedDeductions);
        requireNonNull(disallowedDeductionsAdded);
        requireNonNull(adjustedTaxableIncome);
        requireNonNull(netAdjustedTaxableIncome);
        requireNonNull(grossMinimumAmount);
        requireNonNull(minimumTaxCreditsAllowed);
        requireNonNull(minimumTaxDonationCreditAllowed);
        requireNonNull(minimumAmount);
        requireNonNull(specialForeignTaxCredit);
        requireNonNull(additionalTaxes);
    }

    @Override
    public T691Lines deflate(Factor inflationFactor) {
        return toBuilder()
                .disallowedDeductions(disallowedDeductions.deflate(inflationFactor))
                .disallowedDeductionsAdded(disallowedDeductionsAdded.deflate(inflationFactor))
                .adjustedTaxableIncome(adjustedTaxableIncome.deflate(inflationFactor))
                .netAdjustedTaxableIncome(netAdjustedTaxableIncome.deflate(inflationFactor))
                .grossMinimumAmount(grossMinimumAmount.deflate(inflationFactor))
                .minimumTaxCreditsAllowed(minimumTaxCreditsAllowed.deflate(inflationFactor))
                .minimumTaxDonationCreditAllowed(minimumTaxDonationCreditAllowed.deflate(inflationFactor))
                .minimumAmount(minimumAmount.deflate(inflationFactor))
                .specialForeignTaxCredit(specialForeignTaxCredit.deflate(inflationFactor))
                .additionalTaxes(additionalTaxes.deflate(inflationFactor))
                .build();
    }
}
