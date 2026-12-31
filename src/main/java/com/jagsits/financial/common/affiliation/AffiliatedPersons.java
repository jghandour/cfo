package com.jagsits.financial.common.affiliation;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Affiliated persons (s. 251.1(1), (4)(a)) from spouses and who controls which corporation: an individual and their
 * spouse or common-law partner (a); a corporation and a person, or each member of an affiliated group of persons (each
 * affiliated with every other, (3)), by whom it is controlled, and their spouses (b); two corporations each controlled
 * by a person or a group of persons (any group: only (b)(ii) says an affiliated one) whose members are each
 * affiliated with a member of the other's (c); a trust and each of its majority-interest beneficiaries, and each person
 * affiliated with one of them by the rest of the subsection (g); two trusts whose contributors are affiliated, connected
 * individuals deemed so ((4)(d)(iv)), and whose majority-interest beneficiaries or groups of beneficiaries are (h).
 * Worked out to a fixed point, since (b), (c) and (h) read affiliations they make, (g)'s from the fixed point without
 * it. Who controls and each trust's beneficiaries and contributors are the caller's facts ({@link Controllers},
 * {@link TrustFacts}): association reads control from the shares, capital is told both.
 */
public final class AffiliatedPersons {

    /** Two persons who are spouses or common-law partners. */
    @Builder(toBuilder = true)
    public record Spouses(PartyId first, PartyId second) {
        public Spouses {
            requireNonNull(first);
            requireNonNull(second);
        }
    }

    /**
     * A trust's majority-interest beneficiaries, majority-interest groups of beneficiaries and contributors (s.
     * 251.1(3)).
     */
    @Builder(toBuilder = true)
    public record TrustFacts(
            PartyId trust, List<PartyId> beneficiaries, List<Set<PartyId>> groups, List<PartyId> contributors) {
        public TrustFacts {
            requireNonNull(trust);
            beneficiaries = List.copyOf(beneficiaries);
            groups = groups.stream().map(Set::copyOf).toList();
            contributors = List.copyOf(contributors);
        }
    }

    /** The groups of persons that control each corporation, given who is affiliated so far. */
    @FunctionalInterface
    public interface Controllers {
        Map<CorporationId, List<Set<PartyId>>> of(BiPredicate<PartyId, PartyId> affiliated);
    }

    private final Map<PartyId, Set<PartyId>> affiliated = new HashMap<>();
    /** Read without (g): the same as {@code affiliated} where no trust is given. */
    private final Map<PartyId, Set<PartyId>> withoutTrusts;

    private final Map<CorporationId, List<List<PartyId>>> controlledBy = new LinkedHashMap<>();
    private final List<TrustFacts> trusts;
    private final List<Spouses> pairs;
    private final Controllers controllers;
    private final List<Spouses> connected;
    private final boolean includeConnected;
    /**
     * Affiliation with connected individuals deemed affiliated (s. 251.1(4)(d)(iv)), built lazily only when comparing
     * two trust contributors that are not already affiliated.
     */
    private @Nullable AffiliatedPersons forContributors;

    public AffiliatedPersons(List<Spouses> pairs, Controllers controllers) {
        this(pairs, controllers, List.of(), List.of());
    }

    /**
     * @param trusts each trust's facts (s. 251.1(3))
     * @param connected individuals connected by blood relationship, marriage, common-law partnership or adoption (s.
     *     251(6)), affiliated in testing contributors for (h) ((4)(d)(iv))
     */
    public AffiliatedPersons(
            List<Spouses> pairs, Controllers controllers, List<TrustFacts> trusts, List<Spouses> connected) {
        this(pairs, controllers, trusts, connected, false);
    }

