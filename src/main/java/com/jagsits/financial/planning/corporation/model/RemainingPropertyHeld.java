package com.jagsits.financial.planning.corporation.model;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.corporate.tax.WindUpYear;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.Objects;

/**
 * One of a corporation's classes with shares held has the right to the remaining property on dissolution, as its
 * wind-up asks (the corporate tax calculator's rule, {@link Corporation#remainingPropertyHeld}).
 */
@Documented
@Constraint(validatedBy = RemainingPropertyHeld.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface RemainingPropertyHeld {

    String message() default WindUpYear.NO_REMAINING_PROPERTY;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<RemainingPropertyHeld, Corporation> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(Corporation corporation, ConstraintValidatorContext context) {
            if (corporation == null || !complete(corporation)) {
                return true;
            }
            boolean held = corporation.remainingPropertyHeld();
            if (!held) {
                context.disableDefaultConstraintViolation();
                new Violations(context).at(context.getDefaultConstraintMessageTemplate(), "shareClasses");
            }
            return held;
        }

        /** Its classes and holdings all given, for the wind-up's classes to be worked out (the others report the rest). */
        @SuppressWarnings("ConstantValue")
        private static boolean complete(Corporation corporation) {
            return corporation.getShareClasses() != null
                    && corporation.getShareholders() != null
                    && corporation.getShareClasses().stream().allMatch(k -> k != null && k.getId() != null)
                    && corporation.getShareholders().stream()
                            .allMatch(h -> h != null
                                    && h.getHoldings() != null
                                    && h.getHoldings().stream()
                                            .allMatch(x ->
                                                    x != null && x.getShareClassId() != null && x.getShares() != null))
                    && corporation.getShareClasses().stream()
                            .map(Corporation.ShareClass::getPaidUpCapital)
                            .allMatch(Objects::nonNull);
        }
    }
}
