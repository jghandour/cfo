package com.jagsits.financial.personal.benefit.oas;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.PeriodAbroad;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Each period abroad as the OAS rules check it ({@link OasRules#periodAbroadFromProblem},
 * {@link OasRules#periodAbroadToProblem}). Reported on periodsAbroad[i].from or .to.
 */
@Documented
@Constraint(validatedBy = ValidPeriodsAbroad.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidPeriodsAbroad {

    String message() default "is not allowed here";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<ValidPeriodsAbroad, OasEstimateRequest> {

        private final OasRules rules;

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(OasEstimateRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getPeriodsAbroad() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var periods = request.getPeriodsAbroad();
            @Nullable PeriodAbroad previous = null;
            for (int i = 0; i < periods.size(); i++) {
                var period = periods.get(i);
                if (period == null || period.getFrom() == null) {
                    previous = null;
                    continue;
                }
                String from = rules.periodAbroadFromProblem(request.getBirthDate(), period, previous);
                if (from != null) {
                    violations.at(from, "periodsAbroad", i, "from");
                }
                String to = rules.periodAbroadToProblem(request.getBirthDate(), period);
                if (to != null) {
                    violations.at(to, "periodsAbroad", i, "to");
                }
                previous = period;
            }
            return violations.none();
        }
    }
}
