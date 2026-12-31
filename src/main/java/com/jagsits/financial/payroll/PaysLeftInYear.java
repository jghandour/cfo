package com.jagsits.financial.payroll;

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
 * The pays left when an authorization started (T4127's PR) are at most the year's pays (P). Reported on the pays left.
 */
@Documented
@Constraint(validatedBy = PaysLeftInYear.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface PaysLeftInYear {

    String message() default "must not be more than the pays in the year";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<PaysLeftInYear, PayPeriodRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PayPeriodRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getFrequency() == null) {
                return true;
            }
            var left = request.findAuthorizedDeductionsPaysLeft();
            if (left.isEmpty()) {
                return true;
            }
            int pays = request.findYear().isPresent()
                    ? request.paysInYear()
                    : request.getFrequency().getPaymentsPerYear();
            if (left.get() <= pays) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "authorizedDeductionsPaysLeft");
            return false;
        }
    }
}
