package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.Fraction;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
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
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Each other holding's corporation, and the corporation holding it, is one of the request's (not itself), and its
 * fixed claim shares name its corporation's claims; no corporation holds itself through others; each corporation's
 * holdings take no more than all its payout; each subsidiary a wind-up names is held by its parent as an other holding;
 * and no corporation receives a dividend from another of the request's, which pays its parent through
 * windUp.subsidiaries (a portfolio dividend, from a payer outside the request, is its own). Reported on the other
 * holding's field, the corporation's subsidiary, or its dividend received.
 */
@Documented
@Constraint(validatedBy = KnownOtherHoldings.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface KnownOtherHoldings {

    String message() default "must be one of the corporations";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<KnownOtherHoldings, SharesAtDeathRequest> {

        /** All of a payout, within the millionth a share written as JSON is rounded to (Rate's @JsonValue). */
        private static final Rate ALL = Rate.of("1.000001");

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(SharesAtDeathRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getOtherHoldings() == null || request.getCorporations() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var corporations = new HashSet<CorporationId>();
            request.getCorporations().stream()
                    .filter(Objects::nonNull)
                    .map(CorporateTaxYear::getId)
                    .forEach(corporations::add);
            // A corporation whose shares pass to the spouse isn't wound up: its other holders are the spouse's own.
            var held = new HashSet<>(corporations);
            if (request.getHoldings() != null) {
                request.getHoldings().stream()
                        .filter(h -> h != null && h.getCorporationId() != null && !request.passesToTheEstate(h))
                        .forEach(h -> held.add(h.getCorporationId()));
            }
            var claims = new HashMap<String, CorporationId>();
            if (request.getFixedClaims() != null) {
                request.getFixedClaims().stream()
                        .filter(c -> c != null && c.getId() != null)
                        .forEach(c -> claims.putIfAbsent(c.getId(), c.getCorporationId()));
            }
            var others = request.getOtherHoldings();
            for (int i = 0; i < others.size(); i++) {
                var other = others.get(i);
                if (other == null || other.getCorporationId() == null) {
                    continue;
                }
                if (!held.contains(other.getCorporationId())) {
                    violations.at(context.getDefaultConstraintMessageTemplate(), "otherHoldings", i, "corporationId");
                }
                var holder = other.findHolderCorporationId();
                if (holder.isPresent()
                        && (!corporations.contains(holder.get()) || holder.get().equals(other.getCorporationId()))) {
                    violations.at("must be another of the corporations", "otherHoldings", i, "holderCorporationId");
                }
                if (other.getFixedClaimShares() != null
                        && other.getFixedClaimShares().stream()
                                .filter(s -> s != null && s.getClaimId() != null)
                                .anyMatch(s -> !other.getCorporationId().equals(claims.get(s.getClaimId())))) {
                    violations.at(
                            "must be one of the holding's corporation's fixed claims",
                            "otherHoldings",
                            i,
                            "fixedClaimShares");
                }
            }
            heldOnce(request, violations);
            noCycle(request, violations);
            subsidiariesHeld(request, violations);
            paidThroughTheWindUps(request, violations, corporations);
            return violations.none();
        }

        /** Each dividend received is from a payer outside the request. */
        private static void paidThroughTheWindUps(
                SharesAtDeathRequest request, Violations violations, Set<CorporationId> ids) {
            var corporations = request.getCorporations();
            for (int i = 0; i < corporations.size(); i++) {
                var corporation = corporations.get(i);
                if (corporation == null || corporation.getDividendsReceived() == null) {
                    continue;
                }
                var received = corporation.getDividendsReceived();
                for (int j = 0; j < received.size(); j++) {
                    var dividend = received.get(j);
                    if (dividend != null && ids.contains(dividend.getFromCorporationId())) {
                        violations.at(
                                "must be from a payer outside the request: a corporation in it pays its parent"
                                        + " through windUp.subsidiaries",
                                "corporations",
                                i,
                                "dividendsReceived",
                                j,
                                "fromCorporationId");
                    }
                }
            }
        }

        /**
         * The holdings and other holdings of each corporation take at most all of its payout after its fixed claims:
         * exact rational arithmetic where every holder gives {@code shares}/{@code issuedShares}, or within {@link #ALL}
         * where any holder gives a six-decimal {@code payoutShare}.
         */
        private static void heldOnce(SharesAtDeathRequest request, Violations violations) {
            var sums = new HashMap<CorporationId, Fraction>();
            var hasRate = new HashMap<CorporationId, Boolean>();
            var holdings = request.getHoldings();
            if (holdings != null) {
                for (int i = 0; i < holdings.size(); i++) {
                    var h = holdings.get(i);
                    if (h == null || h.getCorporationId() == null || !request.passesToTheEstate(h)) {
                        continue;
                    }
                    Fraction part = fractionOf(h);
                    if (part == null) {
                        continue;
                    }
                    if (h.findPayoutShare().isPresent()) {
                        hasRate.put(h.getCorporationId(), true);
                    }
                    var total = sums.merge(h.getCorporationId(), part, Fraction::plus);
                    if (exceedsOne(total, hasRate.getOrDefault(h.getCorporationId(), false))) {
                        violations.at(
                                "must leave the corporation's holdings no more than all its payout",
                                "holdings",
                                i,
                                h.findShares().isPresent() ? "shares" : "payoutShare");
                    }
                }
            }
            var others = request.getOtherHoldings();
            for (int i = 0; i < others.size(); i++) {
                var other = others.get(i);
                if (other == null || other.getCorporationId() == null) {
                    continue;
                }
                Fraction part = fractionOf(other);
                if (part == null) {
                    continue;
                }
                if (other.findPayoutShare().isPresent()) {
                    hasRate.put(other.getCorporationId(), true);
                }
                var total = sums.merge(other.getCorporationId(), part, Fraction::plus);
                if (exceedsOne(total, hasRate.getOrDefault(other.getCorporationId(), false))) {
                    violations.at(
                            "must leave the corporation's holdings no more than all its payout",
                            "otherHoldings",
                            i,
                            other.findShares().isPresent() ? "shares" : "payoutShare");
                }
            }
        }

        private static boolean exceedsOne(Fraction total, boolean allowSixDecimalSlack) {
            BigDecimal limit = allowSixDecimalSlack ? ALL.value() : BigDecimal.ONE;
            return total.numerator().compareTo(total.denominator().multiply(limit)) > 0;
        }

        private static @Nullable Fraction fractionOf(SharesAtDeathCalculator.Holding h) {
            if (h.findShares().isPresent() && h.findIssuedShares().isPresent()) {
                var shares = h.findShares().orElseThrow();
                var issued = h.findIssuedShares().orElseThrow();
                return shares.signum() >= 0 && issued.signum() > 0 ? Fraction.of(shares, issued) : null;
            }
            if (h.findShares().isPresent() || h.findIssuedShares().isPresent()) {
                return null;
            }
            BigDecimal rate = h.getPayoutShare().value();
            return rate.signum() >= 0 ? Fraction.of(rate, BigDecimal.ONE) : null;
        }

        private static @Nullable Fraction fractionOf(SharesAtDeathCalculator.OtherHolding o) {
            if (o.findShares().isPresent() && o.findIssuedShares().isPresent()) {
                var shares = o.findShares().orElseThrow();
                var issued = o.findIssuedShares().orElseThrow();
                return shares.signum() >= 0 && issued.signum() > 0 ? Fraction.of(shares, issued) : null;
            }
            return o.findPayoutShare()
                    .filter(r -> r.value().signum() >= 0)
                    .map(r -> Fraction.of(r.value(), BigDecimal.ONE))
                    .orElse(null);
        }

        /** No corporation holds itself, through other corporations. */
        private static void noCycle(SharesAtDeathRequest request, Violations violations) {
            var holders = new HashMap<CorporationId, Set<CorporationId>>();
            for (var other : request.getOtherHoldings()) {
                if (other != null && other.getCorporationId() != null) {
                    other.findHolderCorporationId()
                            .ifPresent(holder -> holders.computeIfAbsent(other.getCorporationId(), _ -> new HashSet<>())
                                    .add(holder));
                }
            }
            var others = request.getOtherHoldings();
            for (int i = 0; i < others.size(); i++) {
                var other = others.get(i);
                if (other == null || other.getCorporationId() == null) {
                    continue;
                }
                var holder = other.findHolderCorporationId();
                if (holder.isPresent()
                        && !holder.get().equals(other.getCorporationId())
                        && holdsThrough(
                                /* corporation= */ holder.get(),
                                /* holder= */ other.getCorporationId(),
                                holders,
                                new HashSet<>())) {
                    violations.at(
                            "must not be held, through others, by the corporation it holds",
                            "otherHoldings",
                            i,
                            "holderCorporationId");
                }
            }
        }

        /** Whether {@code corporation} is held, directly or through others, by {@code holder}. */
        private static boolean holdsThrough(
                CorporationId corporation,
                CorporationId holder,
                Map<CorporationId, Set<CorporationId>> holders,
                Set<CorporationId> seen) {
            if (!seen.add(corporation)) {
                return false;
            }
            for (var next : holders.getOrDefault(corporation, Set.of())) {
                if (next.equals(holder) || holdsThrough(next, holder, holders, seen)) {
                    return true;
                }
            }
            return false;
        }

        /** Each subsidiary a corporation's wind-up names is an other holding of its, which says what it's paid. */
        private static void subsidiariesHeld(SharesAtDeathRequest request, Violations violations) {
            var held = new HashSet<List<CorporationId>>();
            for (var other : request.getOtherHoldings()) {
                if (other != null && other.getCorporationId() != null) {
                    other.findHolderCorporationId()
                            .ifPresent(holder -> held.add(List.of(other.getCorporationId(), holder)));
                }
            }
            var corporations = request.getCorporations();
            for (int i = 0; i < corporations.size(); i++) {
                var corporation = corporations.get(i);
                if (corporation == null
                        || corporation.getId() == null
                        || corporation.findWindUp().isEmpty()) {
                    continue;
                }
                var subsidiaries = corporation.findWindUp().get().getSubsidiaries();
                if (subsidiaries == null) {
                    continue;
                }
                for (int j = 0; j < subsidiaries.size(); j++) {
                    var subsidiary = subsidiaries.get(j);
                    if (subsidiary == null || subsidiary.getCorporationId() == null) {
                        continue;
                    }
                    if (!held.contains(List.of(subsidiary.getCorporationId(), corporation.getId()))) {
                        violations.at(
                                "must be one of otherHoldings, held by this corporation",
                                "corporations",
                                i,
                                "windUp",
                                "subsidiaries",
                                j,
                                "corporationId");
                    }
                }
            }
        }
    }
}
