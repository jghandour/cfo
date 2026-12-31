package com.jagsits.financial.common.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.util.Optional;

/** A person's death is on or after their birth. Reported on died. */
@Documented
@Constraint(validatedBy = DiedNotBeforeBirth.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface DiedNotBeforeBirth {

    String message() default "must not be before the birth date";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    interface Life {

        LocalDate getBirthDate();

        Optional<LocalDate> findDied();
    }

    final class Validator implements ConstraintValidator<DiedNotBeforeBirth, Life> {

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(Life life, ConstraintValidatorContext context) {
            if (life == null
                    || life.getBirthDate() == null
                    || life.findDied()
                            .filter(died -> died.isBefore(life.getBirthDate()))
                            .isEmpty()) {
                return true;
            }
            var violations = new Violations(context);
            violations.at(violations.defaultMessage(), "died");
            return false;
        }
    }
}
