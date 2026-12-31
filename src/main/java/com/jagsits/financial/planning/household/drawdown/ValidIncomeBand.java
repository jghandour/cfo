package com.jagsits.financial.planning.household.drawdown;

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
import org.jspecify.annotations.Nullable;

@Documented
@Constraint(validatedBy = ValidIncomeBand.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidIncomeBand {

    String message() default "needs a floor, a ceiling or both";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidIncomeBand, IncomeTarget> {

        @Override
        public boolean isValid(@Nullable IncomeTarget target, ConstraintValidatorContext context) {
            if (target == null) {
                return true;
            }
            if (target.findGivenFloor().isEmpty() && target.findGivenCeiling().isEmpty()) {
                return false;
            }
            // Runs before validation: a bound's type or value may be wrong (its own constraints report it).
            var floor = target.findFloorValue();
            var ceiling = target.findCeilingValue();
            if (floor.isPresent() && ceiling.isPresent() && floor.get().isGreaterThan(ceiling.get())) {
                new Violations(context).at("must not be above the ceiling", "floor");
                return false;
            }
            return true;
        }
    }
}
