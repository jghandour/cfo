package com.jagsits.financial.planning.household.funding;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Given;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * How much of a LIRA moves tax-free to its owner's RRSP when it becomes a LIF, by "_type": the jurisdiction's one-time
 * limit (MAXIMUM) or a share of the balance (FIXED), never more than the limit.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = OneTimeUnlock.Maximum.class, name = "MAXIMUM"),
    @JsonSubTypes.Type(value = OneTimeUnlock.Fixed.class, name = "FIXED")
})
public sealed interface OneTimeUnlock {

    OneTimeUnlock MAXIMUM = Maximum.builder().build();

    Rate share(Rate limit);

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    class Maximum implements OneTimeUnlock {

        @Override
        public Rate share(Rate limit) {
            return limit;
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class Fixed implements OneTimeUnlock {

        @NotNull
        @DecimalMin("0")
        @DecimalMax("1")
        @Given
        Rate share;

        @Override
        public Rate share(Rate limit) {
            return share.min(limit);
        }
    }
}
