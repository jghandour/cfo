package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.personal.attribution.CorporateAttributionRules;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.trust.Rollout;
import com.jagsits.financial.planning.trust.Trust;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * A trust's rollout (s. 107(2)) on or after the day it was created, to its capital beneficiaries, each once, their
 * shares adding up to at most 1, none a designated person its terms bar (s. 74.4(4)(b)).
 */
@Documented
@Constraint(validatedBy = ValidTrustRollouts.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface ValidTrustRollouts {

    String message() default "must be a beneficiary with a capital interest";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<ValidTrustRollouts, ProjectionRequest> {

        private final CorporateAttributionRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            var violations = new Violations(context);
            var trusts = request.getTrusts();
            LifeEvents calendar = hasCompleteTaxpayers(request) ? request.getPeopleCalendar() : null;
            for (int i = 0; i < trusts.size(); i++) {
                var trust = trusts.get(i);
                if (trust == null || trust.findRollout().isEmpty()) {
                    continue;
                }
                var rollout = trust.findRollout().get();
                if (rollout.getDate() == null || rollout.getDistributions() == null) {
                    continue;
                }
                if (trust.getCreated() != null && rollout.getDate().isBefore(trust.getCreated())) {
                    violations.at("must be on or after the day the trust was created", "trusts", i, "rollout", "date");
                }
                distributions(request, calendar, trust, rollout, i, violations);
            }
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        private void distributions(
                ProjectionRequest request,
                @Nullable LifeEvents calendar,
                Trust trust,
                Rollout rollout,
                int i,
                Violations violations) {
            int designatedPersonUnderAge = rules.getDesignatedPersonUnderAge();
            Set<PersonId> named = new HashSet<>();
            Rate total = Rate.ZERO;
            var distributions = rollout.getDistributions();
            for (int j = 0; j < distributions.size(); j++) {
                var distribution = distributions.get(j);
                if (distribution == null || distribution.getPersonId() == null) {
                    continue;
                }
                var id = distribution.getPersonId();
                boolean capital = trust.getBeneficiaries() != null
                        && trust.getBeneficiaries().stream()
                                .anyMatch(b -> b != null && id.equals(b.getBeneficiaryId()) && b.isCapital());
                if (namesACorporation(request, id)) {
                    violations.at(
                            "a rollout to a corporation isn't covered",
                            "trusts",
                            i,
                            "rollout",
                            "distributions",
                            j,
                            "personId");
                } else if (!capital) {
                    violations.at(violations.defaultMessage(), "trusts", i, "rollout", "distributions", j, "personId");
                } else if (!named.add(id)) {
                    violations.at("is already distributed to", "trusts", i, "rollout", "distributions", j, "personId");
                } else if (trust.isDesignatedPersonsExcluded()
                        && isDesignatedOn(request, calendar, id, rollout.getDate(), designatedPersonUnderAge)) {
                    violations.at(
                            "is a designated person the trust's terms bar from its capital (s. 74.4(4)(b))",
                            "trusts",
                            i,
                            "rollout",
                            "distributions",
                            j,
                            "personId");
                }
                if (distribution.getShare() != null) {
                    total = total.plus(distribution.getShare());
                }
            }
            if (total.compareTo(Rate.ONE) > 0) {
                violations.at("must add up to at most 1", "trusts", i, "rollout", "distributions");
            }
        }

        /** One of the plan's corporations: a rollout to one isn't covered (docs/model/README.md, Scope). */
        @SuppressWarnings("ConstantValue")
        private static boolean namesACorporation(ProjectionRequest request, PersonId id) {
            return request.getCorporations() != null
                    && request.getCorporations().stream()
                            .anyMatch(c -> c != null
                                    && c.getId() != null
                                    && c.getId().value().equals(id.value()));
        }

        @SuppressWarnings("ConstantValue")
        private static boolean hasCompleteTaxpayers(ProjectionRequest request) {
            if (request.getTaxpayers() == null || request.getTaxpayers().isEmpty()) {
                return false;
            }
            return request.getTaxpayers().stream()
                    .allMatch(t -> t != null
                            && t.getId() != null
                            && t.getBirthDate() != null
                            && t.getLifeExpectancy() != null);
        }

        @SuppressWarnings("ConstantValue")
        private static boolean isDesignatedOn(
                ProjectionRequest request,
                @Nullable LifeEvents calendar,
                PersonId id,
                LocalDate date,
                int designatedPersonUnderAge) {
            boolean underAge = birthDateOf(request, id)
                    .filter(born -> date.isBefore(born.plusYears(designatedPersonUnderAge)))
                    .isPresent();
            if (calendar == null) {
                return underAge;
            }
            // ITA s. 74.5(5): a spouse or common-law partner of any taxpayer on the rollout day (including a separated
            // married spouse before divorce), or an under-18 non-arm's-length individual (another person in the
            // household).
            return request.getTaxpayers().stream()
                    .filter(t -> t != null && t.getId() != null && !id.equals(t.getId()))
                    .anyMatch(t -> underAge
                            || calendar.affiliatedSpousesOn(t.getId(), date).contains(id));
        }

        @SuppressWarnings("ConstantValue")
        private static Optional<LocalDate> birthDateOf(ProjectionRequest request, PersonId id) {
            if (request.getDependants() != null) {
                var dependant = request.getDependants().stream()
                        .filter(d -> d != null && id.equals(d.getId()) && d.getBirthDate() != null)
                        .map(d -> d.getBirthDate())
                        .findFirst();
                if (dependant.isPresent()) {
                    return dependant;
                }
            }
            if (request.getTaxpayers() != null) {
                return request.getTaxpayers().stream()
                        .filter(t -> t != null && id.equals(t.getId()) && t.getBirthDate() != null)
                        .map(t -> t.getBirthDate())
                        .findFirst();
            }
            return Optional.empty();
        }
    }
}
