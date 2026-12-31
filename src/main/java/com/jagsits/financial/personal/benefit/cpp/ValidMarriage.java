package com.jagsits.financial.personal.benefit.cpp;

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
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * The survivor's marriage to the contributor, and the cohabitation it gives, began by the death. Reported on
 * survivor.marriage.date or survivor.marriage.cohabitedFrom.
 */
@Documented
@Constraint(validatedBy = ValidMarriage.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidMarriage {

    String message() default "must not be after the date of death";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidMarriage, CppCalculator.Death> {

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(CppCalculator.Death death, ConstraintValidatorContext context) {
            if (death == null || death.getDate() == null) {
                return true;
            }
            var marriage = death.findSurvivor()
                    .flatMap(CppCalculator.Survivor::findMarriage)
                    .orElse(null);
            if (marriage == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            if (after(marriage.getDate(), death.getDate())) {
                violations.at(context.getDefaultConstraintMessageTemplate(), "survivor", "marriage", "date");
            }
            if (after(marriage.findCohabitedFrom().orElse(null), death.getDate())) {
                violations.at(context.getDefaultConstraintMessageTemplate(), "survivor", "marriage", "cohabitedFrom");
            }
            return violations.none();
        }

        private static boolean after(@Nullable LocalDate date, LocalDate died) {
            return date != null && date.isAfter(died);
        }
    }
}
