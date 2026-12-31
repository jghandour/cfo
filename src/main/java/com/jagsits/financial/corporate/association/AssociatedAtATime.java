package com.jagsits.financial.corporate.association;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Which corporations are associated with which at one time: s. 256(1)(a) to (e) for each two, a child's shares a
 * parent's where s. 256(1.3) deems them, then those associated with the same corporation associated with each other
 * Act-wide (s. 256(2)(a)) and for s. 125 after any Schedule 28 elections (s. 256(2)(b)(ii)). Control is "directly or
 * indirectly in any manner whatever" but in fact (s. 256(5.1)): the votes or the value (s. 256(1.2)(c)).
 */
final class AssociatedAtATime {

    private final Shares shares;
    private final RelatedPersons related;
    private final Map<PersonId, AssociationRequest.Individual> individuals = new HashMap<>();
    private final Map<PartyId, AssociationRequest.Trust> trusts = new HashMap<>();
    private final LocalDate time;
    /** Individuals under 18 at {@link #time}: empty when no minor exists, letting s. 256(1.3) short-circuit. */
    private final Set<PersonId> minors = new HashSet<>();
    /** s. 256(1.2)(f): each trust's shares its beneficiaries' and contributors'. */
    private final Shares.Deemed trustsShares;
    /** Memoized controllers per (corporation, deemed) within this time snapshot. */
    private final Map<Shares.Deemed, Map<CorporationId, List<Set<PartyId>>>> controllersCache = new HashMap<>();

    AssociatedAtATime(AssociationRequest request, Shares shares, RelatedPersons related, LocalDate time) {
        this.shares = shares;
        this.related = related;
        this.time = time;
        for (var i : request.getIndividuals()) {
            individuals.put(i.getId(), i);
            if (isMinor(i)) {
                minors.add(i.getId());
            }
        }
        request.getTrusts().forEach(t -> trusts.put(t.getId(), t));
        this.trustsShares = trustsShares(request, shares);
    }

    /**
     * s. 256(1.2)(f): a trust's shares are deemed owned by each beneficiary whose share of its accumulating income or
     * capital depends on a discretionary power, all of them ((ii)); by each other, the proportion their beneficial
     * interest's value is of all the interests' ((iii); one not given, an equal share of what the given ones leave); and
     * by whoever it received property from on s. 75(2)'s terms, all of them ((iv)). A beneficiary that is a trust
     * (an heir's estate) is deemed to own its part, and the shares so deemed its are deemed its own beneficiaries' in
     * turn; one that is a corporation, its shareholders' by value ((d)), which {@link Shares} works.
     */
    private static Shares.Deemed trustsShares(AssociationRequest request, Shares shares) {
        var trusts = new HashMap<PartyId, AssociationRequest.Trust>();
        request.getTrusts().forEach(t -> trusts.put(t.getId(), t));
        var deemed = new HashMap<CorporationId, Map<PartyId, List<Shares.Part>>>();
        for (var trust : request.getTrusts()) {
            var parts = deemedParts(trust, trusts);
            for (var corporation : shares.corporations()) {
                if (shares.holdsDirectly(trust.getId(), corporation)) {
                    deemed.computeIfAbsent(corporation, _ -> new HashMap<>()).put(trust.getId(), parts);
                }
            }
        }
        return Shares.Deemed.builder()
                .parts(deemed)
                .notByTrustees(Set.of())
                .children(Map.of())
                .build();
    }

    /** The parts of the shares owned or deemed owned by the trust deemed each of its beneficiaries' and contributors'. */
    private static List<Shares.Part> deemedParts(
            AssociationRequest.Trust trust, Map<PartyId, AssociationRequest.Trust> trusts) {
        var parts = new ArrayList<Shares.Part>();
        for (var b : trust.getBeneficiaries()) {
            var through = trusts.containsKey(b.getId())
                    ? deemedParts(getRequired(trusts, b.getId()), trusts)
                    : List.<Shares.Part>of();
            parts.add(Shares.Part.builder()
                    .share(trust.deemedShare(b))
                    .owners(Set.of(b.getId()))
                    .through(through)
                    .build());
        }
        if (!trust.getContributorIds().isEmpty()) {
            parts.add(Shares.Part.builder()
                    .share(Ratio.ONE)
                    .owners(Set.copyOf(trust.getContributorIds()))
                    .through(List.of())
                    .build());
        }
        return parts;
    }

