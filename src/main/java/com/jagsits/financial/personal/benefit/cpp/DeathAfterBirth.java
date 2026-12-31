package com.jagsits.financial.personal.benefit.cpp;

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
import java.time.YearMonth;

/**
 * ONE_START's death is in the birth's month or later. Reported on starts.death.date.
 */
@Documented
@Constraint(validatedBy = DeathAfterBirth.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface DeathAfterBirth {

    String message() default "must not be before the birth date";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<DeathAfterBirth, CppEstimateRequest> {

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(CppEstimateRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getBirthDate() == null) {
                return true;
            }
            var death = request.getStarts() == null
                    ? null
                    : request.getStarts().findDeath().orElse(null);
            if (death == null
                    || death.getDate() == null
                    || !death.month().isBefore(YearMonth.from(request.getBirthDate()))) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "starts", "death", "date");
            return false;
        }
    }
}
