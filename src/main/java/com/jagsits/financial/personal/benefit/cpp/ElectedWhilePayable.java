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

/**
 * An election to stop contributing is made while the retirement pension is payable (CPP Act s. 12(1)(c)(i)), so not
 * before firstPayment. Reported on electedToStop.
 */
@Documented
@Constraint(validatedBy = ElectedWhilePayable.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ElectedWhilePayable {

    String message() default "must not be before firstPayment";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ElectedWhilePayable, CppCalculator.OneStart> {

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(CppCalculator.OneStart start, ConstraintValidatorContext context) {
            if (start == null || start.getFirstPayment() == null) {
                return true;
            }
            if (start.findElectedToStop()
                    .filter(elected -> elected.isBefore(start.getFirstPayment()))
                    .isEmpty()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "electedToStop");
            return false;
        }
    }
}
