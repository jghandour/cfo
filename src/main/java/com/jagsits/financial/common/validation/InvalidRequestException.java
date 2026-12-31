package com.jagsits.financial.common.validation;

import jakarta.validation.Validator;
import java.util.Collection;
import java.util.Set;
import lombok.Getter;

@Getter
public class InvalidRequestException extends RuntimeException {

    /** A set: the API lists them in no particular order (Bean Validation has none). */
    private final Set<ValidationError> errors;

    public InvalidRequestException(Collection<ValidationError> errors) {
        super("Invalid request: " + errors);
        this.errors = Set.copyOf(errors);
    }

    /** The same errors, each field under the prefix: the request they're in is a part of a larger one ("plan."). */
    public InvalidRequestException under(String prefix) {
        return new InvalidRequestException(errors.stream()
                .map(error -> error.withField(prefix + error.field()))
                .toList());
    }

    public static void throwIfInvalid(Validator validator, Object request, Class<?>... groups) {
        var violations = validator.validate(request, groups);
        if (!violations.isEmpty()) {
            throw new InvalidRequestException(
                    violations.stream().map(ValidationError::of).toList());
        }
    }
}
