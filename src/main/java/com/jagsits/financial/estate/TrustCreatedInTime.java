package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * A trust created on or after the estate rules' January 1 (s. 104(4)(b)(i): a trust's 21 years run from January 1,
 * 1972 at the earliest); one created before isn't covered.
 */
@Documented
@Constraint(validatedBy = TrustCreatedInTime.Validator.class)
@Target(FIELD)
@Retention(RUNTIME)
public @interface TrustCreatedInTime {

    String message() default "a trust created before s. 104(4)(b)(i)'s January 1 isn't covered";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<TrustCreatedInTime, LocalDate> {

        private final EstateRules rules;

        @Override
        public boolean isValid(@Nullable LocalDate created, ConstraintValidatorContext context) {
            if (created == null || rules.covers(created)) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context)
                    .parameter("from", rules.getTrustsFrom())
                    .at("a trust created before {from} isn't covered");
            return false;
        }
    }
}
