package com.jagsits.financial.common.affiliation;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.ShareClassId;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import lombok.Builder;

/**
 * Who controls each corporation from its shares (s. 251.1(3) "controlled", directly or indirectly): more than half the
 * votes, those of a corporation the persons control counting as theirs (s. 256(1.2)'s deeming and (1.6)'s specified classes
 * are s. 256's, not this section's; de facto control isn't modelled, docs/model/README.md's Scope).
 * The groups are every person alone and every affiliated group of persons none of whose members is needless to the
 * control ((b)(ii): a group "by which the corporation is controlled"; one with a needless member would make (iii)'s
 * spouses superfluous and affiliate a corporation with a holder of a share without a vote), and the groups of shareholders
 * none of whose members is redundant (s. 251.1(1)(c)(ii), (iii) say "a group of persons", not an affiliated one; a
 * redundant member would affiliate any two corporations with a shareholder in common). Those are worked out once, only
 * for a corporation in which no individual holds most of the votes, and only among its holders and its holding corporations' holders, and only
 * when there are two corporations to affiliate. The votes test repeats {@code corporate.association.Shares}'s on purpose:
 * that one is s. 251 and 256's (the deemings above apply there), this one s. 251.1's alone.
 */
public final class ShareControllers implements AffiliatedPersons.Controllers {

    @Builder(toBuilder = true)
    private record VotingBook(BigDecimal totalVotes, List<Shareholding> votingHoldings) {

        VotingBook {
            votingHoldings = List.copyOf(votingHoldings);
        }
    }

    private final Map<CorporationId, Shareholdings> corporations = new LinkedHashMap<>();
    private final Map<CorporationId, VotingBook> votingBooks = new LinkedHashMap<>();
    /** Only parties holding voting shares of at least one corporation can appear in a minimal controlling group. */
    private final List<PartyId> votingHolders;

    private final Map<CorporationId, List<Set<PartyId>>> jointly = new LinkedHashMap<>();

    /** The persons are the individuals, trusts and corporations of the period. */
    public ShareControllers(List<Shareholdings> held, List<PartyId> persons) {
        held.forEach(h -> corporations.put(h.getCorporationId(), h));
        var withVotes = new HashSet<PartyId>();
        for (var h : held) {
            var voting = new HashSet<ShareClassId>();
            BigDecimal totalVotes = BigDecimal.ZERO;
            for (var k : h.getShareClasses()) {
                if (k.isVoting()) {
                    voting.add(k.getId());
                    totalVotes = totalVotes.add(k.getIssuedShares());
                }
            }
            var votingHoldings = new ArrayList<Shareholding>();
            for (var s : h.getShareholders()) {
                if (voting.contains(s.getShareClassId()) && s.getShares().signum() > 0) {
                    withVotes.add(s.getHolderId());
                    votingHoldings.add(s);
                }
            }
            votingBooks.put(
                    h.getCorporationId(),
                    VotingBook.builder()
                            .totalVotes(totalVotes)
                            .votingHoldings(votingHoldings)
                            .build());
        }
        this.votingHolders = persons.stream().filter(withVotes::contains).toList();
        if (corporations.size() < 2) {
            return;
        }
        for (var corporation : corporations.keySet()) {
            if (!oneHolderHasMoreThanHalf(corporation)) {
                jointly.put(corporation, minimalGroups(corporation));
            }
        }
    }

    /**
     * An individual's own votes are more than half: nobody else controls it, alone or in a group (a corporation's
     * are not enough, a group may control it and so this one).
     */
    private boolean oneHolderHasMoreThanHalf(CorporationId corporation) {
        return holders(corporation).stream()
                .filter(holder -> holder.findCorporation()
                        .filter(corporations::containsKey)
                        .isEmpty())
                .anyMatch(holder -> controls(Set.of(holder), corporation));
    }

    /** The corporations the persons control, directly or through those they already control. */
    private Set<CorporationId> controlledBy(Set<PartyId> controllers) {
        var controlled = new HashSet<CorporationId>();
        var together = new HashSet<PartyId>(controllers);
        boolean changed = true;
        while (changed) {
            changed = false;
            for (var id : corporations.keySet()) {
                if (!together.contains(id) && controls(together, id)) {
                    controlled.add(id);
                    together.add(id);
                    changed = true;
                }
            }
        }
        return controlled;
    }

