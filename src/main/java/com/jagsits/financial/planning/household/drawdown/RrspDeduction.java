package com.jagsits.financial.planning.household.drawdown;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.common.AllowedAmountTypes;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.common.PlanReference;
import com.jagsits.financial.planning.event.PlanDate;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * Held to what brings their taxable income down to a floor; the rest carries forward (s. 146(5): any amount up to
 * what's deductible), for a year taxed higher. In a year none covers, the plan deducts what saves tax.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class RrspDeduction {

    /**
     * Empty: each person.
     */
    @PlanReference(value = PlanReference.Kind.TAXPAYER, message = "must be a person id")
    @Nullable
    PersonId personId;

    @Valid
    @Nullable
    PlanDate starts;

    @Valid
    @Nullable
    PlanDate ends;

    @NotNull
    @Valid
    @AllowedAmountTypes({
        PlanAmount.Fixed.class,
        PlanAmount.OasRecoveryThreshold.class,
        PlanAmount.FederalBracket.class,
        PlanAmount.ProvincialBracket.class
    })
    @Getter(AccessLevel.NONE)
    @JsonProperty
    PlanAmount floor;

    @JsonIgnore
    public PlanAmount.ForPerson getFloor() {
        return floor.as(PlanAmount.ForPerson.class);
    }
}
