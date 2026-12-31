package com.jagsits.financial.corporate.association;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.Builder;

/**
 * Who is related to whom at a time (s. 251(2) to (6)): the individuals the request connects, then the corporations
 * and the persons controlling them, worked out again until nothing more is related, since a corporation's relation
 * makes groups related; then the corporations related through a third (s. 251(3)), once, and s. 251(2) again with
 * them. Control here is the votes (de jure), through the corporations controlled.
 *
 * <p>s. 251 has no s. 256(1.2)(a): a group that controls is taken as two or more of the corporation's shareholders, a
 * related one whenever it's in a position to control (s. 251(5)(a)), an unrelated one only where each member's votes
 * are needed (otherwise any shareholder would make one with those who control: Silicon Graphics, 2002 FCA 260).
 */
final class RelatedPersons {

    private final Shares shares;
    private final Map<PartyId, Set<PartyId>> related = new HashMap<>();
    /** Who controls each corporation: the shares alone say, so the same in every round below. */
    private final Map<CorporationId, Control> control = new HashMap<>();

    /**
     * @param persons each person who controls the corporation alone
     * @param groups  each direct or indirect controlling group of the corporation (s. 256(6.1))
     * @param needed  those of them whose every member's votes are needed
     */
    @Builder(toBuilder = true)
    private record Control(List<PartyId> persons, List<Set<PartyId>> groups, Set<Set<PartyId>> needed) {
        Control {
            persons = List.copyOf(persons);
            groups = List.copyOf(groups);
            needed = Set.copyOf(needed);
        }
    }

    RelatedPersons(Shares shares, AssociationRequest.Period period) {
        this.shares = shares;
        for (var c : shares.corporations()) {
            controlOf(c);
        }
        for (var pair : period.getRelatedIndividuals()) {
            addRelated(pair.getPersonIds().getFirst(), pair.getPersonIds().get(1));
        }
        relateUnderSubsection2();
        throughThirdCorporations();
        relateUnderSubsection2();
    }

    private boolean addRelated(PartyId a, PartyId b) {
        boolean added = related.computeIfAbsent(a, _ -> new HashSet<>()).add(b);
        if (added) {
            related.computeIfAbsent(b, _ -> new HashSet<>()).add(a);
        }
        return added;
    }

    /** s. 251(2)(b) and (c), worked again until nothing more is related, a relation found making more. */
    private void relateUnderSubsection2() {
        var corps = shares.corporations();
        int n = corps.size();
        @SuppressWarnings("unchecked")
        List<Set<PartyId>>[] relatedByCorp = new List[n];
        @SuppressWarnings("unchecked")
        List<Set<PartyId>>[] unrelatedByCorp = new List[n];
        boolean changed = true;
        while (changed) {
            for (int i = 0; i < n; i++) {
                var of = getRequired(control, corps.get(i));
                var rel = new ArrayList<Set<PartyId>>();
                var unrel = new ArrayList<Set<PartyId>>();
                for (var group : of.groups()) {
                    if (relatedGroup(group)) {
                        rel.add(group);
                    } else if (of.needed().contains(group)) {
                        unrel.add(group);
                    }
                }
                relatedByCorp[i] = rel;
                unrelatedByCorp[i] = unrel;
            }
            var newA = new ArrayList<PartyId>();
            var newB = new ArrayList<PartyId>();
            for (int i = 0; i < n; i++) {
                CorporationId x = corps.get(i);
                relatedToCorporation(x, relatedByCorp[i], newA, newB);
                for (int j = i + 1; j < n; j++) {
                    CorporationId y = corps.get(j);
                    if (!related(x, y)
                            && corporationsRelated(
                                    x, y, relatedByCorp[i], unrelatedByCorp[i], relatedByCorp[j], unrelatedByCorp[j])) {
                        newA.add(x);
                        newB.add(y);
                    }
                }
            }
            changed = false;
            for (int k = 0; k < newA.size(); k++) {
                if (addRelated(newA.get(k), newB.get(k))) {
                    changed = true;
                }
            }
        }
    }

    boolean related(PartyId a, PartyId b) {
        var set = related.get(a);
        return set != null && set.contains(b);
    }

    /** s. 251(4) "related group". */
    boolean relatedGroup(Set<PartyId> group) {
        int size = group.size();
        if (size <= 1) {
            return true;
        }
        var members = group.toArray(new PartyId[size]);
        for (int i = 0; i < size; i++) {
            var set = related.get(members[i]);
            if (set == null) {
                return false;
            }
            for (int j = i + 1; j < size; j++) {
                if (!set.contains(members[j])) {
                    return false;
                }
            }
        }
        return true;
    }

