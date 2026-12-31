package com.jagsits.financial.personal.registered;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.Year;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * No contribution after the 31st year following the year the plan was entered into, the 35th for a specified plan (ITA
 * s. 146.1(2)(h)): a plan's terms forbid it, so one is refused rather than taken in breach (s. 146.1(12.1)).
 */
@Documented
@Constraint(validatedBy = ContributionsInPeriod.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ContributionsInPeriod {

    String message() default "is after the plan's contribution period (s. 146.1(2)(h))";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<ContributionsInPeriod, RespRequest> {

        private final RespRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(@Nullable RespRequest request, ConstraintValidatorContext context) {
            if (request == null || request.findPlanOpenedYear().isEmpty()) {
                return true;
            }
            Year last = request.findPlanOpenedYear()
                    .get()
                    .plusYears(rules.contributionPeriodYears(request.isSpecifiedPlan()));
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var contributions = request.getContributions();
            for (int i = 0; i < contributions.size(); i++) {
                var c = contributions.get(i);
                if (c == null || c.getDate() == null || !Year.from(c.getDate()).isAfter(last)) {
                    continue;
                }
                violations.at(context.getDefaultConstraintMessageTemplate(), "contributions", i);
            }
            return violations.none();
        }
    }
}
