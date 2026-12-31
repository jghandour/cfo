package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.OutsideAssociates;
import com.jagsits.financial.corporate.tax.Subsidiary;
import com.jagsits.financial.estate.SharesAtDeathCalculator.OutsideAssociate;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Corporate tax's request-level rules ({@link CorporateTaxRequest#refused}) on each corporation group the request
 * winds up: each holding's corporation and each corporation no other holds, with its subsidiaries (and any cycle
 * left uncovered), reported on the request's own {@code corporations[k]}; none where the request winds nothing up, its
 * corporations refused whole ({@link CorporationsToWindUp}).
 */
@Documented
@Constraint(validatedBy = ValidCorporations.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidCorporations {

    String message() default "must be valid corporations";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidCorporations, SharesAtDeathRequest> {

        /** What corporate tax's rules refuse of the group, a payoutShare left out refused only where nothing works it. */
        private static List<ValidationError> refused(
                Collection<CorporateTaxYear> group, Year year, boolean payoutSharesWorked) {
            var years = List.copyOf(group);
            return payoutSharesWorked
                    ? CorporateTaxRequest.refusedWithPayoutSharesToBeWorked(years, year)
                    : CorporateTaxRequest.refused(years, year);
        }

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(SharesAtDeathRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getCorporations() == null || !request.givesItsCorporations()) {
                return true;
            }
            var errors = new LinkedHashSet<ValidationError>();
            // Nothing wound up, the corporations are refused whole (CorporationsToWindUp): there is no wind-up, so no
            // year of one to hold their taxation years to.
            if (CorporationsToWindUp.Validator.windsUp(request)) {
                request.findWindUpYear()
                        .or(request::findYear)
                        .ifPresent(year -> errors.addAll(refused(
                                request.getCorporations(),
                                request.getOutsideAssociates(),
                                request,
                                year,
                                request.routesWritten(),
                                "")));
            }
            // The corporations as they stood at the death, wound up route-free for the value (their payout shares
            // worked by WindUpGroups), in the year they're wound up in.
            request.atDeathsGiven().forEach((path, at) -> {
                if (at.getCorporations() != null && at.getWindUpYear() != null) {
                    errors.addAll(refused(
                            at.getCorporations(), at.getOutsideAssociates(), request, at.getWindUpYear(), true, path));
                }
            });
            request.atDeathsGiven().forEach((path, at) -> {
                if (at.getCorporations() != null) {
                    errors.addAll(policiesInTheWindUps(at.getCorporations(), path));
                }
            });
            if (errors.isEmpty()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            errors.forEach(violations::at);
            return false;
        }

        /**
         * An atDeath or atDeaths entry's wind-up's own {@code lifeInsurancePolicies}: refused, the corporations' policies
         * as they stood immediately before a death being the request's {@code lifeInsurancePolicies[]} (s. 70(5.3)),
         * which the value hands the wind-ups; given on an entry's year too, a policy would be disposed of twice. The
         * request's own corporations take them: those still in force at the estate's wind-up, which disposes of them.
         */
        @SuppressWarnings("ConstantValue")
        private static List<ValidationError> policiesInTheWindUps(List<CorporateTaxYear> years, String prefix) {
            var errors = new ArrayList<ValidationError>();
            for (int k = 0; k < years.size(); k++) {
                var c = years.get(k);
                if (c != null
                        && c.findWindUp()
                                .map(w -> w.getLifeInsurancePolicies() != null
                                        && !w.getLifeInsurancePolicies().isEmpty())
                                .orElse(false)) {
                    errors.add(ValidationError.of(
                            prefix + "corporations[" + k + "].windUp.lifeInsurancePolicies",
                            "must be left out: a corporation's policies immediately before the death are the request's"
                                    + " lifeInsurancePolicies[]"));
                }
            }
            return errors;
        }

        /**
         * Corporate tax's rules on each group of {@code years} (each holding's corporation and each corporation no
         * other holds, with its subsidiaries, then any cycle left uncovered), each error on {@code prefix}'s {@code
         * corporations[k]}.
         */
        @SuppressWarnings("ConstantValue")
        private static List<ValidationError> refused(
                List<CorporateTaxYear> years,
                List<OutsideAssociate> outsideAssociates,
                SharesAtDeathRequest request,
                Year year,
                boolean payoutSharesWorked,
                String prefix) {
            var corporations = new LinkedHashMap<CorporationId, CorporateTaxYear>();
            years.stream()
                    .filter(c -> c != null && c.getId() != null)
                    .forEach(c -> corporations.putIfAbsent(c.getId(), c));
            var tops = new LinkedHashSet<CorporationId>();
            if (request.getHoldings() != null) {
                request.getHoldings().stream()
                        .filter(h -> h != null && h.getCorporationId() != null)
                        .map(SharesAtDeathCalculator.Holding::getCorporationId)
                        .filter(corporations::containsKey)
                        .forEach(tops::add);
            }
            var subsidiaries = new HashSet<CorporationId>();
            corporations.values().stream()
                    .flatMap(c -> c.findWindUp().stream())
                    .flatMap(w -> Optional.ofNullable(w.getSubsidiaries()).stream())
                    .flatMap(List::stream)
                    .filter(Objects::nonNull)
                    .map(Subsidiary::getCorporationId)
                    .filter(Objects::nonNull)
                    .forEach(subsidiaries::add);
            corporations.keySet().stream()
                    .filter(id -> !subsidiaries.contains(id))
                    .forEach(tops::add);
            var covered = new HashSet<CorporationId>();
            var errors = new ArrayList<ValidationError>();
            // A cycle has no top: its corporations come after the tops, each group from one not yet covered.
            var cycles = corporations.keySet().stream()
                    .filter(id -> !tops.contains(id))
                    .toList();
            for (var top : Stream.concat(tops.stream(), cycles.stream()).toList()) {
                if (cycles.contains(top) && covered.contains(top)) {
                    continue;
                }
                var group = WindUpElectionsOfTheRequest.Validator.group(top, corporations);
                covered.addAll(group.keySet());
                var groupIds = List.copyOf(group.keySet());
                refused(withOutsideGroups(group.values(), years, outsideAssociates), year, payoutSharesWorked).stream()
                        .map(e -> WindUpElectionsOfTheRequest.Validator.onTheCorporation(e, groupIds, years, prefix))
                        .forEach(errors::add);
            }
            return errors;
        }

        /**
         * Where a group's associated group also has members outside this ownership tree (sibling corporations of the
         * request or its {@code outsideAssociates}, which {@code WindUpGroups} attaches before calling corporate tax),
         * marks its first member with an empty {@link OutsideAssociates} so corporate tax's {@code AssociatedPayers}
         * rule recognizes s. 129(6) payers outside the tree.
         */
        @SuppressWarnings("ConstantValue")
        private static Collection<CorporateTaxYear> withOutsideGroups(
                Collection<CorporateTaxYear> group,
                List<CorporateTaxYear> allYears,
                List<OutsideAssociate> outsideAssociates) {
            var inGroup = new HashSet<CorporationId>();
            var alreadyHasOutside = new HashSet<String>();
            for (var c : group) {
                inGroup.add(c.getId());
                if (c.getAssociatedGroup() != null && c.findOutsideAssociates().isPresent()) {
                    alreadyHasOutside.add(c.getAssociatedGroup());
                }
            }
            var groupsWithExternal = new HashSet<String>();
            for (var c : allYears) {
                if (c != null
                        && c.getId() != null
                        && !inGroup.contains(c.getId())
                        && c.getAssociatedGroup() != null
                        && !c.getAssociatedGroup().isBlank()) {
                    groupsWithExternal.add(c.getAssociatedGroup());
                }
            }
            if (outsideAssociates != null) {
                for (var o : outsideAssociates) {
                    if (o != null
                            && o.getAssociatedGroup() != null
                            && !o.getAssociatedGroup().isBlank()) {
                        groupsWithExternal.add(o.getAssociatedGroup());
                    }
                }
            }
            groupsWithExternal.removeAll(alreadyHasOutside);
            if (groupsWithExternal.isEmpty()) {
                return group;
            }
            var marked = new HashSet<String>();
            var updated = new ArrayList<CorporateTaxYear>(group.size());
            for (var c : group) {
                var name = c.getAssociatedGroup();
                if (name != null && groupsWithExternal.contains(name) && marked.add(name)) {
                    updated.add(
                            c.withOutsideAssociates(OutsideAssociates.builder().build()));
                } else {
                    updated.add(c);
                }
            }
            return updated;
        }
    }
}
