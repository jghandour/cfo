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
 * A pay dated after the employee's death is one owed at it, paid to the estate (T4001, Death of an employee): an
 * employee earns nothing after their death. Reported on payDate.
 */
@Documented
@Constraint(validatedBy = PaidAfterDeathOnlyIfOwed.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface PaidAfterDeathOnlyIfOwed {

    String message() default "must not be after dateOfDeath unless owedAtDeath";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<PaidAfterDeathOnlyIfOwed, PayPeriodRequest> {

        @Override
        public boolean isValid(PayPeriodRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.isOwedAtDeath()
                    || request.findDateOfDeath().isEmpty()
                    || request.findPayDate().isEmpty()
                    || !request.findPayDate()
                            .get()
                            .isAfter(request.findDateOfDeath().get())) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "payDate");
            return false;
        }
    }
}
