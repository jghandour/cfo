package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.insurance.LifeInsurancePolicy;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * A policy's insured is a person, and its owner and beneficiary are people or corporations in the request; a
 * corporation that closes holds no policy still in force on its closing day (its closing's disposition of the policy
 * isn't modelled: docs/model/projection.md).
 */
@Documented
@Constraint(validatedBy = KnownInsuranceReferences.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface KnownInsuranceReferences {

    String message() default "must be a person or corporation id";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<KnownInsuranceReferences, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            var violations = new Violations(context);
            var policies = request.getLifeInsurance();
            for (int i = 0; i < policies.size(); i++) {
                var policy = policies.get(i);
                if (inForceAtItsOwnersClosingWithoutSoleParent(request, policy)) {
                    violations.at(
                            "can't be a corporation's that closes while the policy is in force without a sole"
                                    + " corporate holder (ITA s. 88(1)(a)(iii))",
                            "lifeInsurance",
                            i,
                            "ownerId");
                }
            }
            return violations.none();
        }

        /**
         * Owned by a corporation that closes without a sole corporate holder (or whose parent chain closes without one)
         * while the policy is in force on its closing day (started, its coverage not ended, its insured alive). Not
         * reported where a day can't be read yet (a person or a policy incomplete): what's missing is reported on its
         * own.
         */
        @SuppressWarnings("ConstantValue")
        private static boolean inForceAtItsOwnersClosingWithoutSoleParent(
                ProjectionRequest request, LifeInsurancePolicy policy) {
            if (policy.getOwnerId() == null || policy.getInsuredId() == null || policy.getStartDate() == null) {
                return false;
            }
            var owner = policy.getOwnerId().findCorporation();
            if (owner.isEmpty() || !request.getTaxpayers().stream().allMatch(Validator::isComplete)) {
                return false;
            }
            var calendar = request.getPeopleCalendar();
            var insuredDies = calendar.findDeath(policy.getInsuredId());
            if (insuredDies.isEmpty()) {
                return false;
            }
            var seen = new HashSet<CorporationId>();
            CorporationId current = owner.get();
            while (current != null && seen.add(current)) {
                var id = current;
                var corp = request.getCorporations().stream()
                        .filter(c -> c != null && id.equals(c.getId()))
                        .findFirst();
                var closes = closingDay(request, id, calendar, new HashSet<>());
                if (corp.isEmpty() || closes.isEmpty() || !policy.inForceOn(closes.get(), insuredDies.get())) {
                    return false;
                }
                var parent = soleCorporateHolder(request, corp.get());
                if (parent.isEmpty()) {
                    return true;
                }
                current = parent.get();
            }
            return false;
        }

        private static Optional<CorporationId> soleCorporateHolder(ProjectionRequest request, Corporation c) {
            if (c.getShareholders() == null || c.getShareholders().size() != 1) {
                return Optional.empty();
            }
            var holder = c.getShareholders().getFirst();
            if (holder == null || holder.getHolderId() == null) {
                return Optional.empty();
            }
            return holder.getHolderId()
                    .findCorporation()
                    .filter(id -> request.getCorporations().stream()
                            .anyMatch(other -> other != null && id.equals(other.getId())));
        }

        /**
         * The corporation's closing day, as the plan's events read it: a corporation closing on another's closing
         * closes the day after it. Empty where it doesn't close or its day can't be read.
         */
        private static Optional<LocalDate> closingDay(
                ProjectionRequest request, CorporationId id, LifeEvents calendar, Set<CorporationId> seen) {
            if (!seen.add(id)) {
                return Optional.empty(); // a cycle: KnownEventReferences reports it
            }
            var corporation = request.getCorporations().stream()
                    .filter(c -> c != null && id.equals(c.getId()))
                    .findFirst();
            return corporation.flatMap(Corporation::findCloses).flatMap(closes -> switch (closes) {
                case PlanDate.Closing other ->
                    other.getCorporationId() == null
                            ? Optional.empty()
                            : closingDay(request, other.getCorporationId(), calendar, seen)
                                    .map(day -> day.plusDays(1));
                default -> {
                    try {
                        yield closes.findDay(calendar);
                    } catch (NoSuchElementException _) {
                        // An event of a person the request doesn't have: KnownEventReferences reports it.
                        yield Optional.empty();
                    }
                }
            });
        }

        private static boolean isComplete(@Nullable Taxpayer person) {
            return person != null
                    && person.getBirthDate() != null
                    && person.getRetirementDate() != null
                    && person.getLifeExpectancy() != null;
        }
    }
}
