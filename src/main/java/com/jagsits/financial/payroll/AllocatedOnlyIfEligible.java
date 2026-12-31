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
 * A group's member that isn't eligible is allocated nothing: a group is only employers eligible at some time in the
 * year (the province's payroll tax Act), so one that isn't is no party to its agreement. Reported on the member's
 * {@code allocated}.
 */
@Documented
@Constraint(validatedBy = AllocatedOnlyIfEligible.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface AllocatedOnlyIfEligible {

    String message() default "must be nil for a member that isn't eligible: it's no party to the group's agreement";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<AllocatedOnlyIfEligible, PayrollRequest.Member> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PayrollRequest.Member member, ConstraintValidatorContext context) {
            if (member == null || member.isEligible() || member.getAllocated() == null) {
                return true;
            }
            if (!member.getAllocated().isPositive()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "allocated");
            return false;
        }
    }
}
