package com.jagsits.financial.personal.tax;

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
 * Carrying charges applicable to foreign non-business income (ITA ss. 4(1)(a), 4(3), 126(1)(b)(i)) are part of line
 * 22100 ({@code carryingCharges}), so not more than it. Reported on {@code foreignCarryingCharges}.
 */
@Documented
@Constraint(validatedBy = ForeignCarryingChargesWithinCarryingCharges.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ForeignCarryingChargesWithinCarryingCharges {

    String message() default "must not be more than carryingCharges, which includes it";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator
            implements ConstraintValidator<ForeignCarryingChargesWithinCarryingCharges, PersonalTaxRequest.Taxpayer> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PersonalTaxRequest.Taxpayer person, ConstraintValidatorContext context) {
            if (person == null
                    || person.getForeignCarryingCharges() == null
                    || person.getCarryingCharges() == null
                    || !person.getForeignCarryingCharges().isGreaterThan(person.getCarryingCharges())) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "foreignCarryingCharges");
            return false;
        }
    }
}
