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
 * A person with businesses gives a birthDate: their self-employed earnings are prorated by the months after they reach
 * 18 and before they reach 70 (CPP Act s. 13(1)(a)), and an election to stop is held to the months from 65 (s.
 * 13(1.2)). Reported on birthDate.
 */
@Documented
@Constraint(validatedBy = SelfEmployedMonthsKnown.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface SelfEmployedMonthsKnown {

    String message() default "must not be null with businesses: CPP Act s. 13 counts the months from 18 to 70";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<SelfEmployedMonthsKnown, PersonalTaxRequest.Taxpayer> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PersonalTaxRequest.Taxpayer person, ConstraintValidatorContext context) {
            if (person == null
                    || person.getBusinesses() == null
                    || person.getBusinesses().isEmpty()
                    || person.getBirthDate() != null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "birthDate");
            return false;
        }
    }
}
