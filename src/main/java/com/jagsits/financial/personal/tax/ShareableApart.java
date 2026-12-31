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
import java.util.Objects;
import lombok.RequiredArgsConstructor;

/**
 * Two people who aren't a couple don't share an infirm adult: out of scope (docs/model/README.md, Scope). Reported on
 * the dependant's claimantIds.
 */
@Documented
@Constraint(validatedBy = ShareableApart.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ShareableApart {

    String message() default "must not be both of two who aren't a couple for an infirm adult";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<ShareableApart, PersonalTaxRequest> {

        private final PersonalTaxRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PersonalTaxRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.isCouple()
                    || request.getPeople() == null
                    || request.getPeople().size() != 2
                    || !request.getPeople().stream().allMatch(Objects::nonNull)
                    || request.getDependants() == null) {
                return true;
            }
            int adultFrom = request.getYear() != null ? rules.adultFromAge(request.getYear()) : rules.adultFromAge();
            var violations = new Violations(context);
            var dependants = request.getDependants();
            for (int i = 0; i < dependants.size(); i++) {
                var dependant = dependants.get(i);
                if (dependant != null
                        && dependant.isInfirm()
                        && dependant.getAge() >= adultFrom
                        && shared(request, dependant)) {
                    violations.at(violations.defaultMessage(), "dependants", i, "claimantIds");
                }
            }
            return violations.none();
        }

        /** Either one's to claim: none named, or both. */
        private static boolean shared(PersonalTaxRequest request, PersonalTaxRequest.Dependant dependant) {
            var claimants = dependant.getClaimantIds();
            return claimants == null
                    || claimants.isEmpty()
                    || request.getPeople().stream().allMatch(p -> claimants.contains(p.getId()));
        }
    }
}
