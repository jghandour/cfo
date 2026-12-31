package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

@Documented
@Constraint(validatedBy = OnePrincipalResidence.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface OnePrincipalResidence {

    String message() default "only one property can be the principal residence";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<OnePrincipalResidence, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            var properties = request.getProperties();
            boolean seen = false;
            for (int i = 0; i < properties.size(); i++) {
                if (!properties.get(i).isPrincipalResidence()) {
                    continue;
                }
                if (seen) {
                    var violations = new Violations(context);
                    violations.at(violations.defaultMessage(), "properties", i, "principalResidence");
                    return false;
                }
                seen = true;
            }
            return true;
        }
    }
}
