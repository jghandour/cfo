package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.estate.SharesAtDeathCalculator.FixedClaimShare;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Each holding's, other holding's, and fixed claim share's part is given either by its share counts ({@code shares}
 * and {@code issuedShares}, both together, {@code shares <= issuedShares}) or by its rate ({@code payoutShare} /
 * {@code share}), never both; an other holding and a fixed claim share must give one of the two.
 */
@Documented
@Constraint(validatedBy = ValidShareRatio.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidShareRatio {

    String message() default "invalid share ratio";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidShareRatio, SharesAtDeathRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(@Nullable SharesAtDeathRequest request, ConstraintValidatorContext context) {
            if (request == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            // A claim naming its class takes its share from the wind-up (ClassedFixedClaims).
            var classed = new HashSet<String>();
            if (request.getFixedClaims() != null) {
                request.getFixedClaims().stream()
                        .filter(c -> c != null
                                && c.getId() != null
                                && c.findShareClassId().isPresent())
                        .forEach(c -> classed.add(c.getId()));
            }
            var holdings = request.getHoldings();
            if (holdings != null) {
                for (int i = 0; i < holdings.size(); i++) {
                    var h = holdings.get(i);
                    if (h == null) {
                        continue;
                    }
                    new RatioChecker(violations, "holdings", i, null, -1)
                            .check(
                                    h.findPayoutShare().orElse(null),
                                    h.findShares().orElse(null),
                                    h.findIssuedShares().orElse(null),
                                    "payoutShare",
                                    false);
                    checkClaims(h.getFixedClaimShares(), classed, "holdings", i, violations);
                }
            }
            var others = request.getOtherHoldings();
            if (others != null) {
                for (int i = 0; i < others.size(); i++) {
                    var o = others.get(i);
                    if (o == null) {
                        continue;
                    }
                    new RatioChecker(violations, "otherHoldings", i, null, -1)
                            .check(
                                    o.findPayoutShare().orElse(null),
                                    o.findShares().orElse(null),
                                    o.findIssuedShares().orElse(null),
                                    "payoutShare",
                                    true);
                    checkClaims(o.getFixedClaimShares(), classed, "otherHoldings", i, violations);
                }
            }
            return violations.none();
        }

        private static void checkClaims(
                @Nullable List<FixedClaimShare> claims,
                Set<String> classed,
                String parentList,
                int parentIndex,
                Violations violations) {
            if (claims == null) {
                return;
            }
            for (int j = 0; j < claims.size(); j++) {
                var c = claims.get(j);
                if (c == null || classed.contains(c.getClaimId())) {
                    continue;
                }
                new RatioChecker(violations, parentList, parentIndex, "fixedClaimShares", j)
                        .check(
                                c.findShare().orElse(null),
                                c.findShares().orElse(null),
                                c.findIssuedShares().orElse(null),
                                "share",
                                true);
            }
        }

        @RequiredArgsConstructor
        private static final class RatioChecker {

            private final Violations violations;
            private final String list;
            private final int index;
            private final @Nullable String nestedList;
            private final int nestedIndex;

            private void check(
                    @Nullable Rate rate,
                    @Nullable BigDecimal shares,
                    @Nullable BigDecimal issuedShares,
                    String rateField,
                    boolean required) {
                boolean hasRate = rate != null;
                boolean hasShares = shares != null;
                boolean hasIssued = issuedShares != null;
                if (hasShares != hasIssued) {
                    if (hasShares) {
                        violation("must be given with issuedShares", "shares");
                    } else {
                        violation("must be given with shares", "issuedShares");
                    }
                }
                if (hasRate && (hasShares || hasIssued)) {
                    violation("cannot be given with shares and issuedShares", rateField);
                }
                if (required && !hasRate && !hasShares && !hasIssued) {
                    violations.parameter("rateField", rateField);
                    violation("must give {rateField} or shares and issuedShares", rateField);
                }
                if (shares != null && issuedShares != null && shares.compareTo(issuedShares) > 0) {
                    violation("cannot exceed issuedShares", "shares");
                }
            }

            private void violation(String message, String field) {
                if (nestedList != null) {
                    violations.at(message, list, index, nestedList, nestedIndex, field);
                } else {
                    violations.at(message, list, index, field);
                }
            }
        }
    }
}
