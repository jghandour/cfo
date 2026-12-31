package com.jagsits.financial.corporate.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/** The opening's non-capital losses dated by year are part of its non-capital losses. Reported on the dated ones. */
@Documented
@Constraint(validatedBy = DatedLossesWithinTotal.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface DatedLossesWithinTotal {

    String message() default "must not add to more than nonCapitalLosses, which they are part of";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<DatedLossesWithinTotal, Opening> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(Opening opening, ConstraintValidatorContext context) {
            if (opening == null
                    || opening.getNonCapitalLosses() == null
                    || opening.getNonCapitalLossesByYear() == null
                    || opening.getNonCapitalLossesByYear().isEmpty()
                    || opening.getNonCapitalLossesByYear().values().stream().anyMatch(v -> v == null)) {
                return true;
            }
            Money dated = Money.sum(opening.getNonCapitalLossesByYear().values());
            if (!dated.isGreaterThan(opening.getNonCapitalLosses())) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "nonCapitalLossesByYear");
            return false;
        }
    }
}