    /** Each corporation's direct associates under s. 256(1)(a) to (e) and (4) at the time. */
    Map<CorporationId, Set<CorporationId>> direct() {
        var ids = shares.corporations();
        var direct = new LinkedHashMap<CorporationId, Set<CorporationId>>();
        ids.forEach(id -> direct.put(id, new HashSet<>()));
        for (int i = 0; i < ids.size(); i++) {
            for (int j = i + 1; j < ids.size(); j++) {
                var x = ids.get(i);
                var y = ids.get(j);
                if (associated(x, y)) {
                    getRequired(direct, x).add(y);
                    getRequired(direct, y).add(x);
                }
            }
        }
        return direct;
    }

    /** Each corporation's associates at the time (s. 256(2)(a): through every third corporation). */
    Map<CorporationId, Set<CorporationId>> associated() {
        return associated(direct());
    }

    static Map<CorporationId, Set<CorporationId>> associated(Map<CorporationId, Set<CorporationId>> direct) {
        return closure(direct, Set.of());
    }

    /**
     * Section 125 associates at the time (s. 256(2)(b)(ii)): direct associates and those joined through chains of
     * non-electing third corporations; an electing corporation stays directly associated with each side, so it stops
     * transitive association only for paths where it is an internal third corporation.
     */
    static Map<CorporationId, Set<CorporationId>> associatedForSmallBusinessDeduction(
            Map<CorporationId, Set<CorporationId>> direct, Set<CorporationId> electing) {
        return electing.isEmpty() ? associated(direct) : closure(direct, electing);
    }

    /**
     * Electing corporations whose business limit s. 256(2)(b)(ii) deems nil at this time: each electing corporation
     * directly associated with two corporations not directly associated with each other.
     */
    static Set<CorporationId> triggeredThirdCorporations(
            Map<CorporationId, Set<CorporationId>> direct, Set<CorporationId> electing) {
        if (electing.isEmpty()) {
            return Set.of();
        }
        var triggered = new LinkedHashSet<CorporationId>();
        for (var c : electing) {
            var neighbors = direct.get(c);
            if (neighbors != null && neighbors.size() >= 2 && hasUnassociatedPair(neighbors, direct)) {
                triggered.add(c);
            }
        }
        return triggered;
    }

