package com.jagsits.financial.corporate.tax;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.id.PolicyId;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** A year's Schedule 89 rows each name their policy once, those naming one. Reported on the duplicate's id. */
@Documented
@Constraint(validatedBy = PoliciesNamedOnce.Validator.class)
@Target(FIELD)
@Retention(RUNTIME)
@interface PoliciesNamedOnce {

    String message() default "must name a policy no other row of the year names";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<PoliciesNamedOnce, List<CorporateLifeInsurance>> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(List<CorporateLifeInsurance> rows, ConstraintValidatorContext context) {
            if (rows == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            Set<PolicyId> seen = new HashSet<>();
            var violations = new Violations(context);
            for (int i = 0; i < rows.size(); i++) {
                var id = rows.get(i) == null ? null : rows.get(i).findId().orElse(null);
                if (id != null && !seen.add(id)) {
                    violations.at(context.getDefaultConstraintMessageTemplate(), i, "id");
                }
            }
            return violations.none();
        }
    }
}