    /** s. 251(2)(b): a person controlling it, a member of a related group controlling it, and anyone related to them. */
    private void relatedToCorporation(
            CorporationId x, List<Set<PartyId>> relatedGroups, List<PartyId> outA, List<PartyId> outB) {
        var controlling = new HashSet<>(persons(x));
        for (int i = 0; i < relatedGroups.size(); i++) {
            controlling.addAll(relatedGroups.get(i));
        }
        for (var p : controlling) {
            if (!related(x, p)) {
                outA.add(x);
                outB.add(p);
            }
            var pRelated = related.get(p);
            if (pRelated != null) {
                for (var q : pRelated) {
                    if (!q.equals(x) && !related(x, q)) {
                        outA.add(x);
                        outB.add(q);
                    }
                }
            }
        }
    }

    /** s. 251(2)(c). */
    private boolean corporationsRelated(
            CorporationId x,
            CorporationId y,
            List<Set<PartyId>> relatedX,
            List<Set<PartyId>> unrelatedX,
            List<Set<PartyId>> relatedY,
            List<Set<PartyId>> unrelatedY) {
        var personsX = persons(x);
        var personsY = persons(y);
        if (sameController(personsX, personsY, relatedX, unrelatedX, relatedY, unrelatedY)) {
            return true;
        }
        Kin kin = (a, b) -> a.equals(b)
                ? shares.holdsDirectlyOrAsTrustee(a, x) && shares.holdsDirectlyOrAsTrustee(a, y)
                : related(a, b);
        for (int i = 0; i < personsX.size(); i++) {
            PartyId p = personsX.get(i);
            for (int j = 0; j < personsY.size(); j++) {
                PartyId q = personsY.get(j);
                if (!p.equals(q) && kin.of(p, q)) {
                    return true;
                }
            }
        }
        return personAndGroup(personsX, relatedY, unrelatedY, kin)
                || personAndGroup(personsY, relatedX, unrelatedX, kin)
                || relatedAndUnrelatedGroups(relatedX, unrelatedY, kin)
                || relatedAndUnrelatedGroups(relatedY, unrelatedX, kin)
                || unrelatedGroups(unrelatedX, unrelatedY, kin);
    }

    /** s. 251(2)(c)(i). */
    private static boolean sameController(
            List<PartyId> personsX,
            List<PartyId> personsY,
            List<Set<PartyId>> relatedX,
            List<Set<PartyId>> unrelatedX,
            List<Set<PartyId>> relatedY,
            List<Set<PartyId>> unrelatedY) {
        for (int i = 0; i < personsX.size(); i++) {
            if (personsY.contains(personsX.get(i))) {
                return true;
            }
        }
        for (int i = 0; i < relatedX.size(); i++) {
            if (relatedY.contains(relatedX.get(i))) {
                return true;
            }
        }
        for (int i = 0; i < unrelatedX.size(); i++) {
            if (unrelatedY.contains(unrelatedX.get(i))) {
                return true;
            }
        }
        return false;
    }

