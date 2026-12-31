package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.personal.registered.RrspRules;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.household.drawdown.LifConversionRule;
import com.jagsits.financial.planning.household.drawdown.RrifConversionRule;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Person;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.Clock;
import java.time.LocalDate;
import java.time.Year;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Objects;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * A RRIF conversion names an RRSP-family account and a LIF conversion a locked-in one, each account in at most one
 * rule, its converts (and a LIF's smallBalanceFrom) a date the account can follow (checkDate): a conversion year no
 * later than the RRSP maturity rules allow (reference/registered/rrsp.json: RRSPs end the year the owner turns 71)
 * where the request says the year, and no conversion waiting on itself. A LIF conversion's unlockTo is an RRSP of the
 * account's owner.
 */
@Documented
@Constraint(validatedBy = ValidConversions.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface ValidConversions {

    String message() default "must be an account id";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<ValidConversions, ProjectionRequest> {

        private static final int ADULT = 18;
        private static final int OLDEST = 120;

        @Builder(toBuilder = true)
        private record ConversionContext(Violations violations, ProjectionRequest request, Account account, int index) {

            ConversionContext {
                requireNonNull(violations);
                requireNonNull(request);
                requireNonNull(account);
            }
        }

        private final RrspRules rules;
        private final Clock clock;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (request.getDrawdown() == null) {
                return true;
            }
            var violations = new Violations(context);
            var conversions = request.getDrawdown().getConversions();
            var converted = new HashSet<AccountId>();
            // The conversions that follow another's, and their rules' rows.
            var waitsOn = new HashMap<AccountId, AccountId>();
            var rows = new LinkedHashMap<AccountId, Integer>();
            for (int i = 0; i < conversions.size(); i++) {
                var rule = conversions.get(i);
                if (rule == null || rule.getAccountId() == null) {
                    continue;
                }
                var id = rule.getAccountId();
                var account = request.getAccounts().stream()
                        .filter(x -> x != null && id.equals(x.getId()))
                        .findFirst();
                String problem = account.isEmpty()
                        ? violations.defaultMessage()
                        : switch (rule) {
                            case RrifConversionRule _ ->
                                account.get().becomesRrif() ? null : "{id} isn't an RRSP, spousal RRSP or group RRSP";
                            case LifConversionRule _ -> account.get().lockedIn() ? null : "{id} isn't a LIRA or LIF";
                        };
                if (problem == null && !converted.add(id)) {
                    problem = "{id} has more than one conversion rule";
                }
                if (problem != null) {
                    violations.parameter("id", id.value()).at(problem, "drawdown", "conversions", i, "accountId");
                    continue;
                }
                var owner = account.get();
                var ruleContext = ConversionContext.builder()
                        .violations(violations)
                        .request(request)
                        .account(owner)
                        .index(i)
                        .build();
                checkDate(ruleContext, rule.getConverts(), true, "converts");
                switch (rule.getConverts() == null ? null : rule.getConverts().followed()) {
                    case PlanDate.Conversion follows
                    when follows.getAccountId() != null -> {
                        waitsOn.put(id, follows.getAccountId());
                        rows.put(id, i);
                    }
                    case null, default -> {}
                }
                switch (rule) {
                    case LifConversionRule lif -> {
                        checkDate(ruleContext, lif.getSmallBalanceFrom(), false, "smallBalanceFrom");
                        checkDate(
                                ruleContext,
                                lif.getShortenedLifeExpectancyFrom(),
                                false,
                                "shortenedLifeExpectancyFrom");
                        checkDate(ruleContext, lif.getNonResidencyFrom(), false, "nonResidencyFrom");
                        checkUnlockTo(violations, request, lif, owner, i);
                        checkNonResidency(violations, request, lif, owner, i);
                    }
                    case RrifConversionRule rrif
                    when rrif.isQualifyingFund() -> checkQualifyingFund(violations, request, rrif, owner, i);
                    case RrifConversionRule _ -> {}
                }
            }
            // A conversion that waits on its own, directly or through others', is never dated.
            rows.forEach((id, i) -> {
                var next = waitsOn.get(id);
                for (int step = 0; next != null && step < waitsOn.size(); step++) {
                    if (next.equals(id)) {
                        violations.at(
                                "can't wait on its own conversion",
                                "drawdown",
                                "conversions",
                                i,
                                "converts",
                                "accountId");
                        break;
                    }
                    next = waitsOn.get(next);
                }
            });
            return violations.none();
        }

        /**
         * Non-residency unlocking reads the owner's time out of Canada: refused when the plan gives them none (no
         * CEASED_TO_RESIDE period abroad not over by the plan's start: today without one, as PlanNormalizer has it).
         */
        private void checkNonResidency(
                Violations violations, ProjectionRequest request, LifConversionRule lif, Account account, int i) {
            if (!lif.isUnlockOnNonResidency()) {
                return;
            }
            boolean leaves = account.findOwnerId()
                    .flatMap(request::findTaxpayer)
                    .map(person -> person.nonResidentAtAnyTimeFrom(
                            request.findStartDate().orElseGet(() -> LocalDate.now(clock))))
                    .orElse(false);
            if (!leaves) {
                violations.at(
                        "needs the owner to cease to reside in Canada (a CEASED_TO_RESIDE period in their"
                                + " oas.periodsAbroad not over by the plan's start)",
                        "drawdown",
                        "conversions",
                        i,
                        "unlockOnNonResidency");
            }
        }

        /**
         * Not at the owner's own death or after it (the account is settled then). A conversion (`converting`) doesn't
         * follow a closing (closings are dated after the conversions), and a date or an age, the year it falls in known
         * from the request, is no later than the deadline. The owner's own age is an adult's.
         */
        @SuppressWarnings("ConstantValue")
        private void checkDate(ConversionContext ctx, @Nullable PlanDate date, boolean converting, String field) {
            var violations = ctx.violations();
            var request = ctx.request();
            var account = ctx.account();
            int i = ctx.index();
            var ownerId = account.findOwnerId().orElse(null);
            int latest = rules.latestConversionAge();
            var deadline = ownerId == null
                    ? null
                    : request.findTaxpayer(ownerId)
                            .map(Person::getBirthDate)
                            .map(birth -> Year.from(birth).plusYears(latest))
                            .orElse(null);
            violations.parameter("maturity", latest).parameter("deadline", String.valueOf(deadline));
            String tooLate =
                    "must fall in {deadline} or earlier: RRSPs must be converted by the end of the year the owner turns {maturity}";
            switch (date) {
                case PlanDate.Age age
                when age.getAge() != null && Objects.equals(age.getPersonId(), ownerId) -> {
                    int max = converting ? latest : OLDEST;
                    if (age.getAge() < ADULT) {
                        violations
                                .parameter("min", ADULT)
                                .at("must be at least {min}", "drawdown", "conversions", i, field, "age");
                    } else if (age.getAge() > max) {
                        violations
                                .parameter("max", max)
                                .at(
                                        converting
                                                ? "must be at most {max}: RRSPs must be converted by the end of the year the owner turns {maturity}"
                                                : "must be at most {max}",
                                        "drawdown",
                                        "conversions",
                                        i,
                                        field,
                                        "age");
                    }
                }
                case PlanDate.Age age
                when converting && deadline != null && age.getAge() != null ->
                    request.getPeople().stream()
                            .filter(p -> p != null
                                    && Objects.equals(p.getId(), age.getPersonId())
                                    && p.getBirthDate() != null)
                            .findFirst()
                            .filter(p -> Year.from(p.getBirthDate())
                                    .plusYears(age.getAge())
                                    .isAfter(deadline))
                            .ifPresent(_ -> violations.at(tooLate, "drawdown", "conversions", i, field, "age"));
                case PlanDate.Date d
                when converting
                        && deadline != null
                        && d.getDate() != null
                        && Year.from(d.getDate()).isAfter(deadline) ->
                    violations.at(tooLate, "drawdown", "conversions", i, field, "date");
                case PlanDate.YoungestDependantAge youngest
                when converting
                        && deadline != null
                        && youngest.getAge() != null
                        && request.getDependants().stream()
                                .filter(d -> d.getType() == Dependant.Type.CHILD)
                                .map(Person::getBirthDate)
                                .filter(Objects::nonNull)
                                .anyMatch(birth -> Year.from(birth)
                                        .plusYears(youngest.getAge())
                                        .isAfter(deadline)) ->
                    violations.at(tooLate, "drawdown", "conversions", i, field, "age");
                case PlanDate.Death death
                when Objects.equals(death.getPersonId(), ownerId) ->
                    violations.at(
                            "can't be the owner's own death: the account is settled at it",
                            "drawdown",
                            "conversions",
                            i,
                            field);
                case PlanDate.LastDeath _ ->
                    violations.at(
                            "can't be the last death: the owner has died by then", "drawdown", "conversions", i, field);
                case PlanDate.Closing _
                when converting ->
                    violations.at(
                            "can't follow a closing: closings are dated after the conversions",
                            "drawdown",
                            "conversions",
                            i,
                            field);
                case null, default -> {}
            }
        }

        /**
         * A qualifying fund (Reg. 7308(2)) takes no property after 1992 but from another qualifying fund, so it's a
         * RRIF by the plan's start: its conversion year, by a date or the owner's age, before the start's.
         */
        @SuppressWarnings("ConstantValue")
        private static void checkQualifyingFund(
                Violations violations, ProjectionRequest request, RrifConversionRule rrif, Account account, int i) {
            var start = request.findStartDate().map(Year::from).orElse(null);
            var ownerId = account.findOwnerId().orElse(null);
            var birth = ownerId == null
                    ? null
                    : request.findTaxpayer(ownerId).map(Person::getBirthDate).orElse(null);
            Year first = switch (rrif.getConverts()) {
                case PlanDate.Date d when d.getDate() != null -> Year.from(d.getDate());
                case PlanDate.Age age
                when age.getAge() != null && birth != null && Objects.equals(age.getPersonId(), ownerId) ->
                    Year.from(birth).plusYears(age.getAge());
                case null, default -> null;
            };
            if (start != null && (first == null || !first.isBefore(start))) {
                violations
                        .parameter("before", start.minusYears(1).toString())
                        .at(
                                "must be a RRIF by the plan's start (converts in {before} or earlier): a qualifying fund"
                                        + " takes nothing from an RRSP after 1992",
                                "drawdown",
                                "conversions",
                                i,
                                "qualifyingFund");
            }
        }

        @SuppressWarnings("ConstantValue")
        private static void checkUnlockTo(
                Violations violations, ProjectionRequest request, LifConversionRule lif, Account account, int i) {
            var to = lif.getUnlockToId();
            if (to == null) {
                return;
            }
            var target = request.getAccounts().stream()
                    .filter(x -> x != null && to.equals(x.getId()))
                    .findFirst();
            String problem = target.isEmpty()
                    ? violations.defaultMessage()
                    : !target.get().takesUnlockedFunds()
                            ? "must be an RRSP (the unlocked money moves to the owner's RRSP or RRIF)"
                            : account.findOwnerId()
                                            .filter(owner -> target.get()
                                                    .findOwnerId()
                                                    .filter(owner::equals)
                                                    .isPresent())
                                            .isEmpty()
                                    ? "must belong to the owner of the locked-in account"
                                    : null;
            if (problem != null) {
                violations.at(problem, "drawdown", "conversions", i, "unlockToId");
            }
        }
    }
}
