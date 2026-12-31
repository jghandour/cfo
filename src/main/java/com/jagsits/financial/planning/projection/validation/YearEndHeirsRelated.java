package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.ParentRelationship;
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A corporation with a year end other than December 31 whose shares a death before the plan's last year could leave
 * where someone not related to the deceased acquires control is refused: that is an acquisition of control (ITA s.
 * 251.2(2)(a)), which ends its taxation year (s. 249(4)(a)), and the plan's corporations have no year ended so. The
 * estate acquiring the shares because of the death (s. 256(7)(a)(i)(C)) and a person related to the deceased
 * immediately before the death acquiring them from it ((D)) are none. In the plan a holder's shares pass to the spouse
 * who takes them by the will, related (s. 251(6)(b), (b.1); LifeEvents.findHeir), or stay in the estate, which holds
 * them to a wind-up or has the corporation redeem them: never from the estate to another heir. The estate's redemption
 * may give the remaining holders control, spared only where each was related to the corporation immediately before the
 * death ((ii)(B)); a death in the plan's last year leaves them in the estate to the closing. So a holder (directly, by
 * a freeze's new shares, or through a corporation holding the shares) dying before the plan's last year passes where
 * the other taxpayer takes them by the will: their spouse at the death, the union begun (a common-law union's startDate
 * the day they became common-law partners, s. 248(1) "common-law partner") and not ended by a separation or divorce by
 * then, so that no succession law revokes the gifts, a common-law union separated in the death's calendar year ended as
 * the plan has it (with no union given, two taxpayers are spouses, as the plan takes them), outliving the year.
 * Otherwise, the estate holding them, it passes only where every other holder of the corporation (through trusts to
 * their trustees, named and new, and through the plan's corporations to their holders) is one the request shows related
 * to the deceased (s. 251(6)): a spouse, married or common-law, at the death, or married and not divorced; a parent or
 * grandparent dependant of theirs; a child dependant of theirs or of their spouse; and each related to every other as
 * the request shows (s. 251(6)(a), (b), (b.1): Validator's relatedToEachOther says which pairs). With the deceased they
 * are then one related group (s. 251(4)) holding every share, so controlling it, each related to it (s. 251(2)(b)(ii)),
 * and whoever controls after a redemption was related to it before the death. Conservative: the votes aren't weighed,
 * and anyone else (an outside person, a sibling, a trust with no trustees named, two of the deceased's parents, the
 * deceased's parent or child beside the spouse's own child) may not be related. A dependant holding shares whose life
 * expectancy ends before the plan's last year doesn't pass either: the plan doesn't say who takes from a dependant's
 * estate (docs/model/estates.md has no dependant's estate), nor how the votes would fall after.
 *
 * <p>Shares held by a trust (directly, by a freeze's new shares, or through a corporation of the plan) are its
 * trustees' (s. 104(1)), so a trustee's death changes who owns them. No exception reaches it with certainty: s.
 * 256(7)(i), the one for a change of trustee, covers only a trust whose distributions depend on no discretionary
 * power, and a family trust's do (Trust); a trust's property passes to its other or new trustees, never through the
 * deceased's estate, so (C) and (D) don't; (A) covers a trustee who acquires from one they are related to. So a
 * trustee who is a taxpayer dying before the plan's last year passes only where the trustees after (the other trustees
 * living, else the new ones named, else the last trustee's estate trustees, which the request doesn't name) are all
 * related to the deceased as the request shows (as for the estate's holders above); a dependant trustee whose life
 * expectancy ends before the plan's last year doesn't pass; anyone else may not be related, the request not saying: "a
 * trustee not related to the deceased would acquire control (ITA s. 249(4)): not covered".
 */
@Documented
@Constraint(validatedBy = YearEndHeirsRelated.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface YearEndHeirsRelated {

    String message() default "an heir not related to the deceased would acquire control (ITA s. 249(4)): not covered";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<YearEndHeirsRelated, ProjectionRequest> {

        private static final String TRUSTEE_NOT_RELATED =
                "a trustee not related to the deceased would acquire control (ITA s. 249(4)): not covered";

        @Builder(toBuilder = true)
        private record PlanScope(
                ProjectionRequest request,
                LifeEvents calendar,
                Year lastYear,

                @SharedMutable("transient read-once parameter record")
                Map<TrustId, Trust> trustsById) {

            PlanScope {
                requireNonNull(request);
                requireNonNull(calendar);
                requireNonNull(lastYear);
                requireNonNull(trustsById);
            }
        }

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            var corporations = request.getCorporations();
            var taxpayers = request.getTaxpayers();
            if (corporations.stream().allMatch(Validator::yearEndsDecember31)
                    || !taxpayers.stream().allMatch(Validator::isComplete)) {
                return true;
            }
            var byId = new HashMap<CorporationId, Corporation>();
            for (var c : corporations) {
                if (c.getId() != null) {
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
            var scope = PlanScope.builder()
                    .request(request)
                    .calendar(calendar)
                    .lastYear(lastYear)
                    .trustsById(trustsById)
                    .build();
            var violations = new Violations(context);
            for (int i = 0; i < corporations.size(); i++) {
                var corporation = corporations.get(i);
                if (yearEndsDecember31(corporation)) {
                    continue;
                }
                var people = new HashSet<PersonId>();
                var trusts = new HashSet<TrustId>();
                holders(corporation, byId, new HashSet<>(), people, trusts);
                if (people.stream().anyMatch(holder -> !passes(holder, people, trusts, scope))) {
                    violations.at(violations.defaultMessage(), "corporations", i, "taxYearEnd");
                }
                if (trusts.stream()
                        .map(trustsById::get)
                        .filter(Objects::nonNull)
                        .anyMatch(trust -> !trusteesStayRelated(trust, request, calendar, lastYear))) {
                    violations.at(TRUSTEE_NOT_RELATED, "corporations", i, "taxYearEnd");
                }
            }
            return violations.none();
        }

        /**
         * Whether a holder's death leaves control where the law spares it. A taxpayer dying before the plan's last year
         * passes where the other taxpayer takes their shares by the will (spouseTakesByWill): they acquire them from
         * the estate as one related to the deceased ((D)), and the estate holds none to redeem. Otherwise the estate
         * holds them to a wind-up or a redemption, which (ii)(B) spares only where each who controls the corporation
         * after "was related ... to the corporation ... immediately before the death of a person": they pass only where
         * every other holder, through trusts to their trustees and through the plan's corporations to theirs, is
         * related to the deceased (relatedToDeceased) and to each other (relatedToEachOther): with the deceased one
         * related group (s. 251(4): "each member of which is related to every other member") holding every share, so
         * controlling it, each a member related to it (s. 251(2)(b)(ii)), the votes not weighed. Related to the
         * deceased alone isn't enough: the deceased with 10% and three holders of 30% each, related to the deceased and
         * not to one another, leaves no related group that need control it. With one taxpayer, theirs is the last year.
         * A dependant holding shares who dies before it doesn't pass: the plan doesn't say who takes from their estate.
         */
        @SuppressWarnings("ConstantValue")
        private static boolean passes(PersonId holder, Set<PersonId> people, Set<TrustId> trusts, PlanScope scope) {
            var trustsById = scope.trustsById();
            var request = scope.request();
            var calendar = scope.calendar();
            var lastYear = scope.lastYear();
            var dependant = request.findDependant(holder);
            if (dependant.isPresent()) {
                return dependant.get().getBirthDate() == null
                        || dependant
                                .get()
                                .findLastYear()
                                .filter(last -> last.isBefore(lastYear))
                                .isEmpty();
            }
            if (!isTaxpayer(holder, request)) {
                return true;
            }
            LocalDate death = calendar.getDeath(holder);
            if (!Year.from(death).isBefore(lastYear)) {
                return true;
            }
            PersonId survivor = otherTaxpayer(holder, request);
            if (spouseTakesByWill(holder, survivor, death, request, calendar)) {
                return true;
            }
            var others = new LinkedHashSet<PersonId>(people);
            for (var id : trusts) {
                var trust = trustsById.get(id);
                if (trust == null) {
                    return false;
                }
                var trustees = new ArrayList<PersonId>(trust.getTrusteeIds());
                trustees.addAll(trust.getNewTrusteeIds());
                trustees.remove(holder);
                if (trustees.isEmpty()) {
                    return false;
                }
                others.addAll(trustees);
            }
            others.remove(holder);
            for (var other : others) {
                if (!relatedToDeceased(other, holder, death, request)) {
                    return false;
                }
            }
            var each = List.copyOf(others);
            for (int i = 0; i < each.size(); i++) {
                for (int j = i + 1; j < each.size(); j++) {
                    if (!relatedToEachOther(each.get(i), each.get(j), holder, request)) {
                        return false;
                    }
                }
            }
            return true;
        }

        /**
         * Whether the other taxpayer takes the deceased's shares by the will, as the plan's will has it
         * (LifeEvents.findHeir: the spouse by the will who outlives the year of the death): their spouse at the death
         * as the plan's will takes them (spouseByWillAt), outliving the year.
         */
        private static boolean spouseTakesByWill(
                PersonId deceased, PersonId survivor, LocalDate death, ProjectionRequest request, LifeEvents calendar) {
            return spouseByWillAt(deceased, survivor, death, request.getRelationships())
                    && Year.from(calendar.getDeath(survivor)).isAfter(Year.from(death));
        }

        /**
         * Whether the request shows the person related to the deceased immediately before the death (s. 251(6)): the
         * other taxpayer their spouse or common-law partner then (spousesAt), or married to them, separated or not,
         * with no divorce by then ((b) "married to the other"); a parent or grandparent dependant of theirs ((a): the
         * deceased "the child or other descendant of the other"; descendantIds empty, every taxpayer's); a child
         * dependant of theirs (ParentRelationship; none given, every taxpayer's child), or of their spouse then ((b):
         * married to or in a common-law partnership with "a person who is so connected by blood"). Anyone else (an
         * outside person, a sibling, which the request can't show) isn't.
         */
        @SuppressWarnings("ConstantValue")
        private static boolean relatedToDeceased(
                PersonId person, PersonId deceased, LocalDate death, ProjectionRequest request) {
            var relationships = request.getRelationships();
            if (isTaxpayer(person, request)) {
                return spousesAt(deceased, person, death, relationships)
                        || marriedAt(deceased, person, death, relationships);
            }
            var dependant = request.findDependant(person);
            if (dependant.isEmpty()) {
                return false;
            }
            if (dependant.get().getType() == Dependant.Type.PARENT_OR_GRANDPARENT) {
                var descendants = dependant.get().getDescendantIds();
                return descendants == null || descendants.isEmpty() || descendants.contains(deceased);
            }
            var parents = parentsOf(person, relationships);
            if (parents.isEmpty() || parents.contains(deceased)) {
                return true;
            }
            return parents.stream()
                    .anyMatch(parent -> isTaxpayer(parent, request)
                            && (spousesAt(deceased, parent, death, relationships)
                                    || marriedAt(deceased, parent, death, relationships)));
        }

        /**
         * Whether two of the holders other than the deceased, each related to the deceased (relatedToDeceased), are
         * related to each other as the request shows (s. 251(2)(a), (6)), immediately before the death:
         *
         * <ul>
         *   <li>the other taxpayer and anyone else: related to the deceased, the other taxpayer is their spouse or
         *       common-law partner, or married to them, and the other a parent or grandparent of the deceased, a child
         *       of the deceased, or the other taxpayer's own child, so "married to the other or to a person who is so
         *       connected by blood relationship to the other" ((b); (b.1) "in a common-law partnership ... with a
         *       person who is connected by blood relationship to the other"), or the child "the child ... of the
         *       other" ((a));
         *   <li>a parent or grandparent dependant and a child dependant of one taxpayer whose ancestor the first is
         *       (its descendantIds; none, every taxpayer's): the child is the "other descendant" of the first ((a));
         *   <li>two child dependants of one taxpayer (a ParentRelationship; none, every taxpayer's): "the brother or
         *       sister of the other" ((a)).
         * </ul>
         *
         * Not shown related, so refused, conservatively: two parent or grandparent dependants (the request gives
         * neither a union nor a descent between them); the deceased's parent and the other taxpayer's own child, and
         * the deceased's own child and the other taxpayer's own child, where neither is the other's descendant or
         * sibling by a parent the request names: neither is married to anyone, and whether s. 252(1)(c) (a child of
         * the taxpayer's spouse among their children) makes the spouse's child the deceased's for (a)'s "other
         * descendant" and "brother or sister" is left unread, the rule refusing rather than leaning on it.
         */
        @SuppressWarnings("ConstantValue")
        private static boolean relatedToEachOther(
                PersonId a, PersonId b, PersonId deceased, ProjectionRequest request) {
            if (isTaxpayer(a, request) || isTaxpayer(b, request)) {
                return true;
            }
            var taxpayers = List.of(deceased, otherTaxpayer(deceased, request));
            for (var taxpayer : taxpayers) {
                if ((ancestorOf(a, taxpayer, request) && childOf(b, taxpayer, request))
                        || (ancestorOf(b, taxpayer, request) && childOf(a, taxpayer, request))
                        || (childOf(a, taxpayer, request) && childOf(b, taxpayer, request))) {
                    return true;
                }
            }
            return false;
        }

        /**
         * A parent or grandparent dependant of the taxpayer: its descendantIds have them, or are empty (everyone's).
         */
        @SuppressWarnings("ConstantValue")
        private static boolean ancestorOf(PersonId person, PersonId taxpayer, ProjectionRequest request) {
            return request.findDependant(person)
                    .filter(d -> d.getType() == Dependant.Type.PARENT_OR_GRANDPARENT)
                    .filter(d -> d.getDescendantIds() == null
                            || d.getDescendantIds().isEmpty()
                            || d.getDescendantIds().contains(taxpayer))
                    .isPresent();
        }

        /** A child dependant of the taxpayer: a ParentRelationship names them, or none is named (everyone's child). */
        @SuppressWarnings("ConstantValue")
        private static boolean childOf(PersonId person, PersonId taxpayer, ProjectionRequest request) {
            var dependant = request.findDependant(person);
            if (dependant.isEmpty() || dependant.get().getType() == Dependant.Type.PARENT_OR_GRANDPARENT) {
                return false;
            }
            var parents = parentsOf(person, request.getRelationships());
            return parents.isEmpty() || parents.contains(taxpayer);
        }

        /** The parents a ParentRelationship names for the person. */
        private static List<PersonId> parentsOf(PersonId person, @Nullable List<Relationship> relationships) {
            return relationships == null
                    ? List.of()
                    : relationships.stream()
                            .flatMap(r -> r == null ? Stream.empty() : Relationship.findParent(r).stream())
                            .filter(r -> person.equals(r.getChildId()))
                            .map(ParentRelationship::getParentId)
                            .toList();
        }

        /** Whether the two are married on the day of the death, separated or not, with no divorce by then. */
        @SuppressWarnings("ConstantValue")
        private static boolean marriedAt(
                PersonId deceased, PersonId other, LocalDate death, @Nullable List<Relationship> relationships) {
            if (relationships == null) {
                return false;
            }
            return relationships.stream()
                    .flatMap(r -> Relationship.findUnion(r).stream())
                    .anyMatch(union -> union.getType() == UnionRelationship.Type.MARRIED
                            && union.getPersonIds() != null
                            && union.getPersonIds().contains(deceased)
                            && union.getPersonIds().contains(other)
                            && union.findStartDate()
                                    .filter(start -> start.isAfter(death))
                                    .isEmpty()
                            && union.findDivorceDate()
                                    .filter(end -> !end.isAfter(death))
                                    .isEmpty());
        }

        /**
         * Whether every death of a trustee before the plan's last year leaves the trust's property owned by trustees
         * all related to the deceased (relatedToDeceased; s. 256(7)(a)(i)(A): acquired from one they are related to):
         * the other trustees still living, else the new trustees appointed in place of the last to die
         * (Trust.newTrusteeIds), else the last trustee's estate trustees, whom the rule doesn't know (none passes). A
         * dependant trustee whose life expectancy ends before the plan's last year doesn't pass: the request shows no
         * one related to a dependant as it shows a taxpayer's. The trustees after needn't be related to each other:
         * (A) spares each acquisition by "a particular person who acquired the shares from a person to whom the
         * particular person was related ... immediately before that time", one acquirer against the one acquired from,
         * where (ii)(B), the estate's redemption, asks who controls after to have been related to the corporation.
         */
        @SuppressWarnings("ConstantValue")
        private static boolean trusteesStayRelated(
                Trust trust, ProjectionRequest request, LifeEvents calendar, Year lastYear) {
            var trustees = trust.getTrusteeIds() == null ? List.<PersonId>of() : trust.getTrusteeIds();
            for (var trustee : trustees) {
                if (trustee == null) {
                    continue;
                }
                var dependant = request.findDependant(trustee);
                if (dependant.isPresent()) {
                    if (dependant.get().getBirthDate() != null
                            && dependant
                                    .get()
                                    .findLastYear()
                                    .filter(last -> last.isBefore(lastYear))
                                    .isPresent()) {
                        return false;
                    }
                    continue;
                }
                if (!isTaxpayer(trustee, request)) {
                    continue;
                }
                LocalDate death = calendar.getDeath(trustee);
                if (!Year.from(death).isBefore(lastYear)) {
                    continue;
                }
                var after = new ArrayList<PersonId>();
                for (var other : trustees) {
                    if (other != null && !other.equals(trustee) && outlives(other, death, request, calendar)) {
                        after.add(other);
                    }
                }
                if (after.isEmpty() && trust.getNewTrusteeIds() != null) {
                    after.addAll(trust.getNewTrusteeIds());
                }
                if (after.isEmpty() || !after.stream().allMatch(t -> relatedToDeceased(t, trustee, death, request))) {
                    return false;
                }
            }
            return true;
        }

        /**
         * Whether the person is alive after the day: a taxpayer by their death, a dependant by their life expectancy.
         */
        @SuppressWarnings("ConstantValue")
        private static boolean outlives(
                PersonId person, LocalDate day, ProjectionRequest request, LifeEvents calendar) {
            if (isTaxpayer(person, request)) {
                return calendar.getDeath(person).isAfter(day);
            }
            var dependant = request.findDependant(person);
            return dependant.isEmpty()
                    || dependant.get().getBirthDate() == null
                    || dependant.get().isAliveAfter(day);
        }

        private static boolean isTaxpayer(PersonId person, ProjectionRequest request) {
            return request.getTaxpayers().stream().anyMatch(t -> person.equals(t.getId()));
        }

        private static PersonId otherTaxpayer(PersonId taxpayer, ProjectionRequest request) {
            var taxpayers = request.getTaxpayers();
            return taxpayers.get(0).getId().equals(taxpayer)
                    ? taxpayers.get(1).getId()
                    : taxpayers.get(0).getId();
        }

        private static boolean yearEndsDecember31(@Nullable Corporation corporation) {
            return corporation == null
                    || corporation
                            .findTaxYearEnd()
                            .filter(end -> !TaxYear.isTheCalendarYears(end))
                            .isEmpty();
        }

        /**
         * Who holds the corporation's shares: the people and the trusts holding them directly, by its freeze's new
         * shares, or through a corporation of the plan holding them.
         */
        @SuppressWarnings("ConstantValue")
        private static void holders(
                Corporation corporation,
                Map<CorporationId, Corporation> byId,
                Set<CorporationId> seen,
                Set<PersonId> people,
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
                party.findPerson().ifPresent(people::add);
                party.findTrust().ifPresent(trusts::add);
                party.findCorporation().map(byId::get).ifPresent(parent -> holders(parent, byId, seen, people, trusts));
            }
        }

        /**
         * Whether the two are spouses or common-law partners immediately before the death (s. 251(6)(b), (b.1)): a
         * union begun by then (startDate, a common-law union's the day they became common-law partners, s. 248(1)
         * "common-law partner", CommonLawPartnersByTwelveMonths) and neither ended by a separation (endDate) nor a
         * divorce by it; with no union given, two taxpayers are spouses. A married couple separated by the death is
         * still connected by marriage until a divorce (s. 251(6)(b)): marriedAt.
         */
        @SuppressWarnings("ConstantValue")
        private static boolean spousesAt(
                PersonId deceased, PersonId survivor, LocalDate death, @Nullable List<Relationship> relationships) {
            var unions = relationships == null
                    ? List.<UnionRelationship>of()
                    : relationships.stream()
                            .flatMap(r -> Relationship.findUnion(r).stream())
                            .toList();
            if (unions.isEmpty()) {
                return true;
            }
            for (var union : unions) {
                if (union.getPersonIds() == null
                        || !union.getPersonIds().contains(deceased)
                        || !union.getPersonIds().contains(survivor)
                        || union.findStartDate()
                                .filter(start -> start.isAfter(death))
                                .isPresent()
                        || union.findEndDate()
                                .filter(end -> !end.isAfter(death))
                                .isPresent()
                        || union.findDivorceDate()
                                .filter(end -> !end.isAfter(death))
                                .isPresent()) {
                    continue;
                }
                return true;
            }
            return false;
        }

        /**
         * Whether the plan's will leaves the deceased's shares to the survivor (LifeEvents.findSpouseByWill), or the
         * rule takes it not to where the plan might: the deceased's latest union begun in the death's calendar year
         * or before (LifeEvents.unionBy), with no union given two taxpayers spouses, is with the survivor and isn't
         * ended for the will. A common-law union is ended by a separation (endDate) in the death's calendar year or
         * before, after the death too (LifeEvents.findSpouse: separatedBy reads the year, as marital status is on
         * December 31; findSpouseAtDeath keeps only a married spouse separated by then), although the two were
         * common-law partners immediately before the death (relatedToDeceased's spousesAt). A marriage is ended for
         * the will by a separation or a divorce on or before the death's day: the plan keeps a married spouse separated
         * after it (findSpouseAtDeath), whose gifts no succession law revokes, the two not separated at the death.
         * Conservative where the plan's answer turns on what the rule doesn't work out: a union begun after the death
         * in its calendar year (the plan, by year, has it begun), and a married spouse separated by the death whose
         * gifts the province's succession law doesn't revoke (PlanEvents.giftsToPartnerRevoked), the rule taking
         * neither to inherit; it then tests the other holders, refusing more than the plan needs, never less.
         */
        @SuppressWarnings("ConstantValue")
        private static boolean spouseByWillAt(
                PersonId deceased, PersonId survivor, LocalDate death, @Nullable List<Relationship> relationships) {
            var unions = relationships == null
                    ? List.<UnionRelationship>of()
                    : relationships.stream()
                            .flatMap(r -> Relationship.findUnion(r).stream())
                            .toList();
            if (unions.isEmpty()) {
                return true;
            }
            Year year = Year.from(death);
            UnionRelationship latest = null;
            for (var union : unions) {
                if (union.getPersonIds() != null
                        && union.getPersonIds().contains(deceased)
                        && !Year.from(startOf(union)).isAfter(year)
                        && (latest == null || !startOf(union).isBefore(startOf(latest)))) {
                    latest = union;
                }
            }
            if (latest == null
                    || !latest.getPersonIds().contains(survivor)
                    || startOf(latest).isAfter(death)
                    || latest.findDivorceDate()
                            .filter(end -> !end.isAfter(death))
                            .isPresent()) {
                return false;
            }
            var separation = latest.findEndDate().or(latest::findDivorceDate);
            return latest.getType() == UnionRelationship.Type.COMMON_LAW
                    ? separation.filter(end -> !Year.from(end).isAfter(year)).isEmpty()
                    : separation.filter(end -> !end.isAfter(death)).isEmpty();
        }

        /** Its startDate; none, before the plan (RelationshipNormalizer's LocalDate.MIN). */
        private static LocalDate startOf(UnionRelationship union) {
            return union.findStartDate().orElse(LocalDate.MIN);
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
