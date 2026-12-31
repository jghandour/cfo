package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.ParentRelationship;
import com.jagsits.financial.planning.person.Person;
import com.jagsits.financial.planning.person.UnionRelationship;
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
 * A union is between the plan's two taxpayers; a parent is a taxpayer and their child a dependant.
 */
@Documented
@Constraint(validatedBy = KnownRelationshipPeople.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface KnownRelationshipPeople {

    String message() default "must be a taxpayer id";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<KnownRelationshipPeople, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            var violations = new Violations(context);
            var relationships = request.getRelationships();
            for (int i = 0; i < relationships.size(); i++) {
                switch (relationships.get(i)) {
                    case UnionRelationship union -> {
                        var ids = union.getPersonIds();
                        if (ids.size() == 2
                                && ids.stream().allMatch(Objects::nonNull)
                                && (ids.get(0).equals(ids.get(1))
                                        || !ids.stream().allMatch(id -> isTaxpayer(request, id)))) {
                            violations.at("must be two different taxpayer ids", "relationships", i, "personIds");
                        }
                    }
                    case ParentRelationship parent -> {
                        if (parent.getChildId() != null) {
                            var child = request.findDependant(parent.getChildId());
                            if (child.isEmpty()) {
                                violations.at("must be a dependant id", "relationships", i, "childId");
                            } else if (child.get().getType() != Dependant.Type.CHILD) {
                                violations.at("must be a child dependant id", "relationships", i, "childId");
                            }
                        }
                    }
                }
            }
            var people = request.getPeople();
            for (int i = 0; i < people.size(); i++) {
                var dependant = Person.findDependant(people.get(i)).orElse(null);
                if (dependant == null || dependant.getDescendantIds() == null) {
                    continue;
                }
                var seen = new HashSet<PersonId>();
                var descendants = dependant.getDescendantIds();
                for (int j = 0; j < descendants.size(); j++) {
                    var id = descendants.get(j);
                    if (id == null) {
                        continue;
                    }
                    if (isTaxpayer(request, id) && !seen.add(id)) {
                        violations.at("must not repeat a taxpayer id", "people", i, "descendantIds", j);
                    }
                }
            }
            return violations.none();
        }

        private static boolean isTaxpayer(ProjectionRequest request, PersonId id) {
            return request.findTaxpayer(id).isPresent();
        }
    }
}
