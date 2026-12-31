package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.HashSet;
import java.util.Objects;

/**
 * Who of a couple supports their spouse for the spouse amount (ITA s. 118(1)(a)): three-state {@code supporterIds}
 * must be given for a couple (empty where neither supports, one or both where they do), each id a distinct taxpayer,
 * and empty or omitted when there is no couple.
 */
@Documented
@Constraint(validatedBy = ValidSupporters.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface ValidSupporters {

    String message() default
            "must be given for a couple: who supports their spouse (s. 118(1)(a)), empty where" + " neither does";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidSupporters, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (!request.getPeople().stream().allMatch(Objects::nonNull)) {
                return true;
            }
            var taxpayers = request.getTaxpayers();
            if (taxpayers.size() > 2 || taxpayers.stream().anyMatch(t -> t.getId() == null)) {
                return true;
            }
            var violations = new Violations(context);
            var supporters = request.findSupporterIds().orElse(null);
            boolean couple = request.hasCouple();
            if (supporters == null) {
                if (couple) {
                    violations.at(violations.defaultMessage(), "supporterIds");
                }
                return violations.none();
            }
            if (!couple && !supporters.isEmpty()) {
                violations.at("must be empty when there is no couple", "supporterIds");
                return violations.none();
            }
            var seen = new HashSet<PersonId>();
            for (int i = 0; i < supporters.size(); i++) {
                var id = supporters.get(i);
                if (id == null) {
                    continue;
                }
                if (request.findTaxpayer(id).isEmpty()) {
                    violations.at("must be a taxpayer id", "supporterIds", i);
                } else if (!seen.add(id)) {
                    violations.at("must not repeat a taxpayer id", "supporterIds", i);
                }
            }
            return violations.none();
        }
    }
}