    /** s. 251(2)(c)(iii) and (iv). */
    private static boolean personAndGroup(
            List<PartyId> persons, List<Set<PartyId>> relatedGroups, List<Set<PartyId>> unrelatedGroups, Kin kin) {
        for (int i = 0; i < persons.size(); i++) {
            PartyId p = persons.get(i);
            for (int j = 0; j < relatedGroups.size(); j++) {
                for (var m : relatedGroups.get(j)) {
                    if (kin.of(p, m)) {
                        return true;
                    }
                }
            }
            for (int j = 0; j < unrelatedGroups.size(); j++) {
                if (allKin(p, unrelatedGroups.get(j), kin)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean allKin(PartyId p, Set<PartyId> group, Kin kin) {
        for (var m : group) {
            if (!kin.of(p, m)) {
                return false;
            }
        }
        return true;
    }

    /** s. 251(2)(c)(v). */
    private static boolean relatedAndUnrelatedGroups(
            List<Set<PartyId>> relatedGroups, List<Set<PartyId>> unrelatedGroups, Kin kin) {
        for (int i = 0; i < relatedGroups.size(); i++) {
            var g1 = relatedGroups.get(i);
            for (int j = 0; j < unrelatedGroups.size(); j++) {
                var g2 = unrelatedGroups.get(j);
                for (var a : g1) {
                    if (allKin(a, g2, kin)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** s. 251(2)(c)(vi), either way round. */
    private static boolean unrelatedGroups(List<Set<PartyId>> unrelatedX, List<Set<PartyId>> unrelatedY, Kin kin) {
        for (int i = 0; i < unrelatedX.size(); i++) {
            var g1 = unrelatedX.get(i);
            for (int j = 0; j < unrelatedY.size(); j++) {
                var g2 = unrelatedY.get(j);
                if (eachRelatedToOne(g1, g2, kin) || eachRelatedToOne(g2, g1, kin)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean eachRelatedToOne(Set<PartyId> g1, Set<PartyId> g2, Kin kin) {
        for (var a : g1) {
            boolean found = false;
            for (var b : g2) {
                if (kin.of(a, b)) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                return false;
            }
        }
        return true;
    }

    /**
     * s. 251(3): two corporations each related to a third "within the meaning of subsection 251(2)", so on the
     * relations s. 251(2) gives before any s. 251(3) deems, which then count for s. 251(2) (its "for the purposes of
     * subsections 251(1) and 251(2)") but not for a second application of s. 251(3) (S1-F5-C1 ¶1.21, Example 5).
     */
    private void throughThirdCorporations() {
        var corps = shares.corporations();
        var newA = new ArrayList<PartyId>();
        var newB = new ArrayList<PartyId>();
        for (int zi = 0; zi < corps.size(); zi++) {
            var z = corps.get(zi);
            var toZ = new ArrayList<CorporationId>();
            for (int xi = 0; xi < corps.size(); xi++) {
                var x = corps.get(xi);
                if (!x.equals(z) && related(x, z)) {
                    toZ.add(x);
                }
            }
            for (int i = 0; i < toZ.size(); i++) {
                var x = toZ.get(i);
                for (int j = i + 1; j < toZ.size(); j++) {
                    var y = toZ.get(j);
                    if (!related(x, y)) {
                        newA.add(x);
                        newB.add(y);
                    }
                }
            }
        }
        for (int k = 0; k < newA.size(); k++) {
            addRelated(newA.get(k), newB.get(k));
        }
    }

    private Control controlOf(CorporationId x) {
        Control existing = control.get(x);
        if (existing != null) {
            return existing;
        }
        Control computed = control(x);
        control.put(x, computed);
        return computed;
    }

    /**
     * Direct and indirect controllers of {@code x} under s. 251 and s. 256(6.1)(a)(ii), (b)(ii): each controlling
     * person, each controlling group of a controlling corporation, and each first-tier controlling group with any
     * corporate member optionally replaced by a person or group that controls it.
     */
    private Control control(CorporationId x) {
        var persons = new ArrayList<PartyId>();
        for (var p : shares.persons()) {
            if (!p.equals(x) && controls(Set.of(p), x)) {
                persons.add(p);
            }
        }
        var groups = new LinkedHashSet<Set<PartyId>>();
        for (var p : persons) {
            p.findCorporation()
                    .filter(shares::exists)
                    .ifPresent(c -> groups.addAll(controlOf(c).groups()));
        }
        for (var group : Groups.of(shares.holdersAndTrustees(x))) {
            if (controls(group, x)) {
                expandGroup(List.copyOf(group), 0, new LinkedHashSet<>(), groups);
            }
        }
        var needed = new HashSet<Set<PartyId>>();
        for (var group : groups) {
            if (eachNeeded(group, x)) {
                needed.add(group);
            }
        }
        return Control.builder()
                .persons(persons)
                .groups(List.copyOf(groups))
                .needed(needed)
                .build();
    }

    private void expandGroup(List<PartyId> members, int index, Set<PartyId> chosen, Set<Set<PartyId>> groups) {
        if (index == members.size()) {
            if (chosen.size() >= 2) {
                groups.add(Set.copyOf(chosen));
            }
            return;
        }
        PartyId member = members.get(index);
        var options = new ArrayList<Set<PartyId>>();
        options.add(Set.of(member));
        member.findCorporation().filter(shares::exists).ifPresent(c -> {
            Control sub = controlOf(c);
            sub.persons().forEach(p -> options.add(Set.of(p)));
            options.addAll(sub.groups());
        });
        for (var option : options) {
            var next = new LinkedHashSet<>(chosen);
            next.addAll(option);
            expandGroup(members, index + 1, next, groups);
        }
    }

    /** Each person who controls the corporation alone. */
    private List<PartyId> persons(CorporationId corporation) {
        return getRequired(control, corporation).persons();
    }

    private boolean eachNeeded(Set<PartyId> group, CorporationId x) {
        for (var member : group) {
            var rest = new HashSet<>(group);
            rest.remove(member);
            if (controls(rest, x)) {
                return false;
            }
        }
        return true;
    }

    private boolean controls(Set<PartyId> persons, CorporationId x) {
        return shares.controlledBy(persons, Shares.Deemed.NONE, Shares.Measure.SHARES)
                .contains(x);
    }

    /** Related, or the same person holding shares of both corporations (s. 251(5)(c)). */
    @FunctionalInterface
    private interface Kin {
        boolean of(PartyId a, PartyId b);
    }
}
