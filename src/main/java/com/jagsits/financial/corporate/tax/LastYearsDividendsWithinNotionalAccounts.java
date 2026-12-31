package com.jagsits.financial.corporate.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;
import org.jspecify.annotations.Nullable;

/**
 * Last year's eligible dividends and dividend refunds came out of the notional accounts the last return ends with, so
 * none is more than its account. Reported on the dividends or refund.
 */
@Documented
@Constraint(validatedBy = LastYearsDividendsWithinNotionalAccounts.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface LastYearsDividendsWithinNotionalAccounts {

    String message() default "must not be more than notional.{account}, which it comes off";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<LastYearsDividendsWithinNotionalAccounts, Opening> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(Opening opening, ConstraintValidatorContext context) {
            if (opening == null || opening.getNotional() == null) {
                return true;
            }
            var notional = opening.getNotional();
            context.disableDefaultConstraintViolation();
            boolean grip = within(
                    opening.getEligibleDividendsOffGrip(), notional.grip(), "eligibleDividendsPaid", "grip", context);
            boolean eligible = within(
                    opening.getDividendRefundFromEligibleRdtoh(),
                    notional.eligibleRdtoh(),
                    "dividendRefundFromEligibleRdtoh",
                    "eligibleRdtoh",
                    context);
            boolean nonEligible = within(
                    opening.getDividendRefundFromNonEligibleRdtoh(),
                    notional.nonEligibleRdtoh(),
                    "dividendRefundFromNonEligibleRdtoh",
                    "nonEligibleRdtoh",
                    context);
            return grip && eligible && nonEligible;
        }

        private static boolean within(
                @Nullable Money amount,
                @Nullable Money account,
                String field,
                String accountName,
                ConstraintValidatorContext context) {
            // None paid fits any account, one below zero too.
            if (amount == null || account == null || !amount.isPositive() || !amount.isGreaterThan(account)) {
                return true;
            }
            context.unwrap(HibernateConstraintValidatorContext.class)
                    .addMessageParameter("account", accountName)
                    .buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                    .addPropertyNode(field)
                    .addConstraintViolation();
            return false;
        }
    }
}
