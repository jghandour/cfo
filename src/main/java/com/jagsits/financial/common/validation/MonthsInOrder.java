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
import java.time.YearMonth;
import java.util.Optional;

/** A run of months ends no earlier than it starts. Reported on to. */
@Documented
@Constraint(validatedBy = MonthsInOrder.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface MonthsInOrder {

    String message() default "must not be before from";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    interface Run {

        YearMonth getFrom();

        Optional<YearMonth> findTo();
    }

    final class Validator implements ConstraintValidator<MonthsInOrder, Run> {

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(Run run, ConstraintValidatorContext context) {
            if (run == null
                    || run.getFrom() == null
                    || run.findTo().filter(to -> to.isBefore(run.getFrom())).isEmpty()) {
                return true;
            }
            var violations = new Violations(context);
            violations.at(violations.defaultMessage(), "to");
            return false;
        }
    }
}
