package com.jagsits.financial.corporate.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.*;

@Documented
@Constraint(validatedBy = KnownCorporations.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface KnownCorporations {

    String message() default Validator.MESSAGE;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<KnownCorporations, CorporateTaxRequest> {

        static final String MESSAGE = "must be another corporation's id";

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(CorporateTaxRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getCorporations() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            check(request, context.getDefaultConstraintMessageTemplate(), violations);
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        static void check(CorporateTaxRequest request, String message, Violations violations) {
            var corporations = request.getCorporations();
            if (corporations == null) {
                return;
            }
            boolean valid = true;
            Set<CorporationId> ids = new HashSet<>();
            Set<CorporationId> windingUp = new HashSet<>();
            Map<CorporationId, CorporateTaxYear> byId = new HashMap<>();
            for (var c : corporations) {
                if (c == null) {
                    continue;
                }
                ids.add(c.getId());
                if (c.getId() != null) {
                    byId.putIfAbsent(c.getId(), c);
                }
                c.findWindUp().ifPresent(_ -> windingUp.add(c.getId()));
            }
            Map<CorporationId, Set<CorporationId>> payers = new HashMap<>();
            for (int i = 0; i < corporations.size(); i++) {
                var c = corporations.get(i);
                if (c == null) {
                    continue;
                }
                var received = c.getDividendsReceived();
                if (received != null) {
                    for (int j = 0; j < received.size(); j++) {
                        var dividend = received.get(j);
                        var from = dividend == null ? null : dividend.getFromCorporationId();
                        if (from == null) {
                            continue;
                        }
                        if (from.equals(c.getId())) {
                            valid = false;
                            violations.at(message, "corporations", i, "dividendsReceived", j, "fromCorporationId");
                        } else if (ids.contains(from) && dividend.findPayer().isPresent()) {
                            // A payer in the request has its figures from its own return, unless the row says which of
                            // the payer's taxation years it is a line for (Schedule 3 column D; s. 186(1)(b): "its
                            // taxation year in which it paid the dividend"): then it is read as given, and the payer's
                            // row isn't for it.
                            if (dividend.findPayer().get().findTaxYearEnd().isEmpty()) {
                                valid = false;
                                violations.at(
                                        "must be left out for a corporation in the request",
                                        "corporations",
                                        i,
                                        "dividendsReceived",
                                        j,
                                        "payer");
                            }
                        } else if (ids.contains(from)) {
                            payers.computeIfAbsent(c.getId(), _ -> new HashSet<>())
                                    .add(from);
                        }
                    }
                }
                var subsidiaries =
                        c.findWindUp().map(WindUpYear::getSubsidiaries).orElse(List.of());
                for (int j = 0; j < subsidiaries.size(); j++) {
                    var from = subsidiaries.get(j) == null
                            ? null
                            : subsidiaries.get(j).getCorporationId();
                    if (from == null) {
                        continue;
                    }
                    if (!windingUp.contains(from) || from.equals(c.getId())) {
                        valid = false;
                        violations.at(
                                "must be another corporation in the request, winding up",
                                "corporations",
                                i,
                                "windUp",
                                "subsidiaries",
                                j,
                                "corporationId");
                    } else {
                        payers.computeIfAbsent(c.getId(), _ -> new HashSet<>()).add(from);
                    }
                }
            }
            Set<CorporationId> distributedSubsidiaries = new HashSet<>();
            for (int i = 0; i < corporations.size(); i++) {
                var c = corporations.get(i);
                if (c == null || c.getSubsidiaryDistributions() == null) {
                    continue;
                }
                var distributions = c.getSubsidiaryDistributions();
                for (int j = 0; j < distributions.size(); j++) {
                    var distribution = distributions.get(j);
                    var from = distribution == null ? null : distribution.getCorporationId();
                    if (from == null) {
                        continue;
                    }
                    // One outside the request comes with what it passes; one of the request's passes its own, unless
                    // its row in the request is a different taxation year (two taxation years ending in the calendar
                    // year: an earlier year in the request for Schedule 23, the later year wound up outside it).
                    boolean outside = distribution.findTransferred().isPresent();
                    var subsidiary = byId.get(from);
                    boolean sameYearInRequest = subsidiary != null
                            && (request.findYear().isEmpty()
                                    || distribution.getDistributionDate() == null
                                    || subsidiary
                                            .taxYear(request.getYear())
                                            .contains(distribution.getDistributionDate()));
                    if (from.equals(c.getId()) || (!outside && !ids.contains(from))) {
                        valid = false;
                        violations.at(
                                "must be another corporation in the request, or one outside it given with transferred",
                                "corporations",
                                i,
                                "subsidiaryDistributions",
                                j,
                                "corporationId");
                    } else if (outside && sameYearInRequest) {
                        valid = false;
                        violations.at(
                                "is a corporation of the request: what it passes is worked from its own year, so"
                                        + " transferred must be left out",
                                "corporations",
                                i,
                                "subsidiaryDistributions",
                                j,
                                "corporationId");
                    } else if (!distributedSubsidiaries.add(from)) {
                        // All or substantially all of its property goes to one parent, once (Reg. 5301(6)).
                        valid = false;
                        violations.at(
                                "is already distributed to a corporation in the request",
                                "corporations",
                                i,
                                "subsidiaryDistributions",
                                j,
                                "corporationId");
                    } else if (!outside) {
                        // Its bases are its subsidiary's: a circle would have no first.
                        payers.computeIfAbsent(c.getId(), _ -> new HashSet<>()).add(from);
                    }
                }
            }
            valid &= woundUpSubsidiaries(violations, corporations, ids);
            if (valid && hasCycle(payers)) {
                violations.at("dividends between corporations can't go in a circle", "corporations");
            }
        }

        /** A wound-up subsidiary the request holds is another of its corporations, wound up into one parent. */
        private static boolean woundUpSubsidiaries(
                Violations violations, List<CorporateTaxYear> corporations, Set<CorporationId> ids) {
            boolean valid = true;
            Set<CorporationId> woundUp = new HashSet<>();
            for (int i = 0; i < corporations.size(); i++) {
                var c = corporations.get(i);
                var opening = c == null ? null : c.getOpening();
                if (opening == null || opening.getWoundUpSubsidiaries() == null) {
                    continue;
                }
                var subsidiaries = opening.getWoundUpSubsidiaries();
                for (int j = 0; j < subsidiaries.size(); j++) {
                    var from = subsidiaries.get(j) == null
                            ? null
                            : subsidiaries.get(j).findCorporationId().orElse(null);
                    if (from == null) {
                        continue;
                    }
                    String message = null;
                    if (!ids.contains(from) || from.equals(c.getId())) {
                        message = "must be another corporation in the request";
                    } else if (!woundUp.add(from)) {
                        message = "is already wound up into a corporation in the request";
                    }
                    if (message != null) {
                        valid = false;
                        violations.at(message, "corporations", i, "opening", "woundUpSubsidiaries", j, "corporationId");
                    }
                }
            }
            return valid;
        }

        private static boolean hasCycle(Map<CorporationId, Set<CorporationId>> payers) {
            var done = new HashSet<CorporationId>();
            for (var start : payers.keySet()) {
                if (visit(start, payers, new HashSet<>(), done)) {
                    return true;
                }
            }
            return false;
        }

        private static boolean visit(
                CorporationId id,
                Map<CorporationId, Set<CorporationId>> payers,
                Set<CorporationId> path,
                Set<CorporationId> done) {
            if (path.contains(id)) {
                return true;
            }
            if (done.contains(id)) {
                return false;
            }
            path.add(id);
            for (var payer : payers.getOrDefault(id, Set.of())) {
                if (visit(payer, payers, path, done)) {
                    return true;
                }
            }
            path.remove(id);
            done.add(id);
            return false;
        }
    }
}
