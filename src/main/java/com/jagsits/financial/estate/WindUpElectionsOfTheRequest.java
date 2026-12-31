package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.corporate.tax.CorporateTaxElections;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.Subsidiary;
import com.jagsits.financial.corporate.tax.SubsidiaryPropertyDistributed;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import com.jagsits.financial.estate.SharesAtDeathCalculator.WindUpElections;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Each windUpElections entry is a wind-up of the request's corporations, its elections theirs: its corporationId one
 * of them; its corporations the corporation and its subsidiaries, each subsidiary before its parent; each one's
 * subsidiaries, shares distributed and subsidiary distributions the corporation's own, in its order; an election the
 * corporation gives not given again different; a 50% solution's corporation's line 100 the entry's
 * fiftyPercentSolutionCapitalDividend, so not given; no two entries one filing; and, on the corporations with the
 * entry's elections, what corporate tax's cross-field rules refuse of them ({@link CorporateTaxElections#refused}).
 */
@Documented
@Constraint(validatedBy = WindUpElectionsOfTheRequest.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface WindUpElectionsOfTheRequest {

    String message() default "must be one of the corporations";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<WindUpElectionsOfTheRequest, SharesAtDeathRequest> {

        private static final String OWN = "must be the corporation's own where it gives it";

        /** A corporate tax error's path on one of its request's corporations: its place and the field. */
        private static final Pattern CORPORATION_FIELD = Pattern.compile("corporations\\[(\\d+)]\\.(.+)");

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(SharesAtDeathRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.getWindUpElections() == null
                    || request.getCorporations() == null
                    || !request.givesWhatItsReadingsRead()) {
                return true;
            }
            var corporations = new LinkedHashMap<CorporationId, CorporateTaxYear>();
            request.getCorporations().stream()
                    .filter(c -> c != null && c.getId() != null)
                    .forEach(c -> corporations.putIfAbsent(c.getId(), c));
            var errors = new ArrayList<ValidationError>();
            var filings = new HashSet<List<@Nullable Object>>();
            var entries = request.getWindUpElections();
            for (int f = 0; f < entries.size(); f++) {
                var entry = entries.get(f);
                if (entry == null || entry.getCorporationId() == null || entry.getCorporations() == null) {
                    continue;
                }
                errors.addAll(refused(request, corporations, entry, f, filings));
            }
            if (errors.isEmpty()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            errors.forEach(violations::at);
            return false;
        }

        @SuppressWarnings("ConstantValue")
        private static List<ValidationError> refused(
                SharesAtDeathRequest request,
                Map<CorporationId, CorporateTaxYear> corporations,
                WindUpElections entry,
                int f,
                Set<List<@Nullable Object>> filings) {
            var at = "windUpElections[" + f + "]";
            var pipelineHolding = corporations.containsKey(entry.getCorporationId())
                    ? Optional.<SharesAtDeathCalculator.Holding>empty()
                    : PipelineRules.findHolding(request, entry.getCorporationId());
            if (!corporations.containsKey(entry.getCorporationId()) && pipelineHolding.isEmpty()) {
                return List.of(ValidationError.of(at + ".corporationId", "must be one of the corporations"));
            }
            var errors = new ArrayList<ValidationError>();
            var filing = new ArrayList<@Nullable Object>();
            filing.add(entry.getCorporationId());
            filing.add(entry.findFiftyPercentSolutionCapitalDividend().orElse(null));
            if (!filings.add(filing)) {
                errors.add(ValidationError.of(at, "must name a wind-up no other entry names"));
            }
            Map<CorporationId, CorporateTaxYear> group;
            if (pipelineHolding.isEmpty()) {
                group = group(entry.getCorporationId(), corporations);
            } else {
                var holding = pipelineHolding.get();
                var pipeline = holding.findPipeline().orElseThrow();
                var windUpYearOpt = request.findWindUpYear().or(request::findYear);
                if (windUpYearOpt.isEmpty()) {
                    return errors;
                }
                Year windUpYear = windUpYearOpt.get();
                boolean route = pipeline.findPropertyDistributed()
                        .or(() -> PipelineRules.findRouteFixed(request, holding))
                        .orElse(false);
                group = PipelineRules.group(
                        request,
                        holding,
                        windUpYear,
                        PipelineRules.GroupSpec.builder()
                                .newCoPuc(
                                        pipeline.getPaidUpCapital() == null ? Money.ZERO : pipeline.getPaidUpCapital())
                                .route(route)
                                .build());
                if (group.isEmpty()) {
                    return errors;
                }
            }
            var ids = entry.getCorporations().stream()
                    .map(e -> e == null ? null : e.getId())
                    .toList();
            if (!ids.equals(List.copyOf(group.keySet()))) {
                errors.add(ValidationError.of(
                        at + ".corporations", "must be the corporation and its subsidiaries, each before its parent"));
                return errors;
            }
            var lined = true;
            var years = List.copyOf(group.values());
            for (int i = 0; i < years.size(); i++) {
                var elections = entry.getCorporations().get(i);
                var c = years.get(i);
                var path = at + ".corporations[" + i + "].";
                var alignment = alignment(elections, c, path);
                lined &= alignment.errors().isEmpty();
                errors.addAll(alignment.errors());
                errors.addAll(conflicts(elections, c, path, alignment));
                if (c.getId().equals(entry.getCorporationId())
                        && entry.findFiftyPercentSolutionCapitalDividend().isPresent()
                        && elections
                                .findWindUp()
                                .flatMap(CorporateTaxElections.WindUp::findCapitalDividendElected)
                                .isPresent()) {
                    errors.add(ValidationError.of(
                            path + "windUp.capitalDividendElected",
                            "must be left out: the entry's fiftyPercentSolutionCapitalDividend is its line 100"));
                }
            }
            var year = request.findWindUpYear().or(request::findYear);
            if (lined && year.isPresent()) {
                var applied = new ArrayList<CorporateTaxYear>();
                for (int i = 0; i < years.size(); i++) {
                    applied.add(entry.getCorporations().get(i).applyTo(years.get(i)));
                }
                var before = CorporateTaxElections.refused(years, year.get());
                var groupIds = List.copyOf(group.keySet());
                CorporateTaxElections.refused(applied, year.get()).stream()
                        .filter(e -> !before.contains(e))
                        .map(e -> onTheEntry(e, f, groupIds, request))
                        .forEach(errors::add);
            }
            return errors;
        }

        /**
         * A corporate tax error on the filing's {@code corporations[i]}: an election's on the entry's corporation,
         * else on the request's corporation (a fact the elections read).
         */
        @SuppressWarnings("ConstantValue")
        static ValidationError onTheEntry(
                ValidationError error, int place, List<CorporationId> group, SharesAtDeathRequest request) {
            var matcher = CORPORATION_FIELD.matcher(error.field());
            if (!matcher.matches()) {
                return error;
            }
            int i = Integer.parseInt(matcher.group(1));
            String field = matcher.group(2);
            if (CorporateTaxElections.isElectionField(field)) {
                return error.withField("windUpElections[" + place + "].corporations[" + i + "]." + field);
            }
            return onTheCorporation(error, group, request);
        }

        /** Maps a corporate tax error on a group's {@code corporations[i]} to its index in {@code request}. */
        @SuppressWarnings("ConstantValue")
        static ValidationError onTheCorporation(
                ValidationError error, List<CorporationId> group, SharesAtDeathRequest request) {
            return onTheCorporation(error, group, request.getCorporations(), "");
        }

        /**
         * Maps a corporate tax error on a group's {@code corporations[i]} to its index in {@code all}, the list at
         * {@code prefix} ("" for the request's own, "atDeath." for the corporations as they stood at the death).
         */
        @SuppressWarnings("ConstantValue")
        static ValidationError onTheCorporation(
                ValidationError error, List<CorporationId> group, List<CorporateTaxYear> all, String prefix) {
            var matcher = CORPORATION_FIELD.matcher(error.field());
            if (!matcher.matches()) {
                return error.withField(prefix + error.field());
            }
            int i = Integer.parseInt(matcher.group(1));
            String field = matcher.group(2);
            for (int k = 0; k < all.size(); k++) {
                var c = all.get(k);
                if (c != null && group.get(i).equals(c.getId())) {
                    return error.withField(prefix + "corporations[" + k + "]." + field);
                }
            }
            return error.withField(prefix + error.field());
        }

        /** The corporation and its subsidiaries among {@code corporations}, each subsidiary before its parent. */
        static Map<CorporationId, CorporateTaxYear> group(
                CorporationId top, Map<CorporationId, CorporateTaxYear> corporations) {
            var group = new LinkedHashMap<CorporationId, CorporateTaxYear>();
            add(top, corporations, group, new HashSet<>());
            return group;
        }

        private static void add(
                CorporationId id,
                Map<CorporationId, CorporateTaxYear> corporations,
                Map<CorporationId, CorporateTaxYear> group,
                Set<CorporationId> visiting) {
            var corporation = corporations.get(id);
            if (group.containsKey(id) || corporation == null || !visiting.add(id)) {
                return;
            }
            corporation.findWindUp().stream()
                    .flatMap(w -> Optional.ofNullable(w.getSubsidiaries()).stream())
                    .flatMap(List::stream)
                    .filter(Objects::nonNull)
                    .map(Subsidiary::getCorporationId)
                    .filter(Objects::nonNull)
                    .forEach(s -> add(s, corporations, group, visiting));
            visiting.remove(id);
            group.put(id, corporation);
        }

        @Builder(toBuilder = true)
        private record Alignment(
                List<ValidationError> errors, boolean distributions, boolean subsidiaries, boolean sharesDistributed) {

            Alignment {
                errors = List.copyOf(errors);
            }
        }

        /** The entry's lists that aren't the year's own, in its order (each applied by its place). */
        @SuppressWarnings("ConstantValue")
        private static Alignment alignment(CorporateTaxElections elections, CorporateTaxYear c, String path) {
            var errors = new ArrayList<ValidationError>();
            boolean distributions = lines(
                    elections.getSubsidiaryDistributions(),
                    c.getSubsidiaryDistributions(),
                    CorporateTaxElections.SubsidiaryDistribution::getCorporationId,
                    SubsidiaryPropertyDistributed::getCorporationId);
            if (!distributions) {
                errors.add(ValidationError.of(
                        path + "subsidiaryDistributions",
                        "must be the corporation's subsidiary distributions, in its order"));
            }
            var windUp = elections.findWindUp();
            if (windUp.isEmpty()) {
                return Alignment.builder()
                        .errors(errors)
                        .distributions(distributions)
                        .subsidiaries(true)
                        .sharesDistributed(true)
                        .build();
            }
            var own = c.findWindUp();
            if (own.isEmpty()) {
                errors.add(ValidationError.of(path + "windUp", "must be left out: the corporation doesn't wind up"));
                return Alignment.builder()
                        .errors(errors)
                        .distributions(distributions)
                        .subsidiaries(false)
                        .sharesDistributed(false)
                        .build();
            }
            boolean subsidiaries = lines(
                    windUp.get().getSubsidiaries(),
                    own.get().getSubsidiaries(),
                    CorporateTaxElections.Bump::getCorporationId,
                    Subsidiary::getCorporationId);
            if (!subsidiaries) {
                errors.add(ValidationError.of(
                        path + "windUp.subsidiaries", "must be the wind-up's subsidiaries, in its order"));
            }
            boolean sharesDistributed = lines(
                    windUp.get().getSharesDistributed(),
                    own.get().getSharesDistributed(),
                    CorporateTaxElections.Bump::getCorporationId,
                    WindUpYear.SharesDistributed::getCorporationId);
            if (!sharesDistributed) {
                errors.add(ValidationError.of(
                        path + "windUp.sharesDistributed", "must be the wind-up's shares distributed, in its order"));
            }
            return Alignment.builder()
                    .errors(errors)
                    .distributions(distributions)
                    .subsidiaries(subsidiaries)
                    .sharesDistributed(sharesDistributed)
                    .build();
        }

        /** Empty (none given), or the year's own list's corporations in its order. */
        private static <E, Y> boolean lines(
                @Nullable List<E> entry,
                @Nullable List<Y> year,
                Function<E, CorporationId> entryId,
                Function<Y, CorporationId> yearId) {
            if (entry == null || entry.isEmpty()) {
                return true;
            }
            if (year == null) {
                return false;
            }
            return entry.stream()
                    .map(e -> e == null ? null : entryId.apply(e))
                    .toList()
                    .equals(year.stream()
                            .map(y -> y == null ? null : yearId.apply(y))
                            .toList());
        }

        /** Each election the entry gives that the corporation gives otherwise. */
        @SuppressWarnings("ConstantValue")
        private static List<ValidationError> conflicts(
                CorporateTaxElections elections, CorporateTaxYear c, String path, Alignment alignment) {
            var own = CorporateTaxElections.of(c);
            var errors = new ArrayList<ValidationError>();
            var claims = elections.getClaims();
            var ownClaims = own.getClaims();
            if (claims != null && ownClaims != null) {
                differ(
                        errors,
                        path + "claims.capitalLosses",
                        claims.findCapitalLosses().orElse(null),
                        ownClaims.findCapitalLosses().orElse(null));
                differ(
                        errors,
                        path + "claims.nonCapitalLosses",
                        claims.findNonCapitalLosses().orElse(null),
                        ownClaims.findNonCapitalLosses().orElse(null));
                differ(
                        errors,
                        path + "claims.donations",
                        claims.findDonations().orElse(null),
                        ownClaims.findDonations().orElse(null));
                differ(
                        errors,
                        path + "claims.foreignNonBusinessIncomeTaxDeducted",
                        claims.findForeignNonBusinessIncomeTaxDeducted().orElse(null),
                        ownClaims.findForeignNonBusinessIncomeTaxDeducted().orElse(null));
                differ(
                        errors,
                        path + "claims.foreignTaxCredit",
                        claims.findForeignTaxCredit().orElse(null),
                        ownClaims.findForeignTaxCredit().orElse(null));
                var cb = claims.findCarryBack();
                var ownCb = ownClaims.findCarryBack();
                if (cb.isPresent() && ownCb.isPresent()) {
                    var e = cb.get();
                    var o = ownCb.get();
                    differ(
                            errors,
                            path + "claims.carryBack.capitalLossToFirstYear",
                            e.findCapitalLossToFirstYear().orElse(null),
                            o.findCapitalLossToFirstYear().orElse(null));
                    differ(
                            errors,
                            path + "claims.carryBack.capitalLossToSecondYear",
                            e.findCapitalLossToSecondYear().orElse(null),
                            o.findCapitalLossToSecondYear().orElse(null));
                    differ(
                            errors,
                            path + "claims.carryBack.capitalLossToThirdYear",
                            e.findCapitalLossToThirdYear().orElse(null),
                            o.findCapitalLossToThirdYear().orElse(null));
                    differ(
                            errors,
                            path + "claims.carryBack.netCapitalLossToFirstYear",
                            e.findNetCapitalLossToFirstYear().orElse(null),
                            o.findNetCapitalLossToFirstYear().orElse(null));
                    differ(
                            errors,
                            path + "claims.carryBack.netCapitalLossToSecondYear",
                            e.findNetCapitalLossToSecondYear().orElse(null),
                            o.findNetCapitalLossToSecondYear().orElse(null));
                    differ(
                            errors,
                            path + "claims.carryBack.netCapitalLossToThirdYear",
                            e.findNetCapitalLossToThirdYear().orElse(null),
                            o.findNetCapitalLossToThirdYear().orElse(null));
                    carryBackFormConflict(
                            errors,
                            path + "claims.carryBack.netCapitalLossToFirstYear",
                            e.findNetCapitalLossToFirstYear().orElse(null),
                            o.findCapitalLossToFirstYear().orElse(null));
                    carryBackFormConflict(
                            errors,
                            path + "claims.carryBack.capitalLossToFirstYear",
                            e.findCapitalLossToFirstYear().orElse(null),
                            o.findNetCapitalLossToFirstYear().orElse(null));
                    carryBackFormConflict(
                            errors,
                            path + "claims.carryBack.netCapitalLossToSecondYear",
                            e.findNetCapitalLossToSecondYear().orElse(null),
                            o.findCapitalLossToSecondYear().orElse(null));
                    carryBackFormConflict(
                            errors,
                            path + "claims.carryBack.capitalLossToSecondYear",
                            e.findCapitalLossToSecondYear().orElse(null),
                            o.findNetCapitalLossToSecondYear().orElse(null));
                    carryBackFormConflict(
                            errors,
                            path + "claims.carryBack.netCapitalLossToThirdYear",
                            e.findNetCapitalLossToThirdYear().orElse(null),
                            o.findCapitalLossToThirdYear().orElse(null));
                    carryBackFormConflict(
                            errors,
                            path + "claims.carryBack.capitalLossToThirdYear",
                            e.findCapitalLossToThirdYear().orElse(null),
                            o.findNetCapitalLossToThirdYear().orElse(null));
                }
            }
            differ(
                    errors,
                    path + "businessLimitShare",
                    elections.findBusinessLimitShare().orElse(null),
                    own.findBusinessLimitShare().orElse(null));
            differ(
                    errors,
                    path + "instalments",
                    elections.findInstalments().orElse(null),
                    own.findInstalments().orElse(null));
            differ(
                    errors,
                    path + "instalmentOption",
                    elections.findInstalmentOption().orElse(null),
                    own.findInstalmentOption().orElse(null));
            var entryProvincial = elections.findProvincialInstalments();
            var ownProvincial = own.findProvincialInstalments();
            if (entryProvincial.isPresent() && ownProvincial.isPresent()) {
                var ep = entryProvincial.get();
                var op = ownProvincial.get();
                if (ep.province() != op.province()) {
                    errors.add(ValidationError.of(path + "provincialInstalments", OWN));
                } else {
                    differ(
                            errors,
                            path + "provincialInstalments.instalmentOption",
                            ep.findInstalmentOption().orElse(null),
                            op.findInstalmentOption().orElse(null));
                    differ(
                            errors,
                            path + "provincialInstalments.estimatedTax",
                            ep.findEstimatedTax().orElse(null),
                            op.findEstimatedTax().orElse(null));
                }
            }
            if (alignment.distributions()) {
                var distributions = elections.getSubsidiaryDistributions();
                var ownDistributions = own.getSubsidiaryDistributions();
                if (distributions != null) {
                    for (int k = 0; k < distributions.size() && k < ownDistributions.size(); k++) {
                        var d = distributions.get(k);
                        if (d != null) {
                            differ(
                                    errors,
                                    path + "subsidiaryDistributions[" + k + "].lossesToPrecedingYear",
                                    d.findLossesToPrecedingYear().orElse(null),
                                    ownDistributions
                                            .get(k)
                                            .findLossesToPrecedingYear()
                                            .orElse(null));
                        }
                    }
                }
            }
            var windUp = elections.findWindUp();
            var ownWindUp = own.findWindUp();
            if (windUp.isPresent() && ownWindUp.isPresent()) {
                var w = windUp.get();
                var o = ownWindUp.get();
                differ(
                        errors,
                        path + "windUp.capitalDividendElected",
                        w.findCapitalDividendElected().orElse(null),
                        o.findCapitalDividendElected().orElse(null));
                differ(
                        errors,
                        path + "windUp.eligibleDividendDesignated",
                        w.findEligibleDividendDesignated().orElse(null),
                        o.findEligibleDividendDesignated().orElse(null));
                differ(
                        errors,
                        path + "windUp.separateDividend",
                        w.findSeparateDividend().orElse(null),
                        o.findSeparateDividend().orElse(null));
                differ(
                        errors,
                        path + "windUp.fundsDistributed",
                        w.findFundsDistributed().orElse(null),
                        o.findFundsDistributed().orElse(null));
                if (alignment.subsidiaries()) {
                    bumps(errors, path + "windUp.subsidiaries", w.getSubsidiaries(), o.getSubsidiaries());
                }
                if (alignment.sharesDistributed()) {
                    bumps(
                            errors,
                            path + "windUp.sharesDistributed",
                            w.getSharesDistributed(),
                            o.getSharesDistributed());
                }
            }
            return errors;
        }

        private static void bumps(
                List<ValidationError> errors,
                String path,
                @Nullable List<CorporateTaxElections.Bump> entry,
                List<CorporateTaxElections.Bump> own) {
            if (entry == null) {
                return;
            }
            for (int k = 0; k < entry.size() && k < own.size(); k++) {
                var b = entry.get(k);
                if (b != null) {
                    differ(
                            errors,
                            path + "[" + k + "].bumpDesignated",
                            b.findBumpDesignated().orElse(null),
                            own.get(k).findBumpDesignated().orElse(null));
                }
            }
        }

        private static void differ(
                List<ValidationError> errors, String path, @Nullable Object entry, @Nullable Object own) {
            if (entry != null && own != null && !entry.equals(own)) {
                errors.add(ValidationError.of(path, OWN));
            }
        }

        private static void carryBackFormConflict(
                List<ValidationError> errors, String path, @Nullable Object entry, @Nullable Object own) {
            if (entry != null && own != null) {
                errors.add(ValidationError.of(path, OWN));
            }
        }
    }
}
