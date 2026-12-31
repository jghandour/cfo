package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.NetCapitalLosses;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.person.Person;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.Year;

/**
 * A taxpayer's opening net capital losses are of loss years before the plan's first, as the last return shows them, and
 * of none whose inclusion rate was not one-half ({@link NetCapitalLosses#atOneHalf}). Reported on the person's
 * opening.netCapitalLosses.
 */
@Documented
@Constraint(validatedBy = OpeningNetCapitalLossYears.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface OpeningNetCapitalLossYears {

    String message() default
            "must give loss years before the plan's first, none from 1988 to 2000 (an inclusion rate other than"
                    + " one-half)";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<OpeningNetCapitalLossYears, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (request.findStartDate().isEmpty()) {
                return true;
            }
            var violations = new Violations(context);
            Year first = Year.from(request.getStartDate());
            var people = request.getPeople();
            for (int i = 0; i < people.size(); i++) {
                var taxpayer = Person.findTaxpayer(people.get(i));
                if (taxpayer.isEmpty() || taxpayer.get().getOpening() == null) {
                    continue;
                }
                var losses = taxpayer.get().getOpening().getNetCapitalLosses();
                if (losses != null
                        && !losses.keySet().stream()
                                .allMatch(
                                        lossYear -> lossYear.isBefore(first) && NetCapitalLosses.atOneHalf(lossYear))) {
                    violations.at(violations.defaultMessage(), "people", i, "opening", "netCapitalLosses");
                }
            }
            var corporations = request.getCorporations();
            if (corporations != null) {
                for (int i = 0; i < corporations.size(); i++) {
                    var c = corporations.get(i);
                    if (c == null || c.getOpening() == null) {
                        continue;
                    }
                    var losses = c.getOpening().getNetCapitalLosses();
                    if (losses != null
                            && !losses.keySet().stream()
                                    .allMatch(lossYear -> Year.from(lossYear).isBefore(first)
                                            && NetCapitalLosses.atOneHalf(Year.from(lossYear)))) {
                        violations.at(violations.defaultMessage(), "corporations", i, "opening", "netCapitalLosses");
                    }
                }
            }
            return violations.none();
        }
    }
}
