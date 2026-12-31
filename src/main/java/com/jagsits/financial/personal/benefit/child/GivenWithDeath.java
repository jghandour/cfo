package com.jagsits.financial.personal.benefit.child;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitRequest.Child;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/** Whether the recipient was the child's eligible individual immediately before its death, only with its death. */
@Documented
@Constraint(validatedBy = GivenWithDeath.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface GivenWithDeath {

    String message() default "must be left out without died";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    final class Validator implements ConstraintValidator<GivenWithDeath, Child> {

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(Child child, ConstraintValidatorContext context) {
            if (child == null
                    || child.findEligibleImmediatelyBeforeDeath().isEmpty()
                    || child.findDied().isPresent()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "eligibleImmediatelyBeforeDeath");
            return false;
        }
    }
}
