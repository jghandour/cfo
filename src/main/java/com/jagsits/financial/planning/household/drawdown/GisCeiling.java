package com.jagsits.financial.planning.household.drawdown;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.planning.common.AllowedAmountTypes;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.event.PlanDate;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * Household-level ceiling on combined GIS-countable income (excluding OAS) when covering shortfalls: RRSP and RRIF
 * draws are held under it and other sources pay the rest; forced RRIF minimums still apply. Applies in each year whose
 * December 31 falls from {@code starts} to {@code ends} (empty bounds are open). Its {@code ceiling} defaults to
 * {@link PlanAmount.GisThreshold}, the year's GIS cut-off for the household.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class GisCeiling {

    @Valid
    @Nullable
    PlanDate starts;

    @Valid
    @Nullable
    PlanDate ends;

    @NotNull
    @Valid
    @AllowedAmountTypes({PlanAmount.GisThreshold.class, PlanAmount.Fixed.class})
    @Builder.Default
    @Getter(AccessLevel.NONE)
    @JsonProperty
    PlanAmount ceiling = PlanAmount.GisThreshold.builder().build();

    @JsonIgnore
    public PlanAmount.ForGisCeiling getCeiling() {
        return ceiling.as(PlanAmount.ForGisCeiling.class);
    }
}
