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
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.List;
import java.util.Objects;

/**
 * The parents a child's fields name (its family allowance recipient, the claimant its parents agree on for the amount
 * for an eligible dependant) are its parents: those its parent relationships name, or with none the plan's taxpayers.
 */
@Documented
@Constraint(validatedBy = NamedParentsAreParents.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface NamedParentsAreParents {

    String message() default "must be one of the child's parents";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<NamedParentsAreParents, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (!request.getPeople().stream().allMatch(Objects::nonNull)) {
                return true;
            }
            var violations = new Violations(context);
            var people = request.getPeople();
            for (int i = 0; i < people.size(); i++) {
                var child = Person.findDependant(people.get(i))
                        .filter(d -> d.getId() != null)
                        .orElse(null);
                if (child == null) {
                    continue;
                }
                var parents = parents(request, child);
                boolean isParentOrGrandparent = child.getType() == Dependant.Type.PARENT_OR_GRANDPARENT;
                String eligibleMessage = isParentOrGrandparent
                        ? "must be one of the dependant's claimants"
                        : violations.defaultMessage();
                if (child.findFamilyAllowanceRecipientId()
                        .filter(p -> !parents.contains(p))
                        .isPresent()) {
                    violations.at(violations.defaultMessage(), "people", i, "familyAllowanceRecipientId");
                }
                if (child.findEligibleDependantClaimantId()
                        .filter(p -> !parents.contains(p))
                        .isPresent()) {
                    violations.at(eligibleMessage, "people", i, "eligibleDependantClaimantId");
                }
            }
            return violations.none();
        }

        private static List<PersonId> parents(ProjectionRequest request, Dependant dependant) {
            if (dependant.getType() == Dependant.Type.PARENT_OR_GRANDPARENT) {
                var named = dependant.getDescendantIds();
                return named == null || named.isEmpty()
                        ? request.getTaxpayers().stream().map(Taxpayer::getId).toList()
                        : named;
            }
            var named = request.getRelationships().stream()
                    .flatMap(r -> Relationship.findParent(r).stream())
                    .filter(p -> dependant.getId().equals(p.getChildId()))
                    .map(ParentRelationship::getParentId)
                    .toList();
            return named.isEmpty()
                    ? request.getTaxpayers().stream().map(Taxpayer::getId).toList()
                    : named;
        }
    }
}
