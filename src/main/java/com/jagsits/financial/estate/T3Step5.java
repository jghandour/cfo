package com.jagsits.financial.estate;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import lombok.Builder;

/**
 * T3 Step 5, the summary of tax and credits: the return's total tax payable less the instalments paid toward it, the
 * only credit of the step the calculator has.
 */
@Builder(toBuilder = true)
public record T3Step5(
        @FormLine(form = Form.T3, line = "50", name = "Total tax payable", precision = Precision.CENTS)
        Money totalTax,

        @FormLine(form = Form.T3, line = "51", name = "Tax paid by instalments", precision = Precision.CENTS)
        Money instalmentsPaid)
        implements Deflatable<T3Step5> {

    public T3Step5 {
        requireNonNull(totalTax);
        requireNonNull(instalmentsPaid);
    }

    /** Line 50 less the credits: a balance owing positive, a refund negative. */
    @JsonProperty
    @FormLine(form = Form.T3, line = "78", name = "Balance owing or refund", precision = Precision.CENTS)
    public Money balanceOwingOrRefund() {
        return totalTax.minus(instalmentsPaid);
    }

    @Override
    public T3Step5 deflate(Factor inflationFactor) {
        return T3Step5.builder()
                .totalTax(totalTax.deflate(inflationFactor))
                .instalmentsPaid(instalmentsPaid.deflate(inflationFactor))
                .build();
    }
}
