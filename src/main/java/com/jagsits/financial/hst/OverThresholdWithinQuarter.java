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
import java.time.LocalDate;

/**
 * Each calendar quarter's overThresholdOn is a day of that quarter. Reported on the day.
 */
@Documented
@Constraint(validatedBy = OverThresholdWithinQuarter.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface OverThresholdWithinQuarter {

    String message() default "must be a day of its calendar quarter";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<OverThresholdWithinQuarter, HstRequest.SmallSupplierQuarters> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(HstRequest.SmallSupplierQuarters given, ConstraintValidatorContext context) {
            if (given == null
                    || given.getFromYear() == null
                    || given.getQuarters() == null
                    || given.getFromQuarter() < 1
                    || given.getFromQuarter() > 4) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var quarters = given.getQuarters();
            for (int i = 0; i < quarters.size(); i++) {
                var quarter = quarters.get(i);
                LocalDate start = given.start(i);
                LocalDate next = given.start(i + 1);
                boolean outside = quarter != null
                        && quarter.findOverThresholdOn()
                                .filter(day -> day.isBefore(start) || !day.isBefore(next))
                                .isPresent();
                if (outside) {
                    violations.at(context.getDefaultConstraintMessageTemplate(), "quarters", i, "overThresholdOn");
                }
            }
            return violations.none();
        }
    }
}
