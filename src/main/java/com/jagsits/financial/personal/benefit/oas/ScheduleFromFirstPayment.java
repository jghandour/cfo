package com.jagsits.financial.personal.benefit.oas;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * ONE_START's schedule runs from its first payment: scheduleUntil, given, isn't before it. Reported on scheduleUntil.
 */
@Documented
@Constraint(validatedBy = ScheduleFromFirstPayment.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ScheduleFromFirstPayment {

    String message() default "must not be before firstPayment";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ScheduleFromFirstPayment, OasCalculator.OneStart> {

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(OasCalculator.OneStart start, ConstraintValidatorContext context) {
            if (start == null
                    || start.getFirstPayment() == null
                    || start.findScheduleUntil()
                            .filter(until -> until.isBefore(start.getFirstPayment()))
                            .isEmpty()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            violations.at(context.getDefaultConstraintMessageTemplate(), "scheduleUntil");
            return violations.none();
        }
    }
}
