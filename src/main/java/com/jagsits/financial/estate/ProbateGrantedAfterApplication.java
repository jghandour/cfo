package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.estate.ProbateCalculator.ProbateRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * Probate is granted on an application, so not before it is made: where both are given, the request's probateGranted
 * is on or after its probateApplied. Reported on probateGranted.
 */
@Documented
@Constraint(validatedBy = ProbateGrantedAfterApplication.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ProbateGrantedAfterApplication {

    String message() default "must be on or after probateApplied: probate is granted on an application";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ProbateGrantedAfterApplication, ProbateRequest> {

        @Override
        public boolean isValid(ProbateRequest request, ConstraintValidatorContext context) {
            var applied = request.findProbateApplied();
            var granted = request.findProbateGranted();
            if (applied.isEmpty() || granted.isEmpty() || !granted.get().isBefore(applied.get())) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            violations.at(context.getDefaultConstraintMessageTemplate(), "probateGranted");
            return violations.none();
        }
    }
}
