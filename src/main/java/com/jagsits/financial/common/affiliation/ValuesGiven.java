package com.jagsits.financial.common.affiliation;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.TYPE_USE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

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
 * Every class of the shareholdings gives its fair market value per share: on a calculator's shareholdings whose test of
 * the law reads each class's value, worded by that calculator ({@link #message()}: the test that reads it). A value
 * left out is refused on the class's {@code fairMarketValuePerShare}; one given as nil stands.
 */
@Documented
@Constraint(validatedBy = ValuesGiven.Validator.class)
@Target({FIELD, TYPE_USE})
@Retention(RUNTIME)
public @interface ValuesGiven {

    String message();

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValuesGiven, Shareholdings> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(@Nullable Shareholdings held, ConstraintValidatorContext context) {
            if (held == null || held.getShareClasses() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            for (int k = 0; k < held.getShareClasses().size(); k++) {
                var shareClass = held.getShareClasses().get(k);
                if (shareClass != null
                        && shareClass.findFairMarketValuePerShare().isEmpty()) {
                    violations.at(
                            context.getDefaultConstraintMessageTemplate(),
                            "shareClasses",
                            k,
                            "fairMarketValuePerShare");
                }
            }
            return violations.none();
        }
    }
}
