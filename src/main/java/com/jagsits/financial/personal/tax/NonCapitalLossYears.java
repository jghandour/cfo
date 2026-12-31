package com.jagsits.financial.personal.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.CarryBackWindow;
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
 * Each person's non-capital loss balances are of years a loss of the year may be applied from: not the year itself,
 * whose own loss the return works out, and no more than three after it (s. 111(1)(a)). Reported on the person's
 * nonCapitalLosses.
 */
@Documented
@Constraint(validatedBy = NonCapitalLossYears.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface NonCapitalLossYears {

    String message() default "must give loss years other than the year, at most three after it";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<NonCapitalLossYears, PersonalTaxRequest> {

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
                        && person.getNonCapitalLosses() != null
                        && !person.getNonCapitalLosses().keySet().stream()
                                .allMatch(lossYear -> applicable(year, lossYear))) {
                    violations.at(violations.defaultMessage(), "people", i, "nonCapitalLosses");
                }
            }
            return violations.none();
        }

        /** Not the year itself, and at most three years after it (s. 111(1)(a)). */
        private static boolean applicable(Year year, Year lossYear) {
            return !lossYear.equals(year) && !lossYear.isAfter(year.plusYears(CarryBackWindow.YEARS));
        }
    }
}
