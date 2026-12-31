package com.jagsits.financial.personal.registered;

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
import org.jspecify.annotations.Nullable;

/**
 * The one-time unlock's transfer is valued by the request. Where the jurisdiction's share is of what was transferred
 * in, valued on the day of the transfer ({@link LockedInRules.OneTimeUnlockBase#TRANSFERRED_IN}), what was already
 * unlocked comes with that value: the balance after an application no longer is it. And after the fund's first year
 * the balance is January 1's, which is neither the transfer nor the funds in the fund on the application: the value the
 * jurisdiction's share is of is given with the transfer's date.
 */
@Documented
@Constraint(validatedBy = OneTimeUnlockedOfTransfer.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface OneTimeUnlockedOfTransfer {

    String message() default
            "must come with transferredIn: the balance is already less what earlier applications took of the transfer";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<OneTimeUnlockedOfTransfer, WithdrawalLimitsRequest.Lif> {

        private final LockedInRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(WithdrawalLimitsRequest.@Nullable Lif lif, ConstraintValidatorContext context) {
            if (lif == null
                    || lif.getJurisdiction() == null
                    || !rules.jurisdictions().contains(lif.getJurisdiction())) {
                return true;
            }
            var unlocking = lif.findUnlocking().orElse(null);
            if (unlocking == null) {
                return true;
            }
            var base = rules.oneTimeUnlockBase(lif.getJurisdiction());
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            boolean ofTransfer = base == LockedInRules.OneTimeUnlockBase.TRANSFERRED_IN;
            if (ofTransfer
                    && unlocking.getOneTimeUnlocked() != null
                    && unlocking.getOneTimeUnlocked().isPositive()
                    && unlocking.findTransferredIn().isEmpty()) {
                violations.at(context.getDefaultConstraintMessageTemplate(), "unlocking", "oneTimeUnlocked");
            } else if (unlocking.findTransferredInDate().isPresent() && !lif.isFirstYear()) {
                String given = "must be given with transferredInDate after the fund's first year: the balance is"
                        + " January 1's";
                if (ofTransfer && unlocking.findTransferredIn().isEmpty()) {
                    violations.at(given, "unlocking", "transferredIn");
                } else if (!ofTransfer && unlocking.findFundsInFund().isEmpty()) {
                    violations.at(given, "unlocking", "fundsInFund");
                }
            }
            return violations.none();
        }
    }
}
