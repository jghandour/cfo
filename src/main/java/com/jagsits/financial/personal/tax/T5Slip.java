package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PayerId;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

/**
 * What a T5 slip gives the return: its payer's interest (box 13, line 12100), foreign income and foreign tax paid
 * (boxes 15 and 16, s. 20(11) applied per slip), capital gains dividends (box 18, Schedule 3 line 17400), and actual
 * dividends (boxes 24 and 10, grossed up and credited), the request's. The response's is {@link T5SlipLines}, the slip
 * as filled in.
 */
@Value
@Builder(toBuilder = true)
@Jacksonized
public class T5Slip implements DividendSlip {

    @NotNull
    @NotBlank
    PayerId payerId;

    @FormLine(form = Form.T5, line = "13", name = "Interest from Canadian sources", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money interest = Money.ZERO;

    @FormLine(form = Form.T5, line = "15", name = "Foreign income", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money foreignIncome = Money.ZERO;

    @FormLine(form = Form.T5, line = "16", name = "Foreign tax paid", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money foreignTaxPaid = Money.ZERO;

    @FormLine(form = Form.T5, line = "18", name = "Capital gains dividends", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money capitalGainsDividends = Money.ZERO;

    @FormLine(form = Form.T5, line = "24", name = "Actual amount of eligible dividends", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money eligibleDividends = Money.ZERO;

    @FormLine(
            form = Form.T5,
            line = "10",
            name = "Actual amount of dividends other than eligible dividends",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money nonEligibleDividends = Money.ZERO;

    public T5Slip plus(T5Slip other) {
        return toBuilder()
                .interest(interest.plus(other.interest))
                .foreignIncome(foreignIncome.plus(other.foreignIncome))
                .foreignTaxPaid(foreignTaxPaid.plus(other.foreignTaxPaid))
                .capitalGainsDividends(capitalGainsDividends.plus(other.capitalGainsDividends))
                .eligibleDividends(eligibleDividends.plus(other.eligibleDividends))
                .nonEligibleDividends(nonEligibleDividends.plus(other.nonEligibleDividends))
                .build();
    }
}
