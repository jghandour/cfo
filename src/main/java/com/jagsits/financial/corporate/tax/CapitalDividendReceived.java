package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import lombok.*;
import lombok.extern.jackson.Jacksonized;

/** A capital dividend received from a payer, on the day it became payable (a row of Schedule 89's Part 2B). */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class CapitalDividendReceived {
    @FormLine(form = Form.T2_SCHEDULE_89, line = "100", name = "Tax year-end or relevant date")
    @NotNull
    LocalDate date;

    // At the cent: the dividend received; Schedule 89 writes it in dollars.
    @FormLine(
            form = Form.T2_SCHEDULE_89,
            line = "120",
            name = "Capital dividends received",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money amount = Money.ZERO;
}
