package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * A holding's classes are given whole or not at all: where a fixed claim share gives its class's cost or paid-up
 * capital, each gives both and the holding gives its sharesPaidUpCapital, and theirs add up to no more than the
 * holding's (the rest the residual shares'). Where the corporation's wind-up gives its share classes, the paid-up
 * capital is theirs (ClassedFixedClaims, PaidUpCapitalOfItsClasses), so only the cost is read. Reported on the
 * holding's fixedClaimShares.
 */
@Documented
@Constraint(validatedBy = ClassesOfAHolding.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ClassesOfAHolding {

    String message() default
            "must each give sharesAdjustedCostBase and sharesPaidUpCapital, with the holding's sharesPaidUpCapital, adding up"
                    + " to no more than the holding's";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ClassesOfAHolding, SharesAtDeathRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(SharesAtDeathRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getHoldings() == null) {
                return true;
            }
            var classed = new HashSet<CorporationId>();
            if (request.getCorporations() != null) {
                request.getCorporations().stream()
                        .filter(c -> c != null
                                && c.getId() != null
                                && c.findWindUp()
                                        .map(WindUpYear::getShareClasses)
                                        .filter(k -> k != null && !k.isEmpty())
                                        .isPresent())
                        .forEach(c -> classed.add(c.getId()));
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var holdings = request.getHoldings();
            for (int i = 0; i < holdings.size(); i++) {
                var holding = holdings.get(i);
                if (holding != null && !whole(holding, classed)) {
                    violations.at(context.getDefaultConstraintMessageTemplate(), "holdings", i, "fixedClaimShares");
                }
            }
            return violations.none();
        }

        private static boolean whole(Holding holding, Set<CorporationId> classed) {
            if (holding.getFixedClaimShares() == null || classed.contains(holding.getCorporationId())) {
                return true;
            }
            var shares = holding.getFixedClaimShares().stream()
                    .filter(Objects::nonNull)
                    .toList();
            boolean any = shares.stream()
                    .anyMatch(s -> s.findSharesAdjustedCostBase().isPresent()
                            || s.findSharesPaidUpCapital().isPresent());
            if (!any) {
                return true;
            }
            boolean every = shares.stream()
                    .allMatch(s -> s.findSharesAdjustedCostBase().isPresent()
                            && s.findSharesPaidUpCapital().isPresent());
            if (every && holding.findSharesPaidUpCapital().isPresent() && holding.getSharesAdjustedCostBase() != null) {
                Money cost = shares.stream()
                        .map(s -> s.findSharesAdjustedCostBase().orElseThrow())
                        .collect(Money.summing());
                Money capital = shares.stream()
                        .map(s -> s.findSharesPaidUpCapital().orElseThrow())
                        .collect(Money.summing());
                return !cost.isGreaterThan(holding.getSharesAdjustedCostBase())
                        && !capital.isGreaterThan(
                                holding.findSharesPaidUpCapital().orElseThrow());
            }
            return false;
        }
    }
}
