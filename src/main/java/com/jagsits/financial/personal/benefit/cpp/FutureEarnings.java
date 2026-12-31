package com.jagsits.financial.personal.benefit.cpp;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Given;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.LocalDate;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Earnings for the years after the statement, until work stops: entered in an estimate, or suggested from salaries.
 * The amount is per year, in asOfYear dollars when indexed, otherwise nominal. The final year (to the last day of
 * work) is prorated by months; an estimate needs that day, a suggestion leaves it out when no salary's end date or
 * retirement is known (so it's nullable, and validation requires it in an estimate). Not indexed when empty.
 */
@SuppressWarnings("MultipleNullnessAnnotations")
@Builder(toBuilder = true)
public record FutureEarnings(
        @NotNull @PositiveOrZero @Given Money annualAmount,
        @NotNull @Nullable LocalDate untilDate,
        @Nullable Boolean indexed) {}
