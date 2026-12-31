package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.Subsidiary;
import com.jagsits.financial.corporate.tax.WindUpYear;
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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * The wind-ups' routes and what they are worked from, each refused with the request's other checks:
 *
 * <ul>
 *   <li>the corporations route-free where the routes are written ({@link SharesAtDeathRequest#routesWritten}): no
 *       subsidiary entry gives its {@code payoutShare} or distributes its property ({@code propertyDistributed}), the
 *       route being {@code subsidiariesWoundUp}'s and the share worked from it, so nothing given is overwritten, and
 *       no corporation gives its own {@code outsideAssociates} (they're {@code outsideAssociates[]}, never two
 *       accounts of one group's outside members);
 *   <li>{@code subsidiariesWoundUp}: each a corporation of the request, listed once, winding up into a parent of the
 *       request under s. 88(1) (90% of each class, every other share held at arm's length with it), its route not
 *       given in kind ({@code propertyDistributed} true) where another holds some of its shares (its property is
 *       distributed only to a parent holding every share: docs/model/README.md, Scope; left out, it's paid out), and
 *       no {@code subsidiaryDistributions}
 *       entry of the parent's naming it (Reg. 5301(6)'s list follows the route);
 *   <li>{@code precedingYears}: corporate tax's own rule ({@link CorporateTaxRequest#refusedPrecedingYears}) on the
 *       corporations filed for the wind-ups' year with them: each a year before it, within three, once, with none of
 *       its own, and no corporation giving {@code futureTaxConsequences} beside them;
 *   <li>{@code outsideAssociates}: each none of the request's corporations, listed once, in a group some corporation
 *       of the request files with.
 * </ul>
 */
@Documented
@Constraint(validatedBy = RoutesOfTheWindUps.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface RoutesOfTheWindUps {

    String message() default "must be valid routes of the wind-ups";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<RoutesOfTheWindUps, SharesAtDeathRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(SharesAtDeathRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.getCorporations() == null
                    || request.getSubsidiariesWoundUp() == null
                    || request.getPrecedingYears() == null
                    || request.getOutsideAssociates() == null
                    || !request.givesItsCorporations()
                    || !request.givesItsElections()) {
                return true;
            }
            var errors = new ArrayList<ValidationError>();
            if (request.routesWritten()) {
                var corporations = indexes(request.getCorporations());
                routeFree(request.getCorporations(), "", errors);
                routes(request, corporations, errors);
                request.findWindUpYear()
                        .or(request::findYear)
                        .ifPresent(year -> precedingYears(
                                request.getCorporations(), year, request.getPrecedingYears(), "", errors));
                outsideAssociates(request.getCorporations(), request.getOutsideAssociates(), "", errors);
            }
            // The corporations as they stood at the death are always wound up route-free, for the value.
            request.atDeathsGiven().forEach((path, at) -> {
                if (at.getCorporations() != null
                        && at.getPrecedingYears() != null
                        && at.getOutsideAssociates() != null) {
                    routeFree(at.getCorporations(), path, errors);
                    if (at.getWindUpYear() != null) {
                        precedingYears(at.getCorporations(), at.getWindUpYear(), at.getPrecedingYears(), path, errors);
                    }
                    outsideAssociates(at.getCorporations(), at.getOutsideAssociates(), path, errors);
                }
            });
            if (errors.isEmpty()) {
                return true;
            }
            var violations = new Violations(context);
            errors.forEach(e -> violations.parameter("message", e.message()).at("{message}", e.field()));
            return false;
        }

        private static void routes(
                SharesAtDeathRequest request, Map<CorporationId, Integer> corporations, List<ValidationError> errors) {
            var seen = new HashSet<CorporationId>();
            var listed = request.getSubsidiariesWoundUp();
            for (int i = 0; i < listed.size(); i++) {
                var entry = listed.get(i);
                if (entry == null || entry.getCorporationId() == null) {
                    continue;
                }
                var at = "subsidiariesWoundUp[" + i + "].corporationId";
                var id = entry.getCorporationId();
                if (!corporations.containsKey(id)) {
                    errors.add(ValidationError.of(at, "must be one of the request's corporations"));
                    continue;
                }
                if (!seen.add(id)) {
                    errors.add(ValidationError.of(at, "must be listed once"));
                    continue;
                }
                // Its shares not given whole, @NotNull names what's missing: no parent can be read from them.
                if (!request.getCorporations()
                        .get(getRequired(corporations, id))
                        .findWindUp()
                        .map(WindUpYear::sharesGiven)
                        .orElse(true)) {
                    continue;
                }
                var parent = parentOf(request, id);
                if (parent.isEmpty()) {
                    errors.add(ValidationError.of(at, "must wind up into a parent of the request under s. 88(1)"));
                    continue;
                }
                // Not given, the route is chosen among those it can take, paid out where another holds shares.
                if (!everyShare(request, id, parent.get())
                        && entry.findPropertyDistributed().orElse(false)) {
                    errors.add(ValidationError.of(
                            "subsidiariesWoundUp[" + i + "].propertyDistributed",
                            "must be false where another holds some of the subsidiary's shares: its property is"
                                    + " distributed only to a parent holding every share (s. 88(1);"
                                    + " docs/model/README.md, Scope)"));
                    continue;
                }
                routeFixed(request, i, entry, getRequired(corporations, id), errors);
                int p = getRequired(corporations, parent.get());
                var parentYear = request.getCorporations().get(p);
                var distributions = parentYear.getSubsidiaryDistributions();
                for (int j = 0; j < distributions.size(); j++) {
                    if (id.equals(distributions.get(j).getCorporationId())) {
                        errors.add(ValidationError.of(
                                "corporations[" + p + "].subsidiaryDistributions[" + j + "]",
                                "must not name a subsidiary subsidiariesWoundUp lists: its list follows the route"));
                    }
                }
            }
        }

        /**
         * A listed subsidiary's route against what fixes it (SharesAtDeathRequest.findRouteFixed): the parent's bump for
         * it (in kind) and its own payout elections (not in kind, paying out before the winding-up) not both given,
         * neither against a route given the other way; its payout elections not beside its {@code
         * distributedOnWindingUp} (no route takes them); and in kind not given beside it, as corporate tax refuses the
         * two together.
         */
        private static void routeFixed(
                SharesAtDeathRequest request,
                int i,
                SharesAtDeathCalculator.SubsidiaryWoundUp entry,
                int k,
                List<ValidationError> errors) {
            var at = "subsidiariesWoundUp[" + i + "]";
            var id = entry.getCorporationId();
            boolean inKind = request.bumpElected(id);
            boolean notInKind = request.payoutElected(id);
            boolean sold = request.getCorporations()
                    .get(k)
                    .findWindUp()
                    .map(WindUpYear::isDistributedOnWindingUp)
                    .orElse(false);
            var given = entry.findPropertyDistributed();
            if (inKind && notInKind) {
                errors.add(ValidationError.of(
                        at,
                        "must not have both its parent's bumpDesignated (in kind) and its own fundsDistributed,"
                                + " capitalDividendElected or eligibleDividendDesignated (paid out before the"
                                + " winding-up) given, in windUpElections or the corporations: no route takes both"));
            } else if (inKind && given.filter(route -> !route).isPresent()) {
                errors.add(ValidationError.of(
                        at + ".propertyDistributed",
                        "must not be false with its parent's bumpDesignated given, in windUpElections or the"
                                + " corporations: only in kind takes it"));
            } else if (notInKind && given.filter(route -> route).isPresent()) {
                errors.add(ValidationError.of(
                        at + ".propertyDistributed",
                        "must not be true with its own payout elections given, in windUpElections or the corporations:"
                                + " only paying out before the winding-up takes them"));
            }
            if (notInKind && sold) {
                errors.add(ValidationError.of(
                        at,
                        "must not have its own payout elections given, in windUpElections or the corporations, beside"
                                + " its distributedOnWindingUp: no route takes them"));
            }
            if (sold && given.filter(route -> route).isPresent()) {
                errors.add(ValidationError.of(
                        at + ".propertyDistributed",
                        "must not be true beside its distributedOnWindingUp: its property is distributed in kind or"
                                + " sold, not both"));
            }
        }

        /**
         * Each corporation of {@code years} (at {@code prefix}) route-free, its outside associates the list beside it;
         * each subsidiary entry route-free: what the routes write (its {@code payoutShare}, and {@code
         * propertyDistributed} from {@code subsidiariesWoundUp}) is left out, never given to be overwritten.
         */
        private static void routeFree(List<CorporateTaxYear> years, String prefix, List<ValidationError> errors) {
            String where = prefix.isEmpty()
                    ? "where the routes are written"
                    : "in " + prefix.substring(0, prefix.length() - 1) + ", wound up route-free for the value";
            String whereShares = prefix.isEmpty()
                    ? where + " (subsidiariesWoundUp, precedingYears, outsideAssociates or a payoutShare left out)"
                    : where;
            for (int k = 0; k < years.size(); k++) {
                if (years.get(k) != null && years.get(k).findOutsideAssociates().isPresent()) {
                    errors.add(ValidationError.of(
                            prefix + "corporations[" + k + "].outsideAssociates",
                            "must be left out " + where + ": the associates outside the request go in " + prefix
                                    + "outsideAssociates[], and the request's own outside a wind-up's group are taken"
                                    + " from their years"));
                }
                var windUp = Optional.ofNullable(years.get(k)).flatMap(CorporateTaxYear::findWindUp);
                if (windUp.isEmpty() || windUp.get().getSubsidiaries() == null) {
                    continue;
                }
                var subsidiaries = windUp.get().getSubsidiaries();
                for (int j = 0; j < subsidiaries.size(); j++) {
                    var entry = subsidiaries.get(j);
                    if (entry == null) {
                        continue;
                    }
                    var at = prefix + "corporations[" + k + "].windUp.subsidiaries[" + j + "].";
                    if (entry.findPayoutShare().isPresent()) {
                        errors.add(ValidationError.of(
                                at + "payoutShare",
                                "must be left out " + whereShares
                                        + ": the calculator works it from the subsidiary's own" + " wind-up"));
                    }
                    if (entry.findShares().isPresent()) {
                        errors.add(ValidationError.of(
                                at + "shares",
                                "must be left out " + whereShares
                                        + ": the calculator works it from the subsidiary's own" + " wind-up"));
                    }
                    if (entry.findIssuedShares().isPresent()) {
                        errors.add(ValidationError.of(
                                at + "issuedShares",
                                "must be left out " + whereShares
                                        + ": the calculator works it from the subsidiary's own" + " wind-up"));
                    }
                    if (entry.isPropertyDistributed()) {
                        errors.add(ValidationError.of(
                                at + "propertyDistributed",
                                "must be false " + where + ": the route goes in subsidiariesWoundUp[]"));
                    }
                }
            }
        }

        /** Whether {@code parent} holds every issued share of the request's {@code id}. */
        private static boolean everyShare(SharesAtDeathRequest request, CorporationId id, CorporationId parent) {
            return request.getCorporations().stream()
                    .filter(Objects::nonNull)
                    .filter(c -> id.equals(c.getId()))
                    .flatMap(c -> c.findWindUp().stream())
                    .allMatch(w -> w.heldWhollyBy(parent));
        }

        /**
         * The parent of the request {@code id} winds up into under s. 88(1) (90% of each class, every other share
         * held at arm's length with it).
         */
        private static Optional<CorporationId> parentOf(SharesAtDeathRequest request, CorporationId id) {
            return request.getCorporations().stream()
                    .filter(Objects::nonNull)
                    .filter(c -> id.equals(c.getId()))
                    .findFirst()
                    .flatMap(CorporateTaxYear::findWindUp)
                    .filter(WindUpYear::sharesGiven)
                    .flatMap(WindUpYear::parent)
                    .filter(parent -> request.getCorporations().stream()
                            .filter(Objects::nonNull)
                            .filter(c -> parent.equals(c.getId()))
                            .flatMap(c -> c.findWindUp().stream())
                            .flatMap(w -> w.getSubsidiaries().stream())
                            .map(Subsidiary::getCorporationId)
                            .anyMatch(id::equals));
        }

        /** Corporate tax's own preceding-years rule, the corporations filed for the wind-ups' year with them. */
        private static void precedingYears(
                List<CorporateTaxYear> years,
                Year year,
                List<CorporateTaxRequest> preceding,
                String prefix,
                List<ValidationError> errors) {
            CorporateTaxRequest.refusedPrecedingYears(years, year, preceding, "the year the corporations wind up in")
                    .stream()
                    .map(e -> e.withField(prefix + e.field()))
                    .forEach(errors::add);
        }

        private static Map<CorporationId, Integer> indexes(List<CorporateTaxYear> years) {
            var corporations = new LinkedHashMap<CorporationId, Integer>();
            for (int k = 0; k < years.size(); k++) {
                var c = years.get(k);
                if (c != null && c.getId() != null) {
                    corporations.putIfAbsent(c.getId(), k);
                }
            }
            return corporations;
        }

        private static void outsideAssociates(
                List<CorporateTaxYear> years,
                List<SharesAtDeathCalculator.OutsideAssociate> outside,
                String prefix,
                List<ValidationError> errors) {
            var corporations = indexes(years);
            var groups = new HashSet<String>();
            years.stream()
                    .filter(Objects::nonNull)
                    .map(CorporateTaxYear::getAssociatedGroup)
                    .filter(Objects::nonNull)
                    .forEach(groups::add);
            var seen = new HashSet<CorporationId>();
            for (int i = 0; i < outside.size(); i++) {
                var entry = outside.get(i);
                if (entry == null) {
                    continue;
                }
                var at = prefix + "outsideAssociates[" + i + "]";
                if (entry.getCorporationId() != null) {
                    if (corporations.containsKey(entry.getCorporationId())) {
                        errors.add(ValidationError.of(
                                at + ".corporationId", "must be none of the request's corporations"));
                    } else if (!seen.add(entry.getCorporationId())) {
                        errors.add(ValidationError.of(at + ".corporationId", "must be listed once"));
                    }
                }
                if (entry.getAssociatedGroup() != null && !groups.contains(entry.getAssociatedGroup())) {
                    errors.add(ValidationError.of(
                            at + ".associatedGroup", "must be a group some corporation of the request files with"));
                }
            }
        }

        private static int getRequired(Map<CorporationId, Integer> map, CorporationId id) {
            return Objects.requireNonNull(map.get(id));
        }
    }
}
