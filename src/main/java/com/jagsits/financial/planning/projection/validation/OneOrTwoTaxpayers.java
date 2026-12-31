package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;
import static org.apache.commons.collections4.CollectionUtils.isEmpty;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.Objects;

@Documented
@Constraint(validatedBy = OneOrTwoTaxpayers.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface OneOrTwoTaxpayers {

    String message() default "must include one or two taxpayers";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<OneOrTwoTaxpayers, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (isEmpty(request.getPeople()) || !request.getPeople().stream().allMatch(Objects::nonNull)) {
                return true;
            }
            int taxpayers = request.getTaxpayers().size();
            if (taxpayers >= 1 && taxpayers <= 2) {
                return true;
            }
            var violations = new Violations(context);
            violations.at(violations.defaultMessage(), "people");
            return false;
        }
    }
}
