package com.jagsits.financial.common.validation;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.List;

/** Each run of months starts after the one before it ends: in order, none overlapping. Reported on the later's from. */
@Documented
@Constraint(validatedBy = PeriodsInOrder.Validator.class)
@Target(FIELD)
@Retention(RUNTIME)
public @interface PeriodsInOrder {

    String message() default "must be after the period before it ends";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    final class Validator implements ConstraintValidator<PeriodsInOrder, List<? extends MonthsInOrder.Run>> {

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(List<? extends MonthsInOrder.Run> runs, ConstraintValidatorContext context) {
            if (runs == null) {
                return true;
            }
            var violations = new Violations(context);
            for (int i = 1; i < runs.size(); i++) {
                var before = runs.get(i - 1);
                var run = runs.get(i);
                if (before == null || run == null || before.getFrom() == null || run.getFrom() == null) {
                    continue;
                }
                if (before.findTo().filter(run.getFrom()::isAfter).isEmpty()) {
                    violations.at(violations.defaultMessage(), i, "from");
                }
            }
            return violations.none();
        }
    }
}
