package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.estate.EstateRules;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import lombok.RequiredArgsConstructor;

/**
 * Each trust created on or after the estate rules' January 1 (s. 104(4)(b)(i): a trust's 21 years run from January 1,
 * 1972 at the earliest); one created before isn't covered.
 */
@Documented
@Constraint(validatedBy = TrustsCreatedInTime.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface TrustsCreatedInTime {

    String message() default "a trust created before s. 104(4)(b)(i)'s January 1 isn't covered";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<TrustsCreatedInTime, ProjectionRequest> {

        private final EstateRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            var violations = new Violations(context);
            var trusts = request.getTrusts();
            for (int i = 0; i < trusts.size(); i++) {
                var trust = trusts.get(i);
                if (trust != null && trust.getCreated() != null && !rules.covers(trust.getCreated())) {
                    violations
                            .parameter("from", rules.getTrustsFrom())
                            .at("a trust created before {from} isn't covered", "trusts", i, "created");
                }
            }
            return violations.none();
        }
    }
}
