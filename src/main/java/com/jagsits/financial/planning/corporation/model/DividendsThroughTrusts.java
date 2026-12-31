package com.jagsits.financial.planning.corporation.model;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.planning.trust.Trust;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Which of the plan's corporations receive which one's dividends, as holders of its shares or as a trust's corporate
 * beneficiaries, over the union of every day's holdings (the shares entered and a freeze's new shares; those a closing
 * passes its parent are already its parent's through the corporation it held them by). A trust's payouts of a payer's
 * dividends reach a corporate income beneficiary other than the payer itself and the corporations holding the payer's
 * shares, directly or through other corporations, on any day (a planner's convention, the owner's decision 3: a
 * dividend never comes back to its payer through the trust), so the edges are what a payout can reach on any day, and
 * an order acyclic over them serves every day. Read before validation too: a missing corporation, id or holder is
 * passed over.
 */
public final class DividendsThroughTrusts {

    /** Each corporation's holders among the plan's corporations, directly. */
    private final Map<CorporationId, Set<CorporationId>> corporateHolders = new LinkedHashMap<>();
    /** Each trust's holdings among the plan's corporations. */
    private final Map<TrustId, Set<CorporationId>> heldByTrusts = new LinkedHashMap<>();
    /** Each trust's corporate income beneficiaries. */
    private final Map<TrustId, List<CorporationId>> beneficiaries = new LinkedHashMap<>();

    private DividendsThroughTrusts(List<Corporation> corporations, List<Trust> trusts) {
        var ids = new HashSet<CorporationId>();
        corporations.stream()
                .filter(Objects::nonNull)
                .map(Corporation::getId)
                .filter(Objects::nonNull)
                .forEach(ids::add);
        for (var c : corporations) {
            if (c == null || c.getId() == null) {
                continue;
            }
            var holders = corporateHolders.computeIfAbsent(c.getId(), _ -> new LinkedHashSet<>());
            holderIds(c).forEach(holder -> {
                holder.findCorporation().filter(ids::contains).ifPresent(holders::add);
                holder.findTrust()
                        .ifPresent(trust -> heldByTrusts
                                .computeIfAbsent(trust, _ -> new LinkedHashSet<>())
                                .add(c.getId()));
            });
        }
        for (var trust : trusts) {
            if (trust == null || trust.getId() == null || trust.getBeneficiaries() == null) {
                continue;
            }
            beneficiaries.put(
                    trust.getId(),
                    trust.getBeneficiaries().stream()
                            .filter(b -> b != null && b.isIncome() && b.getBeneficiaryId() != null)
                            .flatMap(b -> b.getBeneficiaryId().findCorporation().stream())
                            .filter(ids::contains)
                            .distinct()
                            .toList());
        }
    }

    public static DividendsThroughTrusts of(List<Corporation> corporations, List<Trust> trusts) {
        return new DividendsThroughTrusts(corporations, trusts);
    }

    /** Whoever holds its shares on some day: its shareholders as entered and its freeze's subscribers. */
    @SuppressWarnings("ConstantValue")
    private static Stream<PartyId> holderIds(Corporation c) {
        var entered = c.getShareholders() == null
                ? Stream.<PartyId>empty()
                : c.getShareholders().stream()
                        .filter(Objects::nonNull)
                        .map(Corporation.Shareholder::getHolderId)
                        .filter(Objects::nonNull);
        var subscribed = c.findFreeze().filter(f -> f.getShareholders() != null).stream()
                .flatMap(f -> f.getShareholders().stream())
                .filter(Objects::nonNull)
                .map(Corporation.Freeze.NewShares::getHolderId)
                .filter(Objects::nonNull);
        return Stream.concat(entered, subscribed);
    }

    /** The corporations holding its shares on some day, directly or through other corporations. */
    public Set<CorporationId> holdersOf(CorporationId corporationId) {
        var all = new LinkedHashSet<CorporationId>();
        var pending = new ArrayDeque<>(corporateHolders.getOrDefault(corporationId, Set.of()));
        while (!pending.isEmpty()) {
            var holder = pending.pop();
            if (all.add(holder)) {
                pending.addAll(corporateHolders.getOrDefault(holder, Set.of()));
            }
        }
        return all;
    }

    /**
     * Whether a trust's payout of the payer's dividends may reach the corporate beneficiary: neither the payer itself
     * nor one holding its shares, directly or through other corporations (the convention).
     */
    public boolean mayReceive(CorporationId beneficiaryId, CorporationId payerId) {
        return !beneficiaryId.equals(payerId) && !holdersOf(payerId).contains(beneficiaryId);
    }

    /** The corporations the payer's dividends reach through the trusts holding its shares (mayReceive). */
    public Set<CorporationId> throughTrusts(CorporationId payerId) {
        var reached = new LinkedHashSet<CorporationId>();
        heldByTrusts.forEach((trust, held) -> {
            if (held.contains(payerId)) {
                beneficiaries.getOrDefault(trust, List.of()).stream()
                        .filter(b -> mayReceive(b, payerId))
                        .forEach(reached::add);
            }
        });
        return reached;
    }

    /** Whether any trust pays one of the plan's corporations some of another's dividends. */
    public boolean any() {
        return corporateHolders.keySet().stream()
                .anyMatch(payer -> !throughTrusts(payer).isEmpty());
    }

    /**
     * Whether some of the corporations receive each other's dividends in a circle, as holders or through trusts, a
     * trust's payout among the circle's links.
     */
    public boolean inACircleThroughTrusts() {
        for (var payer : corporateHolders.keySet()) {
            for (var beneficiary : throughTrusts(payer)) {
                if (reaches(beneficiary, payer)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Whether the corporation's dividends reach the other's, as a holder's or through trusts, any number of steps. */
    private boolean reaches(CorporationId from, CorporationId to) {
        var seen = new HashSet<CorporationId>();
        var pending = new ArrayDeque<CorporationId>();
        pending.add(from);
        while (!pending.isEmpty()) {
            var payer = pending.pop();
            if (payer.equals(to)) {
                return true;
            }
            if (seen.add(payer)) {
                pending.addAll(corporateHolders.getOrDefault(payer, Set.of()));
                pending.addAll(throughTrusts(payer));
            }
        }
        return false;
    }
}
