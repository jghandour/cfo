package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Where a corporation's wind-up gives its share classes, it lists every holding of the corporation (each holding's
 * holders, holdings[].windUpHolderIds or the holder, and each other holding's, otherHoldings[].holderId or
 * holderCorporationId) among its shareholders or other shareholders, no holder listed for two holdings: s. 84(2)
 * splits each class's payout and its excess among the class's holders by their shares, which a holding the wind-up
 * doesn't list has none of. A holding of nothing (no payout share, no part of a fixed claim) needn't be listed.
 * Reported on the holding.
 */
@Documented
@Constraint(validatedBy = WindUpsListEveryHolding.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface WindUpsListEveryHolding {

    String message() default
            "must be listed among the corporation's windUp shareholders or otherShareholders, as its wind-up gives its"
                    + " shareClasses (s. 84(2): each class's payout and excess among its holders by their shares)";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<WindUpsListEveryHolding, SharesAtDeathRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
        public boolean isValid(SharesAtDeathRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getCorporations() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var listed = new HashMap<CorporationId, Set<String>>();
            for (var corporation : request.getCorporations()) {
                if (corporation == null || corporation.getId() == null) {
                    continue;
                }
                corporation
                        .findWindUp()
                        .filter(w -> w.getShareClasses() != null
                                && !w.getShareClasses().isEmpty())
                        .ifPresent(w -> listed.put(corporation.getId(), holders(w)));
            }
            if (listed.isEmpty()) {
                return true;
            }
            var violations = new Violations(context);
            var checker =
                    new Checker(listed, new HashMap<>(), violations, context.getDefaultConstraintMessageTemplate());
            var holdings =
                    request.getHoldings() == null ? List.<SharesAtDeathCalculator.Holding>of() : request.getHoldings();
            for (int i = 0; i < holdings.size(); i++) {
                var holding = holdings.get(i);
                if (holding == null
                        || holding.getCorporationId() == null
                        || holding.getHolderId() == null
                        || (!holding.getPayoutShare().isPositive() && noClaims(holding.getFixedClaimShares()))) {
                    continue;
                }
                checker.check(holding.getCorporationId(), holding.heldInTheWindUpBy(), "holdings[" + i + "]");
            }
            var others = request.getOtherHoldings() == null
                    ? List.<SharesAtDeathCalculator.OtherHolding>of()
                    : request.getOtherHoldings();
            for (int i = 0; i < others.size(); i++) {
                var other = others.get(i);
                if (other == null
                        || other.getCorporationId() == null
                        || (other.findPayoutShare().filter(Rate::isPositive).isEmpty()
                                && other.findShares()
                                        .filter(n -> n.signum() > 0)
                                        .isEmpty()
                                && noClaims(other.getFixedClaimShares()))) {
                    continue;
                }
                checker.check(
                        other.getCorporationId(),
                        other.heldInTheWindUpBy().map(List::of).orElse(List.of()),
                        "otherHoldings[" + i + "]");
            }
            return violations.none();
        }

        @RequiredArgsConstructor
        private static final class Checker {

            private final Map<CorporationId, Set<String>> listed;
            private final Map<CorporationId, Set<String>> taken;
            private final Violations violations;
            private final String message;

            private void check(CorporationId corporation, List<PartyId> ids, String path) {
                var holders = listed.get(corporation);
                if (holders == null) {
                    return;
                }
                var used = taken.computeIfAbsent(corporation, _ -> new HashSet<>());
                boolean listedOnce = !ids.isEmpty();
                for (var id : ids) {
                    if (id == null || !holders.contains(id.value()) || !used.add(id.value())) {
                        listedOnce = false;
                    }
                }
                if (!listedOnce) {
                    violations.at(message, path);
                }
            }
        }

        /** No part of a fixed claim: a holding of nothing needn't be listed. */
        private static boolean noClaims(@Nullable List<SharesAtDeathCalculator.FixedClaimShare> shares) {
            return shares == null
                    || shares.stream()
                            .allMatch(s -> s == null
                                    || (s.findShare().filter(Rate::isPositive).isEmpty()
                                            && s.findShares()
                                                    .filter(n -> n.signum() > 0)
                                                    .isEmpty()));
        }

        private static Set<String> holders(WindUpYear windUp) {
            var holders = new HashSet<String>();
            if (windUp.getShareholders() != null) {
                windUp.getShareholders().stream()
                        .filter(h -> h != null && h.getCorporationId() != null)
                        .forEach(h -> holders.add(h.getCorporationId().value()));
            }
            if (windUp.getOtherShareholders() != null) {
                windUp.getOtherShareholders().stream()
                        .filter(h -> h != null && h.getHolderId() != null)
                        .forEach(h -> holders.add(h.getHolderId().value()));
            }
            return holders;
        }
    }
}
