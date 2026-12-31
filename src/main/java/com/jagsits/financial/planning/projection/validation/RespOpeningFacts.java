package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.personal.registered.RespRules;
import com.jagsits.financial.planning.account.RespAccount;
import com.jagsits.financial.planning.person.ParentRelationship;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.UnionRelationship;
import com.jagsits.financial.planning.projection.ProjectionRequest;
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
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;

/**
 * An RESP's opening facts for CESR s. 4 as the law can have them: the year assisted contributions were last withdrawn
 * before the start; each beneficiary's contributions before the year of 16 not withdrawn no more than their lifetime
 * contributions, and given for one who attains 17 in the start year with lifetime contributions (their lifetime figure
 * holds the year of 16's, so it can't stand in); their years of $100 before the year of 16 given for one who attains 16
 * or 17 in the start year with contributions before the year of 16 under s. 4(1)(c)(i)'s minimum, where s.
 * 4(1)(c)(ii) decides the grant; each figure of the beneficiary's, across their plans, the same in every plan that
 * states it; and the subscriber's excess for a beneficiary (ITA s. 204.91(1)) no more than the beneficiary's lifetime
 * contributions (a share of the years' excess amounts, each of contributions made), the same in every plan of the
 * subscriber's that states it. Each of the beneficiary's figures is read as the projection reads it, from the first of
 * their plans that states it (the subscriber's excess, of the subscriber's plans for them), so a plan that leaves one
 * out is judged on another's; one that none of their plans states, where it is required, is asked of their first plan.
 */
