package com.jagsits.financial.personal.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.NetCapitalLosses;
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
 * Each person's net capital loss balances are of years a loss of the year may be applied from: not the year itself,
 * whose own loss the return works out, no more than three after it (s. 111(1)(b)), and none from 1988 to 2000, whose
 * inclusion rate was not one-half (docs/model/README.md, Scope). Reported on the person's netCapitalLosses.
 */
@Documented
@Constraint(validatedBy = NetCapitalLossYears.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface NetCapitalLossYears {

    String message() default
            "must give loss years other than the year, at most three after it, and none from 1988 to 2000 (an inclusion"
                    + " rate other than one-half)";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<NetCapitalLossYears, PersonalTaxRequest> {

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
                        && person.getNetCapitalLosses() != null
                        && !person.getNetCapitalLosses().keySet().stream()
                                .allMatch(lossYear -> NetCapitalLosses.applicable(year, lossYear))) {
                    violations.at(violations.defaultMessage(), "people", i, "netCapitalLosses");
                }
            }
            return violations.none();
        }
    }
}
