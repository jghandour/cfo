package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;
import static org.apache.commons.collections4.CollectionUtils.isEmpty;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.person.Relationship;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.UnionRelationship;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * A plan requesting a post-mortem {@code pipeline} must have every open corporation held wholly by one deceased
 * taxpayer at the last death (directly or up a sole-corporate-holder chain): shares held by another shareholder, a
 * dependant, an un-rolled-out trust, a freeze's new shares not solely theirs, or an earlier estate with no spousal
 * rollover are refused on {@code pipeline}.
 */
@Documented
@Constraint(validatedBy = PipelineHeldWholly.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface PipelineHeldWholly {

    String message() default
            "must have every corporation held wholly by one deceased taxpayer at the last death: cannot take a"
                    + " post-mortem pipeline alongside other holders, dependants, trusts, or unrolled earlier estates";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<PipelineHeldWholly, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (request.findPipeline().isEmpty()
                    || request.findStartDate().isEmpty()
                    || isEmpty(request.getPeople())
                    || request.getTaxpayers().isEmpty()
                    || !request.getTaxpayers().stream().allMatch(Validator::isComplete)) {
                return true;
            }
            var corporations = request.getCorporations();
            if (corporations.isEmpty()) {
                return true;
            }
            Year lastYear = request.getLastYear();
            LocalDate lastDay = Years.lastDay(lastYear);
            LifeEvents calendar = request.getPeopleCalendar();
            var trusts = new HashMap<TrustId, Trust>();
            for (var t : request.getTrusts()) {
                if (t.getId() != null) {
                    trusts.put(t.getId(), t);
                }
            }
            var closings = new LinkedHashMapClosings(corporations, calendar);
            var check = new OwnershipCheck(request, calendar, trusts, closings, lastDay, lastYear);
            for (var c : corporations) {
                if (c.getId() == null) {
                    continue;
                }
                LocalDate closingDay = closings.closingDayOf(c.getId());
                if (closingDay != null && closingDay.isBefore(lastDay)) {
                    continue;
                }
                if (!check.heldWholly(c)) {
                    var violations = new Violations(context);
                    violations.at(violations.defaultMessage(), "pipeline");
                    return false;
                }
            }
            return true;
        }

        @RequiredArgsConstructor
        private static final class OwnershipCheck {

            private final ProjectionRequest request;
            private final LifeEvents calendar;
            private final Map<TrustId, Trust> trusts;
            private final LinkedHashMapClosings closings;
            private final LocalDate lastDay;
            private final Year lastYear;

            @SuppressWarnings("ConstantValue")
            boolean heldWholly(Corporation corporation) {
                var shareholders = corporation.getShareholders();
                if (isEmpty(shareholders)) {
                    return false;
                }
                var corpHolders = new HashSet<CorporationId>();
                var personHolders = new HashSet<PersonId>();
                for (var sh : shareholders) {
                    if (sh.getHolderId() == null) {
                        return false;
                    }
                    PartyId resolved = closings.passedOn(sh.getHolderId(), lastDay);
                    if (!collectHolder(resolved, null, corpHolders, personHolders)) {
                        return false;
                    }
                }
                var freeze = corporation.findFreeze().orElse(null);
                if (freeze != null && freezeEffectiveBy(freeze)) {
                    var newHolders = freeze.getShareholders();
                    if (isEmpty(newHolders)) {
                        return false;
                    }
                    LocalDate freezeDay = freezeEffectiveYear(freeze).atDay(1);
                    for (var ns : newHolders) {
                        if (ns == null || ns.getHolderId() == null) {
                            return false;
                        }
                        if (!collectHolder(ns.getHolderId(), freezeDay, corpHolders, personHolders)) {
                            return false;
                        }
                    }
                }
                return (corpHolders.size() == 1 && personHolders.isEmpty())
                        || (corpHolders.isEmpty() && personHolders.size() == 1);
            }

            @SuppressWarnings("ConstantValue")
            private boolean collectHolder(
                    PartyId holder,
                    @Nullable LocalDate rolloutNotBefore,
                    Set<CorporationId> corpHolders,
                    Set<PersonId> personHolders) {
                var corp = holder.findCorporation();
                if (corp.isPresent()) {
                    corpHolders.add(corp.get());
                    return true;
                }
                var trustId = holder.findTrust();
                if (trustId.isPresent()) {
                    var trust = trusts.get(trustId.get());
                    if (trust == null) {
                        return false;
                    }
                    // An alter ego / joint trust not yet settled on lastDay belongs to its settlor; otherwise a trust
                    // holding shares at lastDay must distribute 100% by lastDay (and since freezeDay for new shares).
                    if (trust.findSettlorId().isPresent()
                            && trust.getCreated() != null
                            && lastDay.isBefore(trust.getCreated())) {
                        return resolvePerson(trust.findSettlorId().get(), personHolders);
                    }
                    var rollout = trust.findRollout().orElse(null);
                    if (rollout == null
                            || rollout.getDate() == null
                            || rollout.getDate().isAfter(lastDay)
                            || (rolloutNotBefore != null && rollout.getDate().isBefore(rolloutNotBefore))
                            || isEmpty(rollout.getDistributions())) {
                        return false;
                    }
                    Rate distributed = Rate.ZERO;
                    for (var dist : rollout.getDistributions()) {
                        if (dist == null || dist.getPersonId() == null || dist.getShare() == null) {
                            return false;
                        }
                        distributed = distributed.plus(dist.getShare());
                        if (!resolvePerson(dist.getPersonId(), personHolders)) {
                            return false;
                        }
                    }
                    return distributed.compareTo(Rate.ONE) == 0;
                }
                var personId = holder.findPerson();
                return personId.isPresent() && resolvePerson(personId.get(), personHolders);
            }

            private boolean resolvePerson(PersonId personId, Set<PersonId> personHolders) {
                var taxpayer = request.findTaxpayer(personId).orElse(null);
                if (taxpayer == null) {
                    return false;
                }
                LocalDate death = calendar.getDeath(personId);
                Year deathYear = Year.from(death);
                if (!deathYear.isBefore(lastYear)) {
                    personHolders.add(personId);
                    return true;
                }
                var heir = expectedSpousalRolloverHeir(personId, death, deathYear);
                if (heir.isEmpty()) {
                    return false;
                }
                personHolders.add(heir.get());
                return true;
            }

            private Optional<PersonId> expectedSpousalRolloverHeir(PersonId deceased, LocalDate death, Year deathYear) {
                var taxpayers = request.getTaxpayers();
                if (taxpayers.size() != 2) {
                    return Optional.empty();
                }
                PersonId other = taxpayers.get(0).getId().equals(deceased)
                        ? taxpayers.get(1).getId()
                        : taxpayers.get(0).getId();
                if (Year.from(calendar.getDeath(other)).isBefore(deathYear.plusYears(1))) {
                    return Optional.empty();
                }
                if (!Year.from(calendar.getDeath(other)).equals(lastYear)) {
                    return Optional.empty();
                }
                var unions = request.getRelationships() == null
                        ? List.<UnionRelationship>of()
                        : request.getRelationships().stream()
                                .flatMap(r -> Relationship.findUnion(r).stream())
                                .toList();
                if (unions.isEmpty()) {
                    return Optional.of(other);
                }
                for (var union : unions) {
                    if (union.getPersonIds() == null
                            || !union.getPersonIds().contains(deceased)
                            || !union.getPersonIds().contains(other)) {
                        continue;
                    }
                    if (union.findDivorceDate().filter(d -> !d.isAfter(death)).isPresent()) {
                        return Optional.empty();
                    }
                    if (union.getType() == UnionRelationship.Type.COMMON_LAW
                            && union.findEndDate()
                                    .filter(e -> !e.isAfter(death))
                                    .isPresent()) {
                        return Optional.empty();
                    }
                    if (union.getStartDate() != null && union.getStartDate().isAfter(death)) {
                        continue;
                    }
                    if (union.getType() == UnionRelationship.Type.COMMON_LAW) {
                        LocalDate cohabit = union.findCohabitationStartDate().orElse(union.getStartDate());
                        if (cohabit == null || death.isBefore(cohabit.plusYears(1))) {
                            continue;
                        }
                    }
                    return Optional.of(other);
                }
                return Optional.empty();
            }

            @SuppressWarnings("ConstantValue")
            private boolean freezeEffectiveBy(Corporation.Freeze freeze) {
                var freezes = freeze.getFreezes();
                if (freezes == null) {
                    return false;
                }
                return !freezeEffectiveYear(freeze).isAfter(lastYear);
            }

            private Year freezeEffectiveYear(Corporation.Freeze freeze) {
                var freezes = freeze.getFreezes();
                return freezes.findDate()
                        .map(Corporation.Freeze::effectiveYear)
                        .or(() -> dayOf(freezes, calendar).map(Corporation.Freeze::effectiveYear))
                        .orElse(Year.of(9999));
            }
        }

        private static Optional<LocalDate> dayOf(PlanDate date, LifeEvents calendar) {
            try {
                return date.findDay(calendar);
            } catch (NoSuchElementException _) {
                return Optional.empty();
            }
        }

        private static boolean isComplete(@Nullable Taxpayer person) {
            return person != null
                    && person.getBirthDate() != null
                    && person.getRetirementDate() != null
                    && person.getLifeExpectancy() != null;
        }

        private static final class LinkedHashMapClosings {
            private final Map<CorporationId, LocalDate> closings = new HashMap<>();
            private final Map<CorporationId, CorporationId> parentOfClosed = new HashMap<>();

            @SuppressWarnings("ConstantValue")
            LinkedHashMapClosings(List<Corporation> corporations, LifeEvents calendar) {
                for (var c : corporations) {
                    if (c.getId() == null || c.findCloses().isEmpty()) {
                        continue;
                    }
                    var closing = dayOf(c.findCloses().get(), calendar);
                    if (closing.isEmpty()) {
                        continue;
                    }
                    closings.put(c.getId(), closing.get());
                    if (c.findFreeze().isEmpty() && !isEmpty(c.getShareholders())) {
                        var holders = c.getShareholders().stream()
                                .map(s -> s.getHolderId())
                                .filter(Objects::nonNull)
                                .distinct()
                                .toList();
                        if (holders.size() == 1) {
                            holders.getFirst().findCorporation().ifPresent(p -> parentOfClosed.put(c.getId(), p));
                        }
                    }
                }
            }

            @Nullable
            LocalDate closingDayOf(CorporationId id) {
                return closings.get(id);
            }

            PartyId passedOn(PartyId holder, LocalDate date) {
                PartyId current = holder;
                var seen = new HashSet<CorporationId>();
                while (true) {
                    var corpId = current.findCorporation().orElse(null);
                    if (corpId == null || !seen.add(corpId)) {
                        return current;
                    }
                    LocalDate closing = closings.get(corpId);
                    CorporationId parent = parentOfClosed.get(corpId);
                    if (closing != null && closing.isBefore(date) && parent != null) {
                        current = parent;
                    } else {
                        return current;
                    }
                }
            }
        }
    }
}
