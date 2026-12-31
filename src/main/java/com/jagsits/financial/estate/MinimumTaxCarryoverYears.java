package com.jagsits.financial.estate;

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
import lombok.RequiredArgsConstructor;

/**
 * Minimum tax carryover buckets (s. 120.2(1)(a)) belong to taxation years of the trust's preceding the year, each named
 * by its last day, and cannot be given alongside a lump {@code minimumTaxCarryover}; reported on {@code
 * minimumTaxCarriedForward}. The lump, a carryover of preceding taxation years, is none in the trust's first; reported
 * on {@code minimumTaxCarryover}.
 */
@Documented
@Constraint(validatedBy = MinimumTaxCarryoverYears.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface MinimumTaxCarryoverYears {

    String message() default "must give the last days of taxation years of the trust's before the year";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<MinimumTaxCarryoverYears, EstateIncomeTaxRequest> {

        private static final String BESIDE_LUMP = "must not be given beside minimumTaxCarryover";

        private static final String IN_THE_FIRST_YEAR = "must be nil in the trust's first taxation year";

        private final EstateRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(EstateIncomeTaxRequest request, ConstraintValidatorContext context) {
            if (request == null) {
                return true;
            }
            var buckets = request.getMinimumTaxCarriedForward();
            boolean lump = request.getMinimumTaxCarryover() != null
                    && request.getMinimumTaxCarryover().isPositive();
            if (buckets != null && !buckets.isEmpty() && lump) {
                report(context, BESIDE_LUMP, "minimumTaxCarriedForward");
                return false;
            }
            var years = request.findTaxationYears(rules);
            if (years.isEmpty()) {
                return true;
            }
            if (lump && years.get().preceding().isEmpty()) {
                report(context, IN_THE_FIRST_YEAR, "minimumTaxCarryover");
                return false;
            }
            if (buckets == null
                    || buckets.keySet().stream()
                            .allMatch(arose -> years.get().yearsBefore(arose).isPresent())) {
                return true;
            }
            report(context, context.getDefaultConstraintMessageTemplate(), "minimumTaxCarriedForward");
            return false;
        }

        private static void report(ConstraintValidatorContext context, String message, String field) {
            context.disableDefaultConstraintViolation();
            new Violations(context).at(message, field);
        }
    }
}