@Documented
@Constraint(validatedBy = RespOpeningFacts.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface RespOpeningFacts {

    String message() default "invalid RESP opening";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<RespOpeningFacts, ProjectionRequest> {

        /** The opening figures that are the beneficiary's across their plans, by field. */
        private static final Map<String, Function<RespAccount, Map<PersonId, ?>>> FIGURES = Map.of(
                "lifetimeContributionsByBeneficiary", RespAccount::getLifetimeContributionsByBeneficiary,
                "contributionsBeforeYearOf16NotWithdrawnByBeneficiary",
                        RespAccount::getContributionsBeforeYearOf16NotWithdrawnByBeneficiary,
                "yearsWithMin100BeforeAge16ByBeneficiary", RespAccount::getYearsWithMin100BeforeAge16ByBeneficiary,
                "unusedCesgRoomByBeneficiary", RespAccount::getUnusedCesgRoomByBeneficiary,
                "lifetimeCesgByBeneficiary", RespAccount::getLifetimeCesgByBeneficiary,
                "lifetimeClbByBeneficiary", RespAccount::getLifetimeClbByBeneficiary,
                "eapCesgByBeneficiary", RespAccount::getEapCesgByBeneficiary,
                "recentEapsByBeneficiary", RespAccount::getRecentEapsByBeneficiary);

        private final RespRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (request.getAccounts() == null || request.findStartDate().isEmpty()) {
                return true;
            }
            Year start = Year.from(request.getStartDate());
            var violations = new Violations(context);
            var accounts = request.getAccounts();
            // Each beneficiary's plans, in the accounts' order, and the first's index.
            var plansOf = new HashMap<PersonId, List<RespAccount>>();
            var firstPlan = new HashMap<PersonId, Integer>();
            for (int i = 0; i < accounts.size(); i++) {
                if (accounts.get(i) instanceof RespAccount resp && resp.getBeneficiaryIds() != null) {
                    for (var id : resp.getBeneficiaryIds()) {
                        if (id != null) {
                            plansOf.computeIfAbsent(id, _ -> new ArrayList<>()).add(resp);
                            firstPlan.putIfAbsent(id, i);
                        }
                    }
                }
            }
            for (int i = 0; i < accounts.size(); i++) {
                if (!(accounts.get(i) instanceof RespAccount resp)) {
                    continue;
                }
                if (resp.findAssistedContributionsWithdrawnYear()
                        .filter(y -> !y.isBefore(start))
                        .isPresent()) {
                    violations.at("must be before the start year", "accounts", i, "assistedContributionsWithdrawnYear");
                }
                if (resp.getBeneficiaryIds() == null) {
                    continue;
                }
                var seenBeneficiaries = new HashSet<PersonId>();
                for (int j = 0; j < resp.getBeneficiaryIds().size(); j++) {
                    var id = resp.getBeneficiaryIds().get(j);
                    if (id != null && !seenBeneficiaries.add(id)) {
                        violations.at("lists the same beneficiary more than once", "accounts", i, "beneficiaryIds", j);
                    }
                }
                if (resp.getBeneficiaryIds().size() > 1 && !resp.isFamily()) {
                    violations.at(
                            "must be true when the plan has more than one beneficiary (ITA s. 146.1(2)(j))",
                            "accounts",
                            i,
                            "family");
                }
                if (resp.isSpecifiedPlan() && resp.isFamily()) {
                    violations.at(
                            "a specified plan cannot be a family plan (ITA s. 146.1(1))",
                            "accounts",
                            i,
                            "specifiedPlan");
                }
                var coOwner = resp.findCoOwnerId();
                if (coOwner.isPresent()
                        && resp.findOwnerId().isPresent()
                        && !validJointSubscribers(
                                request, resp.getOwnerId(), coOwner.get(), resp.getBeneficiaryIds())) {
                    violations.at(
                            "joint subscribers must be spouses or common-law partners, or former spouses who are both"
                                    + " legal parents of each beneficiary (ITA s. 146.1(1))",
                            "accounts",
                            i,
                            "coOwnerId");
                }
                if (resp.isFamily()) {
                    LocalDate opened =
                            resp.findOpenedYear().map(y -> y.atDay(1)).orElse(request.getStartDate());
                    for (int j = 0; j < resp.getBeneficiaryIds().size(); j++) {
                        var id = resp.getBeneficiaryIds().get(j);
                        if (id == null) {
                            continue;
                        }
                        var parents = parentsOf(request, id);
                        boolean connected =
                                resp.findOwnerId().map(parents::contains).orElse(true)
                                        && coOwner.map(parents::contains).orElse(true);
                        if (!connected) {
                            violations.at(
                                    "must be related by blood or adoption to each subscriber of a family plan"
                                            + " (ITA s. 146.1(2)(j)(i))",
                                    "accounts",
                                    i,
                                    "beneficiaryIds",
                                    j);
                        }
                        var dep = request.findDependant(id);
                        if (dep.isPresent()
                                && dep.get().getBirthDate() != null
                                && !dep.get().getBirthDate().plusYears(21).isAfter(opened)) {
                            violations.at(
                                    "must be under 21 when added to a family plan (ITA s. 146.1(2)(j)(iii))",
                                    "accounts",
                                    i,
                                    "beneficiaryIds",
                                    j);
                        }
                    }
                }
                for (var id : resp.getBeneficiaryIds()) {
                    if (id == null) {
                        continue;
                    }
                    var theirs = plansOf.getOrDefault(id, List.of());
                    Money made = stated(theirs, id, RespAccount::getLifetimeContributionsByBeneficiary)
                            .orElse(Money.ZERO);
                    var before16 =
                            stated(theirs, id, RespAccount::getContributionsBeforeYearOf16NotWithdrawnByBeneficiary);
                    var given = resp.getContributionsBeforeYearOf16NotWithdrawnByBeneficiary()
                            .get(id);
                    if (given != null && given.isGreaterThan(made)) {
                        violations
                                .parameter("beneficiary", id.value())
                                .at(
                                        "is more than {beneficiary}'s lifetime contributions",
                                        "accounts",
                                        i,
                                        "contributionsBeforeYearOf16NotWithdrawnByBeneficiary");
                    }
                    var excess = resp.getExcessContributionsByBeneficiary().get(id);
                    if (excess != null && excess.isGreaterThan(made)) {
                        violations
                                .parameter("beneficiary", id.value())
                                .at(
                                        "is more than {beneficiary}'s lifetime contributions",
                                        "accounts",
                                        i,
                                        "excessContributionsByBeneficiary");
                    }
                    var subscribers = theirs.stream()
                            .filter(plan -> Objects.equals(plan.getOwnerId(), resp.getOwnerId()))
                            .toList();
                    if (excess != null
                            && !stated(subscribers, id, RespAccount::getExcessContributionsByBeneficiary)
                                    .equals(Optional.of(excess))) {
                        violations
                                .parameter("beneficiary", id.value())
                                .at(
                                        "must state {beneficiary}'s as the subscriber's other plans for them do: it is"
                                                + " the subscriber's across those plans",
                                        "accounts",
                                        i,
                                        "excessContributionsByBeneficiary");
                    }
                    for (var figure : FIGURES.entrySet()) {
                        Object value = figure.getValue().apply(resp).get(id);
                        if (value != null
                                && !stated(theirs, id, figure.getValue()).equals(Optional.of(value))) {
                            violations
                                    .parameter("beneficiary", id.value())
                                    .at(
                                            "must state {beneficiary}'s as their other plans do: it is theirs across"
                                                    + " their plans",
                                            "accounts",
                                            i,
                                            figure.getKey());
                        }
                    }
                    var dependant = request.findDependant(id);
                    if (firstPlan.getOrDefault(id, -1) != i
                            || dependant.isEmpty()
                            || dependant.get().getBirthDate() == null) {
                        continue;
                    }
                    int age = start.getValue() - dependant.get().getBirthDate().getYear();
                    Money madeBefore16 = before16.orElse(made);
                    if (stated(theirs, id, RespAccount::getYearsWithMin100BeforeAge16ByBeneficiary)
                                    .isEmpty()
                            && madeBefore16.isPositive()
                            && madeBefore16.isLessThan(rules.age16And17MinCumulative())
                            && rules.age16And17Ages().contains(age)) {
                        violations
                                .parameter("beneficiary", id.value())
                                .parameter(
                                        "min",
                                        "$" + rules.age16And17MinCumulative().inWholeDollars())
                                .at(
                                        "must give {beneficiary}'s, who attains 16 or 17 in the start year with less"
                                                + " than {min} of contributions before the year of 16"
                                                + " (CESR s. 4(1)(c)(ii))",
                                        "accounts",
                                        i,
                                        "yearsWithMin100BeforeAge16ByBeneficiary");
                    }
                    if (before16.isEmpty()
                            && made.isPositive()
                            && age == rules.age16And17Ages().getLast()) {
                        violations
                                .parameter("beneficiary", id.value())
                                .at(
                                        "must give {beneficiary}'s, who attains 17 in the start year (CESR s. 4(1)(c)(i))",
                                        "accounts",
                                        i,
                                        "contributionsBeforeYearOf16NotWithdrawnByBeneficiary");
                    }
                }
            }
            return violations.none();
        }

        private static Set<PersonId> parentsOf(ProjectionRequest request, PersonId childId) {
            var explicit = new HashSet<PersonId>();
            if (request.getRelationships() != null) {
                for (var rel : request.getRelationships()) {
                    if (rel instanceof ParentRelationship pr
                            && childId.equals(pr.getChildId())
                            && pr.getParentId() != null) {
                        explicit.add(pr.getParentId());
                    }
                }
            }
            if (!explicit.isEmpty()) {
                return explicit;
            }
            var all = new HashSet<PersonId>();
            for (Taxpayer t : request.getTaxpayers()) {
                if (t.getId() != null) {
                    all.add(t.getId());
                }
            }
            return all;
        }

        private static boolean validJointSubscribers(
                ProjectionRequest request, PersonId owner, PersonId coOwner, List<PersonId> beneficiaries) {
            if (request.hasCouple()) {
                return true;
            }
            boolean formerSpouses = request.getRelationships() != null
                    && request.getRelationships().stream()
                            .anyMatch(r -> r instanceof UnionRelationship u
                                    && u.getPersonIds() != null
                                    && u.getPersonIds().contains(owner)
                                    && u.getPersonIds().contains(coOwner));
            if (!formerSpouses) {
                return false;
            }
            return beneficiaries.stream().filter(Objects::nonNull).allMatch(id -> {
                var parents = parentsOf(request, id);
                return parents.contains(owner) && parents.contains(coOwner);
            });
        }

        /** The beneficiary's figure as the first of {@code plans} that states it gives it, as the projection reads it. */
        private static <T> Optional<T> stated(
                List<RespAccount> plans,
                PersonId beneficiary,
                Function<RespAccount, ? extends Map<PersonId, ? extends T>> figures) {
            return plans.stream()
                    .<T>map(plan -> figures.apply(plan).get(beneficiary))
                    .filter(Objects::nonNull)
                    .findFirst();
        }
    }
}
