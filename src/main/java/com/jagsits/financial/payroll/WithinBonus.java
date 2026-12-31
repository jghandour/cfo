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
 * Registered plan contributions deducted from a bonus (T4127's F3) are no more than the bonus they're deducted from (B),
 * nor is its non-cash benefit more than the bonus it's part of; the year to date's, {@link WithinBonusesToDate}.
 * Reported on each part.
 */
@Documented
@Constraint(validatedBy = WithinBonus.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface WithinBonus {

    String message() default "must not be more than the bonus they're deducted from";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<WithinBonus, PayPeriodRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PayPeriodRequest request, ConstraintValidatorContext context) {
            if (request == null) {
                return true;
            }
            boolean bonus = within(request.getBonusRegisteredPlanContributions(), request.getBonus());
            boolean nonCash = within(request.getBonusNonCashBenefit(), request.getBonus());
            if (bonus && nonCash) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            if (!nonCash) {
                new Violations(context).at("must not be more than the bonus it's part of", "bonusNonCashBenefit");
            }
            if (!bonus) {
                new Violations(context)
                        .at(context.getDefaultConstraintMessageTemplate(), "bonusRegisteredPlanContributions");
            }
            return false;
        }

        /** Missing amounts are validation's {@code @NotNull}'s to report. */
        @SuppressWarnings("ConstantValue")
        private static boolean within(Money contributions, Money bonus) {
            return contributions == null || bonus == null || !contributions.isGreaterThan(bonus);
        }
    }
}
