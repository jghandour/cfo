package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PolicyId;
import com.jagsits.financial.common.validation.ValidationError;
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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * What the value immediately before the death is worked from, refused together, each on its own path:
 *
 * <ul>
 *   <li>{@code atDeath.corporations}: the request's corporations, each once, any a holding passing to the spouse or a
 *       spouse trust names (of the entry's deceased), and any closed between the death and the wind-up, each a
 *       subsidiary another of them lists, no other;
 *   <li>{@code atDeath.corporations[].windUp.shareholders[].corporationId}: another of atDeath's corporations;
 *   <li>{@code atDeath.windUpYear}: the request's year, the death's, the one before or the next, the corporations'
 *       taxation year as they stood immediately before the death ending in it (at the death, or the day before a death
 *       on January 1; their {@code taxYearEnd} in it, ValidCorporations);
 *   <li>{@code lifeInsurancePolicies[].corporationId}: one of the request's corporations, or one that death's entry
 *       gives closed between the death and the wind-up (closedSince) or whose shares pass to the spouse, valued for
 *       that death alone: refused where no
 *       deceased of the holdings' value reads it (SharesAtDeathRequest.deceasedValuing);
 *   <li>{@code lifeInsurancePolicies[].atDeaths[].deceasedId}: one of the request's people who died, once, whose value
 *       reads the policy's corporation;
 *   <li>{@code lifeInsurancePolicies[].lifeInsuranceId}: a Schedule 89 row of its corporation's year of the death
 *       as one of the holdings' deceased's value reads it (their atDeaths entry's, else atDeath's, else the request's,
 *       or the preceding year of the death that one opens with), no other policy naming it;
 *   <li>{@code lifeInsurancePolicies[].fairMarketValue}: required on a policy in force immediately before the death of
 *       a deceased of the holdings other than its insured that notAtArmsLengthWith doesn't name, which s. 70(5.3)
 *       doesn't reach for them (SharesAtDeathRequest.valuesAtFairMarketValue), refused on any other: s. 70(5.3) values
 *       those at their cash surrender value, and a policy paid out on another's earlier death is its proceeds, in the
 *       corporation's cash;
 *   <li>{@code lifeInsurancePolicies[].insuredDateOfDeath}: required on a policy whose proceeds were received in the
 *       year on the death of an insured not of the request, refused on any other;
 *   <li>{@code lifeInsurancePolicies[].notAtArmsLengthWith}: the request's deceased, the insured not among them;
 *   <li>{@code lifeInsurancePolicies[].adjustedCostBasis}: required on a policy in force immediately before a death of
 *       the holdings, with a cash surrender value or none, which the value's wind-up disposes of (its cost amount
 *       distributed to a parent under s. 88(1), s. 88(1)(a)(iii); else s. 148(7), (1)), refused on one paid out before
 *       each of them.
 * </ul>
 */
