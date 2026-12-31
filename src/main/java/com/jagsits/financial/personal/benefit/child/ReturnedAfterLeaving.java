package com.jagsits.financial.personal.benefit.child;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/** A return to Canada follows the day the recipient left it. Reported on {@code returnedToCanada}. */
@Documented
@Constraint(validatedBy = ReturnedAfterLeaving.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ReturnedAfterLeaving {

    String message() default "must be after leftCanada";

    String withoutLeavingMessage() default "must be left out without leftCanada";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    final class Validator implements ConstraintValidator<ReturnedAfterLeaving, ChildBenefitRequest> {

        private String after = "";
        private String withoutLeaving = "";

        @Override
        public void initialize(ReturnedAfterLeaving constraint) {
            after = constraint.message();
            withoutLeaving = constraint.withoutLeavingMessage();
        }

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(ChildBenefitRequest request, ConstraintValidatorContext context) {
            if (request == null || request.findReturnedToCanada().isEmpty()) {
                return true;
            }
            var returned = request.findReturnedToCanada().get();
            var left = request.findLeftCanada();
            if (left.filter(returned::isAfter).isPresent()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(left.isPresent() ? after : withoutLeaving, "returnedToCanada");
            return false;
        }
    }
}
