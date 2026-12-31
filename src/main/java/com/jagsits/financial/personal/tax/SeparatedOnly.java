package com.jagsits.financial.personal.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;
import static java.util.stream.Collectors.toSet;

import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.Violations;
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
 * Net incomes before a separation only for two people who aren't a couple, each a person in the request once. Reported
 * on netIncomesBeforeSeparation, or on the entry's personId.
 */
@Documented
@Constraint(validatedBy = SeparatedOnly.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface SeparatedOnly {

    String message() default "must be for two people in the request who aren't a couple";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<SeparatedOnly, PersonalTaxRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PersonalTaxRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.getPeople() == null
                    || request.getNetIncomesBeforeSeparation() == null
                    || request.getNetIncomesBeforeSeparation().isEmpty()) {
                return true;
            }
            var violations = new Violations(context);
            var people = request.getPeople();
            if (people.size() != 2 || request.isCouple()) {
                violations.at(violations.defaultMessage(), "netIncomesBeforeSeparation");
                return false;
            }
            var ids = people.stream()
                    .filter(Objects::nonNull)
                    .map(PersonalTaxRequest.Taxpayer::getId)
                    .collect(toSet());
            var seen = new HashSet<PersonId>();
            var incomes = request.getNetIncomesBeforeSeparation();
            for (int i = 0; i < incomes.size(); i++) {
                var entry = incomes.get(i);
                if (entry == null || entry.getPersonId() == null) {
                    continue;
                }
                if (!ids.contains(entry.getPersonId()) || !seen.add(entry.getPersonId())) {
                    violations.at(
                            "must be a person in the request, named once", "netIncomesBeforeSeparation", i, "personId");
                }
            }
            return violations.none();
        }
    }
}
