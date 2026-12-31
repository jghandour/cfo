package com.jagsits.financial.corporate.tax;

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
import java.util.HashSet;
import org.jspecify.annotations.Nullable;

/** A corporation's outside associates are its associated group's: given in a group, on one member of it. */
@Documented
@Constraint(validatedBy = OutsideAssociatesOfAGroup.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface OutsideAssociatesOfAGroup {

    String message() default Validator.MESSAGE;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<OutsideAssociatesOfAGroup, CorporateTaxRequest> {

        static final String MESSAGE = "must be in an associated group";

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(@Nullable CorporateTaxRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getCorporations() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            check(request, context.getDefaultConstraintMessageTemplate(), violations);
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        static void check(CorporateTaxRequest request, String defaultMessage, Violations violations) {
            var corporations = request.getCorporations();
            if (corporations == null) {
                return;
            }
            var given = new HashSet<String>();
            for (int i = 0; i < corporations.size(); i++) {
                var c = corporations.get(i);
                if (c == null || c.findOutsideAssociates().isEmpty()) {
                    continue;
                }
                String group = c.getAssociatedGroup();
                String message = group == null
                        ? defaultMessage
                        : given.add(group) ? null : "must be given on one member of its associated group";
                if (message != null) {
                    violations.at(message, "corporations", i, "outsideAssociates");
                }
            }
        }
    }
}
