package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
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
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Post-mortem pipeline constraints on {@link SharesAtDeathRequest}: {@code way: PIPELINE} and {@code
 * distributions.pipeline} require {@code pipeline}; every holding of the same deceased gives {@code pipeline} alike;
 * each pipeline corporation is held 100% of every class by one deceased alone; {@code purchaserCorporationId} names a
 * new distinct corporation not in the request; closing ends after the death; and {@code propertyDistributed} does not
 * conflict with {@code windUpElections} for {@code purchaserCorporationId}; no dividend the estate received on the
 * shares before the wind-ups, since it sells them immediately after the death.
 */
@Documented
@Constraint(validatedBy = ValidPipeline.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidPipeline {

    String message() default "must be a valid post-mortem pipeline";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    final class Validator implements ConstraintValidator<ValidPipeline, SharesAtDeathRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(SharesAtDeathRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.getHoldings() == null
                    || !request.givesItsCorporations()
                    || !request.givesItsElections()) {
                return true;
            }
            var errors = refused(request);
            if (errors.isEmpty()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            errors.forEach(violations::at);
            return false;
        }

        @SuppressWarnings("ConstantValue")
        private static List<ValidationError> refused(SharesAtDeathRequest request) {
            var errors = new ArrayList<ValidationError>();
            var holdings = request.getHoldings();
            var corpsById = new HashMap<CorporationId, CorporateTaxYear>();
            if (request.getCorporations() != null) {
                request.getCorporations().stream()
                        .filter(c -> c != null && c.getId() != null)
                        .forEach(c -> corpsById.putIfAbsent(c.getId(), c));
            }
            var allRequestCorpIds = new HashSet<CorporationId>(corpsById.keySet());
            request.atDeathsGiven().values().forEach(at -> {
                if (at.getCorporations() != null) {
                    at.getCorporations().stream()
                            .filter(c -> c != null && c.getId() != null)
                            .forEach(c -> allRequestCorpIds.add(c.getId()));
                }
            });
            var holdingsPerCorp = new HashMap<CorporationId, Integer>();
            var personsWithPipeline = new HashSet<PersonId>();
            // Shares passing to the spouse aren't wound up, a pipeline on them refused apart (SharesToTheSpouse).
            holdings.stream()
                    .filter(Objects::nonNull)
                    .filter(request::passesToTheEstate)
                    .forEach(h -> {
                        if (h.getCorporationId() != null) {
                            holdingsPerCorp.merge(h.getCorporationId(), 1, Integer::sum);
                        }
                        if (h.findPipeline().isPresent() && h.getHolderId() != null) {
                            personsWithPipeline.add(h.getHolderId());
                        }
                    });
            var otherHoldingCorps = new HashSet<CorporationId>();
            if (request.getOtherHoldings() != null) {
                request.getOtherHoldings().stream()
                        .filter(o -> o != null && o.getCorporationId() != null)
                        .forEach(o -> otherHoldingCorps.add(o.getCorporationId()));
            }
            var claimsByCorp = new HashMap<CorporationId, List<SharesAtDeathCalculator.FixedClaim>>();
            if (request.getFixedClaims() != null) {
                request.getFixedClaims().stream()
                        .filter(c -> c != null && c.getCorporationId() != null && c.getId() != null)
                        .forEach(c -> claimsByCorp
                                .computeIfAbsent(c.getCorporationId(), _ -> new ArrayList<>())
                                .add(c));
            }
            var deathByPerson = new HashMap<PersonId, LocalDate>();
            if (request.getFinalReturns() != null && request.getFinalReturns().getPeople() != null) {
                request.getFinalReturns().getPeople().stream()
                        .filter(p -> p != null && p.getId() != null)
                        .forEach(p -> p.findDateOfDeath().ifPresent(d -> deathByPerson.putIfAbsent(p.getId(), d)));
            }
            var purchaserIds = new HashSet<CorporationId>();
            for (int i = 0; i < holdings.size(); i++) {
                var holding = holdings.get(i);
                if (holding == null || !request.passesToTheEstate(holding)) {
                    continue;
                }
                var pipeline = holding.findPipeline().orElse(null);
                if (holding.findWay()
                                .filter(w -> w == SharesAtDeath.Way.PIPELINE)
                                .isPresent()
                        && pipeline == null) {
                    errors.add(ValidationError.of("holdings[" + i + "].way", "must not be PIPELINE without pipeline"));
                }
                if (holding.findDistributions()
                                .flatMap(SharesAtDeathCalculator.Distributions::findPipeline)
                                .isPresent()
                        && pipeline == null) {
                    errors.add(ValidationError.of(
                            "holdings[" + i + "].distributions.pipeline", "must not be given without pipeline"));
                }
                if (pipeline == null) {
                    if (holding.getHolderId() != null && personsWithPipeline.contains(holding.getHolderId())) {
                        errors.add(ValidationError.of(
                                "holdings[" + i + "].pipeline",
                                "must be given where another holding of the same deceased gives pipeline"));
                    }
                    continue;
                }
                // The estate sells the shares to NewCo immediately after the death: it received nothing on them.
                if (positive(holding.getCapitalDividendsReceivedByTheEstate())) {
                    errors.add(ValidationError.of(
                            "holdings[" + i + "].capitalDividendsReceivedByTheEstate",
                            "must be 0 with pipeline: the estate sells the shares immediately after the death"));
                }
                if (positive(holding.getTaxableDividendsReceivedByTheEstate())) {
                    errors.add(ValidationError.of(
                            "holdings[" + i + "].taxableDividendsReceivedByTheEstate",
                            "must be 0 with pipeline: the estate sells the shares immediately after the death"));
                }
                var purchaserId = pipeline.getPurchaserCorporationId();
                if (purchaserId != null) {
                    if (allRequestCorpIds.contains(purchaserId)) {
                        errors.add(ValidationError.of(
                                "holdings[" + i + "].pipeline.purchaserCorporationId",
                                "must not be one of the request's corporations"));
                    } else if (!purchaserIds.add(purchaserId)) {
                        errors.add(ValidationError.of(
                                "holdings[" + i + "].pipeline.purchaserCorporationId",
                                "must name a corporation no other pipeline holding names"));
                    }
                }
                var corpId = holding.getCorporationId();
                if (corpId != null) {
                    var corp = corpsById.get(corpId);
                    if (!soleHolder(holding, corp, holdingsPerCorp, otherHoldingCorps, claimsByCorp)) {
                        errors.add(ValidationError.of(
                                "holdings[" + i + "].pipeline",
                                "must be on a corporation every share of every class of which the deceased holds"
                                        + " alone"));
                    }
                    var death = holding.getHolderId() == null ? null : deathByPerson.get(holding.getHolderId());
                    var windUpYear =
                            request.findWindUpYear().or(request::findYear).orElse(null);
                    if (corp != null && death != null && windUpYear != null && validTaxYear(corp, windUpYear)) {
                        LocalDate closingDay = PipelineRules.closingDayOf(corp, windUpYear);
                        if (!closingDay.isAfter(death)) {
                            errors.add(ValidationError.of(
                                    "holdings[" + i + "].pipeline",
                                    "must close after the deceased's death: the corporation's wind-up year ends "
                                            + closingDay + ", on or before the death " + death));
                        }
                    }
                    if (purchaserId != null) {
                        routeConflicts(request, pipeline, i, purchaserId, corpId, errors);
                    }
                }
            }
            return errors;
        }

        @SuppressWarnings("ConstantValue")
        private static boolean positive(@Nullable Money amount) {
            return amount != null && amount.isPositive();
        }

        @SuppressWarnings("ConstantValue")
        private static boolean validTaxYear(CorporateTaxYear corp, Year windUpYear) {
            return corp.findTaxYearEnd()
                    .map(e -> e.getYear() == windUpYear.getValue())
                    .orElse(true);
        }

        /**
         * Whether the deceased holds every share of every class of the holding's corporation alone: no other holding of
         * it passing to the estate, no other holder, every fixed claim theirs whole (a redemption's corporation is never
         * one, ValidRedemptions).
         */
        @SuppressWarnings("ConstantValue")
        static boolean holdsEveryShare(SharesAtDeathRequest request, Holding holding) {
            var corpId = holding.getCorporationId();
            var corp = request.getCorporations() == null
                    ? null
                    : request.getCorporations().stream()
                            .filter(c -> c != null && corpId.equals(c.getId()))
                            .findFirst()
                            .orElse(null);
            int holdings = (int) request.getHoldings().stream()
                    .filter(h -> h != null && corpId.equals(h.getCorporationId()) && request.passesToTheEstate(h))
                    .count();
            var others = new HashSet<CorporationId>();
            request.getOtherHoldings().stream()
                    .filter(o -> o != null && o.getCorporationId() != null)
                    .forEach(o -> others.add(o.getCorporationId()));
            var claims = request.getFixedClaims().stream()
                    .filter(c -> c != null && corpId.equals(c.getCorporationId()) && c.getId() != null)
                    .toList();
            return soleHolder(holding, corp, Map.of(corpId, holdings), others, Map.of(corpId, claims));
        }

        @SuppressWarnings("ConstantValue")
        private static boolean soleHolder(
                Holding holding,
                @Nullable CorporateTaxYear corp,
                Map<CorporationId, Integer> holdingsPerCorp,
                Set<CorporationId> otherHoldingCorps,
                Map<CorporationId, List<SharesAtDeathCalculator.FixedClaim>> claimsByCorp) {
            var corpId = holding.getCorporationId();
            if (holdingsPerCorp.getOrDefault(corpId, 0) > 1 || otherHoldingCorps.contains(corpId)) {
                return false;
            }
            if ((holding.findShares().isPresent()
                            && holding.findIssuedShares().isPresent()
                            && holding.findShares().get().signum() >= 0
                            && holding.findIssuedShares().get().signum() > 0)
                    || (holding.findShares().isEmpty()
                            && holding.findIssuedShares().isEmpty())) {
                if (holding.getPayoutRatio().compareTo(Ratio.ONE) != 0) {
                    return false;
                }
            }
            var claims = claimsByCorp.getOrDefault(corpId, List.of());
            var windUp = corp != null && corp.findWindUp().isPresent() ? corp.getWindUp() : null;
            for (var claim : claims) {
                if (!claimWhollyHeld(holding, claim, windUp)) {
                    return false;
                }
            }
            if (windUp != null) {
                var allowed = new HashSet<String>();
                for (var id : holding.heldInTheWindUpBy()) {
                    if (id != null) {
                        allowed.add(id.value());
                    }
                }
                if (windUp.getOtherShareholders() != null) {
                    for (var s : windUp.getOtherShareholders()) {
                        if (s != null
                                && s.getHolderId() != null
                                && !allowed.contains(s.getHolderId().value())) {
                            return false;
                        }
                    }
                }
                if (windUp.getShareholders() != null) {
                    for (var s : windUp.getShareholders()) {
                        if (s != null
                                && s.getCorporationId() != null
                                && !allowed.contains(s.getCorporationId().value())) {
                            return false;
                        }
                    }
                }
                if (windUp.getShareClasses() != null
                        && !windUp.getShareClasses().isEmpty()) {
                    boolean hasListedHolders = (windUp.getShareholders() != null
                                    && !windUp.getShareholders().isEmpty())
                            || (windUp.getOtherShareholders() != null
                                    && !windUp.getOtherShareholders().isEmpty());
                    if (hasListedHolders) {
                        for (var k : windUp.getShareClasses()) {
                            if (k == null || k.getId() == null) {
                                continue;
                            }
                            BigDecimal held =
                                    ClassedFixedClaims.Validator.held(windUp, k.getId(), holding.heldInTheWindUpBy());
                            if (held.compareTo(windUp.issuedShares(k)) != 0) {
                                return false;
                            }
                        }
                    }
                }
            }
            return true;
        }

        @SuppressWarnings("ConstantValue")
        private static boolean claimWhollyHeld(
                Holding holding, SharesAtDeathCalculator.FixedClaim claim, @Nullable WindUpYear windUp) {
            if (holding.getFixedClaimShares() == null) {
                return false;
            }
            if (claim.findShareClassId().isPresent()) {
                ShareClassId classId = claim.findShareClassId().get();
                boolean listedInClaim = holding.getFixedClaimShares().stream()
                        .anyMatch(s -> s != null && claim.getId().equals(s.getClaimId()));
                if (!listedInClaim || windUp == null || windUp.getShareClasses() == null) {
                    return false;
                }
                var k = windUp.getShareClasses().stream()
                        .filter(c -> c != null && classId.equals(c.getId()))
                        .findFirst()
                        .orElse(null);
                if (k == null) {
                    return false;
                }
                return ClassedFixedClaims.Validator.held(windUp, classId, holding.heldInTheWindUpBy())
                                .compareTo(windUp.issuedShares(k))
                        == 0;
            }
            Ratio held = Ratio.ZERO;
            for (var share : holding.getFixedClaimShares()) {
                if (share == null || !claim.getId().equals(share.getClaimId())) {
                    continue;
                }
                if (share.findShares().isPresent() && share.findIssuedShares().isPresent()) {
                    if (share.findIssuedShares().get().signum() <= 0) {
                        return false;
                    }
                    held = held.plus(share.getShareRatio());
                } else if (share.findShare().isPresent()) {
                    held = held.plus(share.getShareRatio());
                } else {
                    return false;
                }
            }
            return held.compareTo(Ratio.ONE) == 0;
        }

        @SuppressWarnings("ConstantValue")
        private static void routeConflicts(
                SharesAtDeathRequest request,
                Holding.Pipeline pipeline,
                int holdingIndex,
                CorporationId purchaserId,
                CorporationId opCoId,
                List<ValidationError> errors) {
            if (request.getWindUpElections() == null) {
                return;
            }
            var entries = request.getWindUpElections();
            for (int f = 0; f < entries.size(); f++) {
                var entry = entries.get(f);
                if (entry == null || !purchaserId.equals(entry.getCorporationId()) || entry.getCorporations() == null) {
                    continue;
                }
                boolean inKind = PipelineRules.bumpElected(entry, purchaserId, opCoId);
                boolean notInKind = PipelineRules.opCoPayoutElected(entry, opCoId);
                if (inKind && notInKind) {
                    errors.add(ValidationError.of(
                            "windUpElections[" + f + "]",
                            "must not have both the purchaser's bumpDesignated (in kind) and the corporation's own"
                                    + " payout elections: no pipeline route takes both"));
                    continue;
                }
                var given = pipeline.findPropertyDistributed();
                if (inKind && given.filter(route -> !route).isPresent()) {
                    errors.add(ValidationError.of(
                            "holdings[" + holdingIndex + "].pipeline.propertyDistributed",
                            "must not be false with bumpDesignated given in windUpElections[" + f
                                    + "]: only distributing to the purchaser in kind takes it"));
                } else if (notInKind && given.filter(route -> route).isPresent()) {
                    errors.add(ValidationError.of(
                            "holdings[" + holdingIndex + "].pipeline.propertyDistributed",
                            "must not be true with payout elections given on the corporation in windUpElections[" + f
                                    + "]: only paying out before the winding-up takes them"));
                }
            }
        }
    }
}
