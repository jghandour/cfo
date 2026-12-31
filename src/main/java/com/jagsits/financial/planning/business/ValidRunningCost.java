package com.jagsits.financial.planning.business;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.ExpenseCategory;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.event.ValidPaymentDates;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import org.jspecify.annotations.Nullable;

/** SINGLE needs starts and no ends; an end date is not before a start date; CONVENTION requires a frequency. */
@Documented
@Constraint(validatedBy = ValidRunningCost.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidRunningCost {

    String message() default "invalid payment dates";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidRunningCost, RunningCost> {

        @Override
        public boolean isValid(@Nullable RunningCost cost, ConstraintValidatorContext context) {
            if (cost == null) {
                return true;
            }
            var violations = new Violations(context);
            ValidPaymentDates.Validator.check(
                    violations,
                    cost.findFrequency().orElse(null),
                    cost.findStarts().orElse(null),
                    cost.findEnds().orElse(null));
            if (cost.getCategory() == ExpenseCategory.CONVENTION
                    && cost.findFrequency().isEmpty()) {
                violations.at("must be set for a convention (ITA s. 20(10))", "frequency");
            }
            return violations.none();
        }
    }
}
