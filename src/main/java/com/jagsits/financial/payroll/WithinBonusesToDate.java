package com.jagsits.financial.payroll;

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

/**
 * Of the year's earlier bonuses (T4127's B1), the registered plan contributions deducted from them (F4) and their
 * non-cash benefits are each no more than the bonuses. Reported on each part.
 */
@Documented
@Constraint(validatedBy = WithinBonusesToDate.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface WithinBonusesToDate {

    String message() default "must not be more than the bonuses";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<WithinBonusesToDate, PayPeriodRequest.YearToDate> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PayPeriodRequest.YearToDate toDate, ConstraintValidatorContext context) {
            if (toDate == null) {
                return true;
            }
            boolean contributions = within(toDate.getBonusesRegisteredPlanContributions(), toDate.getBonuses());
            boolean nonCash = within(toDate.getBonusesNonCashBenefits(), toDate.getBonuses());
            if (contributions && nonCash) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            if (!contributions) {
                report(
                        context,
                        "bonusesRegisteredPlanContributions",
                        "must not be more than the bonuses they're deducted from");
            }
            if (!nonCash) {
                report(context, "bonusesNonCashBenefits", "must not be more than the bonuses they're part of");
            }
            return false;
        }

        /** Missing amounts are validation's {@code @NotNull}'s to report. */
        @SuppressWarnings("ConstantValue")
        private static boolean within(Money part, Money bonuses) {
            return part == null || bonuses == null || !part.isGreaterThan(bonuses);
        }

        private static void report(ConstraintValidatorContext context, String field, String message) {
            new Violations(context).at(message, field);
        }
    }
}
