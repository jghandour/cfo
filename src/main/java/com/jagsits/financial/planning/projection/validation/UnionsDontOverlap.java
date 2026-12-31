package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.person.Relationship;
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
import java.util.Objects;

/**
 * A taxpayer is in one union at a time: a later one starts after the earlier one's separation.
 */
@Documented
@Constraint(validatedBy = UnionsDontOverlap.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface UnionsDontOverlap {

    String message() default "must be after the separation ending the union before it";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<UnionsDontOverlap, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            var violations = new Violations(context);
            var relationships = request.getRelationships();
            for (int i = 0; i < relationships.size(); i++) {
                for (int j = 0; j < relationships.size(); j++) {
                    var later = Relationship.findUnion(relationships.get(i));
                    var earlier = Relationship.findUnion(relationships.get(j));
                    if (i != j
                            && later.isPresent()
                            && earlier.isPresent()
                            && shareSomeone(later.get(), earlier.get())
                            && overlaps(later.get(), earlier.get(), i > j)) {
                        violations.at(violations.defaultMessage(), "relationships", i, "startDate");
                        break;
                    }
                }
            }
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        private static boolean shareSomeone(UnionRelationship a, UnionRelationship b) {
            return a.getPersonIds().stream().filter(Objects::nonNull).anyMatch(b.getPersonIds()::contains);
        }

        private static boolean overlaps(UnionRelationship later, UnionRelationship earlier, boolean listedAfter) {
            LocalDate laterStart = start(later);
            LocalDate earlierStart = start(earlier);
            if (laterStart.isBefore(earlierStart) || (laterStart.equals(earlierStart) && !listedAfter)) {
                return false;
            }
            return earlier.findEndDate().map(end -> !laterStart.isAfter(end)).orElse(true);
        }

        private static LocalDate start(UnionRelationship union) {
            return union.findStartDate().orElse(LocalDate.MIN);
        }
    }
}
