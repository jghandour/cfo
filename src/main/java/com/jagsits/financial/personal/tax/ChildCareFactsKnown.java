package com.jagsits.financial.personal.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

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
 * The child care expenses' facts fit the request: the income elected as the higher (s. 63(2.1)) is one of two who are
 * each other's supporting person (s. 63(3)), reported on childCareElectedHigherIncomeId; supportingPersons is given
 * only for two; each dependant id is unique across people and dependants; each childCarePayment names a dependant in
 * the request; a person's CPP disability benefits are among their CPP benefits (line 11410 of line 11400), reported on
 * the person's cppDisabilityBenefits.
 */
@Documented
@Constraint(validatedBy = ChildCareFactsKnown.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ChildCareFactsKnown {

    String message() default "must be one of two in the request who are each other's supporting person";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ChildCareFactsKnown, PersonalTaxRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PersonalTaxRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getPeople() == null) {
                return true;
            }
            var violations = new Violations(context);
            var people = request.getPeople();
            var elected = request.findChildCareElectedHigherIncomeId();
            boolean two = people.size() == 2;
            boolean supporting = two && request.areSupportingPersons();
            if (elected.isPresent()
                    && (!supporting
                            || people.stream()
                                    .filter(Objects::nonNull)
                                    .noneMatch(p -> elected.get().equals(p.getId())))) {
                violations.at(violations.defaultMessage(), "childCareElectedHigherIncomeId");
            }
            if (!two && request.findSupportingPersons().isPresent()) {
                violations.at("must be left out but for two people", "supportingPersons");
            }
            var allIds = new HashSet<PersonId>();
            for (var p : people) {
                if (p != null && p.getId() != null) {
                    allIds.add(p.getId());
                }
            }
            var dependantIds = new HashSet<PersonId>();
            var dependants = request.getDependants();
            if (dependants != null) {
                for (int j = 0; j < dependants.size(); j++) {
                    var d = dependants.get(j);
                    var depId = d == null ? null : d.findId().orElse(null);
                    if (depId != null) {
                        if (!allIds.add(depId)) {
                            violations.at("must be unique across people and dependants", "dependants", j, "id");
                        } else {
                            dependantIds.add(depId);
                        }
                    }
                }
            }
            for (int i = 0; i < people.size(); i++) {
                var p = people.get(i);
                if (p != null && p.getChildCarePayments() != null) {
                    var payments = p.getChildCarePayments();
                    for (int k = 0; k < payments.size(); k++) {
                        var cp = payments.get(k);
                        if (cp != null && cp.getDependantId() != null && !dependantIds.contains(cp.getDependantId())) {
                            violations.at(
                                    "must be the id of a dependant in the request",
                                    "people",
                                    i,
                                    "childCarePayments",
                                    k,
                                    "dependantId");
                        }
                    }
                }
                if (p != null
                        && p.getCppDisabilityBenefits() != null
                        && p.getCppBenefits() != null
                        && p.getCppDisabilityBenefits().isGreaterThan(p.getCppBenefits())) {
                    violations.at("must not be more than cppBenefits", "people", i, "cppDisabilityBenefits");
                }
            }
            return violations.none();
        }
    }
}
