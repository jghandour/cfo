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
 * A retroactive increase withholds by its previous rate and the pay periods it's for (Income Tax Regulations s.
 * 103(3)(b), (c)), so it gives both. Reported on each missing.
 */
@Documented
@Constraint(validatedBy = RetroactiveIncreaseRate.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface RetroactiveIncreaseRate {

    String message() default "must not be null for a retroactive increase";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<RetroactiveIncreaseRate, PayPeriodRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PayPeriodRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getBonusType() != PayPeriodRequest.BonusType.RETROACTIVE_INCREASE) {
                return true;
            }
            boolean valid = true;
            context.disableDefaultConstraintViolation();
            if (request.findPreviousGrossPay().isEmpty()) {
                report(context, "previousGrossPay");
                valid = false;
            }
            if (request.findRetroactivePayPeriods().isEmpty()) {
                report(context, "retroactivePayPeriods");
                valid = false;
            }
            return valid;
        }

        private static void report(ConstraintValidatorContext context, String field) {
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), field);
        }
    }
}
