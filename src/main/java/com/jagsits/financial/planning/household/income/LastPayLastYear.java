package com.jagsits.financial.planning.household.income;

import com.jagsits.financial.payroll.PayPeriodRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * A salary's last pay of the year before the plan's first, as its stub had it: the pay period a bonus early in the
 * first year can fall in (Income Tax Regulations s. 103(2)(a)(i)), which the plan's payroll, from January of its first
 * year, doesn't pay.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class LastPayLastYear {

    @NotNull
    LocalDate payDate;

    @NotNull
    @Valid
    PayPeriodRequest.RegularRemuneration regularRemuneration;
}
