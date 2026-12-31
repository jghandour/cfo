package com.jagsits.financial.planning.person;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;
import static org.apache.commons.lang3.ObjectUtils.allNotNull;

import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.Year;

/** retirementDate falls no later than the year the person reaches lifeExpectancy. */
@Documented
@Constraint(validatedBy = RetiresBeforeLifeExpectancy.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface RetiresBeforeLifeExpectancy {

    String message() default "must not be after the year the person reaches lifeExpectancy";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<RetiresBeforeLifeExpectancy, Taxpayer> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(Taxpayer person, ConstraintValidatorContext context) {
            if (person == null
                    || !allNotNull(person.getBirthDate(), person.getRetirementDate(), person.getLifeExpectancy())
                    || !Year.from(person.getRetirementDate()).isAfter(person.lastYear())) {
                return true;
            }
            var violations = new Violations(context);
            violations.at(violations.defaultMessage(), "retirementDate");
            return false;
        }
    }
}
