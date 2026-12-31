package com.jagsits.financial.personal.registered;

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

/**
 * A LIF's age on December 31: January 1's or one more (its maximum's annuity runs to the end of the year its owner
 * reaches 90). Reported on ageAtYearEnd.
 */
@Documented
@Constraint(validatedBy = YearEndAge.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface YearEndAge {

    String message() default "must be the age on January 1 or one more";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<YearEndAge, WithdrawalLimitsRequest.Lif> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(WithdrawalLimitsRequest.Lif request, ConstraintValidatorContext context) {
            if (request == null || request.getAge() == null || request.getAgeAtYearEnd() == null) {
                return true;
            }
            int age = request.getAge();
            int yearEnd = request.getAgeAtYearEnd();
            if (yearEnd == age || yearEnd == age + 1) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "ageAtYearEnd");
            return false;
        }
    }
}
