package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.form.Form.ON_S2;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import lombok.Builder;

/**
 * Schedule ON(S2) working lines: provincial amounts transferred from a spouse or common-law partner (Taxation Act, 2007
 * s. 9(17)).
 */
@Builder(toBuilder = true)
public record OntarioSchedule2Lines(
        @FormLine(form = ON_S2, line = "59020", name = "Spouse's Ontario age amount", precision = Precision.CENTS)
        Money age,

        @FormLine(
                form = ON_S2,
                line = "59050",
                name = "Spouse's Ontario pension income amount",
                precision = Precision.CENTS)
        Money pension,

        @FormLine(
                form = ON_S2,
                line = "59070",
                name = "Spouse's Ontario disability amount",
                precision = Precision.CENTS)
        Money disability,

        @FormLine(form = ON_S2, line = "4", name = "Total transferable provincial amounts", precision = Precision.CENTS)
        Money totalTransferable,

        @FormLine(
                form = ON_S2,
                line = "5",
                name = "Spouse's or common-law partner's taxable income",
                precision = Precision.CENTS)
        Money spouseTaxableIncome,

        @FormLine(
                form = ON_S2,
                line = "9",
                name = "Spouse's provincial non-refundable amounts used before transfer",
                precision = Precision.CENTS)
        Money spouseCreditsUsed,

        @FormLine(
                form = ON_S2,
                line = "59120",
                name = "Spouse's or common-law partner's adjusted taxable income",
                precision = Precision.CENTS)
        Money spouseAdjustedTaxableIncome,

        @FormLine(
                form = ON_S2,
                line = "11",
                name = "Provincial amounts transferred from your spouse or common-law partner",
                precision = Precision.CENTS)
        Money transferred)
        implements Schedule2.ProvincialLines {

    public OntarioSchedule2Lines {
        requireNonNull(age);
        requireNonNull(pension);
        requireNonNull(disability);
        requireNonNull(totalTransferable);
        requireNonNull(spouseTaxableIncome);
        requireNonNull(spouseCreditsUsed);
        requireNonNull(spouseAdjustedTaxableIncome);
        requireNonNull(transferred);
    }

    @Override
    public OntarioSchedule2Lines deflate(Factor inflationFactor) {
        return toBuilder()
                .age(age.deflate(inflationFactor))
                .pension(pension.deflate(inflationFactor))
                .disability(disability.deflate(inflationFactor))
                .totalTransferable(totalTransferable.deflate(inflationFactor))
                .spouseTaxableIncome(spouseTaxableIncome.deflate(inflationFactor))
                .spouseCreditsUsed(spouseCreditsUsed.deflate(inflationFactor))
                .spouseAdjustedTaxableIncome(spouseAdjustedTaxableIncome.deflate(inflationFactor))
                .transferred(transferred.deflate(inflationFactor))
                .build();
    }
}
