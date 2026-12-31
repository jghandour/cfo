package com.jagsits.financial.corporate.association;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.affiliation.ShareClass;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.ShareClassId;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A period's shares: who holds what of each corporation, and so who owns and controls it (s. 256(1.2), (6.1)). A
 * specified class's shares are taken as neither issued nor owned (s. 256(1.6)(b)). Its {@code controlledBy} is s. 251
 * and 256's control, not {@link com.jagsits.financial.common.affiliation.ShareControllers}'s s. 251.1(3), which those
 * deemings don't touch; both count votes the same way, kept apart for that.
 */
final class Shares {

    private final Map<CorporationId, Shareholdings> corporations = new LinkedHashMap<>();
    private final List<CorporationId> corporationIds;
    private final Map<CorporationId, Map<ShareClassId, ShareClass>> classes = new LinkedHashMap<>();
    private final Map<CorporationId, List<HoldingEntry>> holdingEntries = new HashMap<>();
    private final List<PartyId> persons = new ArrayList<>();
    /** Each trust's trustees in the period, where it has any (s. 104(1)). */
    private final Map<PartyId, Set<PartyId>> trusteesOf = new LinkedHashMap<>();
    // Each corporation's shares' value (all, common) and votes, the specified classes out: fixed in the period.
    private final Map<CorporationId, Ratio> wholeValues = new HashMap<>();
    private final Map<CorporationId, Ratio> commonValues = new HashMap<>();
    private final Map<CorporationId, Ratio> allVotes = new HashMap<>();
    // part's answer for a holding corporation, for the owners and the deemed it was last asked with.
    private @Nullable Set<PartyId> partOwners;
    private @Nullable Deemed partDeemed;
    private final Map<CorporationId, Ratio> partOf = new HashMap<>();
    // withChildren's answer for each corporation, for the owners and the deemed it was last asked with.
    private @Nullable Set<PartyId> childrenOwners;
    private @Nullable Deemed childrenDeemed;
    private final Map<CorporationId, Set<PartyId>> withChildrenOf = new HashMap<>();
    /**
     * A corporation of the period is a trust's beneficiary: (d) can then bring the shares deemed its (s. 256(1.2)(f))
     * back round to the trust, so each trust's holding keeps the path it is deemed along.
     */
    private final boolean beneficiaryCorporations;

    @Builder
    private record HoldingEntry(PartyId holderId, ShareClass shareClass, Ratio shares, Ratio exactValue) {
        HoldingEntry {
            requireNonNull(holderId);
            requireNonNull(shareClass);
            requireNonNull(shares);
            requireNonNull(exactValue);
        }
    }

    Shares(AssociationRequest request, AssociationRequest.Period period) {
        request.getIndividuals().forEach(i -> persons.add(i.getId()));
        request.getTrusts().forEach(t -> persons.add(t.getId()));
        period.getTrustees().stream()
                .filter(t -> !t.getTrusteeIds().isEmpty())
                .forEach(t -> trusteesOf.put(t.getTrustId(), Set.copyOf(t.getTrusteeIds())));
        var ids = new ArrayList<CorporationId>(period.getCorporations().size());
        for (var held : period.getCorporations()) {
            var corpId = held.getCorporationId();
            corporations.put(corpId, held);
            ids.add(corpId);
            var byId = new LinkedHashMap<ShareClassId, ShareClass>();
            held.getShareClasses().forEach(k -> byId.put(k.getId(), k));
            classes.put(corpId, byId);
            var entries = new ArrayList<HoldingEntry>(held.getShareholders().size());
            for (var h : held.getShareholders()) {
                var sc = getRequired(byId, h.getShareClassId());
                if (!sc.isSpecifiedClass()) {
                    Ratio s = Ratio.of(h.getShares());
                    Ratio val =
                            Ratio.of(sc.getFairMarketValuePerShare().value()).times(s);
                    entries.add(HoldingEntry.builder()
                            .holderId(h.getHolderId())
                            .shareClass(sc)
                            .shares(s)
                            .exactValue(val)
                            .build());
                }
            }
            holdingEntries.put(corpId, List.copyOf(entries));
            persons.add(corpId);
        }
        corporationIds = List.copyOf(ids);
        beneficiaryCorporations = request.getTrusts().stream()
                .flatMap(t -> t.getBeneficiaries().stream())
                .anyMatch(b -> b.getId().findCorporation().filter(this::exists).isPresent());
    }

