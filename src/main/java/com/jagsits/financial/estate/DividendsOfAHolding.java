package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.estate.SharesAtDeathCalculator.FixedClaimShare;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * The dividends a holding's fixed claim shares give as received on their classes, and on the old shares they were
 * exchanged for, are part of the holding's (s. 112(3)(a), share by share; s. 112(7)): each kind adds up to no more than
 * the holding's, the rest the residual shares'; and a fixed claim share giving the old shares' dividends gives their
 * cost, which caps what they take off ((7)(b)). Those the estate received on them before the wind-ups (s. 112(3.2)(a))
 * the same: each kind no more than the holding's. Reported on the holding's fixedClaimShares.
 */
@Documented
@Constraint(validatedBy = DividendsOfAHolding.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface DividendsOfAHolding {

    String message() default
            "must give capitalDividendsReceived and taxableDividendsReceived, with those on the old shares, and"
                    + " capitalDividendsReceivedByTheEstate and taxableDividendsReceivedByTheEstate adding up to no"
                    + " more than the holding's, and oldShareAdjustedCostBase with the old shares' dividends";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<DividendsOfAHolding, SharesAtDeathRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(SharesAtDeathRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getHoldings() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var holdings = request.getHoldings();
            for (int i = 0; i < holdings.size(); i++) {
                var holding = holdings.get(i);
                if (holding != null && !within(holding)) {
                    violations.at(context.getDefaultConstraintMessageTemplate(), "holdings", i, "fixedClaimShares");
                }
            }
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        private static boolean within(Holding holding) {
            if (holding.getFixedClaimShares() == null) {
                return true;
            }
            return within(
                            holding.getFixedClaimShares(),
                            holding.getCapitalDividendsReceived(),
                            FixedClaimShare::getCapitalDividendsReceived,
                            FixedClaimShare::getOldShareCapitalDividendsReceived)
                    && within(
                            holding.getFixedClaimShares(),
                            holding.getTaxableDividendsReceived(),
                            FixedClaimShare::getTaxableDividendsReceived,
                            FixedClaimShare::getOldShareTaxableDividendsReceived)
                    && within(
                            holding.getFixedClaimShares(),
                            holding.getCapitalDividendsReceivedByTheEstate(),
                            FixedClaimShare::getCapitalDividendsReceivedByTheEstate,
                            _ -> Money.ZERO)
                    && within(
                            holding.getFixedClaimShares(),
                            holding.getTaxableDividendsReceivedByTheEstate(),
                            FixedClaimShare::getTaxableDividendsReceivedByTheEstate,
                            _ -> Money.ZERO)
                    && holding.getFixedClaimShares().stream()
                            .filter(Objects::nonNull)
                            .allMatch(DividendsOfAHolding.Validator::oldSharesCostGiven);
        }

        @SuppressWarnings("ConstantValue")
        private static boolean oldSharesCostGiven(FixedClaimShare share) {
            boolean oldDividends = (share.getOldShareCapitalDividendsReceived() != null
                            && share.getOldShareCapitalDividendsReceived().isPositive())
                    || (share.getOldShareTaxableDividendsReceived() != null
                            && share.getOldShareTaxableDividendsReceived().isPositive());
            return !oldDividends || share.findOldShareAdjustedCostBase().isPresent();
        }

        @SuppressWarnings("ConstantValue")
        private static boolean within(
                List<FixedClaimShare> shares,
                Money holding,
                Function<FixedClaimShare, Money> kind,
                Function<FixedClaimShare, Money> onTheOldShares) {
            if (holding == null) {
                return true;
            }
            Money classes = shares.stream()
                    .filter(Objects::nonNull)
                    .flatMap(s -> Stream.of(kind.apply(s), onTheOldShares.apply(s)))
                    .filter(Objects::nonNull)
                    .collect(Money.summing());
            return !classes.isGreaterThan(holding);
        }
    }
}
