package com.jagsits.financial.planning.corporation.projector;

import static java.util.stream.Collectors.toSet;

import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.trust.TrustPayoutsToCorporations;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.Builder;

/**
 * Which of the plan's corporations hold which (Corporation.corporateHolders), and the order they pay up in. A holder
 * wound up into its parent has distributed its shares of the others to it (Shareholders.windingsUp, s. 88(1)(a); a
 * closing with another holder beside it is refused, KnownCorporationReferences), so from the day after its closing
 * they're the parent's, up a chain: a closing corporation's holders are those on its closing day.
 */
final class OwnershipGraph {

    private final List<Corporation> corporations;
    private final LifeEvents events;
    private final Shareholders shareholders;
    private final Set<CorporationId> ids;
    /** The corporations each one's dividends reach through trusts, on any day (DividendsThroughTrusts). */
    private final TrustPayoutsToCorporations trustPayouts;
    /** Each one's holders as the plan names them. */
    private final Map<CorporationId, List<CorporationId>> entered = new LinkedHashMap<>();
    /** Closing, its holders on its closing day; else every one holding it in the plan, those passed it included. */
    private final Map<CorporationId, List<CorporationId>> holders = new LinkedHashMap<>();

    private OwnershipGraph(
            List<Corporation> corporations,
            LifeEvents events,
            Shareholders shareholders,
            TrustPayoutsToCorporations trustPayouts) {
        this.corporations = corporations;
        this.trustPayouts = trustPayouts;
        this.events = events;
        this.shareholders = shareholders;
        ids = corporations.stream().map(Corporation::getId).collect(toSet());
        corporations.forEach(c -> entered.putIfAbsent(c.getId(), c.corporateHolders(ids)));
        corporations.forEach(c -> holders.putIfAbsent(
                c.getId(),
                events.findClosing(c.getId()).map(day -> on(c, day)).orElseGet(() -> everHolding(c.getId()))));
    }

    static OwnershipGraph of(List<Corporation> corporations, LifeEvents events, Shareholders shareholders) {
        return of(corporations, events, shareholders, TrustPayoutsToCorporations.NONE);
    }

    static OwnershipGraph of(
            List<Corporation> corporations,
            LifeEvents events,
            Shareholders shareholders,
            TrustPayoutsToCorporations trustPayouts) {
        return new OwnershipGraph(corporations, events, shareholders, trustPayouts);
    }

    /** The plan's corporations holding its shares on the day. */
    private List<CorporationId> on(Corporation c, LocalDate day) {
        return shareholders.on(c, day).stream()
                .flatMap(h -> h.getHolderId().findCorporation().stream())
                .filter(ids::contains)
                .distinct()
                .toList();
    }

    /** Those the plan names, each followed by those its shares pass to on the windings-up up its chain. */
    private List<CorporationId> everHolding(CorporationId id) {
        var all = new ArrayList<CorporationId>();
        for (var holder : entered.getOrDefault(id, List.of())) {
            for (var h = Optional.of(holder);
                    h.isPresent() && !all.contains(h.get());
                    h = Optional.ofNullable(shareholders.windingsUp().get(h.get()))
                            .map(Shareholders.WindingUp::parentId)) {
                all.add(h.get());
            }
        }
        return List.copyOf(all);
    }

    List<CorporationId> holders(CorporationId corporationId) {
        return holders.getOrDefault(corporationId, List.of());
    }

    /** The plan's corporations holding its shares at a time in the taxation year: on its first day and each change. */
    List<CorporationId> holdersIn(CorporationId corporationId, TaxYear taxYear) {
        var c = corporations.stream()
                .filter(k -> k.getId().equals(corporationId))
                .findFirst()
                .orElseThrow();
        var in = new ArrayList<>(on(c, taxYear.start()));
        shareholders.changes(c).stream()
                .filter(taxYear::contains)
                .forEach(day -> on(c, day).stream().filter(h -> !in.contains(h)).forEach(in::add));
        return List.copyOf(in);
    }

    /** The plan's corporations holding its shares at the end of the taxation year, or of its closing day in it. */
    List<CorporationId> holdersAtEndOf(CorporationId corporationId, TaxYear taxYear) {
        var c = corporations.stream()
                .filter(k -> k.getId().equals(corporationId))
                .findFirst()
                .orElseThrow();
        var end = events.findClosing(corporationId).filter(taxYear::contains).orElse(taxYear.end());
        return on(c, end);
    }

    /**
     * Each holder the plan names for it wound up before its closing day (or ever, for one that doesn't close), and the
     * holder its shares of it passed to, the corporation holding all of that one's (s. 88(1)(a)).
     */
    Map<CorporationId, CorporationId> passedTo(CorporationId corporationId) {
        var passed = new LinkedHashMap<CorporationId, CorporationId>();
        passedOn(corporationId)
                .forEach((closed, p) -> p.holderId().findCorporation().ifPresent(parent -> passed.put(closed, parent)));
        return passed;
    }

