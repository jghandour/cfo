package com.jagsits.financial.payroll;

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
 * The employee's death is in the year or before it (the field's), and not before their birth. Reported on dateOfDeath.
 */
@Documented
@Constraint(validatedBy = DeathBeforeTheYearsEnd.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface DeathBeforeTheYearsEnd {

    String message() default "must not be after the pay's year";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<DeathBeforeTheYearsEnd, PayPeriodRequest> {

        @Override
        public boolean isValid(PayPeriodRequest request, ConstraintValidatorContext context) {
            if (request == null || request.findDateOfDeath().isEmpty()) {
                return true;
            }
            LocalDate death = request.findDateOfDeath().get();
            boolean afterYear = request.findYear()
                    .filter(year -> death.getYear() > year.getValue())
                    .isPresent();
            boolean beforeBirth =
                    request.findBirthDate().filter(death::isBefore).isPresent();
            if (!afterYear && !beforeBirth) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context)
                    .at(
                            afterYear ? context.getDefaultConstraintMessageTemplate() : "must not be before birthDate",
                            "dateOfDeath");
            return false;
        }
    }
}
