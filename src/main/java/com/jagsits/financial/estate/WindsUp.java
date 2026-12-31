package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE_USE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * The corporation winds up (its windUp is given). Reported on the field it's about.
 */
@Documented
@Constraint(validatedBy = WindsUp.Validator.class)
@Target(TYPE_USE)
@Retention(RUNTIME)
@interface WindsUp {

    String message() default "must not be null";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<WindsUp, CorporateTaxYear> {

        @Override
        public boolean isValid(CorporateTaxYear corporation, ConstraintValidatorContext context) {
            //noinspection ConstantValue
            if (corporation == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            if (corporation.findWindUp().isEmpty()) {
                violations.at(context.getDefaultConstraintMessageTemplate(), "windUp");
            }
            return violations.none();
        }
    }
}
