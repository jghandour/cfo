package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import lombok.*;
import lombok.extern.jackson.Jacksonized;

/** An eligible dividend received from a payer, as designated, on the day the payer paid it. */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class EligibleDividendReceived {
    @NotNull
    LocalDate date;

    @FormLine(form = Form.T5, line = "24", name = "Actual amount of eligible dividends", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money amount = Money.ZERO;
}
