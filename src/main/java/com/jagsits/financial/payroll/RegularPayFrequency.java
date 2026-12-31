package com.jagsits.financial.payroll;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.TYPE_USE;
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
 * A regular pay recurs: a single payment has no pays in the year to annualize by. Reported on the frequency.
 */
@Documented
@Constraint(validatedBy = RegularPayFrequency.Validator.class)
@Target({FIELD, TYPE_USE})
@Retention(RUNTIME)
@interface RegularPayFrequency {

    String message() default "must be a recurring pay frequency";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<RegularPayFrequency, PayPeriodRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PayPeriodRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.getFrequency() == null
                    || request.getFrequency().isRecurring()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "frequency");
            return false;
        }
    }
}
