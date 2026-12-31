package com.jagsits.financial.common;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import org.jspecify.annotations.Nullable;

/**
 * A frequency whose payments fall on dates ({@link Frequency#isDated}): not an employee's by the hour or the day, or a
 * ten months' employee's.
 */
@Documented
@Constraint(validatedBy = DatedFrequency.Validator.class)
@Target(FIELD)
@Retention(RUNTIME)
public @interface DatedFrequency {

    String message() default "must be paid on dates: hourly, daily and ten months' pays are an employee's alone";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<DatedFrequency, Frequency> {

        @Override
        public boolean isValid(@Nullable Frequency frequency, ConstraintValidatorContext context) {
            return frequency == null || frequency.isDated();
        }
    }
}
