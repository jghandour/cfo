package com.jagsits.financial.planning.optimization;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.optimization.OptimizationEngine.AssumptionSweep;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import org.jspecify.annotations.Nullable;

/** Every swept rate must stay within the bounds of the {@code Assumptions} field being swept. */
@Documented
@Constraint(validatedBy = ValidSweepRates.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface ValidSweepRates {

    String message() default "must be within the assumption's bounds";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidSweepRates, AssumptionSweep> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(@Nullable AssumptionSweep sweep, ConstraintValidatorContext context) {
            if (sweep == null || sweep.getAssumption() == null || sweep.getRates() == null) {
                return true;
            }
            var assumption = sweep.getAssumption();
            Rate min = Rate.of(assumption.min());
            Rate max = Rate.of(assumption.max());
            var violations = new Violations(context);
            boolean valid = true;
            var rates = sweep.getRates();
            for (int i = 0; i < rates.size(); i++) {
                Rate rate = rates.get(i);
                if (rate == null) {
                    continue;
                }
                if (rate.compareTo(min) < 0) {
                    violations
                            .parameter("min", assumption.min())
                            .at("must be greater than or equal to {min}", "rates", i);
                    valid = false;
                } else if (rate.compareTo(max) > 0) {
                    violations.parameter("max", assumption.max()).at("must be less than or equal to {max}", "rates", i);
                    valid = false;
                }
            }
            return valid;
        }
    }
}
