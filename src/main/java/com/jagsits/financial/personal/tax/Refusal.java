package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.validation.ValidationError;
import java.util.Optional;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * A field of the request the calculator refuses, and why: a {@link ValidationError} once it leaves the calculator.
 *
 * @param most where the field is refused for claiming past a figure alone, that figure (the most it may claim); none
 *     where a lower claim wouldn't stand either
 * @param yearBeforeMayTake whether {@code most} is the year before's {@code mayTake} limit, which moves with the year
 *     of death's claims (s. 118.1(1) "total charitable gifts")
 */
@With
@Builder(toBuilder = true)
record Refusal(RefusedField field, String message, @Nullable Money most, boolean yearBeforeMayTake) {

    Refusal {
        requireNonNull(field);
        requireNonNull(message);
    }

    static Refusal of(RefusedField field, String message) {
        return Refusal.builder().field(field).message(message).build();
    }

    /** A claim refused past {@code most}, which it may claim. */
    static Refusal past(RefusedField field, Money most, String message) {
        return Refusal.builder().field(field).message(message).most(most).build();
    }

    /** A year-before claim refused past what it may take after the year of death's claims. */
    static Refusal pastYearBeforeMayTake(RefusedField field, Money most, String message) {
        return Refusal.builder()
                .field(field)
                .message(message)
                .most(most)
                .yearBeforeMayTake(true)
                .build();
    }

    Optional<Money> findMost() {
        return Optional.ofNullable(most);
    }

    ValidationError error() {
        return ValidationError.of(field.path(), message);
    }
}
