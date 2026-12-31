package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.PersonsExcludedDividends;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.Timeline;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/**
 * What the plan gives of each corporation's state, fixed through the run.
 */
final class CorporationFacts {
    private final List<Corporation> corporations;
    private final Timeline timeline;
    private final LifeEvents events;
    private final OwnershipGraph graph;
    private final Associations associations;
    private final Shareholders shareholders;
    private final Rate smallHoldingThreshold;

    CorporationFacts(SimulationBooks books) {
        this.corporations = books.corporations();
        this.timeline = books.timeline();
        this.events = books.events();
        this.graph = books.graph();
        this.associations = books.associations();
        this.shareholders = books.shareholders();
        this.smallHoldingThreshold = books.capitalPropertyRules().getSmallHoldingThreshold();
    }

    /** What the plan gives of a corporation's state, fixed through the run. */
    CorporationState.Facts facts(Corporation c, CorporateWindUps windUps) {
        var closing = events.findClosing(c.getId());
        var holders = graph.holders(c.getId());
        var notAtArmsLength = closing.map(day -> CorporateHolders.notAtArmsLength(holders, associations, day))
                .orElse(Map.of());
        var atTheDistribution = closing.map(day -> CorporateHolders.atTheDistribution(holders, associations, day))
                .orElse(Map.of());
        var dividendFacts = new DividendFacts(c, associations, shareholders);
        var excluded = new PersonsExcludedDividends(
                c, associations, shareholders, events, timeline.startDate(), smallHoldingThreshold);
        return CorporationState.Facts.builder()
                .holders(CorporateHolders.Facts.builder()
                        .corporation(c)
                        .holders(holders)
                        .notAtArmsLength(notAtArmsLength)
                        .atTheDistribution(atTheDistribution)
                        .dividendFacts(dividendFacts)
                        .planStart(timeline.startDate())
                        .passedTo(graph.passedTo(c.getId()))
                        .acquiredOn(graph.acquiredOn(c.getId()))
                        .shareholdersOnDay(shareholders)
                        .events(events)
                        .closingDay(closing.orElse(null))
                        .freeze(windUps.freezes().get(c.getId()))
                        .build())
                .excluded(excluded)
                .deliveries(deliveries(c))
                .distributed(sharesDistributed(c))
                .closingPolicies(windUps.policies().getOrDefault(c.getId(), List.of()))
                .build();
    }

    /**
     * The shares a closing corporation holds on its closing day of the plan's corporations still open after it in
     * its year, those passed it on a holder's winding-up before it included (OwnershipGraph.distributing), each
     * holding as the plan has it (none entered: one share), at its adjusted cost base, their cost amount to it (s.
     * 248(1) "cost amount" (b)), or for one passed it the cost that winding-up gives (s. 88(1)(c)); no value, its
     * parent holding all its shares (KnownCorporationReferences).
     */
    private List<CorporationState.Distributed> sharesDistributed(Corporation c) {
        var distributed = new ArrayList<CorporationState.Distributed>();
        var day = events.findClosing(c.getId());
        for (var heldId : graph.heldStillOpen(c.getId())) {
            var held = corporations.stream()
                    .filter(k -> k.getId().equals(heldId))
                    .findFirst()
                    .orElseThrow();
            var passedBy = graph.passedBy(heldId, day.orElseThrow());
            for (var holding : graph.distributing(c.getId(), heldId)) {
                var shares = WindUpYear.SharesDistributed.builder()
                        .corporationId(heldId)
                        .shares(BigDecimal.ONE)
                        .build();
                var entered = held.getShareholders().stream()
                        .filter(h -> h.getHolderId()
                                .findCorporation()
                                .filter(holding.holderId()::equals)
                                .isPresent())
                        .flatMap(h -> h.getHoldings().stream())
                        .toList();
                if (!entered.isEmpty()) {
                    var h = entered.get(holding.index());
                    shares = shares.withShares(h.getShares()).withAdjustedCostBase(h.getAdjustedCostBase());
                }
                var from = passedBy.get(holding.holderId());
                distributed.add(CorporationState.Distributed.builder()
                        .shares(shares)
                        .delivery(
                                from == null
                                        ? null
                                        : CorporationState.Delivery.builder()
                                                .fromId(from)
                                                .toId(c.getId())
                                                .heldId(heldId)
                                                .position(graph.distributing(from, heldId)
                                                        .indexOf(holding))
                                                .build())
                        .build());
            }
        }
        return distributed;
    }

    /**
     * Each holder the plan names for it whose shares passed on before its closing day (or ever, for one that
     * doesn't close): each of its holdings, the winding-up that passed it to its holder then, at its place among
     * those that one distributes.
     */
    private Map<CorporationId, List<CorporationState.Delivery>> deliveries(Corporation c) {
        var day = events.findClosing(c.getId()).orElse(LocalDate.MAX);
        var passedTo = graph.passedTo(c.getId());
        var deliveries = new LinkedHashMap<CorporationId, List<CorporationState.Delivery>>();
        graph.passedBy(c.getId(), day).forEach((holder, from) -> {
            var to = passedTo.get(holder);
            if (to == null) {
                return;
            }
            var distributing = graph.distributing(from, c.getId());
            var each = new ArrayList<CorporationState.Delivery>();
            for (int i = 0; i < distributing.size(); i++) {
                if (distributing.get(i).holderId().equals(holder)) {
                    each.add(CorporationState.Delivery.builder()
                            .fromId(from)
                            .toId(to)
                            .heldId(c.getId())
                            .position(i)
                            .build());
                }
            }
            deliveries.put(holder, List.copyOf(each));
        });
        return deliveries;
    }
}
