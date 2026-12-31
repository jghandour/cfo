package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.form.Form.T1;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import lombok.Builder;

/**
 * The payments a year's returns deem paid on account of its tax, off the balance (T1 Step 6), not the tax: what the
 * least-tax choices take off the tax (docs/model/personal-tax.md, Conventions), and what the refund pays out.
 */
@Builder(toBuilder = true)
public record PaymentsDeemed(
        @FormLine(form = T1, line = "45300", name = "Canada workers benefit (CWB)", precision = Precision.CENTS)
        Money workersBenefit,

        @FormLine(
                form = T1,
                line = "45200",
                name = "Refundable medical expense supplement",
                precision = Precision.CENTS)
        Money medicalExpenseSupplement,

        @FormLine(form = T1, line = "47900", name = "Provincial or territorial credits", precision = Precision.CENTS)
        Money provincialCredits) {

    public static final PaymentsDeemed NONE = PaymentsDeemed.builder()
            .workersBenefit(Money.ZERO)
            .medicalExpenseSupplement(Money.ZERO)
            .provincialCredits(Money.ZERO)
            .build();

    public PaymentsDeemed {
        requireNonNull(workersBenefit);
        requireNonNull(medicalExpenseSupplement);
        requireNonNull(provincialCredits);
    }

    public Money total() {
        return workersBenefit.plus(medicalExpenseSupplement).plus(provincialCredits);
    }
}
