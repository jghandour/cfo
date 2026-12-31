package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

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
 * A taxpayer's opening non-capital losses are of loss years before the plan's first, as the last return shows them.
 * Reported on the person's opening.nonCapitalLosses.
 */
@Documented
@Constraint(validatedBy = OpeningNonCapitalLossYears.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface OpeningNonCapitalLossYears {

    String message() default "must give loss years before the plan's first";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<OpeningNonCapitalLossYears, ProjectionRequest> {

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
                var losses = taxpayer.get().getOpening().getNonCapitalLosses();
                if (losses != null && !losses.keySet().stream().allMatch(lossYear -> lossYear.isBefore(first))) {
                    violations.at(violations.defaultMessage(), "people", i, "opening", "nonCapitalLosses");
                }
            }
            return violations.none();
        }
    }
}
