package com.jagsits.financial.corporate.tax;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.*;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PolicyId;
import jakarta.validation.constraints.*;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/** A life insurance policy's proceeds received on a death (Schedule 89's Part 6, s. 89(1) "capital dividend account" (d)). */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class CorporateLifeInsurance {

    /**
     * The policy's own identifier, for a request that names its row (a shares at death request's policy): each
     * once in the year. Empty: none.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    PolicyId id;

    @FormLine(form = Form.T2_SCHEDULE_89, line = "355", name = "Policy redemption date")
    @NotNull
    java.time.LocalDate date;

    // At the cent: the proceeds received; Schedule 89 writes them in dollars.
    @FormLine(
            form = Form.T2_SCHEDULE_89,
            line = "354",
            name = "Total net proceeds received",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money proceeds = Money.ZERO;

    /** Its adjusted cost basis immediately before the death. */
    // At the cent: the policy's cost basis as its insurer reports it; Schedule 89 writes it in dollars.
    @FormLine(form = Form.T2_SCHEDULE_89, line = "353", name = "Adjusted cost base (ACB)", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money adjustedCostBasis = Money.ZERO;

    public Optional<PolicyId> findId() {
        return Optional.ofNullable(id);
    }
}