@Documented
@Constraint(validatedBy = PoliciesAtDeath.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface PoliciesAtDeath {

    String message() default
            "must be one of the request's corporations, or one its atDeath or atDeaths entry gives: closed between a"
                    + " death and the wind-up, or whose shares pass to the spouse";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<PoliciesAtDeath, SharesAtDeathRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(SharesAtDeathRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getCorporations() == null || !request.givesWhatItsReadingsRead()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            Set<CorporationId> ids = ids(request.getCorporations());
            Set<PersonId> died = new HashSet<>();
            request.getFinalReturns().getPeople().stream()
                    .filter(p -> p.findDateOfDeath().isPresent())
                    .map(p -> p.getId())
                    .forEach(died::add);
            var deathsNamed = new HashSet<PersonId>();
            var policyholders = new HashSet<>(ids);
            for (var given : request.atDeathsGiven().entrySet()) {
                String path = given.getKey();
                var atDeath = given.getValue();
                boolean entry = !path.equals("atDeath.");
                var deceased = atDeath.findDeceasedId().orElse(null);
                if (entry && (deceased == null || !died.contains(deceased) || !deathsNamed.add(deceased))) {
                    at(violations, path + "deceasedId", "must be one of the request's people who died, each once");
                } else if (!entry && deceased != null) {
                    at(
                            violations,
                            path + "deceasedId",
                            "must be left out: atDeath is every death's, atDeaths[] a particular one's");
                }
                var valued = new HashSet<>(ids);
                valued.addAll(toTheSpouse(request, entry ? deceased : null));
                if (atDeath.getCorporations() != null
                        && !atDeath.getCorporations().isEmpty()) {
                    var years = atDeath.getCorporations();
                    var standing = ids(years);
                    if (!standing.containsAll(ids)
                            || years.size() != standing.size()
                            || !closedSince(years, valued)
                                    .containsAll(standing.stream()
                                            .filter(id -> !valued.contains(id))
                                            .toList())) {
                        at(
                                violations,
                                path + "corporations",
                                "must be the request's corporations, each once as it stood immediately before the"
                                        + " death, any a holding passing to the spouse names, and any closed since,"
                                        + " each a subsidiary another of them lists");
                    }
                }
                if (atDeath.getCorporations() != null) {
                    knownShareholders(atDeath.getCorporations(), path, violations);
                    policyholders.addAll(closedSince(atDeath.getCorporations(), valued));
                    // A corporation whose shares pass to the spouse holds its policies as it stood, for their value.
                    ids(atDeath.getCorporations()).stream()
                            .filter(valued::contains)
                            .forEach(policyholders::add);
                }
                var deathYear = request.findYear();
                if (atDeath.getWindUpYear() != null
                        && deathYear.isPresent()
                        && (atDeath.getWindUpYear().isBefore(deathYear.get().minusYears(1))
                                || atDeath.getWindUpYear()
                                        .isAfter(deathYear.get().plusYears(1)))) {
                    at(
                            violations,
                            path + "windUpYear",
                            "must be the year of the death, the one before or the next: the corporations' taxation"
                                    + " year as they stood immediately before the death ends in it");
                }
            }
            var policies = request.getLifeInsurancePolicies();
            if (policies == null) {
                return violations.none();
            }
            var named = new HashSet<Map.Entry<CorporationId, PolicyId>>();
            for (int i = 0; i < policies.size(); i++) {
                var policy = policies.get(i);
                if (policy == null) {
                    continue;
                }
                if (policy.getCorporationId() != null && !policyholders.contains(policy.getCorporationId())) {
                    violation(violations, context.getDefaultConstraintMessageTemplate(), i, "corporationId");
                } else if (policy.getCorporationId() != null
                        && request.deceasedOfTheHoldings().findAny().isPresent()
                        && request.deceasedValuing(policy).findAny().isEmpty()) {
                    // A corporation closed between a death and the wind-up stands only on that death's entry: where
                    // no holdings' deceased is that one, no value reads the policy, and nothing would take its figures.
                    violation(
                            violations,
                            "must be a corporation whose value immediately before a death of the holdings reads it: one"
                                    + " of the request's corporations, or one closed between a death and the wind-up"
                                    + " that the entry of a deceased of the holdings gives",
                            i,
                            "corporationId");
                    continue;
                }
                // A row is one policy's receipt: a second policy naming it would take its proceeds out again.
                if (policy.getCorporationId() != null
                        && policy.findLifeInsuranceId()
                                .filter(id -> !named.add(Map.entry(policy.getCorporationId(), id)))
                                .isPresent()) {
                    violation(violations, "must name a row no other policy names", i, "lifeInsuranceId");
                    continue;
                }
                if (policy.findLifeInsuranceId().isPresent()
                        && request.receipts(policy).noneMatch(Optional::isPresent)) {
                    violation(
                            violations,
                            "must name a Schedule 89 row (lifeInsurance[].id) of its corporation's year of the death as"
                                    + " a deceased's value reads it: their atDeaths entry's, else atDeath's, else"
                                    + " corporations' (or the preceding year of the death they open with)",
                            i,
                            "lifeInsuranceId");
                    continue;
                }
                if (policy.getInsuredId() == null) {
                    continue;
                }
                boolean outside = !request.insuredOfTheRequest(policy);
                boolean received = request.proceedsReceived(policy);
                if (outside && received && policy.findInsuredDateOfDeath().isEmpty()) {
                    violation(
                            violations,
                            "must be given for a policy whose proceeds were received in the year on the death of an"
                                    + " insured not of the request: whether it was in force immediately before the"
                                    + " death turns on it",
                            i,
                            "insuredDateOfDeath");
                } else if ((!outside || !received)
                        && policy.findInsuredDateOfDeath().isPresent()) {
                    violation(
                            violations,
                            "must be left out: the insured's final return gives their date of death, or no proceeds"
                                    + " were received under the policy in the year",
                            i,
                            "insuredDateOfDeath");
                }
                atDeaths(request, policy, died, i, violations);
                var deceased = request.deceasedValuing(policy).toList();
                if (deceased.isEmpty()) {
                    // No holdings' deceased to value the policy for: holdings' own constraints say what's wrong, or
                    // its corporation stands only at a death the holdings don't value.
                    continue;
                }
                boolean inForce = request.inForceAtAHoldingsDeath(policy);
                if (deceased.stream()
                        .anyMatch(d -> request.inForceAtTheDeathOf(policy, d)
                                && policy.adjustedCostBasisAt(d).isEmpty())) {
                    violation(
                            violations,
                            "must be given for a policy in force, with a cash surrender value or none: the value's"
                                    + " wind-up disposes of it (s. 88(1)(a)(iii), 148(7), (1))",
                            i,
                            "adjustedCostBasis");
                } else if (!inForce && policy.findAdjustedCostBasis().isPresent()) {
                    violation(
                            violations,
                            "must be left out: the policy was paid out before the death",
                            i,
                            "adjustedCostBasis");
                }
                if (policy.getNotAtArmsLengthWith() != null
                        && policy.getNotAtArmsLengthWith().stream()
                                .anyMatch(id -> !died.contains(id) || id.equals(policy.getInsuredId()))) {
                    violation(
                            violations,
                            "must be the request's deceased, the insured not among them",
                            i,
                            "notAtArmsLengthWith");
                    continue;
                }
                boolean needed = request.valuesAtFairMarketValue(policy);
                if (deceased.stream()
                        .anyMatch(d -> request.valuesAtFairMarketValueAt(policy, d)
                                && policy.fairMarketValueAt(d).isEmpty())) {
                    violation(
                            violations,
                            "must be given for a policy in force that s. 70(5.3) doesn't reach for a deceased of the"
                                    + " holdings (its insured at arm's length with them)",
                            i,
                            "fairMarketValue");
                } else if (!needed && policy.findFairMarketValue().isPresent()) {
                    violation(
                            violations,
                            "must be left out: s. 70(5.3) values the policy at its cash surrender value, or it was paid"
                                    + " out before the death",
                            i,
                            "fairMarketValue");
                }
                // Worth at least what its surrender pays (s. 148(9) "value"): whoever holds it can surrender it. Each
                // death's value against its cash surrender value then, at a death whose value reads it (s. 70(5.3)
                // not reaching the policy for that deceased): where it does, no fair market value is read then.
                if (policy.findFairMarketValue().isPresent()
                        && deceased.stream()
                                .anyMatch(d -> request.valuesAtFairMarketValueAt(policy, d)
                                        && !entryGivesFairMarketValue(policy, d)
                                        && belowItsCashSurrenderValue(policy, d))) {
                    violation(violations, BELOW_CASH_SURRENDER_VALUE, i, "fairMarketValue");
                }
                atDeathsFigures(request, policy, i, violations);
            }
            return violations.none();
        }

        /**
         * Each corporation's wind-up shareholders another of {@code corporations}, as the request's own are another of
         * its corporations (KnownOtherHoldings' holderCorporationId).
         */
        @SuppressWarnings("ConstantValue")
        private static void knownShareholders(List<CorporateTaxYear> corporations, String path, Violations violations) {
            var ids = ids(corporations);
            for (int k = 0; k < corporations.size(); k++) {
                var c = corporations.get(k);
                var windUp = c == null ? null : c.findWindUp().orElse(null);
                if (windUp == null || windUp.getShareholders() == null) {
                    continue;
                }
                var shareholders = windUp.getShareholders();
                for (int j = 0; j < shareholders.size(); j++) {
                    var holder = shareholders.get(j) == null
                            ? null
                            : shareholders.get(j).getCorporationId();
                    if (holder != null && (!ids.contains(holder) || holder.equals(c.getId()))) {
                        violations.at(ValidationError.of(
                                path + "corporations[" + k + "].windUp.shareholders[" + j + "].corporationId",
                                "must be another of atDeath's corporations"));
                    }
                }
            }
        }

        /**
         * Each of the policy's atDeaths a deceased of the request, once each, whose value immediately before their death
         * reads the policy's corporation (SharesAtDeathRequest.deceasedValuing): another's figures nothing takes.
         */
        @SuppressWarnings("ConstantValue")
        private static void atDeaths(
                SharesAtDeathRequest request,
                SharesAtDeathCalculator.LifeInsurancePolicy policy,
                Set<PersonId> died,
                int index,
                Violations violations) {
            if (policy.getAtDeaths() == null) {
                return;
            }
            var seen = new HashSet<PersonId>();
            // No holdings' deceased: the holdings' own constraints say what's wrong.
            boolean holdings = request.deceasedOfTheHoldings().findAny().isPresent();
            var valuing = request.deceasedValuing(policy).toList();
            for (int j = 0; j < policy.getAtDeaths().size(); j++) {
                var entry = policy.getAtDeaths().get(j);
                if (entry == null || entry.getDeceasedId() == null) {
                    continue;
                }
                if (!died.contains(entry.getDeceasedId()) || !seen.add(entry.getDeceasedId())) {
                    entryViolation(
                            violations,
                            "must be one of the request's people who died, each once",
                            index,
                            j,
                            "deceasedId");
                } else if (holdings && !valuing.contains(entry.getDeceasedId())) {
                    entryViolation(
                            violations,
                            "must be a deceased of the holdings whose value immediately before their death reads the"
                                    + " policy's corporation: no other value takes its figures",
                            index,
                            j,
                            "deceasedId");
                }
            }
        }

        /**
         * Each of the policy's atDeaths' adjusted cost basis left out where the policy isn't in force immediately before
         * that death, and its fair market value where the value then doesn't take it.
         */
        @SuppressWarnings("ConstantValue")
        private static void atDeathsFigures(
                SharesAtDeathRequest request,
                SharesAtDeathCalculator.LifeInsurancePolicy policy,
                int index,
                Violations violations) {
            if (policy.getAtDeaths() == null) {
                return;
            }
            var valuing = request.deceasedValuing(policy).toList();
            for (int j = 0; j < policy.getAtDeaths().size(); j++) {
                var entry = policy.getAtDeaths().get(j);
                // An entry for a deceased whose value doesn't read the policy is refused on its deceasedId (atDeaths).
                if (entry == null || entry.getDeceasedId() == null || !valuing.contains(entry.getDeceasedId())) {
                    continue;
                }
                var deceased = entry.getDeceasedId();
                if (entry.findAdjustedCostBasis().isPresent() && !request.inForceAtTheDeathOf(policy, deceased)) {
                    entryViolation(
                            violations,
                            "must be left out: the policy was paid out before this death",
                            index,
                            j,
                            "adjustedCostBasis");
                }
                if (entry.findFairMarketValue().isPresent()
                        && request.valuesAtFairMarketValueAt(policy, deceased)
                        && belowItsCashSurrenderValue(policy, deceased)) {
                    entryViolation(violations, BELOW_CASH_SURRENDER_VALUE, index, j, "fairMarketValue");
                }
                if (entry.findFairMarketValue().isPresent() && !request.valuesAtFairMarketValueAt(policy, deceased)) {
                    entryViolation(
                            violations,
                            "must be left out: s. 70(5.3) values the policy at its cash surrender value for this death,"
                                    + " or it was paid out before it",
                            index,
                            j,
                            "fairMarketValue");
                }
            }
        }

        /**
         * Those of {@code years} not among the request's ({@code ids}) that another of them lists as a subsidiary
         * ({@code windUp.subsidiaries[]}), each one closed between the death and the wind-up: wound up into its parent
         * before the estate's wind-up, it stood immediately before the death (s. 70(5)(a)) only as its parent's.
         */
        @SuppressWarnings("ConstantValue")
        private static Set<CorporationId> closedSince(List<CorporateTaxYear> years, Set<CorporationId> ids) {
            var listed = new HashSet<CorporationId>();
            for (var c : years) {
                var windUp = c == null ? null : c.findWindUp().orElse(null);
                if (windUp == null || windUp.getSubsidiaries() == null) {
                    continue;
                }
                windUp.getSubsidiaries().stream()
                        .filter(s -> s != null
                                && s.getCorporationId() != null
                                && !s.getCorporationId().equals(c.getId()))
                        .forEach(s -> listed.add(s.getCorporationId()));
            }
            listed.removeAll(ids);
            listed.retainAll(ids(years));
            return listed;
        }

        /**
         * The corporations of the holdings passing to the spouse or a spouse trust, of {@code deceased} (any deceased's
         * where null): not wound up, so not the request's corporations, their class valued as they stood
         * (SharesToTheSpouse).
         */
        private static Set<CorporationId> toTheSpouse(SharesAtDeathRequest request, @Nullable PersonId deceased) {
            var ids = new HashSet<CorporationId>();
            request.getHoldings().stream()
                    .filter(h ->
                            !request.passesToTheEstate(h) && (deceased == null || deceased.equals(h.getHolderId())))
                    .forEach(h -> ids.add(h.getCorporationId()));
            return ids;
        }

        private static Set<CorporationId> ids(List<CorporateTaxYear> corporations) {
            var ids = new HashSet<CorporationId>();
            corporations.stream()
                    .filter(Objects::nonNull)
                    .map(CorporateTaxYear::getId)
                    .filter(Objects::nonNull)
                    .forEach(ids::add);
            return ids;
        }

        private static void at(Violations violations, String field, String message) {
            violations.at(ValidationError.of(field, message));
        }

        private static void entryViolation(Violations violations, String message, int index, int entry, String field) {
            violations.at(message, "lifeInsurancePolicies", index, "atDeaths", entry, field);
        }

        private static final String BELOW_CASH_SURRENDER_VALUE =
                "must be at least its cash surrender value: its holder can surrender it for that (s. 148(9))";

        /** Whether its atDeaths entry for {@code deceased} gives a fair market value of its own. */
        @SuppressWarnings("ConstantValue")
        private static boolean entryGivesFairMarketValue(
                SharesAtDeathCalculator.LifeInsurancePolicy policy, PersonId deceased) {
            return policy.getAtDeaths() != null
                    && policy.getAtDeaths().stream()
                            .anyMatch(e -> e != null
                                    && deceased.equals(e.getDeceasedId())
                                    && e.findFairMarketValue().isPresent());
        }

        /** Whether its fair market value immediately before the death is less than what its surrender pays then. */
        @SuppressWarnings("ConstantValue")
        private static boolean belowItsCashSurrenderValue(
                SharesAtDeathCalculator.LifeInsurancePolicy policy, PersonId deceased) {
            Money cashSurrenderValue = policy.cashSurrenderValueAt(deceased);
            return cashSurrenderValue != null
                    && policy.fairMarketValueAt(deceased)
                            .filter(value -> value.isLessThan(cashSurrenderValue))
                            .isPresent();
        }

        private static void violation(Violations violations, String message, int index, String field) {
            violations.at(message, "lifeInsurancePolicies", index, field);
        }
    }
}
