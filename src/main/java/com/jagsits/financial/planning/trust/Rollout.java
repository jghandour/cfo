package com.jagsits.financial.planning.trust;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.id.PersonId;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * The trust's shares distributed to its capital beneficiaries on a day, in satisfaction of their capital interests (s.
 * 107(2)): each takes their share of each of its holdings, at the trust's cost amount, or at fair market value where
 * s. 107(4.1) applies.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class Rollout {

    @NotNull
    LocalDate date;

    @NotEmpty
    @Builder.Default
    List<@NotNull @Valid Distribution> distributions = List.of();

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Distribution {

        /** One of the trust's beneficiaries with a capital interest. */
        @NotNull
        @NotBlank
        PersonId personId;

        /** Their share of each of the trust's holdings; the shares add up to at most 1, the rest kept. */
        @NotNull
        @DecimalMin(value = "0", inclusive = false)
        @DecimalMax("1")
        @Given
        Rate share;
    }
}
