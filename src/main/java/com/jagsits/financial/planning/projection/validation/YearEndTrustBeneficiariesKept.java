package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.ProjectionRequest;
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * A corporation with a year end other than December 31 whose shares a trust holds (directly, by a freeze's new shares,
 * or through a corporation of the plan) is refused where the plan changes the trust's beneficiaries before its last
 * year: a beneficiary who is a taxpayer dying before it, a dependant beneficiary whose life expectancy ends before it,
 * one born after the plan's start, or a corporate beneficiary that may cease before it (its closes before it, or a
 * taxpayer holding it dying before it, their estate able to wind it up), leaving the others a greater share. A trust
 * becoming subject to a loss restriction event while it controls a corporation deems control of the corporation
 * acquired (ITA s. 256(7)(h)), ending its taxation year (s. 249(4)(a)), which the plan's corporations have none of; the
 * trust's event is a person becoming a majority-interest beneficiary, or a group a majority-interest group of
 * beneficiaries (s. 251.2(2)(b)(ii)): one whose interest in its income or capital, with those of the persons affiliated
 * with them, has "a fair market value that is greater than 50%" of all the interests (s. 251.1(3)). For a discretionary
 * family trust the words leave that measure open: s. 251.2(1) takes the definition alone, not s. 251.1(4)(d)(i)'s
 * discretion deemed exercised, which is for affiliation under s. 251.1. s. 251.2(3)(b) spares "the termination of
 * equity" and the like only where each majority-interest beneficiary after was affiliated with the trust before, which
 * a beneficiary born in the plan wasn't, and the request shows neither who controls the corporation nor how the
 * interests are valued. So any such change is refused, conservatively. The trust's rollout is YearEndNoRollout's.
 */
