package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.form.Form.T1_SCHEDULE_2;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import lombok.Builder;

/**
 * Federal Schedule 2 working lines: unused non-refundable amounts transferred from a spouse or common-law partner (ITA
 * s. 118.8).
 */
@Builder(toBuilder = true)
public record Schedule2Lines(
        @FormLine(form = T1_SCHEDULE_2, line = "35200", name = "Spouse's age amount", precision = Precision.CENTS)
        Money age,

        @FormLine(
                form = T1_SCHEDULE_2,
                line = "35300",
                name = "Spouse's Canada caregiver amount for infirm children under 18 years of age",
                precision = Precision.CENTS)
        Money caregiverChildren,

        @FormLine(
                form = T1_SCHEDULE_2,
                line = "35500",
                name = "Spouse's pension income amount",
                precision = Precision.CENTS)
        Money pension,

        @FormLine(
                form = T1_SCHEDULE_2,
                line = "35700",
                name = "Spouse's disability amount",
                precision = Precision.CENTS)
        Money disability,

        @FormLine(
                form = T1_SCHEDULE_2,
                line = "36000",
                name = "Spouse's tuition amount designated to you",
                precision = Precision.CENTS)
        Money tuition,

        @FormLine(form = T1_SCHEDULE_2, line = "6", name = "Total transferable amounts", precision = Precision.CENTS)
        Money totalTransferable,

        @FormLine(
                form = T1_SCHEDULE_2,
                line = "7",
                name = "Spouse's or common-law partner's taxable income",
                precision = Precision.CENTS)
        Money spouseTaxableIncome,

        @FormLine(
                form = T1_SCHEDULE_2,
                line = "11",
                name = "Spouse's non-refundable amounts used before transfer",
                precision = Precision.CENTS)
        Money spouseCreditsUsed,

        @FormLine(
                form = T1_SCHEDULE_2,
                line = "36100",
                name = "Spouse's or common-law partner's adjusted taxable income",
                precision = Precision.CENTS)
        Money spouseAdjustedTaxableIncome,

        @FormLine(
                form = T1_SCHEDULE_2,
                line = "13",
                name = "Federal amounts transferred from your spouse or common-law partner",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.8", name = "Transfer of a spouse's unused credits")
        Money transferred)
        implements Deflatable<Schedule2Lines> {

    public Schedule2Lines {
        requireNonNull(age);
        requireNonNull(caregiverChildren);
        requireNonNull(pension);
        requireNonNull(disability);
        requireNonNull(tuition);
        requireNonNull(totalTransferable);
        requireNonNull(spouseTaxableIncome);
        requireNonNull(spouseCreditsUsed);
        requireNonNull(spouseAdjustedTaxableIncome);
        requireNonNull(transferred);
    }

    @Override
    public Schedule2Lines deflate(Factor inflationFactor) {
        return toBuilder()
                .age(age.deflate(inflationFactor))
                .caregiverChildren(caregiverChildren.deflate(inflationFactor))
                .pension(pension.deflate(inflationFactor))
                .disability(disability.deflate(inflationFactor))
                .tuition(tuition.deflate(inflationFactor))
                .totalTransferable(totalTransferable.deflate(inflationFactor))
                .spouseTaxableIncome(spouseTaxableIncome.deflate(inflationFactor))
                .spouseCreditsUsed(spouseCreditsUsed.deflate(inflationFactor))
                .spouseAdjustedTaxableIncome(spouseAdjustedTaxableIncome.deflate(inflationFactor))
                .transferred(transferred.deflate(inflationFactor))
                .build();
    }
}