    private boolean controls(Set<PartyId> controllers, CorporationId id) {
        var book = getRequired(votingBooks, id);
        BigDecimal votes = book.totalVotes();
        if (votes.signum() <= 0) {
            return false;
        }
        BigDecimal owned = BigDecimal.ZERO;
        var holdings = book.votingHoldings();
        for (int i = 0; i < holdings.size(); i++) {
            var h = holdings.get(i);
            if (controllers.contains(h.getHolderId())) {
                owned = owned.add(h.getShares());
            }
        }
        return owned.add(owned).compareTo(votes) > 0;
    }

    /** The groups of two or more of the corporation's holders, and its holding corporations', that control it. */
    private List<Set<PartyId>> minimalGroups(CorporationId corporation) {
        var holders = new ArrayList<PartyId>();
        collectHolders(corporation, holders, new LinkedHashSet<>());
        var subsets = new ArrayList<Set<PartyId>>();
        subsets(holders, 0, new LinkedHashSet<>(), subsets);
        var controlling = subsets.stream()
                .filter(group ->
                        !group.contains(corporation) && controlledBy(group).contains(corporation))
                .toList();
        // A member is redundant where fewer of the group control it, one of them alone included.
        return controlling.stream()
                .filter(group -> group.size() > 1
                        && controlling.stream()
                                .noneMatch(other -> other.size() < group.size() && group.containsAll(other)))
                .toList();
    }

    private List<PartyId> holders(CorporationId id) {
        return getRequired(corporations, id).getShareholders().stream()
                .map(Shareholding::getHolderId)
                .distinct()
                .toList();
    }

    private void collectHolders(CorporationId corporation, List<PartyId> holders, Set<CorporationId> seen) {
        if (!seen.add(corporation)) {
            return;
        }
        for (var holder : holders(corporation)) {
            if (!holders.contains(holder)) {
                holders.add(holder);
            }
            holder.findCorporation()
                    .filter(corporations::containsKey)
                    .ifPresent(held -> collectHolders(held, holders, seen));
        }
    }

    @Override
    public Map<CorporationId, List<Set<PartyId>>> of(BiPredicate<PartyId, PartyId> affiliated) {
        var groups = new LinkedHashSet<Set<PartyId>>();
        affiliatedGroups(affiliated, 0, new LinkedHashSet<>(), groups);
        var controlling = new LinkedHashMap<CorporationId, List<Set<PartyId>>>();
        for (var corporation : corporations.keySet()) {
            var together = new LinkedHashSet<Set<PartyId>>();
            for (var group : groups) {
                if (!group.contains(corporation) && controlsWithEach(group, corporation)) {
                    together.add(group);
                }
            }
            together.addAll(jointly.getOrDefault(corporation, List.of()));
            controlling.put(corporation, List.copyOf(together));
        }
        return controlling;
    }

    /** Whether the group controls it and would not without any one of its members. */
    private boolean controlsWithEach(Set<PartyId> group, CorporationId corporation) {
        if (!controlledBy(group).contains(corporation)) {
            return false;
        }
        if (group.size() == 1) {
            return true;
        }
        for (var member : group) {
            var without = new HashSet<>(group);
            without.remove(member);
            if (controlledBy(without).contains(corporation)) {
                return false;
            }
        }
        return true;
    }

    private static void subsets(List<PartyId> holders, int from, Set<PartyId> group, List<Set<PartyId>> subsets) {
        for (int i = from; i < holders.size(); i++) {
            group.add(holders.get(i));
            subsets.add(Set.copyOf(group));
            subsets(holders, i + 1, group, subsets);
            group.remove(holders.get(i));
        }
    }

    private void affiliatedGroups(
            BiPredicate<PartyId, PartyId> affiliated, int from, Set<PartyId> group, Set<Set<PartyId>> groups) {
        for (int i = from; i < votingHolders.size(); i++) {
            var candidate = votingHolders.get(i);
            if (group.stream().allMatch(member -> affiliated.test(member, candidate))) {
                group.add(candidate);
                groups.add(Set.copyOf(group));
                affiliatedGroups(affiliated, i + 1, group, groups);
                group.remove(candidate);
            }
        }
    }
}
