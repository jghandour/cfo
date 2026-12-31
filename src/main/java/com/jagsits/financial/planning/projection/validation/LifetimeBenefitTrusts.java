package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.estate.EstateRules;
import com.jagsits.financial.planning.account.NonRegisteredAccount;
import com.jagsits.financial.planning.person.Relationship;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.trust.EqualAllocation;
import com.jagsits.financial.planning.trust.Trust;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.time.Year;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;

/**
 * An alter ego or joint trust has the terms its type rests on (ITA s. 248(1), a trust s. 104(4)(a) reaches through its
 * (iv)): created after 1999 ((ii.1)) by a settlor, a taxpayer in the plan, 65 or older that day ((iv)); the settlor
 * alone (an alter ego trust, (A)), or with the spouse or common-law partner they had that day (a joint trust, (B), (C)),
 * entitled to all its income while alive and no one else to any of it: those its only beneficiaries with an income
 * interest, all its income paid them (EQUAL). Any other trust names no settlor. An account a trust is funded from is a
 * NON_REGISTERED account, each owner a transferor of their share (an alter ego or joint trust's its settlor's alone: s.
 * 73(1.01)(c) reaches property "transferred by an individual" to "a trust created by the individual"), each transfer on
 * a day on or after the trust's creation and the plan's start in its transferors' lifetimes, in place of holdings of
 * its own.
 */
