package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.personal.tax.Pre1986BalanceWithinItsLosses;
import com.jagsits.financial.planning.person.Person;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * A taxpayer's opening pre-1986 capital loss balance is at most their opening net capital losses of the loss years
 * before 1986, as the personal tax request's is ({@link Pre1986BalanceWithinItsLosses.Validator#within}), so the first
 * year's return takes it. Reported on the person's opening.pre1986CapitalLossBalance.
 */
@Documented
@Constraint(validatedBy = OpeningPre1986CapitalLossBalance.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface OpeningPre1986CapitalLossBalance {

    String message() default "must not be more than the netCapitalLosses of loss years before 1986";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<OpeningPre1986CapitalLossBalance, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            var violations = new Violations(context);
            var people = request.getPeople();
            for (int i = 0; i < people.size(); i++) {
                var taxpayer = Person.findTaxpayer(people.get(i));
                if (taxpayer.isEmpty() || taxpayer.get().getOpening() == null) {
                    continue;
                }
                var opening = taxpayer.get().getOpening();
                if (!Pre1986BalanceWithinItsLosses.Validator.within(
                        opening.getPre1986CapitalLossBalance(), opening.getNetCapitalLosses())) {
                    violations.at(violations.defaultMessage(), "people", i, "opening", "pre1986CapitalLossBalance");
                }
            }
            return violations.none();
        }
    }
}
