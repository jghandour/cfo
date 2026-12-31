package com.jagsits.financial.planning.business;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

@Documented
@Constraint(validatedBy = HstChangesInYearOrder.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface HstChangesInYearOrder {

    String message() default "must be after the previous change's year";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<HstChangesInYearOrder, Hst> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(Hst hst, ConstraintValidatorContext context) {
            if (hst == null || hst.getChanges() == null) {
                return true;
            }
            var changes = hst.getChanges();
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            for (int i = 1; i < changes.size(); i++) {
                var previous = changes.get(i - 1);
                var change = changes.get(i);
                if (previous != null
                        && change != null
                        && previous.fromYear() != null
                        && change.fromYear() != null
                        && !change.fromYear().isAfter(previous.fromYear())) {
                    violations.at(context.getDefaultConstraintMessageTemplate(), "changes", i, "fromYear");
                }
            }
            return violations.none();
        }
    }
}
