package com.jagsits.financial.planning.event;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Frequency;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import org.jspecify.annotations.Nullable;

/** SINGLE needs starts and no ends; an end date is not before a start date. */
@Documented
@Constraint(validatedBy = ValidPaymentDates.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface ValidPaymentDates {

    String message() default "invalid payment dates";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidPaymentDates, Scheduled> {

        public static void check(
                Violations violations,
                @Nullable Frequency frequency,
                @Nullable PlanDate starts,
                @Nullable PlanDate ends) {
            if (frequency != null && !frequency.isRecurring()) {
                if (starts == null) {
                    violations.at("is required for SINGLE", "starts");
                }
                if (ends != null) {
                    violations.at("must be empty for SINGLE", "ends");
                }
            } else if (starts != null && ends != null) {
                var start = starts.findDate();
                if (start.isPresent()
                        && ends.findDate()
                                .filter(end -> end.isBefore(start.get()))
                                .isPresent()) {
                    violations.at("must not be before starts", "ends");
                }
            }
        }

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(@Nullable Scheduled item, ConstraintValidatorContext context) {
            if (item == null || item.getFrequency() == null) {
                return true;
            }
            var violations = new Violations(context);
            check(
                    violations,
                    item.getFrequency(),
                    item.findStarts().orElse(null),
                    item.findEnds().orElse(null));
            return violations.none();
        }
    }
}
