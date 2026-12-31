package com.jagsits.financial.common.affiliation;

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
import org.jspecify.annotations.Nullable;

/** A specified class is non-voting (s. 256(1.1)(b)). */
@Documented
@Constraint(validatedBy = NonVotingWhenSpecified.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface NonVotingWhenSpecified {

    String message() default "a specified class is non-voting";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<NonVotingWhenSpecified, ShareClass> {

        @Override
        public boolean isValid(@Nullable ShareClass shareClass, ConstraintValidatorContext context) {
            if (shareClass == null || !(shareClass.isSpecifiedClass() && shareClass.isVoting())) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            violations.at(context.getDefaultConstraintMessageTemplate(), "voting");
            return violations.none();
        }
    }
}
