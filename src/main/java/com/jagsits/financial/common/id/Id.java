package com.jagsits.financial.common.id;

import static org.apache.commons.lang3.StringUtils.isNotBlank;

import com.fasterxml.jackson.annotation.JsonValue;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.constraints.NotBlank;
import org.jspecify.annotations.Nullable;

public interface Id {

    @JsonValue
    String value();

    /**
     * The standard constraints on an id; see {@code Money.PositiveOrZeroValidator}. Unlike a String's
     * {@code @NotBlank}, it passes a null, so a required id is also {@code @NotNull}, which reports it.
     */
    final class NotBlankValidator implements ConstraintValidator<NotBlank, Id> {
        @Override
        public boolean isValid(@Nullable Id value, ConstraintValidatorContext context) {
            return value == null || isNotBlank(value.value());
        }
    }
}
