package com.jagsits.financial.personal.attribution;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * Every holding can share its figures (a weight positive; its propertysParts at least one, each a part's name, once),
 * and stands where a figure is of one: an earning takes neither a holding nor a direct loan through a trust (there it
 * is the recipient's own income from the trust, s. 74.3(1)(a)(i), (b)(i), and a loan is on lentOrTransferredProperty);
 * what another's attribution already deemed theirs of an earning is part of the property's part of it; and a part of s.
 * 75(2)'s income or loss that gives neither its share nor its own holding is of its property's
 * holdingOfIncomesAndGains. Each reported on its field.
 */
@Documented
@Constraint(validatedBy = Holdings.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface Holdings {

    /** Unused: each violation carries its own. */
    String message() default "";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<Holdings, SpousalAttributionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(SpousalAttributionRequest request, ConstraintValidatorContext context) {
            if (request == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var trust = request.findTrust().orElse(null);
            var earnings = request.getEarnings();
            if (earnings != null) {
                for (int i = 0; i < earnings.size(); i++) {
                    earned(earnings.get(i), i, trust != null, violations);
                }
            }
            if (trust != null) {
                holding(
                        trust.findHoldingOfGainsAndLosses().orElse(null),
                        violations,
                        "trust",
                        "holdingOfGainsAndLosses");
                var property = trust.getLentOrTransferredProperty();
                if (property != null) {
                    for (int i = 0; i < property.size(); i++) {
                        contributed(property.get(i), i, violations);
                    }
                    oneHolding(property, violations);
                }
            }
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        private static void earned(
                SpousalAttributionRequest.@Nullable Earned earned, int i, boolean throughTrust, Violations violations) {
            if (earned == null) {
                return;
            }
            var holding = earned.findHolding().orElse(null);
            if (holding != null && throughTrust) {
                violations.at(
                        "through a trust an earning is the recipient's own income from it", "earnings", i, "holding");
            } else {
                holding(holding, violations, "earnings", i, "holding");
            }
            if (throughTrust && earned.findLoan().isPresent()) {
                violations.at(
                        "through a trust a loan is on the trust's lentOrTransferredProperty", "earnings", i, "loan");
            }
            var amounts = earned.getAmounts();
            var anothers = earned.getDeemedAnothersIncome();
            if (amounts == null || anothers == null) {
                return;
            }
            var propertys = holding != null && !throughTrust && holding.isWellFormed()
                    ? holding.propertysPart(amounts)
                    : amounts;
            if (!partOf(anothers, propertys)) {
                violations.at(
                        "a line of deemedAnothersIncome is negative or more than the property's part of the earning's",
                        "earnings",
                        i,
                        "deemedAnothersIncome");
            }
        }

        @SuppressWarnings("ConstantValue")
        private static void contributed(
                SpousalAttributionRequest.@Nullable Contributed p, int i, Violations violations) {
            if (p == null) {
                return;
            }
            Object[] at = {"trust", "lentOrTransferredProperty", i};
            holding(p.findHolding().orElse(null), violations, path(at, "holding"));
            var ofIncomesAndGains = p.findHoldingOfIncomesAndGains().orElse(null);
            holding(ofIncomesAndGains, violations, path(at, "holdingOfIncomesAndGains"));
            received(p.getEligibleDividendsReceived(), "eligibleDividendsReceived", at, violations);
            received(p.getNonEligibleDividendsReceived(), "nonEligibleDividendsReceived", at, violations);
            boolean leftOut = incomesOrLosses(p.getIncomesOrLosses(), "incomesOrLosses", at, violations);
            leftOut |= incomesOrLosses(p.getCapitalGainsOrLosses(), "capitalGainsOrLosses", at, violations);
            if (leftOut && ofIncomesAndGains == null) {
                violations.at(
                        "a part's fromPropertyShare is left out without its property's holdingOfIncomesAndGains",
                        path(at, "holdingOfIncomesAndGains"));
            }
        }

        /**
         * The properties' holdingOfIncomesAndGains are the trust's one holding (s. 75(2)'s, every contribution that
         * bought it): each the first's parts, no part two properties' own, and once one property gives it, every
         * property held on s. 75(2)'s conditions gives it (holdingShareReached counts each one's contribution).
         */
        @SuppressWarnings("ConstantValue")
        private static void oneHolding(List<SpousalAttributionRequest.Contributed> property, Violations violations) {
            boolean given = property.stream()
                    .anyMatch(p -> p != null && p.findHoldingOfIncomesAndGains().isPresent());
            SpousalAttributionRequest.Holding first = null;
            var owned = new HashSet<String>();
            for (int i = 0; i < property.size(); i++) {
                var p = property.get(i);
                Object[] at = {"trust", "lentOrTransferredProperty", i, "holdingOfIncomesAndGains"};
                var holding =
                        p == null ? null : p.findHoldingOfIncomesAndGains().orElse(null);
                if (given && p != null && holding == null && p.heldOnSubsection75Point2Conditions()) {
                    violations.at(
                            "a property held on s. 75(2)'s conditions gives the trust's holdingOfIncomesAndGains"
                                    + " where another does",
                            at);
                }
                if (holding == null || !holding.isWellFormed()) {
                    continue;
                }
                if (first == null) {
                    first = holding;
                } else if (!holding.hasThePartsOf(first)) {
                    violations.at(
                            "the properties' holdingOfIncomesAndGains are the trust's one holding: its parts differ"
                                    + " from the first's",
                            path(at, "parts"));
                }
                if (!holding.getPropertysParts().stream().allMatch(owned::add)) {
                    violations.at("a propertysPart is another property's own too", path(at, "propertysParts"));
                }
            }
        }

        /** Each part's own holding; whether a part is of its property's holdingOfIncomesAndGains (ofTheOneHolding). */
        @SuppressWarnings("ConstantValue")
        private static boolean incomesOrLosses(
                @Nullable List<SpousalAttributionRequest.IncomeOrLoss> parts,
                String list,
                Object[] at,
                Violations violations) {
            if (parts == null) {
                return false;
            }
            boolean leftOut = false;
            for (int j = 0; j < parts.size(); j++) {
                var part = parts.get(j);
                if (part != null) {
                    holding(part.findHolding().orElse(null), violations, path(at, list, j, "holding"));
                    leftOut |= part.ofTheOneHolding();
                }
            }
            return leftOut;
        }

        @SuppressWarnings("ConstantValue")
        private static void received(
                @Nullable List<SpousalAttributionRequest.DividendReceived> received,
                String list,
                Object[] at,
                Violations violations) {
            if (received == null) {
                return;
            }
            for (int k = 0; k < received.size(); k++) {
                var r = received.get(k);
                if (r != null) {
                    holding(r.getHolding(), violations, path(at, list, k, "holding"));
                }
            }
        }

        private static void holding(
                SpousalAttributionRequest.@Nullable Holding holding, Violations violations, Object... at) {
            if (holding == null) {
                return;
            }
            if (!holding.weighed()) {
                violations.at("a holding's parts are all nil", path(at, "parts"));
            }
            if (!holding.propertysPartsOfTheParts()) {
                violations.at(
                        "propertysParts name none of parts, one not among them, or one twice",
                        path(at, "propertysParts"));
            }
        }

        /** Each line at least nil and at most the earning's. */
        @SuppressWarnings("ConstantValue")
        private static boolean partOf(PropertyIncome part, PropertyIncome whole) {
            List<Function<PropertyIncome, Money>> lines = List.of(
                    PropertyIncome::getInterestAndInvestmentIncome,
                    PropertyIncome::getEligibleDividends,
                    PropertyIncome::getNonEligibleDividends,
                    PropertyIncome::getForeignNonBusinessIncome,
                    PropertyIncome::getForeignNonBusinessTaxPaid,
                    PropertyIncome::getCarryingCharges,
                    PropertyIncome::getSharesGainOrLoss,
                    PropertyIncome::getBondsGainOrLoss,
                    PropertyIncome::getTrustCapitalGains);
            for (var line : lines) {
                Money p = line.apply(part);
                Money w = line.apply(whole);
                if (p != null && w != null && !p.isZero() && (p.isNegative() || p.isGreaterThan(w))) {
                    return false;
                }
            }
            return true;
        }

        private static Object[] path(Object[] at, Object... more) {
            var all = new ArrayList<>(List.of(at));
            all.addAll(List.of(more));
            return all.toArray();
        }
    }
}
