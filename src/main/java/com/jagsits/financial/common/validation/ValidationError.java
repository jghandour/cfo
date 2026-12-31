package com.jagsits.financial.common.validation;

import static java.util.Objects.requireNonNull;

import jakarta.validation.ConstraintViolation;
import lombok.Builder;
import lombok.With;

@With
@Builder(toBuilder = true)
public record ValidationError(String field, String message) {

    public ValidationError {
        requireNonNull(field);
        requireNonNull(message);
    }

    public static ValidationError of(String field, String message) {
        return ValidationError.builder().field(field).message(message).build();
    }

    /** The violation's path without container-element nodes, so "earnings[2020].<map value>" reads "earnings[2020]". */
    public static ValidationError of(ConstraintViolation<?> violation) {
        String path = violation.getPropertyPath().toString().replaceAll("\\.<[^>]+>", "");
        return of(path, violation.getMessage());
    }
}
