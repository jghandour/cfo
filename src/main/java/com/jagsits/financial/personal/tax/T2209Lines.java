package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.form.Form.T2209;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import lombok.Builder;

/** Form T2209 working lines for the federal non-business foreign tax credit (ITA s. 126(1)). */
@Builder(toBuilder = true)
public record T2209Lines(
        @FormLine(
                form = T2209,
                line = "43100",
                name = "Non-business income tax paid to a foreign country",
                precision = Precision.CENTS)
        Money nonBusinessForeignTaxPaid,

        @FormLine(form = T2209, line = "43300", name = "Net foreign non-business income", precision = Precision.CENTS)
        Money netForeignNonBusinessIncome,

        @FormLine(
                form = T2209,
                line = "2",
                name = "Foreign non-business income ratio multiplied by basic federal tax",
                precision = Precision.CENTS)
        Money taxOtherwisePayableLimit,

        @FormLine(
                form = T2209,
                line = "3",
                name = "Federal non-business foreign tax credit",
                precision = Precision.CENTS)
        Money nonBusinessForeignTaxCredit,

        @FormLine(form = T2209, line = "13", name = "Federal foreign tax credit", precision = Precision.CENTS)
        Money federalForeignTaxCredit)
        implements Deflatable<T2209Lines> {

    public T2209Lines {
        requireNonNull(nonBusinessForeignTaxPaid);
        requireNonNull(netForeignNonBusinessIncome);
        requireNonNull(taxOtherwisePayableLimit);
        requireNonNull(nonBusinessForeignTaxCredit);
        requireNonNull(federalForeignTaxCredit);
    }

    @Override
    public T2209Lines deflate(Factor inflationFactor) {
        return toBuilder()
                .nonBusinessForeignTaxPaid(nonBusinessForeignTaxPaid.deflate(inflationFactor))
                .netForeignNonBusinessIncome(netForeignNonBusinessIncome.deflate(inflationFactor))
                .taxOtherwisePayableLimit(taxOtherwisePayableLimit.deflate(inflationFactor))
                .nonBusinessForeignTaxCredit(nonBusinessForeignTaxCredit.deflate(inflationFactor))
                .federalForeignTaxCredit(federalForeignTaxCredit.deflate(inflationFactor))
                .build();
    }
}
