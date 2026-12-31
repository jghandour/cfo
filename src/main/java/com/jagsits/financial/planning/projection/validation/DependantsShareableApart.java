package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;
import static java.util.Comparator.naturalOrder;

import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.ParentRelationship;
import com.jagsits.financial.planning.person.Person;
import com.jagsits.financial.planning.person.Relationship;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.UnionRelationship;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;

/**
 * A child of both taxpayers is no infirm adult in a year they aren't a couple (before their union's year, from its
 * separation's): the personal tax calculator refuses those returns (docs/model/README.md, Scope). Spouses from the year
 * a union starts to the year before it ends; two taxpayers with no union are a couple throughout.
 */
@Documented
@Constraint(validatedBy = DependantsShareableApart.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface DependantsShareableApart {

    String message() default "must not be an infirm adult while the two taxpayers aren't a couple";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<DependantsShareableApart, ProjectionRequest> {

        private final PersonalTaxRules personalTaxRules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (request.findStartDate().isEmpty()) {
                return true;
            }
            var taxpayers = request.getTaxpayers();
            if (taxpayers.size() != 2 || !taxpayers.stream().allMatch(Validator::isComplete)) {
                return true;
            }
            var unions = unionsOf(request, taxpayers);
            Year first = Year.from(request.getStartDate());
            Year last = taxpayers.stream()
                    .map(Taxpayer::lastYear)
                    .min(naturalOrder())
                    .orElseThrow();
            int adultFrom = personalTaxRules.adultFromAge();
            var violations = new Violations(context);
            var people = request.getPeople();
            for (int i = 0; i < people.size(); i++) {
                var child = Person.findDependant(people.get(i))
                        .filter(d -> d.getId() != null && d.getBirthDate() != null)
                        .orElse(null);
                if (child != null
                        && ofBoth(request, child, taxpayers)
                        && infirmAdultApart(child, unions, first, last, adultFrom)) {
                    violations.at(violations.defaultMessage(), "people", i);
                }
            }
            return violations.none();
        }

        /** In a year both taxpayers and the dependant are alive, the last the first of them to die. */
        private static boolean infirmAdultApart(
                Dependant child, List<UnionRelationship> unions, Year first, Year last, int adultFrom) {
            Year limit = child.findLifeExpectancy().filter(le -> le <= 120).isPresent()
                    ? child.findLastYear().filter(ly -> ly.isBefore(last)).orElse(last)
                    : last;
            for (Year year = first; !year.isAfter(limit); year = year.plusYears(1)) {
                if (child.isInfirmIn(year) && child.ageIn(year) >= adultFrom && !couple(unions, year)) {
                    return true;
                }
            }
            return false;
        }

        /** No union: a couple throughout (as the projection's events take them). */
        private static boolean couple(List<UnionRelationship> unions, Year year) {
            return unions.isEmpty() || unions.stream().anyMatch(u -> spousesIn(u, year));
        }

        /** From the year it starts, until the year of its end or divorce (a separation's year is apart). */
        private static boolean spousesIn(UnionRelationship union, Year year) {
            boolean started = union.findStartDate()
                    .map(start -> !Year.from(start).isAfter(year))
                    .orElse(true);
            boolean ended = union.findEndDate()
                    .or(union::findDivorceDate)
                    .map(LocalDate::getYear)
                    .filter(end -> end <= year.getValue())
                    .isPresent();
            return started && !ended;
        }

        private static List<UnionRelationship> unionsOf(ProjectionRequest request, List<Taxpayer> taxpayers) {
            var ids = Set.of(taxpayers.get(0).getId(), taxpayers.get(1).getId());
            return request.getRelationships().stream()
                    .flatMap(r -> Relationship.findUnion(r).stream())
                    .filter(u -> Set.copyOf(u.getPersonIds()).equals(ids))
                    .toList();
        }

        /** Both taxpayers its parents or descendants: named, or none named. */
        private static boolean ofBoth(ProjectionRequest request, Dependant child, List<Taxpayer> taxpayers) {
            List<PersonId> named = child.getType() == Dependant.Type.PARENT_OR_GRANDPARENT
                    ? child.getDescendantIds()
                    : request.getRelationships().stream()
                            .flatMap(r -> Relationship.findParent(r).stream())
                            .filter(p -> child.getId().equals(p.getChildId()))
                            .map(ParentRelationship::getParentId)
                            .toList();
            return named.isEmpty() || taxpayers.stream().allMatch(t -> named.contains(t.getId()));
        }

        private static boolean isComplete(Taxpayer person) {
            return person.getId() != null && person.getBirthDate() != null && person.getLifeExpectancy() != null;
        }
    }
}
