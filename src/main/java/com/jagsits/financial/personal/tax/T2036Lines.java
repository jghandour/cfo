package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.form.Form.T2036;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import lombok.Builder;

/** Form T2036 working lines for the provincial or territorial non-business foreign tax credit. */
@Builder(toBuilder = true)
public record T2036Lines(
        @FormLine(
                form = T2036,
                line = "1",
                name = "Non-business income tax paid to a foreign country",
                precision = Precision.CENTS)
        Money nonBusinessForeignTaxPaid,

        @FormLine(
                form = T2036,
                line = "2",
                name = "Federal foreign non-business income tax credit",
                precision = Precision.CENTS)
        Money federalForeignTaxCredit,

        @FormLine(
                form = T2036,
                line = "3",
                name = "Foreign tax available for provincial credit",
                precision = Precision.CENTS)
        Money remainingForeignTax,

        @FormLine(
                form = T2036,
                line = "4",
                name = "Foreign non-business income ratio multiplied by provincial tax otherwise payable",
                precision = Precision.CENTS)
        Money provincialTaxLimit,

        @FormLine(
                form = T2036,
                line = "5",
                name = "Provincial or territorial foreign tax credit",
                precision = Precision.CENTS)
        Money provincialForeignTaxCredit)
        implements Deflatable<T2036Lines> {

    public T2036Lines {
        requireNonNull(nonBusinessForeignTaxPaid);
        requireNonNull(federalForeignTaxCredit);
        requireNonNull(remainingForeignTax);
        requireNonNull(provincialTaxLimit);
        requireNonNull(provincialForeignTaxCredit);
    }

    @Override
    public T2036Lines deflate(Factor inflationFactor) {
        return toBuilder()
                .nonBusinessForeignTaxPaid(nonBusinessForeignTaxPaid.deflate(inflationFactor))
                .federalForeignTaxCredit(federalForeignTaxCredit.deflate(inflationFactor))
                .remainingForeignTax(remainingForeignTax.deflate(inflationFactor))
                .provincialTaxLimit(provincialTaxLimit.deflate(inflationFactor))
                .provincialForeignTaxCredit(provincialForeignTaxCredit.deflate(inflationFactor))
                .build();
    }
}
