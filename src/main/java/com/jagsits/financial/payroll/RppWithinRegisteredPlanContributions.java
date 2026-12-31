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
import org.jspecify.annotations.Nullable;

/**
 * A pay's RPP contributions (T4 box 20's) are among the registered plan contributions deducted from it and its bonus
 * (T4127's F and F3), so not more than them; the year to date's among those deducted from the earlier pays and their
 * bonuses (FYTD and F4), where FYTD is given. Reported on the RPP contributions.
 */
@Documented
@Constraint(
        validatedBy = {
            RppWithinRegisteredPlanContributions.Validator.class,
            RppWithinRegisteredPlanContributions.YearToDateValidator.class
        })
@Target(TYPE)
@Retention(RUNTIME)
@interface RppWithinRegisteredPlanContributions {

    String message() default
            "must not be more than registeredPlanContributions and bonusRegisteredPlanContributions, which include it";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<RppWithinRegisteredPlanContributions, PayPeriodRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PayPeriodRequest request, ConstraintValidatorContext context) {
            return request == null
                    || within(
                            request.getRppContributions(),
                            request.getRegisteredPlanContributions(),
                            request.getBonusRegisteredPlanContributions(),
                            context.getDefaultConstraintMessageTemplate(),
                            context);
        }

        static boolean within(
                @Nullable Money rpp,
                @Nullable Money regular,
                @Nullable Money bonus,
                String message,
                ConstraintValidatorContext context) {
            if (rpp == null || regular == null || bonus == null || !rpp.isGreaterThan(regular.plus(bonus))) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            new Violations(context).at(message, "rppContributions");
            return false;
        }
    }

    class YearToDateValidator
            implements ConstraintValidator<RppWithinRegisteredPlanContributions, PayPeriodRequest.YearToDate> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PayPeriodRequest.YearToDate toDate, ConstraintValidatorContext context) {
            if (toDate == null) {
                return true;
            }
            var given = toDate.findRegisteredPlanContributions();
            return given.isEmpty()
                    || Validator.within(
                            toDate.getRppContributions(),
                            given.get(),
                            toDate.getBonusesRegisteredPlanContributions(),
                            "must not be more than registeredPlanContributions and bonusesRegisteredPlanContributions,"
                                    + " which include it",
                            context);
        }
    }
}
