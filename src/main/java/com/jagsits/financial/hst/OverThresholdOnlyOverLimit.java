package com.jagsits.financial.hst;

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
 * A calendar quarter gives overThresholdOn only when its taxable supplies, with the associates', are over the small
 * supplier limit (ETA s. 148(2)): no supply took one under it over. Reported on the day.
 */
@Documented
@Constraint(validatedBy = OverThresholdOnlyOverLimit.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface OverThresholdOnlyOverLimit {

    String message() default
            "must be left out: the quarter's taxable supplies, with the associates', aren't over the"
                    + " small supplier limit";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<OverThresholdOnlyOverLimit, HstRequest.SmallSupplierQuarters> {

        private final HstRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(HstRequest.SmallSupplierQuarters given, ConstraintValidatorContext context) {
            if (given == null || given.getQuarters() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var quarters = given.getQuarters();
            for (int i = 0; i < quarters.size(); i++) {
                var quarter = quarters.get(i);
                boolean idle = quarter != null
                        && quarter.getTaxableSupplies() != null
                        && quarter.getAssociatedSupplies() != null
                        && quarter.findOverThresholdOn().isPresent()
                        && !quarter.total().isGreaterThan(rules.smallSupplierLimit());
                if (idle) {
                    violations.at(context.getDefaultConstraintMessageTemplate(), "quarters", i, "overThresholdOn");
                }
            }
            return violations.none();
        }
    }
}
