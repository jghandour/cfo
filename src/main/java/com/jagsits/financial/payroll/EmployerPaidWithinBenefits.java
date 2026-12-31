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
 * The premiums the employer pays the plan itself are of the registered plan contributions (T4127's F, a bonus's F3) and
 * of the non-cash benefit they're paid as (the pay's taxable benefits, the bonus's non-cash part): at most each.
 * Reported on the premiums.
 */
@Documented
@Constraint(validatedBy = EmployerPaidWithinBenefits.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface EmployerPaidWithinBenefits {

    String message() default "must not be more than the registered plan contributions or the benefit it's part of";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<EmployerPaidWithinBenefits, PayPeriodRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(PayPeriodRequest request, ConstraintValidatorContext context) {
            if (request == null) {
                return true;
            }
            boolean pay = within(
                    request.getEmployerPaidRegisteredPlanContributions(),
                    request.getRegisteredPlanContributions(),
                    request.getTaxableBenefits());
            boolean bonus = within(
                    request.getBonusEmployerPaidRegisteredPlanContributions(),
                    request.getBonusRegisteredPlanContributions(),
                    request.getBonusNonCashBenefit());
            if (pay && bonus) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            if (!pay) {
                report(context, "employerPaidRegisteredPlanContributions");
            }
            if (!bonus) {
                report(context, "bonusEmployerPaidRegisteredPlanContributions");
            }
            return false;
        }

        /** Missing amounts are validation's {@code @NotNull}'s to report. */
        @SuppressWarnings("ConstantValue")
        private static boolean within(Money premiums, Money contributions, Money benefit) {
            return premiums == null
                    || contributions == null
                    || benefit == null
                    || !(premiums.isGreaterThan(contributions) || premiums.isGreaterThan(benefit));
        }

        private static void report(ConstraintValidatorContext context, String field) {
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), field);
        }
    }
}
