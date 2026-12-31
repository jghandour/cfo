package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PayerId;
import jakarta.validation.constraints.*;
import lombok.*;
import lombok.extern.jackson.Jacksonized;

/**
 * What a T5 slip gives the T2 return: Canadian interest (box 13, into Schedule 1 and Schedule 7 property income)
 * and capital gains dividends (box 18, Schedule 6 line 875, ITA ss. 130.1(4)(b), 131(1)(b)). Taxable dividends
 * (boxes 24 and 10) go on {@link CorporateTaxYear#dividendsReceived}, row by row on Schedule 3 Part 1.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class CorporateT5Slip {
    /** The payer (institution, fund or account) that issued the T5 slip. */
    @NotNull
    @NotBlank
    PayerId payerId;

    @FormLine(form = Form.T5, line = "13", name = "Interest from Canadian sources", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money interest = Money.ZERO;

    @FormLine(form = Form.T5, line = "18", name = "Capital gains dividends", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money capitalGainsDividends = Money.ZERO;
}