    /**
     * Each holder its shares passed to on the winding-up of a holder before it ({@link #passedTo}), and the day it
     * acquired them: that closing day, the last up the chain, the latest where they passed it from more than one (s.
     * 112(3.01)(b)).
     */
    Map<CorporationId, LocalDate> acquiredOn(CorporationId corporationId) {
        var on = new LinkedHashMap<CorporationId, LocalDate>();
        passedOn(corporationId)
                .forEach((_, p) -> p.holderId()
                        .findCorporation()
                        .ifPresent(parent ->
                                p.findDay().ifPresent(day -> on.merge(parent, day, (a, b) -> a.isAfter(b) ? a : b))));
        return on;
    }

    private Map<CorporationId, Shareholders.Passed> passedOn(CorporationId corporationId) {
        var day = events.findClosing(corporationId).orElse(LocalDate.MAX);
        var passed = new LinkedHashMap<CorporationId, Shareholders.Passed>();
        for (var holder : entered.getOrDefault(corporationId, List.of())) {
            var p = shareholders.passedOn(holder, day);
            if (p.findDay().isPresent()) {
                passed.put(holder, p);
            }
        }
        return passed;
    }

    /**
     * The plan's corporations whose shares it holds on its closing day, those passed it on a holder's winding-up before
     * it included, that are still open after it, each passing to its parent on its winding-up (s. 88(1)(a)).
     */
    List<CorporationId> heldStillOpen(CorporationId corporationId) {
        var day = events.findClosing(corporationId);
        if (day.isEmpty() || !shareholders.windingsUp().containsKey(corporationId)) {
            return List.of();
        }
        return corporations.stream()
                .filter(c -> !c.getId().equals(corporationId)
                        && events.findClosing(c.getId())
                                .map(closes -> closes.isAfter(day.get()))
                                .orElse(true)
                        && on(c, day.get()).contains(corporationId))
                .map(Corporation::getId)
                .toList();
    }

    /** One of a corporation's holdings as the plan names them: its holder's, by its place among that one's. */
    @Builder
    record Holding(CorporationId holderId, int index) {}

    /**
     * The holdings of {@code held} that the closing corporation holds on its closing day, as it distributes them on
     * its winding-up ({@link #heldStillOpen}): those the plan names, in order, each holder's that has passed to it by
     * then (its own, and those passed it); none entered for any holder, each such holder's one share.
     */
    List<Holding> distributing(CorporationId closing, CorporationId held) {
        var day = events.findClosing(closing).orElseThrow();
        var c = corporation(held);
        boolean entered =
                c.getShareholders().stream().anyMatch(h -> !h.getHoldings().isEmpty());
        var holdings = new ArrayList<Holding>();
        for (var h : c.getShareholders()) {
            var id = h.getHolderId().findCorporation();
            if (id.isEmpty()
                    || !shareholders
                            .passedOn(h.getHolderId(), day)
                            .holderId()
                            .findCorporation()
                            .filter(closing::equals)
                            .isPresent()) {
                continue;
            }
            int count = entered ? h.getHoldings().size() : 1;
            for (int i = 0; i < count; i++) {
                holdings.add(Holding.builder().holderId(id.get()).index(i).build());
            }
        }
        return List.copyOf(holdings);
    }

    /**
     * Each holder the plan names for {@code held} whose shares of it passed on before the day, and the corporation
     * whose winding-up passed them to their holder then (Shareholders.passedOn): the one whose sharesReceived give
     * that holder's cost of them (s. 88(1)(c)).
     */
    Map<CorporationId, CorporationId> passedBy(CorporationId held, LocalDate day) {
        var by = new LinkedHashMap<CorporationId, CorporationId>();
        for (var holder : entered.getOrDefault(held, List.of())) {
            shareholders.passedOn(holder, day).findFromId().ifPresent(from -> by.put(holder, from));
        }
        return by;
    }

    private Corporation corporation(CorporationId id) {
        return corporations.stream()
                .filter(k -> k.getId().equals(id))
                .findFirst()
                .orElseThrow();
    }

    /**
     * Each payer before the corporations receiving its dividends, as holders or a trust's corporate beneficiaries:
     * validation refuses corporations that hold each other in a circle (ProjectionRequest.corporationsHoldInACircle) or
     * receive each other's dividends in one through trusts (corporationsReceiveInACircleThroughTrusts), over every
     * day's holdings, so one order serves every day.
     */
    List<Corporation> payersFirst() {
        var ordered = new ArrayList<Corporation>();
        var pending = new ArrayList<>(corporations);
        while (!pending.isEmpty()) {
            var ready = pending.stream()
                    .filter(c -> pending.stream()
                            .noneMatch(child -> !child.getId().equals(c.getId())
                                    && (holders(child.getId()).contains(c.getId())
                                            || trustPayouts
                                                    .reachedFrom(child.getId())
                                                    .contains(c.getId()))))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("Corporations hold each other in a circle"));
            ordered.add(ready);
            pending.remove(ready);
        }
        return ordered;
    }
}
