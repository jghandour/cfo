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
import java.time.Year;

/**
 * A person's day of death is in the request's year: the return it makes final is that year's (s. 70(1)). Reported on
 * the person's dateOfDeath.
 */
@Documented
@Constraint(validatedBy = DiesInTheYear.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface DiesInTheYear {

    String message() default "must be in the request's year";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<DiesInTheYear, PersonalTaxRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PersonalTaxRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.getPeople() == null
                    || request.findYear().isEmpty()) {
                return true;
            }
            Year year = request.getYear();
            var violations = new Violations(context);
            var people = request.getPeople();
            for (int i = 0; i < people.size(); i++) {
                var person = people.get(i);
                if (person != null
                        && person.getDateOfDeath() != null
                        && !Year.from(person.getDateOfDeath()).equals(year)) {
                    violations.at(violations.defaultMessage(), "people", i, "dateOfDeath");
                }
            }
            return violations.none();
        }
    }
}
