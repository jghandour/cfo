package com.jagsits.financial.personal.benefit.oas;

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
import lombok.RequiredArgsConstructor;

/**
 * residencyMonthsBefore1952 as the OAS rules check it ({@link OasRules#residenceBefore1952Problem}). Reported on
 * residencyMonthsBefore1952.
 */
@Documented
@Constraint(validatedBy = ValidResidenceBefore1952.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidResidenceBefore1952 {

    String message() default "is not allowed here";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<ValidResidenceBefore1952, OasEstimateRequest> {

        private final OasRules rules;

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(OasEstimateRequest request, ConstraintValidatorContext context) {
            if (request == null) {
                return true;
            }
            String problem = rules.residenceBefore1952Problem(
                    request.getBirthDate(),
                    request.findResidencyYears().orElse(null),
                    request.getResidencyMonths(),
                    request.getResidencyMonthsBefore1952());
            if (problem == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            violations.at(problem, "residencyMonthsBefore1952");
            return violations.none();
        }
    }
}
