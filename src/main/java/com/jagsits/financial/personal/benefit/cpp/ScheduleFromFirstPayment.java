package com.jagsits.financial.personal.benefit.cpp;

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
import java.time.YearMonth;

/**
 * ONE_START's amounts in pay run from its first payment: scheduleUntil isn't before it, unless the contributor dies
 * first (nothing is then in pay, and a survivor's pension runs from the month after the death). Reported on
 * scheduleUntil.
 */
@Documented
@Constraint(validatedBy = ScheduleFromFirstPayment.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ScheduleFromFirstPayment {

    String message() default "must not be before firstPayment";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ScheduleFromFirstPayment, CppCalculator.OneStart> {

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(CppCalculator.OneStart start, ConstraintValidatorContext context) {
            if (start == null
                    || start.getFirstPayment() == null
                    || start.getScheduleUntil() == null
                    || !start.getScheduleUntil().isBefore(start.getFirstPayment())
                    || start.findDeath()
                            .map(CppCalculator.Death::getDate)
                            .map(YearMonth::from)
                            .filter(died -> died.isBefore(start.getFirstPayment()))
                            .isPresent()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "scheduleUntil");
            return false;
        }
    }
}
