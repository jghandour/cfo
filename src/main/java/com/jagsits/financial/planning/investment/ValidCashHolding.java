package com.jagsits.financial.planning.investment;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Yields;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * A {@link Investment.Type#CASH} holding is legal tender: it has no security ticker, no distribution yields (its
 * {@code annualReturnRate} is its interest rate), and no spousal rollover election share.
 */
@Documented
@Constraint(validatedBy = ValidCashHolding.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface ValidCashHolding {

    String NOT_FOR_CASH = "does not apply to a cash holding";

    String message() default NOT_FOR_CASH;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidCashHolding, Investment> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(Investment investment, ConstraintValidatorContext context) {
            if (investment == null || !investment.isCash()) {
                return true;
            }
            var violations = new Violations(context);
            if (investment.findSecurity().isPresent()) {
                violations.at(NOT_FOR_CASH, "security");
            }
            if (investment.findElectedOutOfSpousalRolloverShare().isPresent()) {
                violations.at(NOT_FOR_CASH, "electedOutOfSpousalRolloverShare");
            }
            Yields yields = investment.getYields();
            if (yields != null && !yields.equals(Yields.NONE)) {
                violations.at(NOT_FOR_CASH, "yields");
            }
            if (investment.findOwnedSince().isPresent()) {
                violations.at(NOT_FOR_CASH, "ownedSince");
            }
            if (investment.findTaxableDividendsReceivedBefore().isPresent()) {
                violations.at(NOT_FOR_CASH, "taxableDividendsReceivedBefore");
            }
            if (investment.findCapitalDividendsReceivedBefore().isPresent()) {
                violations.at(NOT_FOR_CASH, "capitalDividendsReceivedBefore");
            }
            if (investment
                    .findDesignatedToCorporationsPartnershipsOrTrustsBefore()
                    .isPresent()) {
                violations.at(NOT_FOR_CASH, "designatedToCorporationsPartnershipsOrTrustsBefore");
            }
            if (investment.findDeemedDispositionGain().isPresent()) {
                violations.at(NOT_FOR_CASH, "deemedDispositionGain");
            }
            if (investment.isMoreThanFivePercentOfAClassOwned()) {
                violations.at(NOT_FOR_CASH, "moreThanFivePercentOfAClassOwned");
            }
            if (investment.isExactlyFivePercentOfAClassOwned()) {
                violations.at(NOT_FOR_CASH, "exactlyFivePercentOfAClassOwned");
            }
            return violations.none();
        }
    }
}
