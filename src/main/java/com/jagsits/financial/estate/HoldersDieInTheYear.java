package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Each holding's holder is one of the final returns' people, with a day of death (the personal tax request has it in
 * its year: the shares are deemed disposed of immediately before it, on that year's final return, ITA s. 70(5)), and,
 * passing to the estate, its corporation one of the request's, each held once by each holder; each estate the holder's
 * of shares passing to it, once. Reported on the person's dateOfDeath, or the
 * holding's holderId or corporationId.
 */
@Documented
@Constraint(validatedBy = HoldersDieInTheYear.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface HoldersDieInTheYear {

    String message() default "must not be null";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<HoldersDieInTheYear, SharesAtDeathRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(SharesAtDeathRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.getHoldings() == null
                    || request.getFinalReturns() == null
                    || request.getFinalReturns().getPeople() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            List<PersonalTaxRequest.Taxpayer> people = request.getFinalReturns().getPeople();
            Set<CorporationId> corporations = new HashSet<>();
            if (request.getCorporations() != null) {
                request.getCorporations().stream()
                        .filter(Objects::nonNull)
                        .map(CorporateTaxYear::getId)
                        .forEach(corporations::add);
            }
            var undated = new HashSet<Integer>();
            var held = new HashSet<List<Object>>();
            var ways = new HashMap<PersonId, SharesAtDeath.Way>();
            var holdings = request.getHoldings();
            for (int i = 0; i < holdings.size(); i++) {
                var holding = holdings.get(i);
                if (holding == null || holding.getHolderId() == null || holding.getCorporationId() == null) {
                    continue;
                }
                int person = indexOf(people, holding.getHolderId());
                if (person < 0) {
                    violations.at("must be one of finalReturns' people", "holdings", i, "holderId");
                } else if (people.get(person).getDateOfDeath() == null && undated.add(person)) {
                    violations.at(
                            context.getDefaultConstraintMessageTemplate(),
                            "finalReturns",
                            "people",
                            person,
                            "dateOfDeath");
                }
                var way = holding.findWay();
                if (way.isPresent()
                        && !ways.computeIfAbsent(holding.getHolderId(), _ -> way.get())
                                .equals(way.get())) {
                    violations.at("must be the same for each of the holder's holdings", "holdings", i, "way");
                }
                if (!request.passesToTheEstate(holding)) {
                    continue;
                }
                if (!corporations.contains(holding.getCorporationId())) {
                    violations.at("must be one of the corporations", "holdings", i, "corporationId");
                } else if (!held.add(List.of(holding.getHolderId(), holding.getCorporationId()))) {
                    violations.at("is already held by this holder", "holdings", i, "corporationId");
                }
            }
            if (request.getEstates() != null) {
                var holders = new HashSet<PersonId>();
                holdings.stream()
                        .filter(h -> h != null && h.getHolderId() != null && request.passesToTheEstate(h))
                        .map(SharesAtDeathCalculator.Holding::getHolderId)
                        .forEach(holders::add);
                var estates = new HashSet<PersonId>();
                for (int i = 0; i < request.getEstates().size(); i++) {
                    var estate = request.getEstates().get(i);
                    if (estate == null || estate.getDeceasedId() == null) {
                        continue;
                    }
                    if (!holders.contains(estate.getDeceasedId())) {
                        violations.at("must be one of the holdings' holders", "estates", i, "deceasedId");
                    } else if (!estates.add(estate.getDeceasedId())) {
                        violations.at("is already given", "estates", i, "deceasedId");
                    }
                }
            }
            return violations.none();
        }

        private static int indexOf(List<PersonalTaxRequest.Taxpayer> people, PersonId id) {
            for (int i = 0; i < people.size(); i++) {
                if (people.get(i) != null && id.equals(people.get(i).getId())) {
                    return i;
                }
            }
            return -1;
        }
    }
}
