package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.PersonId;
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
import java.util.HashSet;

/**
 * A will's estate trustees and gift-over beneficiaries are others than the one who made it, each the plan's person or
 * one of its outsidePeople (listed, so whom they're related to is given once, never guessed), each beneficiary named
 * once, their given shares together at most the whole; an outside person isn't one of the plan's people, and those
 * they're related to are the plan's people or other outside people, never themselves (s. 251(2)(a), (6) relate any
 * individuals).
 */
@Documented
@Constraint(validatedBy = KnownWillPeople.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface KnownWillPeople {

    String message() default "must not be the one whose will it is";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<KnownWillPeople, ProjectionRequest> {

        @Override
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            var violations = new Violations(context);
            var people = request.getPeople();
            var personIds = PlanIds.of(context).people();
            var outside = request.getOutsidePeople();
            var outsideIds = PlanIds.of(context).outsidePeople();
            for (int i = 0; i < people.size(); i++) {
                var taxpayer = Person.findTaxpayer(people.get(i));
                if (taxpayer.isEmpty() || taxpayer.get().getId() == null) {
                    continue;
                }
                var testator = taxpayer.get().getId();
                var trustees = taxpayer.get().getEstateTrusteeIds();
                for (int j = 0; j < trustees.size(); j++) {
                    if (testator.equals(trustees.get(j))) {
                        violations.at(violations.defaultMessage(), "people", i, "estateTrusteeIds", j);
                    }
                }
                var appointed = taxpayer.get().getNewEstateTrusteeIds();
                for (int j = 0; j < appointed.size(); j++) {
                    var trustee = appointed.get(j);
                    if (trustee == null) {
                        continue;
                    }
                    if (trustees.isEmpty()) {
                        violations.at(
                                "must replace an estate trustee: the will names none in estateTrusteeIds",
                                "people",
                                i,
                                "newEstateTrusteeIds",
                                j);
                    } else if (testator.equals(trustee) || trustees.contains(trustee)) {
                        violations.at(
                                "must be neither the testator nor one of the estateTrusteeIds it replaces",
                                "people",
                                i,
                                "newEstateTrusteeIds",
                                j);
                    } else if (!personIds.contains(trustee) && !outsideIds.contains(trustee)) {
                        violations.at(UNKNOWN, "people", i, "newEstateTrusteeIds", j);
                    }
                }
                var beneficiaries = taxpayer.get().getGiftOverBeneficiaries();
                var seen = new HashSet<PersonId>();
                Rate shares = Rate.ZERO;
                for (int j = 0; j < beneficiaries.size(); j++) {
                    var b = beneficiaries.get(j);
                    if (b == null || b.getId() == null) {
                        continue;
                    }
                    if (testator.equals(b.getId())) {
                        violations.at(violations.defaultMessage(), "people", i, "giftOverBeneficiaries", j, "id");
                    } else if (!seen.add(b.getId())) {
                        violations.at("must be named once", "people", i, "giftOverBeneficiaries", j, "id");
                    }
                    shares = shares.plus(b.findInterestValue().orElse(Rate.ZERO));
                }
                if (shares.compareTo(Rate.ONE) > 0) {
                    violations.at("the interests add up to more than the whole", "people", i, "giftOverBeneficiaries");
                }
            }
            for (int i = 0; i < outside.size(); i++) {
                var person = outside.get(i);
                if (person.getId() != null && personIds.contains(person.getId())) {
                    violations.at("must not be the plan's person", "outsidePeople", i, "id");
                }
                var related = person.getRelatedPersonIds();
                for (int k = 0; k < related.size(); k++) {
                    var other = related.get(k);
                    if (other == null) {
                        continue;
                    }
                    if (other.equals(person.getId())) {
                        violations.at("must not be themselves", "outsidePeople", i, "relatedPersonIds", k);
                    }
                }
            }
            return violations.none();
        }

        private static final String UNKNOWN = "must be a person id or an outsidePeople id";
    }
}
