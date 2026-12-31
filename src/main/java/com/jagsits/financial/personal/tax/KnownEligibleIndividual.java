package com.jagsits.financial.personal.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;
import static java.util.stream.Collectors.toSet;

import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.Objects;

/**
 * A dependant's eligible individual is one of their claimants: the people they name, else anyone in the request.
 * Reported on the dependant's eligibleIndividualId.
 */
@Documented
@Constraint(validatedBy = KnownEligibleIndividual.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface KnownEligibleIndividual {

    String message() default "must be one of the dependant's claimants";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<KnownEligibleIndividual, PersonalTaxRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PersonalTaxRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getPeople() == null || request.getDependants() == null) {
                return true;
            }
            var ids = request.getPeople().stream()
                    .filter(Objects::nonNull)
                    .map(PersonalTaxRequest.Taxpayer::getId)
                    .collect(toSet());
            var violations = new Violations(context);
            var dependants = request.getDependants();
            for (int i = 0; i < dependants.size(); i++) {
                var dependant = dependants.get(i);
                if (dependant == null
                        || dependant.getClaimantIds() == null
                        || dependant.findEligibleIndividualId().isEmpty()) {
                    continue;
                }
                var named = dependant.findEligibleIndividualId().get();
                if (dependant.getClaimantIds().isEmpty()
                        ? !ids.contains(named)
                        : !dependant.getClaimantIds().contains(named)) {
                    violations.at(violations.defaultMessage(), "dependants", i, "eligibleIndividualId");
                }
            }
            return violations.none();
        }
    }
}
