package com.jagsits.financial.planning.budget;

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

/** toAge, when set, is not below fromAge. */
@Documented
@Constraint(validatedBy = ValidAgeRange.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidAgeRange {

    String message() default "must not be below fromAge";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidAgeRange, ScheduleSegment> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ScheduleSegment segment, ConstraintValidatorContext context) {
            if (segment == null || segment.getToAge() == null || segment.getToAge() >= segment.getFromAge()) {
                return true;
            }
            var violations = new Violations(context);
            violations.at(violations.defaultMessage(), "toAge");
            return false;
        }
    }
}
