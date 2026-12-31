package com.jagsits.financial.planning.person;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;
import static org.apache.commons.collections4.CollectionUtils.isEmpty;

import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import org.jspecify.annotations.Nullable;

/**
 * Keeps child-only and parent/grandparent-only fields on {@link Dependant} separated by {@link Dependant.Type}:
 * parents or grandparents have no school/tuition, shared custody, family allowance recipient, or minor-managed
 * corporations, and child dependants use {@link ParentRelationship} rather than {@code descendantIds}.
 */
@Documented
@Constraint(validatedBy = ValidDependant.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidDependant {

    String message() default "invalid field for dependant type";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidDependant, Dependant> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(@Nullable Dependant dependant, ConstraintValidatorContext context) {
            if (dependant == null || dependant.getType() == null) {
                return true;
            }
            var violations = new Violations(context);
            if (dependant.getType() == Dependant.Type.CHILD) {
                if (!isEmpty(dependant.getDescendantIds())) {
                    violations.at("must be empty for a child dependant", "descendantIds");
                }
                return violations.none();
            }
            String childOnly = "must be empty for a parent or grandparent dependant";
            if (!isEmpty(dependant.getSchool())) {
                violations.at(childOnly, "school");
            }
            if (!isEmpty(dependant.getSharedCustody())) {
                violations.at(childOnly, "sharedCustody");
            }
            if (dependant.findFamilyAllowanceRecipientId().isPresent()) {
                violations.at("must be null for a parent or grandparent dependant", "familyAllowanceRecipientId");
            }
            if (!isEmpty(dependant.getIndependentlyManagedCorporationIds())) {
                violations.at(childOnly, "independentlyManagedCorporationIds");
            }
            return violations.none();
        }
    }
}
