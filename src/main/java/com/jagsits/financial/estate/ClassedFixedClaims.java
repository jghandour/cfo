package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.corporate.tax.WindUpYear;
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
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * A fixed claim on a corporation whose wind-up gives its share classes names its class (shareClassId), one with a
 * redemption value, and gives no redemptionValue of its own: the class's is the claim's (one fact in one place). A
 * claim on a corporation whose wind-up gives none gives its redemptionValue. Each holding's share of a claim naming its
 * class gives none of the class's figures (share, shares, issuedShares, sharesPaidUpCapital): its wind-up holders'
 * shares of the class and their part of its paid-up capital (s. 89(1) "paid-up capital", s. 84(2)) are the wind-up's.
 * Reported on the claim's field or the holding's fixedClaimShares.
 */
@Documented
@Constraint(validatedBy = ClassedFixedClaims.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ClassedFixedClaims {

    String message() default "must be the claim's class on the corporation's wind-up";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ClassedFixedClaims, SharesAtDeathRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
        public boolean isValid(SharesAtDeathRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getFixedClaims() == null || request.getCorporations() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var windUps = new HashMap<CorporationId, WindUpYear>();
            for (var c : request.getCorporations()) {
                if (c != null && c.getId() != null) {
                    c.findWindUp().ifPresent(w -> windUps.putIfAbsent(c.getId(), w));
                }
            }
            var classed = new HashSet<String>();
            var claims = request.getFixedClaims();
            for (int i = 0; i < claims.size(); i++) {
                var claim = claims.get(i);
                if (claim == null || claim.getCorporationId() == null) {
                    continue;
                }
                var windUp = windUps.get(claim.getCorporationId());
                boolean withClasses = windUp != null
                        && windUp.getShareClasses() != null
                        && !windUp.getShareClasses().isEmpty();
                var id = claim.findShareClassId();
                if (id.isEmpty()) {
                    if (withClasses) {
                        violations.at(
                                "must name the claim's class: its corporation's wind-up gives its share classes",
                                "fixedClaims",
                                i,
                                "shareClassId");
                    } else if (claim.findRedemptionValue().isEmpty()) {
                        violations.at("must not be null", "fixedClaims", i, "redemptionValue");
                    }
                    continue;
                }
                var shareClass = windUp != null && withClasses
                        ? windUp.getShareClasses().stream()
                                .filter(k -> k != null && id.get().equals(k.getId()))
                                .findFirst()
                        : Optional.<WindUpYear.ClassOfShares>empty();
                if (shareClass.isEmpty()
                        || shareClass.get().findRedemptionValue().isEmpty()) {
                    violations.at(
                            "must be one of its corporation's windUp.shareClasses with a redemption value",
                            "fixedClaims",
                            i,
                            "shareClassId");
                    continue;
                }
                if (claim.findRedemptionValue().isPresent()) {
                    violations.at(
                            "must not be given beside shareClassId: the class's redemption value is the claim's",
                            "fixedClaims",
                            i,
                            "redemptionValue");
                }
                if (claim.getId() != null) {
                    classed.add(claim.getId());
                }
            }
            if (classed.isEmpty()) {
                return violations.none();
            }
            var holdings =
                    request.getHoldings() == null ? List.<SharesAtDeathCalculator.Holding>of() : request.getHoldings();
            for (int i = 0; i < holdings.size(); i++) {
                var holding = holdings.get(i);
                if (holding != null && holding.getFixedClaimShares() != null && holding.getHolderId() != null) {
                    notGiven(classed, holding.getFixedClaimShares(), violations, "holdings", i);
                }
            }
            var others = request.getOtherHoldings() == null
                    ? List.<SharesAtDeathCalculator.OtherHolding>of()
                    : request.getOtherHoldings();
            for (int i = 0; i < others.size(); i++) {
                var other = others.get(i);
                if (other != null && other.getFixedClaimShares() != null) {
                    notGiven(classed, other.getFixedClaimShares(), violations, "otherHoldings", i);
                }
            }
            return violations.none();
        }

        /**
         * A classed claim's share gives none of its class's figures: its shares of the class and their paid-up capital
         * are the wind-up's (DefaultSharesAtDeathCalculator.classed fills them).
         */
        private static void notGiven(
                Set<String> classed, List<FixedClaimShare> shares, Violations violations, String list, int index) {
            for (var share : shares) {
                if (share != null
                        && classed.contains(share.getClaimId())
                        && (share.findShare().isPresent()
                                || share.findShares().isPresent()
                                || share.findIssuedShares().isPresent()
                                || share.findSharesPaidUpCapital().isPresent())) {
                    violations
                            .parameter("id", share.getClaimId())
                            .at(
                                    "must leave out share, shares, issuedShares and sharesPaidUpCapital for claim"
                                            + " {id}: its class's on the wind-up are the claim's",
                                    list,
                                    index,
                                    "fixedClaimShares");
                }
            }
        }

        /** The shares of class {@code id} the wind-up lists {@code holders}, by their ids' values, holding. */
        static BigDecimal held(WindUpYear windUp, ShareClassId id, List<PartyId> holders) {
            BigDecimal held = BigDecimal.ZERO;
            for (var h : holders) {
                for (var s : windUp.getShareholders()) {
                    if (s.getCorporationId().value().equals(h.value())) {
                        held = held.add(s.getHoldings().stream()
                                .filter(x -> x.getShareClassId().equals(id))
                                .map(WindUpYear.Holding::getShares)
                                .reduce(BigDecimal.ZERO, BigDecimal::add));
                    }
                }
                for (var s : windUp.getOtherShareholders()) {
                    if (s.getHolderId().value().equals(h.value())) {
                        held = held.add(s.getHoldings().stream()
                                .filter(x -> x.getShareClassId().equals(id))
                                .map(WindUpYear.SharesOfAClass::getShares)
                                .reduce(BigDecimal.ZERO, BigDecimal::add));
                    }
                }
            }
            return held;
        }
    }
}
