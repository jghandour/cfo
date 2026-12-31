package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.estate.SharesAtDeath.Way;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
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
 * A holding's redemption (s. 84(3)) is one the calculator works (docs/model/README.md, Scope): the estate's shares of a
 * corporation others hold too, on the day after the corporation's year in corporations ends, neither holding nor held by
 * another of the request's corporations, no other holding of it wound up or redeemed; its deceased taking neither the
 * 50% solution nor the pipeline (one way a deceased); its dividend elected whole or not, an elected one's taxable
 * excess non-eligible (s. 184(3)). Each refusal on its field, gathered.
 */
@Documented
@Constraint(validatedBy = ValidRedemptions.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidRedemptions {

    String message() default "must be a redemption the calculator works";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    final class Validator implements ConstraintValidator<ValidRedemptions, SharesAtDeathRequest> {

        static final String PIPELINE = "must be left out: the pipeline buys every share; a redeemed corporation runs on"
                + " with other holders";

        static final String FIFTY_PERCENT_SOLUTION = "must not be FIFTY_PERCENT_SOLUTION beside a redemption: a"
                + " redemption's dividend is elected whole or not, the 50% solution's limited capital dividend isn't"
                + " modelled on a redemption";

        static final String LINE_100 = "must be left out beside a redemption: a redemption's dividend is elected whole"
                + " or not (redemption.subsection83_2Elected); a capital part less than the CDA allows isn't modelled";

        static final String WHOLE =
                "must be left out: a corporation all the estate's is wound up (s. 84(2)), not" + " redeemed";

        static final String TWO_DECEASED = "must be left out: one deceased's shares redeemed a request, their classes"
                + " sharing the CDA and the s. 84(3) dividends of a moment otherwise";

        static final String WOUND_UP_TOO =
                "must be left out: send it on a request of its own, a corporation is wound up"
                        + " or redeems the estate's shares, not both";

        static final String HOLDING_CORPORATION = "must be left out: a holding corporation's redemption pays from its"
                + " subsidiaries' dividends first, which isn't modelled";

        static final String HELD_BY_A_CORPORATION = "must be left out: a corporation held by another of the request's"
                + " corporations redeeming the estate's shares leaves that one's wind-up holding them, which isn't"
                + " modelled";

        static final String TO_THE_SPOUSE =
                "must be left out: shares passing to the spouse or a spouse trust aren't the" + " estate's to redeem";

        static final String DISTRIBUTIONS =
                "must be left out: a redemption pays the price the calculator works, no" + " wind-up's distributions";

        static final String DATE = "must be the day after the corporation's year in corporations ends: its value and"
                + " pools on the day are that year's closing";

        static final String ELIGIBLE_ELECTED =
                "must be left out: an elected dividend's taxable excess is non-eligible," + " s. 184(3)";

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(SharesAtDeathRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.getHoldings() == null
                    || !request.givesItsCorporations()
                    || request.getHoldings().stream()
                            .anyMatch(h -> h == null || h.getHolderId() == null || h.getCorporationId() == null)) {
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
        static List<ValidationError> refused(SharesAtDeathRequest request) {
            var errors = new ArrayList<ValidationError>();
            var holdings = request.getHoldings();
            var years = new HashMap<CorporationId, CorporateTaxYear>();
            request.getCorporations().forEach(c -> years.putIfAbsent(c.getId(), c));
            var redeemingDeceased = new HashSet<PersonId>();
            var redeemedBy = new HashMap<CorporationId, Integer>();
            for (var holding : holdings) {
                if (holding.isRedeemed()) {
                    redeemingDeceased.add(holding.getHolderId());
                    redeemedBy.merge(holding.getCorporationId(), 1, Integer::sum);
                }
            }
            if (redeemingDeceased.isEmpty()) {
                return errors;
            }
            var holdingCorporations = holdingCorporations(request);
            var heldByCorporations = heldByCorporations(request);
            for (int i = 0; i < holdings.size(); i++) {
                var holding = holdings.get(i);
                String at = "holdings[" + i + "]";
                if (redeemingDeceased.contains(holding.getHolderId())) {
                    if (holding.findWay()
                            .filter(w -> w == Way.FIFTY_PERCENT_SOLUTION)
                            .isPresent()) {
                        errors.add(ValidationError.of(at + ".way", FIFTY_PERCENT_SOLUTION));
                    }
                    if (holding.findFiftyPercentSolutionCapitalDividend().isPresent()) {
                        errors.add(ValidationError.of(at + ".fiftyPercentSolutionCapitalDividend", LINE_100));
                    }
                }
                var redemption = holding.findRedemption().orElse(null);
                if (redemption == null) {
                    continue;
                }
                var corporation = holding.getCorporationId();
                String message =
                        redemptionRefused(request, holding, redeemedBy, holdingCorporations, heldByCorporations, years);
                if (message != null) {
                    errors.add(ValidationError.of(at + ".redemption", message));
                }
                if (holding.findDistributions().isPresent()) {
                    errors.add(ValidationError.of(at + ".distributions", DISTRIBUTIONS));
                }
                var year = years.get(corporation);
                var windUpYear = request.findWindUpYear().or(request::findYear).orElse(null);
                if (redemption.getDate() != null
                        && year != null
                        && windUpYear != null
                        && inTheYear(year, windUpYear)
                        && !redemption
                                .getDate()
                                .equals(PipelineRules.closingDayOf(year, windUpYear)
                                        .plusDays(1))
                        && !onItsOneDay(year, redemption.getDate())) {
                    errors.add(ValidationError.of(at + ".redemption.date", DATE));
                }
                if (redemption.isElected()
                        && redemption.findEligibleDividendDesignated().isPresent()) {
                    errors.add(ValidationError.of(at + ".redemption.eligibleDividendDesignated", ELIGIBLE_ELECTED));
                }
            }
            return errors;
        }

        /** What's wrong with the holding's redemption itself, the first reason. */
        @SuppressWarnings("ConstantValue")
        private static @Nullable String redemptionRefused(
                SharesAtDeathRequest request,
                Holding holding,
                Map<CorporationId, Integer> redeemedBy,
                Set<CorporationId> holdingCorporations,
                Set<CorporationId> heldByCorporations,
                Map<CorporationId, CorporateTaxYear> years) {
            var corporation = holding.getCorporationId();
            if (holding.passesToTheSpouse()) {
                return TO_THE_SPOUSE;
            }
            if (holding.findPipeline().isPresent()
                    || holding.findWay().filter(w -> w == Way.PIPELINE).isPresent()) {
                return PIPELINE;
            }
            if (redeemedBy.getOrDefault(corporation, 0) > 1) {
                return TWO_DECEASED;
            }
            // The holding itself is redeemed, so a holding of the corporation not redeemed is another.
            boolean woundUpToo = request.getHoldings().stream()
                    .anyMatch(other -> corporation.equals(other.getCorporationId())
                            && !other.isRedeemed()
                            && request.passesToTheEstate(other));
            if (woundUpToo) {
                return WOUND_UP_TOO;
            }
            if (holdingCorporations.contains(corporation)) {
                return HOLDING_CORPORATION;
            }
            if (heldByCorporations.contains(corporation)) {
                return HELD_BY_A_CORPORATION;
            }
            if (years.containsKey(corporation) && ValidPipeline.Validator.holdsEveryShare(request, holding)) {
                return WHOLE;
            }
            return null;
        }

        /** The request's corporations holding shares of another of them: subsidiaries, or an other holding's holder. */
        @SuppressWarnings("ConstantValue")
        private static Set<CorporationId> holdingCorporations(SharesAtDeathRequest request) {
            var holding = new HashSet<CorporationId>();
            for (var year : request.getCorporations()) {
                year.findWindUp().filter(w -> !w.getSubsidiaries().isEmpty()).ifPresent(_ -> holding.add(year.getId()));
                year.findWindUp()
                        .ifPresent(w -> w.getShareholders().stream()
                                .filter(Objects::nonNull)
                                .map(s -> s.getCorporationId())
                                .filter(Objects::nonNull)
                                .forEach(holding::add));
            }
            request.getOtherHoldings().stream()
                    .filter(Objects::nonNull)
                    .forEach(o -> o.findHolderCorporationId().ifPresent(holding::add));
            return holding;
        }

        /** The request's corporations another of them holds shares of. */
        @SuppressWarnings("ConstantValue")
        private static Set<CorporationId> heldByCorporations(SharesAtDeathRequest request) {
            var held = new HashSet<CorporationId>();
            for (var year : request.getCorporations()) {
                year.findWindUp().filter(w -> !w.getShareholders().isEmpty()).ifPresent(_ -> held.add(year.getId()));
                year.findWindUp()
                        .ifPresent(w -> w.getSubsidiaries().stream()
                                .filter(s -> s != null && s.getCorporationId() != null)
                                .forEach(s -> held.add(s.getCorporationId())));
            }
            request.getOtherHoldings().stream()
                    .filter(o -> o != null && o.getCorporationId() != null)
                    .filter(o -> o.findHolderCorporationId().isPresent())
                    .forEach(o -> held.add(o.getCorporationId()));
            return held;
        }

        /**
         * Whether the corporation's year in corporations is of one day, the redemption's: its opening the year before's
         * close, nothing in it, so its value and pools on the day are that close's, as the day after it finds them (the
         * plan's year of a corporation an estate winds up the day after the year of the death, docs/model/
         * shares-at-death.md, Conventions).
         */
        private static boolean onItsOneDay(CorporateTaxYear year, LocalDate date) {
            return year.findTaxYearStart().filter(date::equals).isPresent()
                    && year.findTaxYearEnd().filter(date::equals).isPresent();
        }

        /** Whether the year's end, where given, is in the wind-up's year (TaxYearEndsInTheYear refuses it otherwise). */
        private static boolean inTheYear(CorporateTaxYear year, Year windUpYear) {
            return year.findTaxYearEnd()
                    .map(end -> Year.from(end).equals(windUpYear))
                    .orElse(true);
        }
    }
}