    private AffiliatedPersons(
            List<Spouses> pairs,
            Controllers controllers,
            List<TrustFacts> trusts,
            List<Spouses> connected,
            boolean includeConnected) {
        this.trusts = List.copyOf(trusts);
        this.pairs = List.copyOf(pairs);
        this.controllers = controllers;
        this.connected = List.copyOf(connected);
        this.includeConnected = includeConnected;
        var spouses = new HashMap<PartyId, Set<PartyId>>();
        for (var pair : pairs) {
            link(pair.first(), pair.second());
            spouses.computeIfAbsent(pair.first(), _ -> new HashSet<>()).add(pair.second());
            spouses.computeIfAbsent(pair.second(), _ -> new HashSet<>()).add(pair.first());
        }
        if (includeConnected) {
            for (var pair : connected) {
                link(pair.first(), pair.second());
            }
        }
        close(controllers, spouses, false);
        if (trusts.stream().allMatch(t -> t.beneficiaries().isEmpty())) {
            withoutTrusts = affiliated;
            return;
        }
        // (g)(ii) reads the subsection without (g): who is affiliated with each beneficiary before any trust is.
        withoutTrusts = new HashMap<>();
        affiliated.forEach((party, others) -> withoutTrusts.put(party, Set.copyOf(others)));
        for (var trust : trusts) {
            for (var beneficiary : trust.beneficiaries()) {
                link(trust.trust(), beneficiary);
                withoutTrusts.getOrDefault(beneficiary, Set.of()).forEach(other -> link(trust.trust(), other));
            }
        }
        close(controllers, spouses, true);
    }

    /** (b), (c) and (h) to a fixed point, as they read the affiliations they make. */
    private void close(Controllers controllers, Map<PartyId, Set<PartyId>> spouses, boolean withTrusts) {
        boolean changed = true;
        while (changed) {
            changed = false;
            var controlling = controllers.of(this::isAffiliated);
            controlledBy.clear();
            for (var entry : controlling.entrySet()) {
                var affiliatedGroups = entry.getValue().stream()
                        .filter(this::affiliatedGroup)
                        .map(AffiliatedPersons::sorted)
                        .toList();
                controlledBy.put(entry.getKey(), affiliatedGroups);
                for (var group : affiliatedGroups) {
                    for (var member : group) {
                        changed |= link(entry.getKey(), member);
                        for (var spouse : spouses.getOrDefault(member, Set.of())) {
                            changed |= link(entry.getKey(), spouse);
                        }
                    }
                }
            }
            for (var x : controlling.keySet()) {
                for (var y : controlling.keySet()) {
                    if (!x.equals(y)
                            && !isAffiliated(x, y)
                            && controlledAlike(controlling.get(x), controlling.get(y))) {
                        changed |= link(x, y);
                    }
                }
            }
            for (var x : trusts) {
                for (var y : trusts) {
                    if (!x.trust().equals(y.trust())
                            && !isAffiliated(x.trust(), y.trust())
                            && trustsAffiliated(x, y, withTrusts)) {
                        changed |= link(x.trust(), y.trust());
                    }
                }
            }
        }
    }

    /**
     * (h): two trusts, a contributor to one affiliated with a contributor to the other (individuals connected by blood
     * relationship, marriage, common-law partnership or adoption deemed so, (4)(d)(iv)), and (i) a majority-interest
     * beneficiary of one with one of the other, (ii) a majority-interest beneficiary of one with each member of a
     * majority-interest group of the other, or (iii) each member of a majority-interest group of each with at least one
     * member of a majority-interest group of the other.
     */
    public boolean trustsAffiliated(TrustFacts first, TrustFacts second) {
        return trustsAffiliated(first, second, true);
    }

    private boolean trustsAffiliated(TrustFacts first, TrustFacts second, boolean withTrusts) {
        return contributorsAffiliated(first, second, withTrusts)
                && (beneficiariesAffiliated(first, second)
                        || beneficiaryWithAGroup(first, second)
                        || beneficiaryWithAGroup(second, first)
                        || (groupMeetsAGroup(first, second) && groupMeetsAGroup(second, first)));
    }

    private boolean contributorsAffiliated(TrustFacts first, TrustFacts second, boolean withTrusts) {
        return first.contributors().stream()
                .anyMatch(a -> second.contributors().stream().anyMatch(b -> contributorAffiliated(a, b, withTrusts)));
    }