    private static boolean hasUnassociatedPair(
            Set<CorporationId> neighbors, Map<CorporationId, Set<CorporationId>> direct) {
        var list = List.copyOf(neighbors);
        for (int i = 0; i < list.size(); i++) {
            var u = list.get(i);
            var uDirect = getRequired(direct, u);
            for (int j = i + 1; j < list.size(); j++) {
                if (!uDirect.contains(list.get(j))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static Map<CorporationId, Set<CorporationId>> closure(
            Map<CorporationId, Set<CorporationId>> direct, Set<CorporationId> electing) {
        var closed = new LinkedHashMap<CorporationId, Set<CorporationId>>();
        for (var x : direct.keySet()) {
            var reached = new LinkedHashSet<CorporationId>();
            reached.add(x);
            var pending = new ArrayList<>(getRequired(direct, x));
            while (!pending.isEmpty()) {
                var y = pending.removeLast();
                if (reached.add(y) && !electing.contains(y)) {
                    pending.addAll(getRequired(direct, y));
                }
            }
            reached.remove(x);
            closed.put(x, reached);
        }
        return closed;
    }

    /** Whether one controls the other at the time (s. 256(1)(a)), for Schedule 9's parents and subsidiaries. */
    boolean controls(CorporationId controller, CorporationId controlled) {
        return controlledBy(Set.of(controller), Shares.Deemed.NONE).contains(controlled);
    }

    /** s. 256(1)(a) to (e), but as s. 256(4) saves. */
    private boolean associated(CorporationId x, CorporationId y) {
        var deemed = childrensShares(x, y, Set.of());
        return associated(x, y, deemed) && !saved(x, y, deemed);
    }

    /**
     * s. 256(4): associated "by reason of both of the corporations being controlled by the same executor ... or
     * trustee", who didn't acquire control of them "as a result of one or more estates or trusts created by the same
     * individual or two or more individuals not dealing with each other at arm's length" ((a)), the estate or trust
     * under which control of each was acquired having "arose only on the death of the individual creating" it ((b)).
     * The Minister's satisfaction is the facts the request gives.
     *
     * <p>Readings: "the same ... trustee" includes the same co-trustees (Interpretation Act s. 33(2): the singular
     * includes the plural); each corporation's estates or trusts are those of the trustees whose property reaches it,
     * which together must control it, else control wasn't acquired under them. "By reason of": saved only where the
     * pair wouldn't be associated with the trustees not owning those trusts' shares of the one (and of the corporations
     * above it), nor again of the other: one side at a time, the words being "both of the corporations being controlled
     * by the same ... trustee", so that control is the reason only where without it over either one the pair wouldn't
     * be associated; stricter than taking both sides' away at once. Any other reason at the time (the beneficiaries'
     * deemed shares, (c) to (e)) stands. Not at arm's length: related (s. 251(1)(a)). s. 256(2) still joins a saved
     * pair through a third corporation.
     */
    private boolean saved(CorporationId x, CorporationId y, Shares.Deemed deemed) {
        if (!shares.hasTrustees()) {
            return false;
        }
        var controllersX = controllers(x, deemed);
        var controllersY = controllers(y, deemed);
        var withoutX = new HashSet<Shares.TrustHolding>();
        var withoutY = new HashSet<Shares.TrustHolding>();
        boolean same = false;
        for (var trustees : new LinkedHashSet<>(shares.trusteesOf().values())) {
            if (!controllersX.contains(trustees) || !controllersY.contains(trustees)) {
                continue;
            }
            var estates = new LinkedHashSet<PartyId>();
            shares.trusteesOf().forEach((trust, its) -> {
                if (its.equals(trustees)) {
                    estates.add(trust);
                }
            });
            var underX = under(estates, x);
            var underY = under(estates, y);
            if (!controlledBy(estates, Shares.Deemed.NONE).contains(x)
                    || !controlledBy(estates, Shares.Deemed.NONE).contains(y)
                    || !createdApart(underX, underY)) {
                return false;
            }
            withoutX.addAll(holdingsAbove(underX, x));
            withoutY.addAll(holdingsAbove(underY, y));
            same = true;
        }
        return same
                && !associated(x, y, childrensShares(x, y, withoutX))
                && !associated(x, y, childrensShares(x, y, withoutY));
    }

    /** The trusts whose property reaches the corporation. */
    private Set<PartyId> under(Set<PartyId> estates, CorporationId corporation) {
        var under = new LinkedHashSet<PartyId>();
        estates.stream()
                .filter(t -> shares.reaches(t, corporation, Shares.Deemed.NONE))
                .forEach(under::add);
        return under;
    }

    /**
     * s. 256(4)(a) and (b): each arose only on its creator's death, none is both's, and no creator of the one's is the
     * same as or related to a creator of the other's.
     */
    private boolean createdApart(Set<PartyId> underX, Set<PartyId> underY) {
        if (underX.isEmpty() || underY.isEmpty() || underX.stream().anyMatch(underY::contains)) {
            return false;
        }
        for (var tx : underX) {
            for (var ty : underY) {
                var dx = getRequired(trusts, tx).findAroseOnDeathOf();
                var dy = getRequired(trusts, ty).findAroseOnDeathOf();
                if (dx.isEmpty() || dy.isEmpty() || dx.get().equals(dy.get()) || related.related(dx.get(), dy.get())) {
                    return false;
                }
            }
        }
        return true;
    }

    /** The trusts' holdings of the corporation and of every corporation above it. */
    private Set<Shares.TrustHolding> holdingsAbove(Set<PartyId> estates, CorporationId corporation) {
        var holdings = new HashSet<Shares.TrustHolding>();
        for (var z : shares.andAbove(corporation)) {
            estates.forEach(t -> holdings.add(Shares.TrustHolding.of(z, t)));
        }
        return holdings;
    }

    private boolean associated(CorporationId x, CorporationId y, Shares.Deemed deemed) {
        if (controlledBy(Set.of(x), deemed).contains(y)
                || controlledBy(Set.of(y), deemed).contains(x)) {
            return true;
        }
        var controllersX = controllers(x, deemed);
        var controllersY = controllers(y, deemed);
        if (controllersX.stream().anyMatch(controllersY::contains)) {
            return true;
        }
        Kin kin =
                (a, b) -> a.equals(b) ? shares.owns(a, x, deemed) && shares.owns(a, y, deemed) : related.related(a, b);
        var personsX = persons(controllersX);
        var personsY = persons(controllersY);
        return relatedPersonsWithAQuarter(personsX, personsY, x, y, deemed, kin)
                || personAndRelatedGroup(personsX, controllersY, y, deemed, kin)
                || personAndRelatedGroup(personsY, controllersX, x, deemed, kin)
                || relatedGroups(controllersX, controllersY, x, y, deemed, kin);
    }

    /** s. 256(1)(c). */
    private boolean relatedPersonsWithAQuarter(
            List<PartyId> personsX,
            List<PartyId> personsY,
            CorporationId x,
            CorporationId y,
            Shares.Deemed deemed,
            Kin kin) {
        for (var p : personsX) {
            for (var q : personsY) {
                if (kin.of(p, q)
                        && (aQuarterOfEach(Set.of(p), x, y, deemed) || aQuarterOfEach(Set.of(q), x, y, deemed))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** s. 256(1)(d): one person controlling one, related to each member of a group controlling the other. */
    private boolean personAndRelatedGroup(
            List<PartyId> persons,
            List<Set<PartyId>> otherControllers,
            CorporationId other,
            Shares.Deemed deemed,
            Kin kin) {
        for (var p : persons) {
            for (var group : otherControllers) {
                if (group.size() >= 2
                        && group.stream().allMatch(m -> kin.of(p, m))
                        && shares.ownAQuarter(Set.of(p), other, deemed)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** s. 256(1)(e). */
    private boolean relatedGroups(
            List<Set<PartyId>> controllersX,
            List<Set<PartyId>> controllersY,
            CorporationId x,
            CorporationId y,
            Shares.Deemed deemed,
            Kin kin) {
        for (var g1 : controllersX) {
            if (g1.size() < 2 || !related.relatedGroup(g1)) {
                continue;
            }
            for (var g2 : controllersY) {
                if (g2.size() < 2 || !related.relatedGroup(g2)) {
                    continue;
                }
                var both = new HashSet<>(g1);
                both.retainAll(g2);
                if (!both.isEmpty()
                        && g1.stream().allMatch(a -> g2.stream().allMatch(b -> kin.of(a, b)))
                        && aQuarterOfEach(both, x, y, deemed)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean aQuarterOfEach(Set<PartyId> owners, CorporationId x, CorporationId y, Shares.Deemed deemed) {
        return shares.ownAQuarter(owners, x, deemed) && shares.ownAQuarter(owners, y, deemed);
    }

    /**
     * Who controls the corporation: each person who does, each group of persons in respect of it (two or more, each
     * owning its shares, s. 256(1.2)(a)) that does, and by simultaneous control (s. 256(6.1)(a)(ii), (b)(ii)) any
     * person or group that controls a controlling corporation or replaces a corporate member of a controlling group.
     */
    private List<Set<PartyId>> controllers(CorporationId x, Shares.Deemed deemed) {
        var byCorp = controllersCache.computeIfAbsent(deemed, _ -> new HashMap<>());
        var known = byCorp.get(x);
        if (known != null) {
            return known;
        }
        return controllers(x, deemed, byCorp, new HashSet<>());
    }

    private List<Set<PartyId>> controllers(
            CorporationId x,
            Shares.Deemed deemed,
            Map<CorporationId, List<Set<PartyId>>> byCorp,
            Set<CorporationId> visiting) {
        var known = byCorp.get(x);
        if (known != null) {
            return known;
        }
        if (!visiting.add(x)) {
            return List.of();
        }
        var controllers = new LinkedHashSet<Set<PartyId>>();
        var singleCorps = new ArrayList<CorporationId>();
        var owners = new ArrayList<PartyId>();
        for (var p : shares.persons()) {
            if (!p.equals(x) && controlledBy(Set.of(p), deemed).contains(x)) {
                controllers.add(Set.of(p));
                if (p instanceof CorporationId corp) {
                    singleCorps.add(corp);
                }
            }
            if (shares.owns(p, x, deemed)) {
                owners.add(p);
            }
        }
        // s. 256(6.1)(a)(ii): any person or group that controls a parent corporation controls the subsidiary.
        for (int i = 0; i < singleCorps.size(); i++) {
            for (var parentController : controllers(singleCorps.get(i), deemed, byCorp, visiting)) {
                if (!parentController.contains(x)) {
                    controllers.add(parentController);
                }
            }
        }
        // s. 256(1.2)(a) and s. 256(6.1)(b)(ii): each controlling group of owners, and any group formed by replacing
        // corporate members of it with persons or groups that control them. Memoize expansions per corporate-member
        // subset and reuse scratch sets so multi-tier trust chains do not blow up in time or allocations.
        Expansion expansion = null;
        for (var group : Groups.of(owners)) {
            if (controlledBy(group, deemed).contains(x)) {
                if (hasCorporateMember(group)) {
                    if (expansion == null) {
                        expansion = new Expansion();
                    }
                    var nonCorp = expansion.nonCorp;
                    var corps = expansion.corps;
                    var scratch = expansion.scratch;
                    nonCorp.clear();
                    corps.clear();
                    for (var member : group) {
                        if (member instanceof CorporationId corp) {
                            corps.add(corp);
                        } else {
                            nonCorp.add(member);
                        }
                    }
                    var expanded = expansion.byCorps.get(corps);
                    if (expanded == null) {
                        var corpsKey = Set.copyOf(corps);
                        expanded = expandCorporations(x, corpsKey, deemed, byCorp, visiting, scratch);
                        expansion.byCorps.put(corpsKey, expanded);
                    }
                    for (var exp : expanded) {
                        if (nonCorp.isEmpty()) {
                            controllers.add(exp);
                        } else {
                            scratch.clear();
                            scratch.addAll(nonCorp);
                            scratch.addAll(exp);
                            if (!controllers.contains(scratch)) {
                                controllers.add(Set.copyOf(scratch));
                            }
                        }
                    }
                } else {
                    controllers.add(group);
                }
            }
        }
        visiting.remove(x);
        var result = List.copyOf(controllers);
        if (visiting.isEmpty()) {
            byCorp.put(x, result);
        }
        return result;
    }

    private static final class Expansion {
        final Map<Set<CorporationId>, Set<Set<PartyId>>> byCorps = new HashMap<>();
        final Set<PartyId> nonCorp = new HashSet<>();
        final Set<CorporationId> corps = new HashSet<>();
        final Set<PartyId> scratch = new HashSet<>();
    }

    private static boolean hasCorporateMember(Set<PartyId> group) {
        for (var member : group) {
            if (member instanceof CorporationId) {
                return true;
            }
        }
        return false;
    }

    private Set<Set<PartyId>> expandCorporations(
            CorporationId target,
            Set<CorporationId> corps,
            Shares.Deemed deemed,
            Map<CorporationId, List<Set<PartyId>>> byCorp,
            Set<CorporationId> visiting,
            Set<PartyId> scratch) {
        var it = corps.iterator();
        Set<Set<PartyId>> frontier = corpOptions(target, it.next(), deemed, byCorp, visiting);
        while (it.hasNext()) {
            var options = corpOptions(target, it.next(), deemed, byCorp, visiting);
            var next = new LinkedHashSet<Set<PartyId>>();
            for (var acc : frontier) {
                for (var opt : options) {
                    scratch.clear();
                    scratch.addAll(acc);
                    scratch.addAll(opt);
                    if (!next.contains(scratch)) {
                        next.add(Set.copyOf(scratch));
                    }
                }
            }
            frontier = next;
        }
        return frontier;
    }

    private Set<Set<PartyId>> corpOptions(
            CorporationId target,
            CorporationId corp,
            Shares.Deemed deemed,
            Map<CorporationId, List<Set<PartyId>>> byCorp,
            Set<CorporationId> visiting) {
        var options = new LinkedHashSet<Set<PartyId>>();
        options.add(Set.of(corp));
        for (var sub : controllers(corp, deemed, byCorp, visiting)) {
            if (!sub.contains(target)) {
                options.add(sub);
            }
        }
        return options;
    }

    private static List<PartyId> persons(List<Set<PartyId>> controllers) {
        return controllers.stream()
                .filter(k -> k.size() == 1)
                .map(k -> k.iterator().next())
                .toList();
    }

    private Set<CorporationId> controlledBy(Set<PartyId> persons, Shares.Deemed deemed) {
        return shares.controlledBy(persons, deemed, Shares.Measure.VALUE);
    }

    /**
     * s. 256(1.3), for whether x and y are associated: the shares of either a child under 18 owns are deemed a
     * parent's who controls the other, or is in a group that does; (1.2) applies to (1.3), so those (d) deems the
     * child's through the corporations it holds, or a trust's corporate beneficiary, too ({@code children}).
     */
    private Shares.Deemed childrensShares(CorporationId x, CorporationId y, Set<Shares.TrustHolding> notByTrustees) {
        var byTrusts = notByTrustees.isEmpty()
                ? trustsShares
                : trustsShares.toBuilder().notByTrustees(notByTrustees).build();
        if (minors.isEmpty()) {
            return byTrusts;
        }
        var deemed = new HashMap<CorporationId, Map<PartyId, List<Shares.Part>>>();
        for (var corporation : shares.corporations()) {
            var parts = new HashMap<PartyId, List<Shares.Part>>();
            for (var holder : shares.holders(corporation)) {
                var held = trustsShares.parts(corporation, holder);
                if (!held.isEmpty()) {
                    parts.put(holder, held);
                }
            }
            deemed.put(corporation, parts);
        }
        var controllersX = controllers(x, byTrusts);
        var controllersY = controllers(y, byTrusts);
        deemed.put(x, childrensShares(x, controllersY));
        deemed.put(y, childrensShares(y, controllersX));
        return Shares.Deemed.builder()
                .parts(deemed)
                .notByTrustees(notByTrustees)
                .children(Map.of(x, children(x, controllersY), y, children(y, controllersX)))
                .build();
    }

    /** Each parent with the children whose shares of the held corporation, owned or deemed, are deemed the parent's. */
    private Map<PartyId, Set<PartyId>> children(CorporationId held, List<Set<PartyId>> otherControllers) {
        var byParent = new HashMap<PartyId, Set<PartyId>>();
        for (var child : minors) {
            for (var parent : parents(Set.of(child), held, otherControllers)) {
                byParent.computeIfAbsent(parent, _ -> new HashSet<>()).add(child);
            }
        }
        return byParent;
    }

    /**
     * Each holder's deemed parts, a parent of a child owning one (a child's own shares, or the part of a trust's deemed
     * theirs: s. 256(1.2)(f) applies to (1.3)) among its owners.
     */
    private Map<PartyId, List<Shares.Part>> childrensShares(CorporationId held, List<Set<PartyId>> otherControllers) {
        var deemed = new HashMap<PartyId, List<Shares.Part>>();
        for (var holder : shares.holders(held)) {
            var parts = new ArrayList<Shares.Part>();
            for (var part : trustsShares.parts(held, holder)) {
                parts.add(withParents(part, held, otherControllers));
            }
            var parents = parents(Set.of(holder), held, otherControllers);
            if (!parents.isEmpty()) {
                parts.add(Shares.Part.builder()
                        .share(Ratio.ONE)
                        .owners(parents)
                        .through(List.of())
                        .build());
            }
            if (!parts.isEmpty()) {
                deemed.put(holder, parts);
            }
        }
        return deemed;
    }

    /** A trust's part with the parents of a child owning it among its owners, through each trust beneficiary's too. */
    private Shares.Part withParents(Shares.Part part, CorporationId held, List<Set<PartyId>> otherControllers) {
        var owners = new HashSet<>(part.owners());
        owners.addAll(parents(part.owners(), held, otherControllers));
        return part.toBuilder()
                .owners(owners)
                .through(part.through().stream()
                        .map(p -> withParents(p, held, otherControllers))
                        .toList())
                .build();
    }

    /**
     * The parents of those under 18 among the owners who control the other corporation, or are in a group that does,
     * but for a child who manages the held one without a significant degree of a parent's influence.
     */
    private Set<PartyId> parents(Set<PartyId> owners, CorporationId held, List<Set<PartyId>> otherControllers) {
        if (minors.isEmpty()) {
            return Set.of();
        }
        Set<PartyId> parents = null;
        for (var owner : owners) {
            if (!(owner instanceof PersonId person) || !minors.contains(person)) {
                continue;
            }
            var child = individuals.get(person);
            if (child == null || child.getIndependentlyManagedCorporationIds().contains(held)) {
                continue;
            }
            for (var parent : child.getParentIds()) {
                for (int i = 0; i < otherControllers.size(); i++) {
                    if (otherControllers.get(i).contains(parent)) {
                        if (parents == null) {
                            parents = new HashSet<>();
                        }
                        parents.add(parent);
                        break;
                    }
                }
            }
        }
        return parents == null ? Set.of() : parents;
    }

    /** "Under 18 years of age" at the time. */
    private boolean isMinor(AssociationRequest.Individual individual) {
        return individual
                .findBirthDate()
                .filter(born -> time.isBefore(born.plusYears(18)))
                .isPresent();
    }

    /** Related, or the same person owning shares of both corporations (s. 256(1.5)). */
    @FunctionalInterface
    private interface Kin {
        boolean of(PartyId a, PartyId b);
    }
}
