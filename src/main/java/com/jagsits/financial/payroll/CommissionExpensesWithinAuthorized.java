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

/** A commission employee's expenses are part of the letter's employment expenses (line 22900), so not more than them. */
@Documented
@Constraint(validatedBy = CommissionExpensesWithinAuthorized.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface CommissionExpensesWithinAuthorized {

    String message() default "must not be more than employmentExpenses, which includes it";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator
            implements ConstraintValidator<CommissionExpensesWithinAuthorized, PayPeriodRequest.AuthorizedDeductions> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PayPeriodRequest.AuthorizedDeductions authorized, ConstraintValidatorContext context) {
            if (authorized == null
                    || authorized.getCommissionEmployeeExpenses() == null
                    || authorized.getEmploymentExpenses() == null
                    || !authorized.getCommissionEmployeeExpenses().isGreaterThan(authorized.getEmploymentExpenses())) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "commissionEmployeeExpenses");
            return false;
        }
    }
}