@Documented
@Constraint(validatedBy = YearEndTrustBeneficiariesKept.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface YearEndTrustBeneficiariesKept {

    String message() default
            "a change in a trust's beneficiaries could deem control acquired (ITA s. 256(7)(h), 249(4)): not covered";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<YearEndTrustBeneficiariesKept, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            var corporations = request.getCorporations();
            if (corporations.stream().allMatch(Validator::yearEndsDecember31)
                    || request.getStartDate() == null
                    || !request.getTaxpayers().stream().allMatch(Validator::isComplete)) {
                return true;
            }
            var byId = new HashMap<CorporationId, Corporation>();
            for (var c : corporations) {
                if (c != null && c.getId() != null) {
                    byId.put(c.getId(), c);
                }
            }
            var trustsById = new HashMap<TrustId, Trust>();
            for (var t : request.getTrusts()) {
                if (t != null && t.getId() != null) {
                    trustsById.put(t.getId(), t);
                }
            }
            LifeEvents calendar = request.getPeopleCalendar();
            Year lastYear = request.getLastYear();
            var violations = new Violations(context);
            for (int i = 0; i < corporations.size(); i++) {
                var corporation = corporations.get(i);
                if (yearEndsDecember31(corporation)) {
                    continue;
                }
                var trusts = new HashSet<TrustId>();
                trustHolders(corporation, byId, new HashSet<>(), trusts);
                boolean changes = false;
                for (var id : trusts) {
                    var trust = trustsById.get(id);
                    if (trust != null && beneficiariesChange(trust, request, byId, calendar, lastYear)) {
                        changes = true;
                    }
                }
                if (changes) {
                    violations.at(violations.defaultMessage(), "corporations", i, "taxYearEnd");
                }
            }
            return violations.none();
        }

        private static boolean yearEndsDecember31(@Nullable Corporation corporation) {
            return corporation == null
                    || corporation
                            .findTaxYearEnd()
                            .filter(end -> !TaxYear.isTheCalendarYears(end))
                            .isEmpty();
        }

        /**
         * Whether a beneficiary who is a taxpayer dies before the plan's last year, a dependant one's life expectancy
         * ends before it, or a dependant one is born after the plan's start.
         */
        @SuppressWarnings("ConstantValue")
        private static boolean beneficiariesChange(
                Trust trust,
                ProjectionRequest request,
                Map<CorporationId, Corporation> byId,
                LifeEvents calendar,
                Year lastYear) {
            LocalDate start = request.getStartDate();
            for (var beneficiary : trust.getBeneficiaries()) {
                if (beneficiary == null || beneficiary.getBeneficiaryId() == null) {
                    continue;
                }
                var corporate = beneficiary.getBeneficiaryId().findCorporation();
                if (corporate.isPresent()
                        && mayCloseBefore(byId.get(corporate.get()), request, byId, calendar, lastYear)) {
                    return true;
                }
                var person = beneficiary.getBeneficiaryId().findPerson();
                if (person.isEmpty()) {
                    continue;
                }
                if (request.findTaxpayer(person.get()).isPresent()
                        && Year.from(calendar.getDeath(person.get())).isBefore(lastYear)) {
                    return true;
                }
                var dependant = request.findDependant(person.get());
                if (dependant.isPresent()
                        && dependant.get().getBirthDate() != null
                        && (dependant.get().getBirthDate().isAfter(start)
                                || dependant
                                        .get()
                                        .findLastYear()
                                        .filter(last -> last.isBefore(lastYear))
                                        .isPresent())) {
                    return true;
                }
            }
            return false;
        }

        /**
         * Whether a corporate beneficiary may cease before the plan's last year: its closes falls before it (or names
         * an event the request doesn't place), or a taxpayer holding it (directly or through the plan's corporations)
         * dies before it, its estate able to wind it up.
         */
        @SuppressWarnings("ConstantValue")
        private static boolean mayCloseBefore(
                @Nullable Corporation corporation,
                ProjectionRequest request,
                Map<CorporationId, Corporation> byId,
                LifeEvents calendar,
                Year lastYear) {
            if (corporation == null) {
                return true;
            }
            if (corporation.findCloses().isPresent()) {
                Optional<LocalDate> day;
                try {
                    day = corporation.findCloses().get().findDay(calendar);
                } catch (NoSuchElementException _) {
                    day = Optional.empty();
                }
                if (day.filter(d -> !Year.from(d).isBefore(lastYear)).isEmpty()) {
                    return true;
                }
            }
            var people = new HashSet<PersonId>();
            personHolders(corporation, byId, new HashSet<>(), people);
            return people.stream()
                    .anyMatch(p -> request.findTaxpayer(p).isPresent()
                            && Year.from(calendar.getDeath(p)).isBefore(lastYear));
        }

        /** The people holding its shares, directly or through a corporation of the plan. */
        @SuppressWarnings("ConstantValue")
        private static void personHolders(
                Corporation corporation,
                Map<CorporationId, Corporation> byId,
                Set<CorporationId> seen,
                Set<PersonId> people) {
            if (!seen.add(corporation.getId())) {
                return;
            }
            for (var shareholder : corporation.getShareholders()) {
                if (shareholder == null || shareholder.getHolderId() == null) {
                    continue;
                }
                shareholder.getHolderId().findPerson().ifPresent(people::add);
                shareholder
                        .getHolderId()
                        .findCorporation()
                        .map(byId::get)
                        .ifPresent(parent -> personHolders(parent, byId, seen, people));
            }
        }

        /**
         * The trusts holding the corporation's shares: directly, by its freeze's new shares, or through a corporation
         * of the plan holding them.
         */
        @SuppressWarnings("ConstantValue")
        private static void trustHolders(
                Corporation corporation,
                Map<CorporationId, Corporation> byId,
                Set<CorporationId> seen,
                Set<TrustId> trusts) {
            if (!seen.add(corporation.getId())) {
                return;
            }
            var parties = new ArrayList<PartyId>();
            for (var shareholder : corporation.getShareholders()) {
                if (shareholder != null && shareholder.getHolderId() != null) {
                    parties.add(shareholder.getHolderId());
                }
            }
            corporation.findFreeze().ifPresent(freeze -> {
                if (freeze.getShareholders() != null) {
                    for (var newShares : freeze.getShareholders()) {
                        if (newShares != null && newShares.getHolderId() != null) {
                            parties.add(newShares.getHolderId());
                        }
                    }
                }
            });
            for (var party : parties) {
                party.findTrust().ifPresent(trusts::add);
                party.findCorporation().map(byId::get).ifPresent(parent -> trustHolders(parent, byId, seen, trusts));
            }
        }

        private static boolean isComplete(@Nullable Taxpayer person) {
            return person != null
                    && person.getId() != null
                    && person.getBirthDate() != null
                    && person.getRetirementDate() != null
                    && person.getLifeExpectancy() != null;
        }
    }
}
