package com.jagsits.financial.planning.budget;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.event.Span;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * A dated corporate share of every expense in a {@link Expense#getGroup() group} that has no {@code paidBy} of its own
 * (and isn't a carrying charge or an in-kind donation): applies on payment dates from {@code starts} to {@code ends}
 * (empty bounds are open) until the corporation's closing or earlier-estate wind-up.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class GroupShare {

    /** The expense group it covers (matches an expense's group). */
    @NotNull
    @NotBlank
    String group;

    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    PlanDate starts;

    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    PlanDate ends;

    @NotNull
    @Valid
    Expense.PaidBy paidBy;

    public Optional<PlanDate> findStarts() {
        return Optional.ofNullable(starts);
    }

    public Optional<PlanDate> findEnds() {
        return Optional.ofNullable(ends);
    }

    @JsonIgnore
    public Span getSpan() {
        return Span.builder().starts(starts).ends(ends).build();
    }
}
