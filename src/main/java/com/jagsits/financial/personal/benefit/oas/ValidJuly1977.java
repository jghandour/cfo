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
 * statusOnJuly1977 and residentInCanadaSince as the OAS rules check them ({@link OasRules#july1977Problem},
 * {@link OasRules#residentInCanadaSinceProblem}), each reported on its field.
 */
@Documented
@Constraint(validatedBy = ValidJuly1977.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidJuly1977 {

    String message() default "is not allowed here";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<ValidJuly1977, OasEstimateRequest> {

        private final OasRules rules;

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(OasEstimateRequest request, ConstraintValidatorContext context) {
            if (request == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            request.findStatusOnJuly1977()
                    .map(s -> rules.july1977Problem(request.getBirthDate(), s))
                    .ifPresent(problem -> violations.at(problem, "statusOnJuly1977"));
            request.findResidentInCanadaSince()
                    .map(day ->
                            rules.residentInCanadaSinceProblem(request.getBirthDate(), request.getPeriodsAbroad(), day))
                    .ifPresent(problem -> violations.at(problem, "residentInCanadaSince"));
            return violations.none();
        }
    }
}