    /** What a holding of shares is measured by. */
    enum Measure {
        SHARES,
        VALUE
    }

    List<CorporationId> corporations() {
        return corporationIds;
    }

    /** The individuals, the trusts and the corporations that exist in the period. */
    List<PartyId> persons() {
        return persons;
    }

    boolean exists(CorporationId id) {
        return corporations.containsKey(id);
    }

    List<Shareholding> holdings(CorporationId id) {
        return getRequired(corporations, id).getShareholders();
    }

    ShareClass shareClass(CorporationId corporation, ShareClassId id) {
        return getRequired(getRequired(classes, corporation), id);
    }

    List<ShareClass> shareClasses(CorporationId id) {
        return getRequired(corporations, id).getShareClasses();
    }

    List<PartyId> holders(CorporationId id) {
        var list = holdings(id);
        var seen = new LinkedHashSet<PartyId>(list.size());
        for (int i = 0; i < list.size(); i++) {
            seen.add(list.get(i).getHolderId());
        }
        return List.copyOf(seen);
    }

    boolean holdsDirectly(PartyId holder, CorporationId id) {
        var list = holdings(id);
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).getHolderId().equals(holder)) {
                return true;
            }
        }
        return false;
    }

    /** Holds shares of it, or a trust's as one of its trustees (s. 104(1)), for s. 251(5)(c). */
    boolean holdsDirectlyOrAsTrustee(PartyId person, CorporationId id) {
        var list = holdings(id);
        for (int i = 0; i < list.size(); i++) {
            var holderId = list.get(i).getHolderId();
            if (holderId.equals(person) || trustees(holderId).contains(person)) {
                return true;
            }
        }
        return false;
    }

    /** The holders of its shares and the trustees of those that are trusts (s. 104(1)), for s. 251's groups. */
    List<PartyId> holdersAndTrustees(CorporationId id) {
        var holders = new LinkedHashSet<PartyId>();
        for (var holder : holders(id)) {
            holders.add(holder);
            holders.addAll(trustees(holder));
        }
        return List.copyOf(holders);
    }

    /** Whether any trust has trustees in the period. */
    boolean hasTrustees() {
        return !trusteesOf.isEmpty();
    }

    /** The trust's trustees in the period: none where it has none, or the holder isn't a trust. */
    Set<PartyId> trustees(PartyId trust) {
        return trusteesOf.getOrDefault(trust, Set.of());
    }

    /** The trusts with trustees in the period, each with its trustees. */
    Map<PartyId, Set<PartyId>> trusteesOf() {
        return trusteesOf;
    }

    private static Ratio exactValue(ShareClass shareClass, BigDecimal shares) {
        return Ratio.of(shareClass.getFairMarketValuePerShare().value()).times(Ratio.of(shares));
    }

    private Ratio value(CorporationId id, Predicate<ShareClass> which) {
        Ratio total = Ratio.ZERO;
        var list = shareClasses(id);
        for (int i = 0; i < list.size(); i++) {
            var k = list.get(i);
            if (!k.isSpecifiedClass() && which.test(k)) {
                total = total.plus(exactValue(k, k.getIssuedShares()));
            }
        }
        return total;
    }

    private Ratio wholeValue(CorporationId id) {
        return wholeValues.computeIfAbsent(id, c -> value(c, _ -> true));
    }

    private Ratio commonValue(CorporationId id) {
        return commonValues.computeIfAbsent(id, c -> value(c, ShareClass::isCommon));
    }

    private Ratio votes(CorporationId id) {
        return allVotes.computeIfAbsent(id, this::countVotes);
    }

    private Ratio countVotes(CorporationId id) {
        Ratio total = Ratio.ZERO;
        var list = shareClasses(id);
        for (int i = 0; i < list.size(); i++) {
            var k = list.get(i);
            if (!k.isSpecifiedClass() && k.isVoting()) {
                total = total.plus(Ratio.of(k.getIssuedShares()));
            }
        }
        return total;
    }

    /**
     * The part of a holding the owners hold or are deemed to own: all of one of theirs, or of a trust's whose trustees
     * are all among them, else the parts of a trust's or a child's deemed theirs.
     */
    private Ratio heldBy(Set<PartyId> owners, PartyId holder, CorporationId id, Deemed deemed) {
        return owners.contains(holder) || ownedAsTrustees(owners, holder, id, deemed)
                ? Ratio.ONE
                : deemed.ownedBy(owners, id, holder);
    }

    /**
     * s. 104(1): a trust is "read to include a reference to the trustee ... having ownership or control of the trust
     * property", so its own shares (its property, not those s. 256(1.2)(f) deems it to own) are owned by its trustees,
     * co-trustees together (IT-64R4 ¶ 32: "the trustee or group of trustees that can bind the trust"; how they bind is
     * its terms, not given: all of them, the general rule), but where s. 256(4) asks what would be without their
     * control.
     */
    private boolean ownedAsTrustees(Set<PartyId> owners, PartyId holder, CorporationId id, Deemed deemed) {
        var trustees = trustees(holder);
        return !trustees.isEmpty()
                && owners.containsAll(trustees)
                && !deemed.notByTrustees().contains(TrustHolding.of(id, holder));
    }

    /** A trustee owns, with any co-trustees, the shares its trust's property reaches (s. 256(1.2)(a)'s "owns"). */
    private boolean ownsAsTrustee(PartyId person, CorporationId id, Deemed deemed) {
        for (var e : trusteesOf.entrySet()) {
            if (e.getValue().contains(person) && reachesByValue(e.getKey(), id, deemed)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The trust's property reaches the corporation: it holds shares of it, or of a holding corporation whose own reach
     * it, regardless of share fair market value (for s. 256(4) trustee saving with s. 256(6.1)(a) voting control).
     */
    boolean reaches(PartyId trust, CorporationId id, Deemed deemed) {
        return reaches(trust, id, deemed, false, false);
    }

    /**
     * The trust's property reaches the corporation through s. 256(1.2)(d) look-through: it holds shares of it directly,
     * or holds positive-FMV shares of a holding corporation whose shares reach it.
     */
    private boolean reachesByValue(PartyId trust, CorporationId id, Deemed deemed) {
        return reaches(trust, id, deemed, true, false);
    }

    private boolean reaches(
            PartyId trust, CorporationId id, Deemed deemed, boolean lookThroughByValue, boolean byValue) {
        if (byValue && !wholeValue(id).isPositive()) {
            return false;
        }
        for (var h : holdings(id)) {
            var shareClass = shareClass(id, h.getShareClassId());
            boolean valued = shareClass.getFairMarketValuePerShare().value().signum() > 0;
            if (shareClass.isSpecifiedClass() || h.getShares().signum() <= 0 || (byValue && !valued)) {
                continue;
            }
            boolean reached = h.getHolderId().equals(trust)
                    ? !deemed.notByTrustees().contains(TrustHolding.of(id, trust))
                    : h.getHolderId()
                            .findCorporation()
                            .filter(this::exists)
                            .filter(holding -> reaches(trust, holding, deemed, lookThroughByValue, lookThroughByValue))
                            .isPresent();
            if (reached) {
                return true;
            }
        }
        return false;
    }

    /** The corporation and every corporation holding its shares, tier by tier, up. */
    Set<CorporationId> andAbove(CorporationId id) {
        var above = new LinkedHashSet<CorporationId>();
        var pending = new ArrayList<>(List.of(id));
        while (!pending.isEmpty()) {
            var z = pending.removeLast();
            if (above.add(z)) {
                holders(z).forEach(h -> h.findCorporation().filter(this::exists).ifPresent(pending::add));
            }
        }
        return above;
    }

    /**
     * The part of a holding of the corporation's shares the owners own or are deemed to: all of one of theirs; of a
     * holding corporation's, its shareholders' among them by the value of their shares of it (s. 256(1.2)(d)), tier by
     * tier; of a trust's, the parts deemed theirs.
     */
    private Ratio part(Set<PartyId> owners, PartyId holder, CorporationId id, Deemed deemed) {
        return part(owners, holder, id, deemed, null);
    }

    /**
     * The path is the parties a trust's holding of one corporation's shares has been deemed through, owned or deemed,
     * from that corporation and the trust (none while the holdings are followed up the corporations that hold them,
     * which come round to none). A party met again is left out: where a trust holds its corporate beneficiary's shares,
     * (f)(ii) and (d) deem the same shares round to those already deemed to own them, so who owns what is settled at the
     * first repeat. The corporation whose shares they are is on it from the start, as (d) passes on only shares owned by
     * "another corporation"; a holding corporation above it, met again as a deemed owner of these shares, is another
     * corporation and passes them on. A trust met again goes no further, but its trustees still own its holding (s.
     * 104(1)), so are the holding corporation's shareholders for (d): they own the trust's property, not what (f)
     * deems it, so they aren't on the path.
     */
    // ReferenceEquality: the memo is of the last call's very owners and deemed, not equal ones.
    @SuppressWarnings("ReferenceEquality")
    private Ratio part(
            Set<PartyId> owners, PartyId holder, CorporationId id, Deemed deemed, @Nullable Set<PartyId> path) {
        if (owners.contains(holder) || ownedAsTrustees(owners, holder, id, deemed)) {
            return Ratio.ONE;
        }
        if (path != null && path.contains(holder)) {
            return Ratio.ZERO;
        }
        var holding = holder.findCorporation().filter(this::exists);
        if (holding.isEmpty()) {
            var parts = deemed.parts(id, holder);
            if (parts.isEmpty()) {
                return Ratio.ZERO;
            }
            if (!beneficiaryCorporations) {
                return deemedPart(owners, parts, deemed, path == null ? Set.of() : path);
            }
            if (path == null) {
                var next = new HashSet<PartyId>(8);
                next.add(id);
                next.add(holder);
                return deemedPart(owners, parts, deemed, next);
            }
            boolean added = path.add(holder);
            try {
                return deemedPart(owners, parts, deemed, path);
            } finally {
                if (added) {
                    path.remove(holder);
                }
            }
        }
        CorporationId corporation = holding.get();
        if (path != null) {
            if (!beneficiaryCorporations) {
                return ownedPart(owners, corporation, deemed, path);
            }
            boolean added = path.add(corporation);
            try {
                return ownedPart(owners, corporation, deemed, path);
            } finally {
                if (added) {
                    path.remove(corporation);
                }
            }
        }
        if (owners != partOwners || deemed != partDeemed) {
            partOwners = owners;
            partDeemed = deemed;
            partOf.clear();
        }
        Ratio known = partOf.get(corporation);
        if (known != null) {
            return known;
        }
        Ratio ownedPart = ownedPart(owners, corporation, deemed, null);
        partOf.put(corporation, ownedPart);
        return ownedPart;
    }

    /** The part of a holding corporation the owners own, by the value of its shares (s. 256(1.2)(d)). */
    private Ratio ownedPart(
            Set<PartyId> owners, CorporationId corporation, Deemed deemed, @Nullable Set<PartyId> path) {
        Ratio whole = wholeValue(corporation);
        if (!whole.isPositive()) {
            return Ratio.ZERO;
        }
        Ratio owned = Ratio.ZERO;
        var entries = getRequired(holdingEntries, corporation);
        for (int i = 0; i < entries.size(); i++) {
            var entry = entries.get(i);
            Ratio p = part(owners, entry.holderId(), corporation, deemed, path);
            if (p.isPositive()) {
                owned = owned.plus(entry.exactValue().times(p));
            }
        }
        return owned.dividedBy(whole);
    }

    /**
     * The part of a holding the owners are deemed to own among its deemed parts, each part one of them owns counted
     * once, at most the whole: a part's share where one of them owns it, else its share of what they own of it in turn,
     * a trust's beneficiaries' and contributors' parts, a corporation's its shareholders' by value (s. 256(1.2)(d):
     * shares "deemed by this subsection to be owned ... by another corporation"). A part whose owner is already on the
     * path is left out.
     */
    private Ratio deemedPart(Set<PartyId> owners, List<Part> parts, Deemed deemed, Set<PartyId> path) {
        Ratio owned = Ratio.ZERO;
        for (var part : parts) {
            owned = owned.plus(deemedPart(owners, part, deemed, path));
        }
        return owned.min(Ratio.ONE);
    }

    private Ratio deemedPart(Set<PartyId> owners, Part part, Deemed deemed, Set<PartyId> path) {
        if (part.ownedByAnyOf(owners)) {
            return part.share();
        }
        if (part.ownedByAnyOf(path)) {
            return Ratio.ZERO;
        }
        List<PartyId> added = null;
        if (beneficiaryCorporations) {
            for (var owner : part.owners()) {
                if (path.add(owner)) {
                    if (added == null) {
                        added = new ArrayList<>(part.owners().size());
                    }
                    added.add(owner);
                }
            }
        }
        try {
            Ratio through = deemedPart(owners, part.through(), deemed, path);
            for (var owner : part.owners()) {
                var holding = owner.findCorporation().filter(this::exists);
                if (holding.isPresent()) {
                    through = through.plus(ownedPart(owners, holding.get(), deemed, path));
                }
            }
            return through.isPositive() ? part.share().times(through.min(Ratio.ONE)) : Ratio.ZERO;
        } finally {
            if (added != null) {
                for (int i = 0; i < added.size(); i++) {
                    path.remove(added.get(i));
                }
            }
        }
    }

    private Ratio shares(Set<PartyId> owners, CorporationId id, Predicate<ShareClass> which, Deemed deemed) {
        Ratio owned = Ratio.ZERO;
        var deemedOwners = withChildren(owners, id, deemed);
        var entries = getRequired(holdingEntries, id);
        for (int i = 0; i < entries.size(); i++) {
            var entry = entries.get(i);
            if (which.test(entry.shareClass())) {
                Ratio p = part(deemedOwners, entry.holderId(), id, deemed);
                if (p.isPositive()) {
                    owned = owned.plus(entry.shares().times(p));
                }
            }
        }
        return owned;
    }

    private Ratio valueOwned(Set<PartyId> owners, CorporationId id, Predicate<ShareClass> which, Deemed deemed) {
        Ratio owned = Ratio.ZERO;
        var deemedOwners = withChildren(owners, id, deemed);
        var entries = getRequired(holdingEntries, id);
        for (int i = 0; i < entries.size(); i++) {
            var entry = entries.get(i);
            if (which.test(entry.shareClass())) {
                Ratio p = part(deemedOwners, entry.holderId(), id, deemed);
                if (p.isPositive()) {
                    owned = owned.plus(entry.exactValue().times(p));
                }
            }
        }
        return owned;
    }

    /**
     * s. 256(1.3): the owners and the children whose shares of the corporation are deemed theirs. (1.2) applies to
     * (1.3), so the shares (d) deems a child's through the corporations it holds, or through a trust's corporate
     * beneficiary, are "owned by a child" too: the parent owns of the corporation all the child owns or is deemed to
     * own. The very set where there are none, so the holding corporations' parts kept for it stand.
     */
    // ReferenceEquality: the memo is of the last call's very owners and deemed, as part's is.
    @SuppressWarnings("ReferenceEquality")
    private Set<PartyId> withChildren(Set<PartyId> owners, CorporationId id, Deemed deemed) {
        var byParent = deemed.children().get(id);
        if (byParent == null || byParent.isEmpty()) {
            return owners;
        }
        boolean anyParent = false;
        for (var owner : owners) {
            if (byParent.containsKey(owner)) {
                anyParent = true;
                break;
            }
        }
        if (!anyParent) {
            return owners;
        }
        if (owners != childrenOwners || deemed != childrenDeemed) {
            childrenOwners = owners;
            childrenDeemed = deemed;
            withChildrenOf.clear();
        }
        return withChildrenOf.computeIfAbsent(id, _ -> {
            var deemedOwners = new HashSet<>(owners);
            for (var owner : owners) {
                var children = byParent.get(owner);
                if (children != null) {
                    deemedOwners.addAll(children);
                }
            }
            return Set.copyOf(deemedOwners);
        });
    }

    /** Owns shares of the corporation, or is deemed to (s. 256(1.2)(a), (d)), alone or as a co-trustee. */
    boolean owns(PartyId person, CorporationId id, Deemed deemed) {
        return !person.equals(id)
                && (shares(Set.of(person), id, _ -> true, deemed).isPositive() || ownsAsTrustee(person, id, deemed));
    }

    /**
     * Own, alone or together, not less than 25% of the issued shares of a class other than a specified class (s.
     * 256(1)(c) to (e)).
     */
    boolean ownAQuarter(Set<PartyId> owners, CorporationId id, Deemed deemed) {
        var list = shareClasses(id);
        for (int i = 0; i < list.size(); i++) {
            var k = list.get(i);
            if (!k.isSpecifiedClass()
                    && k.getIssuedShares().signum() > 0
                    && shares(owners, id, other -> other.getId().equals(k.getId()), deemed)
                                    .times(4)
                                    .compareTo(Ratio.of(k.getIssuedShares()))
                            >= 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * The corporations the persons control, directly or through those they already control (s. 256(6.1)): more than
     * half the votes; by value as well, more than half the value of all the shares or of the common shares owned or
     * deemed owned (s. 256(1.2)(c)). None of the persons themselves.
     */
    // ReferenceEquality: clears memos keyed by reference identity on the previous owners set.
    @SuppressWarnings("ReferenceEquality")
    Set<CorporationId> controlledBy(Set<PartyId> controllers, Deemed deemed, Measure measure) {
        var controlled = new HashSet<CorporationId>();
        var together = new HashSet<>(controllers);
        boolean changed = true;
        while (changed) {
            changed = false;
            for (var id : corporations.keySet()) {
                if (!together.contains(id) && controls(together, id, deemed, measure)) {
                    controlled.add(id);
                    together.add(id);
                    // Clear memos keyed by reference equality on together, since its contents changed.
                    if (together == partOwners) {
                        partOwners = null;
                    }
                    if (together == childrenOwners) {
                        childrenOwners = null;
                    }
                    changed = true;
                }
            }
        }
        return controlled;
    }

    private boolean controls(Set<PartyId> controllers, CorporationId id, Deemed deemed, Measure measure) {
        if (moreThanHalf(votesHeld(controllers, id, deemed, measure), votes(id))) {
            return true;
        }
        return measure == Measure.VALUE
                && (moreThanHalf(valueOwned(controllers, id, _ -> true, deemed), wholeValue(id))
                        || moreThanHalf(valueOwned(controllers, id, ShareClass::isCommon, deemed), commonValue(id)));
    }

    private Ratio votesHeld(Set<PartyId> controllers, CorporationId id, Deemed deemed, Measure measure) {
        if (measure == Measure.VALUE) {
            return shares(controllers, id, ShareClass::isVoting, deemed);
        }
        Ratio held = Ratio.ZERO;
        var entries = getRequired(holdingEntries, id);
        for (int i = 0; i < entries.size(); i++) {
            var entry = entries.get(i);
            if (entry.shareClass().isVoting()) {
                Ratio p = heldBy(controllers, entry.holderId(), id, deemed);
                if (p.isPositive()) {
                    held = held.plus(entry.shares().times(p));
                }
            }
        }
        return held;
    }

    private static boolean moreThanHalf(Ratio part, Ratio whole) {
        return whole.isPositive() && part.times(2).compareTo(whole) > 0;
    }

    /** The shares of one kind (common or preferred) the holder holds of the corporation, and those issued. */
    Held held(PartyId holder, CorporationId id, boolean common) {
        BigDecimal held = BigDecimal.ZERO;
        for (var h : holdings(id)) {
            if (h.getHolderId().equals(holder)
                    && shareClass(id, h.getShareClassId()).isCommon() == common) {
                held = held.add(h.getShares());
            }
        }
        BigDecimal issued = shareClasses(id).stream()
                .filter(k -> k.isCommon() == common)
                .map(ShareClass::getIssuedShares)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return Held.builder().shares(held).issued(issued).build();
    }

    @Builder(toBuilder = true)
    record Held(BigDecimal shares, BigDecimal issued) {
        Held {
            requireNonNull(shares);
            requireNonNull(issued);
        }
    }

    /**
     * Shares deemed owned by those who don't hold them: a trust's by its beneficiaries, all or a part, and s. 75(2)'s
     * contributors (s. 256(1.2)(f)(ii) to (iv)), a child's by a parent (s. 256(1.3)).
     *
     * @param parts corporation to holder to the parts of the holder's shares of it, each with those deemed to own it
     * @param notByTrustees the trusts' holdings their trustees are taken not to own, s. 256(4) asking what would be
     *     without their control
     * @param children corporation to parent to the children whose shares of it, owned or deemed by s. 256(1.2) to be
     *     owned, are deemed the parent's (s. 256(1.3))
     */
    @Builder(toBuilder = true)
    record Deemed(
            Map<CorporationId, Map<PartyId, List<Part>>> parts,
            Set<TrustHolding> notByTrustees,
            Map<CorporationId, Map<PartyId, Set<PartyId>>> children) {
        static final Deemed NONE = Deemed.builder()
                .parts(Map.of())
                .notByTrustees(Set.of())
                .children(Map.of())
                .build();

        Deemed {
            parts = Map.copyOf(parts);
            notByTrustees = Set.copyOf(notByTrustees);
            children = Map.copyOf(children);
        }

        List<Part> parts(CorporationId corporation, PartyId holder) {
            return parts.getOrDefault(corporation, Map.of()).getOrDefault(holder, List.of());
        }

        /**
         * The part of the holder's shares the owners are deemed to own together, each part one of them owns counted
         * once: a trust's (iii) beneficiaries' parts are apart, and a part of all of them is the whole.
         */
        Ratio ownedBy(Set<PartyId> owners, CorporationId corporation, PartyId holder) {
            return Part.ownedBy(owners, parts(corporation, holder));
        }
    }

    /** A trust's holding of a corporation's shares. */
    @Builder(toBuilder = true)
    record TrustHolding(CorporationId corporation, PartyId trust) {
        TrustHolding {
            requireNonNull(corporation);
            requireNonNull(trust);
        }

        static TrustHolding of(CorporationId corporation, PartyId trust) {
            return TrustHolding.builder().corporation(corporation).trust(trust).build();
        }
    }

    /**
     * A part of a holding (all of it: one) deemed owned by each of the owners; where one is a trust, the parts of that
     * part deemed in turn its beneficiaries' and contributors' (s. 256(1.2)(f): shares "deemed by this subsection to be
     * owned ... by a trust").
     */
    @Builder(toBuilder = true)
    record Part(Ratio share, Set<PartyId> owners, List<Part> through) {
        Part {
            requireNonNull(share);
            owners = Set.copyOf(owners);
            through = List.copyOf(through);
        }

        /** The part of a holding the owners own among the parts, at most the whole. */
        static Ratio ownedBy(Set<PartyId> owners, List<Part> parts) {
            Ratio owned = Ratio.ZERO;
            for (var part : parts) {
                owned = owned.plus(part.ownedBy(owners));
            }
            return owned.min(Ratio.ONE);
        }

        boolean ownedByAnyOf(Set<PartyId> parties) {
            for (var owner : owners) {
                if (parties.contains(owner)) {
                    return true;
                }
            }
            return false;
        }

        private Ratio ownedBy(Set<PartyId> owners) {
            if (ownedByAnyOf(owners)) {
                return share;
            }
            return through.isEmpty() ? Ratio.ZERO : share.times(ownedBy(owners, through));
        }
    }
}
