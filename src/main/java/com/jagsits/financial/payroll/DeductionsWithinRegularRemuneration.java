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
 * What Income Tax Regulations s. 100(3) took off a pay period's regular remuneration (T4127's F, F2, U1 and F5A) is no
 * more than the remuneration it was taken off (its I): each was deducted from that payment. Reported on the pay's
 * {@code registeredPlanContributions}, the first of them.
 */
@Documented
@Constraint(validatedBy = DeductionsWithinRegularRemuneration.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface DeductionsWithinRegularRemuneration {

    String message() default
            "with the support payments, union dues and enhanced CPP, must not be more than the gross pay, arrears and"
                    + " taxable benefits they're deducted from";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator
            implements ConstraintValidator<DeductionsWithinRegularRemuneration, PayPeriodRequest.RegularRemuneration> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PayPeriodRequest.RegularRemuneration regular, ConstraintValidatorContext context) {
            if (regular == null
                    || regular.getGrossPay() == null
                    || regular.getArrears() == null
                    || regular.getTaxableBenefits() == null
                    || regular.getRegisteredPlanContributions() == null
                    || regular.getSupportPayments() == null
                    || regular.getUnionDues() == null
                    || regular.getEnhancedCpp() == null
                    || !regular.deductions().isGreaterThan(regular.remuneration())) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "registeredPlanContributions");
            return false;
        }
    }
}
