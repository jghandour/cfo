package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.MonthPeriod;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.Violations;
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
import java.time.YearMonth;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * A child's shared custody isn't in a month its two parents in the plan are cohabiting spouses of each other at its
 * beginning (ITA s. 122.6 "shared-custody parent" (a)): from a union's start to its end or divorce; two taxpayers with
 * no union are a couple throughout.
 */
@Documented
@Constraint(validatedBy = SharedCustodyParentsApart.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface SharedCustodyParentsApart {

    String message() default
            "must not include a month the child's parents are cohabiting spouses of each other at its beginning";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<SharedCustodyParentsApart, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            var violations = new Violations(context);
            var people = request.getPeople();
            for (int i = 0; i < people.size(); i++) {
                var child = Person.findDependant(people.get(i))
                        .filter(d -> d.getId() != null && d.getSharedCustody() != null)
                        .orElse(null);
                if (child == null) {
                    continue;
                }
                var custody = child.getSharedCustody();
                for (int j = 0; j < custody.size(); j++) {
                    if (together(request, child, custody.get(j))) {
                        violations.at(violations.defaultMessage(), "people", i, "sharedCustody", j);
                    }
                }
            }
            return violations.none();
        }

        private static boolean together(ProjectionRequest request, Dependant child, @Nullable MonthPeriod custody) {
            if (custody == null || custody.getFrom() == null) {
                return false;
            }
            var parents = Set.copyOf(parents(request, child.getId()));
            if (parents.size() != 2) {
                return false;
            }
            var unions = request.getRelationships().stream()
                    .flatMap(r -> Relationship.findUnion(r).stream())
                    .toList();
            if (unions.isEmpty()) {
                return request.getTaxpayers().size() == 2;
            }
            YearMonth last = custody.findTo().orElse(null);
            return unions.stream()
                    .filter(u -> Set.copyOf(u.getPersonIds()).equals(parents))
                    .anyMatch(u -> cohabitAtAMonthsBeginning(u, custody.getFrom(), last));
        }

        /** Whether a month from {@code first} to {@code last} (none: no end) begins in the union. */
        private static boolean cohabitAtAMonthsBeginning(
                UnionRelationship union, YearMonth first, @Nullable YearMonth last) {
            LocalDate start = union.findStartDate().orElse(LocalDate.MIN);
            LocalDate from = start.isAfter(first.atDay(1)) ? start : first.atDay(1);
            YearMonth month = from.getDayOfMonth() == 1
                    ? YearMonth.from(from)
                    : YearMonth.from(from).plusMonths(1);
            var end = union.findEndDate().or(union::findDivorceDate);
            return (last == null || !month.isAfter(last))
                    && end.filter(e -> !month.atDay(1).isBefore(e)).isEmpty();
        }

        private static List<PersonId> parents(ProjectionRequest request, PersonId child) {
            var named = request.getRelationships().stream()
                    .flatMap(r -> Relationship.findParent(r).stream())
                    .filter(p -> child.equals(p.getChildId()))
                    .map(ParentRelationship::getParentId)
                    .toList();
            return named.isEmpty()
                    ? request.getTaxpayers().stream().map(Taxpayer::getId).toList()
                    : named;
        }
    }
}
