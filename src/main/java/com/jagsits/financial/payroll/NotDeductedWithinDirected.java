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
 * What a pay didn't deduct of each deduction the employee directs is no more than what's directed from its cash: F2 and
 * U1 as given, F and F3 less the premiums the employer pays the plan itself. Reported on each.
 */
@Documented
@Constraint(validatedBy = NotDeductedWithinDirected.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface NotDeductedWithinDirected {

    String message() default "must be at most what's directed";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<NotDeductedWithinDirected, PayPeriodRequest> {

        @Override
        // ShortCircuitBoolean: every rule reports its violation, so none is skipped.
        @SuppressWarnings({"ConstantValue", "ShortCircuitBoolean"})
        public boolean isValid(PayPeriodRequest request, ConstraintValidatorContext context) {
            if (request == null) {
                return true;
            }
            boolean valid = within(
                            context,
                            "supportPaymentsNotDeducted",
                            request.findSupportPaymentsNotDeducted().orElse(null),
                            request.getSupportPayments(),
                            Money.ZERO)
                    & within(
                            context,
                            "unionDuesNotDeducted",
                            request.findUnionDuesNotDeducted().orElse(null),
                            request.getUnionDues(),
                            Money.ZERO)
                    & within(
                            context,
                            "registeredPlanContributionsNotDeducted",
                            request.findRegisteredPlanContributionsNotDeducted().orElse(null),
                            request.getRegisteredPlanContributions(),
                            request.getEmployerPaidRegisteredPlanContributions())
                    & within(
                            context,
                            "bonusRegisteredPlanContributionsNotDeducted",
                            request.findBonusRegisteredPlanContributionsNotDeducted()
                                    .orElse(null),
                            request.getBonusRegisteredPlanContributions(),
                            request.getBonusEmployerPaidRegisteredPlanContributions());
            if (!valid) {
                context.disableDefaultConstraintViolation();
            }
            return valid;
        }

        /** Missing amounts are validation's {@code @NotNull}'s to report. */
        @SuppressWarnings("ConstantValue")
        private static boolean within(
                ConstraintValidatorContext context,
                String field,
                @Nullable Money notDeducted,
                @Nullable Money directed,
                @Nullable Money employerPaid) {
            if (notDeducted == null
                    || directed == null
                    || employerPaid == null
                    || !notDeducted.isGreaterThan(directed.minus(employerPaid))) {
                return true;
            }
            new Violations(context).at(context.getDefaultConstraintMessageTemplate(), field);
            return false;
        }
    }
}
