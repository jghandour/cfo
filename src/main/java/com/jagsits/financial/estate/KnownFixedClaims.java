package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Fraction;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.estate.SharesAtDeathCalculator.FixedClaim;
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
import java.util.HashMap;
import org.jspecify.annotations.Nullable;

/**
 * Each fixed claim's id is its own, and each holding's share of one names a claim on its own corporation; the shares
 * of a claim add up to no more than all of it. Reported on the claim's id or the holding's claimId.
 */
@Documented
@Constraint(validatedBy = KnownFixedClaims.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface KnownFixedClaims {

    String message() default "must be one of the holding's corporation's fixed claims";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<KnownFixedClaims, SharesAtDeathRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(SharesAtDeathRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getFixedClaims() == null || request.getHoldings() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var claims = new HashMap<String, FixedClaim>();
            var fixedClaims = request.getFixedClaims();
            for (int i = 0; i < fixedClaims.size(); i++) {
                var claim = fixedClaims.get(i);
                if (claim != null && claim.getId() != null && claims.putIfAbsent(claim.getId(), claim) != null) {
                    violations.parameter("id", claim.getId()).at("duplicate id {id}", "fixedClaims", i, "id");
                }
            }
            var held = new HashMap<String, Fraction>();
            var holdings = request.getHoldings();
            for (int i = 0; i < holdings.size(); i++) {
                var holding = holdings.get(i);
                if (holding == null || holding.getFixedClaimShares() == null) {
                    continue;
                }
                for (var share : holding.getFixedClaimShares()) {
                    if (share == null || share.getClaimId() == null) {
                        continue;
                    }
                    var claim = claims.get(share.getClaimId());
                    Fraction fraction = fractionOf(share);
                    if (claim == null || !claim.getCorporationId().equals(holding.getCorporationId())) {
                        violations.at(context.getDefaultConstraintMessageTemplate(), "holdings", i, "fixedClaimShares");
                    } else if (fraction != null
                            && held.merge(share.getClaimId(), fraction, Fraction::plus)
                                    .exceedsOne()) {
                        violations
                                .parameter("id", share.getClaimId())
                                .at("must add up to no more than all of claim {id}", "holdings", i, "fixedClaimShares");
                    }
                }
            }
            if (request.getOtherHoldings() != null) {
                var others = request.getOtherHoldings();
                for (int i = 0; i < others.size(); i++) {
                    var other = others.get(i);
                    if (other == null || other.getFixedClaimShares() == null) {
                        continue;
                    }
                    for (var share : other.getFixedClaimShares()) {
                        if (share == null || share.getClaimId() == null) {
                            continue;
                        }
                        var claim = claims.get(share.getClaimId());
                        Fraction fraction = fractionOf(share);
                        if (claim != null
                                && claim.getCorporationId().equals(other.getCorporationId())
                                && fraction != null
                                && held.merge(share.getClaimId(), fraction, Fraction::plus)
                                        .exceedsOne()) {
                            violations
                                    .parameter("id", share.getClaimId())
                                    .at(
                                            "must add up to no more than all of claim {id}",
                                            "otherHoldings",
                                            i,
                                            "fixedClaimShares");
                        }
                    }
                }
            }
            return violations.none();
        }

        private static @Nullable Fraction fractionOf(FixedClaimShare share) {
            if (share.findShares().isPresent() && share.findIssuedShares().isPresent()) {
                var shares = share.findShares().orElseThrow();
                var issued = share.findIssuedShares().orElseThrow();
                return shares.signum() > 0 && issued.signum() > 0 ? Fraction.of(shares, issued) : null;
            }
            return share.findShare()
                    .filter(r -> r.value().signum() > 0)
                    .map(r -> Fraction.of(r.value(), BigDecimal.ONE))
                    .orElse(null);
        }
    }
}