    private boolean contributorAffiliated(PartyId first, PartyId second, boolean withTrusts) {
        if (isAffiliated(first, second)) {
            return true;
        }
        if (includeConnected || connected.isEmpty()) {
            return false;
        }
        if (forContributors == null) {
            forContributors = new AffiliatedPersons(pairs, controllers, trusts, connected, true);
        }
        return withTrusts
                ? forContributors.isAffiliated(first, second)
                : forContributors.isAffiliatedWithoutTrusts(first, second);
    }

    /** (h)(i). */
    private boolean beneficiariesAffiliated(TrustFacts first, TrustFacts second) {
        return first.beneficiaries().stream()
                .anyMatch(a -> second.beneficiaries().stream().anyMatch(b -> isAffiliated(a, b)));
    }

    /** (h)(ii): a majority-interest beneficiary of the first with each member of a group of the second. */
    private boolean beneficiaryWithAGroup(TrustFacts first, TrustFacts second) {
        return first.beneficiaries().stream()
                .anyMatch(b -> second.groups().stream()
                        .anyMatch(group -> group.stream().allMatch(member -> isAffiliated(b, member))));
    }

    /**
     * (h)(iii), one way: each member of a group of the first with at least one member of a group of the second ("a
     * majority-interest group of beneficiaries of the other trust", which need not be the one the other way finds).
     */
    private boolean groupMeetsAGroup(TrustFacts first, TrustFacts second) {
        return first.groups().stream().anyMatch(g1 -> second.groups().stream().anyMatch(g2 -> eachMatched(g1, g2)));
    }

    private static List<PartyId> sorted(Set<PartyId> group) {
        return group.stream().sorted(Comparator.comparing(Object::toString)).toList();
    }

    /** (c): a person or group controlling each, every member of each affiliated with at least one of the other's. */
    private boolean controlledAlike(List<Set<PartyId>> first, List<Set<PartyId>> second) {
        for (var g1 : first) {
            for (var g2 : second) {
                if (eachMatched(g1, g2) && eachMatched(g2, g1)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean eachMatched(Set<PartyId> group, Set<PartyId> other) {
        return group.stream().allMatch(member -> other.stream().anyMatch(o -> isAffiliated(member, o)));
    }

    /** ((3) "affiliated group of persons") each member affiliated with every other. */
    private boolean affiliatedGroup(Set<PartyId> group) {
        return group.stream().allMatch(a -> group.stream().allMatch(b -> isAffiliated(a, b)));
    }

    private boolean link(PartyId first, PartyId second) {
        if (first.equals(second)) {
            return false;
        }
        boolean added = affiliated.computeIfAbsent(first, _ -> new HashSet<>()).add(second);
        affiliated.computeIfAbsent(second, _ -> new HashSet<>()).add(first);
        return added;
    }

    /**
     * Whether they would be affiliated were the subsection read without (g), as (g)(ii) reads it: a registered plan's
     * trust is affiliated with whoever is so with its owner, its majority-interest beneficiary.
     */
    public boolean isAffiliatedWithoutTrusts(PartyId first, PartyId second) {
        return first.equals(second)
                || withoutTrusts.getOrDefault(first, Set.of()).contains(second);
    }

    /** Persons are affiliated with themselves ((4)(a)). */
    public boolean isAffiliated(PartyId first, PartyId second) {
        return first.equals(second) || affiliated.getOrDefault(first, Set.of()).contains(second);
    }

    /** Each person, and each affiliated group of persons, by whom the corporation is controlled ((b)). */
    public List<List<PartyId>> controlledBy(CorporationId corporation) {
        return controlledBy.getOrDefault(corporation, List.of());
    }

    /** Those affiliated with it, other than itself, in the order of the period's persons. */
    public List<PartyId> of(PartyId party, List<PartyId> persons) {
        return persons.stream()
                .filter(p -> !p.equals(party) && isAffiliated(party, p))
                .toList();
    }
}
