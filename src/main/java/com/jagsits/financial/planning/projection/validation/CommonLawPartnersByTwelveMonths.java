package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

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
import java.util.List;
import java.util.Set;

/**
 * A common-law union's startDate is the day they became common-law partners (ITA s. 248(1) "common-law partner"): (a)
 * having cohabited in a conjugal relationship throughout the 12 months ending then, or (b) the parents of a child
 * together. So where its cohabitationStartDate is given, the startDate is at least 12 months after it, unless a child
 * of both in the plan was born by the startDate.
 */
@Documented
@Constraint(validatedBy = CommonLawPartnersByTwelveMonths.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface CommonLawPartnersByTwelveMonths {

    String message() default "must be 12 months after cohabitationStartDate, or once they have a child together";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<CommonLawPartnersByTwelveMonths, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            var violations = new Violations(context);
            var relationships = request.getRelationships();
            for (int i = 0; i < relationships.size(); i++) {
                var union = Relationship.findUnion(relationships.get(i)).orElse(null);
                if (union != null && tooSoon(request, union)) {
                    violations.at(violations.defaultMessage(), "relationships", i, "startDate");
                }
            }
            return violations.none();
        }

        private static boolean tooSoon(ProjectionRequest request, UnionRelationship union) {
            var start = union.findStartDate().orElse(null);
            var cohabited = union.findCohabitationStartDate().orElse(null);
            if (union.getType() != UnionRelationship.Type.COMMON_LAW
                    || start == null
                    || cohabited == null
                    || !start.isBefore(cohabited.plusMonths(12))) {
                return false;
            }
            return !childTogetherBy(request, Set.copyOf(union.getPersonIds()), start);
        }

        private static boolean childTogetherBy(ProjectionRequest request, Set<PersonId> partners, LocalDate date) {
            return request.getPeople().stream()
                    .flatMap(p -> Person.findDependant(p).stream())
                    .filter(child -> child.getType() == Dependant.Type.CHILD
                            && child.getId() != null
                            && child.getBirthDate() != null
                            && !child.getBirthDate().isAfter(date))
                    .anyMatch(
                            child -> Set.copyOf(parents(request, child.getId())).equals(partners));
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