@Documented
@Constraint(validatedBy = LifetimeBenefitTrusts.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface LifetimeBenefitTrusts {

    String message() default "must not be null for an alter ego or joint spousal or common-law partner trust";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<LifetimeBenefitTrusts, ProjectionRequest> {

        private final EstateRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            var violations = new Violations(context);
            var trusts = request.getTrusts();
            for (int i = 0; i < trusts.size(); i++) {
                var trust = trusts.get(i);
                if (trust.getTrustType() == null) {
                    continue;
                }
                if (!trust.getTrustType().isLifetimeBenefit()) {
                    if (trust.findSettlorId().isPresent()) {
                        violations.at(
                                "must be null but for an alter ego or joint spousal or common-law partner trust",
                                "trusts",
                                i,
                                "settlorId");
                    }
                    transferredFrom(request, trust, i, violations);
                    continue;
                }
                corporateBeneficiaries(trust, i, violations);
                lifetimeBenefit(request, trust, i, violations);
                transferredFrom(request, trust, i, violations);
            }
            return violations.none();
        }

        /**
         * A corporation as a beneficiary of an alter ego or joint trust (a capital interest after the lifetime
         * beneficiary's death) isn't covered (docs/model/README.md, Scope).
         */
        @SuppressWarnings("ConstantValue")
        private static void corporateBeneficiaries(Trust trust, int i, Violations violations) {
            var beneficiaries = trust.getBeneficiaries();
            for (int j = 0; j < beneficiaries.size(); j++) {
                var beneficiary = beneficiaries.get(j);
                if (beneficiary != null && beneficiary.getBeneficiaryId() instanceof CorporationId) {
                    violations.at(
                            "a corporation as a beneficiary of an alter ego or joint trust isn't covered",
                            "trusts",
                            i,
                            "beneficiaries",
                            j,
                            "beneficiaryId");
                }
            }
        }

        @SuppressWarnings("ConstantValue")
        private static void transferredFrom(ProjectionRequest request, Trust trust, int i, Violations violations) {
            var transfers = trust.getTransfers();
            if (transfers.isEmpty()) {
                return;
            }
            if (trust.findHoldings().isPresent()) {
                violations.at(
                        "must be null for a trust funded from an account: its investments are the account's",
                        "trusts",
                        i,
                        "holdings");
            }
            for (int j = 0; j < transfers.size(); j++) {
                var transfer = transfers.get(j);
                if (transfer != null && transfer.getFromAccountId() != null) {
                    transfer(request, trust, transfer, i, j, violations);
                }
            }
        }

        /**
         * A transfer's account is a NON_REGISTERED account, each owner's share their own transfer; an alter ego or joint
         * trust's one its settlor holds (alone or with a co-owner, whose share is a gift at fair market value: s.
         * 73(1.01)(c) reaches only a transfer by the individual who created the trust). Its day on or after the trust's
         * creation and the plan's start, in each owner's lifetime.
         */
        @SuppressWarnings("ConstantValue")
        private static void transfer(
                ProjectionRequest request, Trust trust, Trust.Transfer transfer, int i, int j, Violations violations) {
            var account = request.getAccounts().stream()
                    .filter(a -> transfer.getFromAccountId().equals(a.getId()))
                    .findFirst();
            if (account.isEmpty() || !(account.get() instanceof NonRegisteredAccount nonRegistered)) {
                violations.at("must be a NON_REGISTERED account", "trusts", i, "transfers", j, "fromAccountId");
                return;
            }
            if (trust.getTrustType().isLifetimeBenefit()
                    && trust.findSettlorId()
                            .filter(nonRegistered.holderShares()::containsKey)
                            .isEmpty()) {
                violations.at("must be an account the settlor owns", "trusts", i, "transfers", j, "fromAccountId");
            }
            LocalDate created = trust.getCreated();
            if (created == null) {
                return;
            }
            LocalDate day = trust.dateOf(transfer);
            if (day.isBefore(created)) {
                violations.at("must be on or after the trust's creation", "trusts", i, "transfers", j, "date");
            }
            Object[] field = transfer.findDate().isPresent()
                    ? new Object[] {"trusts", i, "transfers", j, "date"}
                    : new Object[] {"trusts", i, "created"};
            if (request.findStartDate().filter(day::isBefore).isPresent()) {
                violations.at("must be on or after the plan's start for a trust funded from an account", field);
            }
            for (PersonId owner : nonRegistered.holderShares().keySet()) {
                request.findTaxpayer(owner)
                        .filter(t -> t.getBirthDate() != null && t.getLifeExpectancy() != null)
                        .filter(t -> Year.from(day).isAfter(t.lastYear()))
                        .ifPresent(_ -> violations.at(
                                "must be in the transferor's lifetime for a trust funded from an account", field));
            }
        }

        @SuppressWarnings("ConstantValue")
        private void lifetimeBenefit(ProjectionRequest request, Trust trust, int i, Violations violations) {
            var settlorId = trust.findSettlorId();
            if (settlorId.isEmpty()) {
                violations.at(violations.defaultMessage(), "trusts", i, "settlorId");
                return;
            }
            var settlor = request.findTaxpayer(settlorId.get());
            if (settlor.isEmpty()) {
                violations.at("must be a taxpayer's id", "trusts", i, "settlorId");
                return;
            }
            LocalDate created = trust.getCreated();
            if (created == null || settlor.get().getBirthDate() == null) {
                return;
            }
            if (!rules.createdInTime(created)) {
                violations
                        .parameter("year", rules.getLifetimeBenefitTrustsFrom().getYear() - 1)
                        .at("must be after {year} for an alter ego or joint trust", "trusts", i, "created");
            }
            if (!rules.settlorOldEnough(settlor.get().getBirthDate(), created)) {
                violations
                        .parameter("age", rules.getSettlorAge())
                        .at("must be a taxpayer {age} or older when the trust was created", "trusts", i, "settlorId");
            }
            if (!(trust.getAllocation() instanceof EqualAllocation)) {
                violations.at(
                        "must be EQUAL for an alter ego or joint trust: its income is all paid to its lifetime"
                                + " beneficiaries",
                        "trusts",
                        i,
                        "allocation");
            }
            Set<PartyId> income = trust.getBeneficiaries().stream()
                    .filter(b -> b != null && b.isIncome() && b.getBeneficiaryId() != null)
                    .map(Trust.Beneficiary::getBeneficiaryId)
                    .collect(Collectors.toSet());
            boolean joint = trust.getTrustType() == Trust.TrustType.JOINT_SPOUSAL_OR_COMMON_LAW_PARTNER_TRUST;
            var expected = joint
                    ? partnerOn(request, settlorId.get(), created)
                            .map(partner -> Set.of(settlorId.get(), partner))
                            .orElse(null)
                    : Set.of(settlorId.get());
            if (expected != null) {
                rollout(request, trust, expected, i, violations);
            }
            if (expected == null) {
                violations.at(
                        "must be in a union when the trust was created for a joint trust", "trusts", i, "settlorId");
            } else if (!income.equals(expected)) {
                violations.at(
                        joint
                                ? "must give an income interest to the settlor and their spouse or common-law partner"
                                        + " only"
                                : "must give an income interest to the settlor only",
                        "trusts",
                        i,
                        "beneficiaries");
            }
        }

        /**
         * Before the death (Trust.lifetimeBeneficiaryDeath) no one but its lifetime beneficiaries may receive any of its
         * capital (s. 104(4)(a)(iv)), so a rollout then distributes to them only. The plan's deaths are at the end of
         * each taxpayer's last year.
         */
        @SuppressWarnings("ConstantValue")
        private static void rollout(
                ProjectionRequest request, Trust trust, Set<PersonId> lifetime, int i, Violations violations) {
            var rollout = trust.findRollout();
            if (rollout.isEmpty()
                    || rollout.get().getDate() == null
                    || rollout.get().getDistributions() == null
                    || trust.getBeneficiaries().stream().anyMatch(b -> b == null || b.getBeneficiaryId() == null)) {
                return;
            }
            var death = trust.lifetimeBeneficiaryDeath(id -> request.findTaxpayer(id)
                    .filter(t -> t.getBirthDate() != null && t.getLifeExpectancy() != null)
                    .map(t -> Years.lastDay(t.lastYear())));
            if (death.isEmpty() || rollout.get().getDate().isAfter(death.get())) {
                return;
            }
            boolean others = rollout.get().getDistributions().stream()
                    .anyMatch(d -> d != null && !lifetime.contains(d.getPersonId()));
            if (others) {
                violations.at(
                        "must distribute to the trust's lifetime beneficiaries only before their death",
                        "trusts",
                        i,
                        "rollout",
                        "distributions");
            }
        }

        /** The settlor's spouse or common-law partner on the day: a union begun by then (or before the plan), not ended. */
        @SuppressWarnings("ConstantValue")
        private static Optional<PersonId> partnerOn(ProjectionRequest request, PersonId settlor, LocalDate day) {
            return request.getRelationships().stream()
                    .flatMap(r -> Relationship.findUnion(r).stream())
                    .filter(u -> u.getPersonIds().contains(settlor))
                    .filter(u ->
                            u.findStartDate().map(start -> !start.isAfter(day)).orElse(true))
                    .filter(u -> u.findEndDate().map(end -> end.isAfter(day)).orElse(true))
                    .flatMap(u -> u.getPersonIds().stream())
                    .filter(id -> !Objects.equals(id, settlor))
                    .findFirst();
        }
    }
}
