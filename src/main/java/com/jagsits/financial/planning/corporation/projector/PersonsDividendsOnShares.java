package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.PersonsExcludedDividends;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.funding.DividendReceived;
import com.jagsits.financial.planning.funding.Retyped;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The dividends each person received on a corporation's shares in the plan's years, which s. 112(3)(a) counts against
 * their loss on them at its closing, or at their death (s. 70(5)): those its books pay a person (declared on a class or out of its pools, a
 * dependant's part of a funding class's), and each taxpayer's part of the household's funding draws as typed when paid
 * ({@link #household}), less what its year paid taxable instead of their capital dividends ({@link Retyped#shared}, as
 * the household's books take it). A person counts only what they themselves received: an heir or a trust's beneficiary
 * from the day the shares are theirs. Kept for every corporation: a holder can die in the plan, and a freeze's
 * redemptions count them too (each redemption's loss, FreezeRedemptionTracker).
 */
final class PersonsDividendsOnShares {

    private final Corporation corporation;
    private final LifeEvents events;
    /** What s. 112(3.01) leaves out of a person's capital dividends at the closing. */
    private final PersonsExcludedDividends excluded;
    /** Where they were received, of the classes held at the closing. */
    private final DividendsOnClasses onClasses;
    /** Those received in the plan's years before the open one. */
    private final List<DividendReceived> earlier = new ArrayList<>();
    /** Each taxation year's taxpayers' parts of its funding draws, as the household's books typed them when paid. */
    private final Map<TaxYear, List<DividendReceived>> household = new HashMap<>();

    PersonsDividendsOnShares(
            Corporation corporation, Shareholders shareholders, LifeEvents events, PersonsExcludedDividends excluded) {
        this.corporation = corporation;
        this.events = events;
        this.excluded = excluded;
        this.onClasses = new DividendsOnClasses(corporation, shareholders, events);
    }

    /** Those received in the plan's years closed so far. */
    List<DividendReceived> earlier() {
        return List.copyOf(earlier);
    }

    /**
     * Those received in the plan's years closed so far by a person who dies in the plan, on or before the day of their
     * death, which s. 112(3)(a) counts against their loss on the shares the death deems disposed of (s. 70(5)), as
     * received: the death takes a redemption's own s. 84(3) dividend off them, then what s. 112(3.01) leaves out, as a
     * closing does (SharesAtLastDeath).
     */
    List<DividendReceived> throughDeaths() {
        var received = new ArrayList<DividendReceived>();
        for (var r : earlier) {
            events.findDeath(r.personId())
                    .filter(death -> !r.date().isAfter(death))
                    .ifPresent(_ -> received.add(r));
        }
        return received;
    }

    /** The year's taxpayers' parts of the corporation's funding draws, as the household's books typed them when paid. */
    void household(TaxYear y, List<DividendReceived> received) {
        household.put(y, List.copyOf(received));
    }

    /**
     * Those received through the year: the earlier years' and the year's as its run books them, but the winding-up's
     * own ({@link FlowOrigin#MANDATORY}), with what its rounds retyped of the household's.
     */
    List<DividendReceived> through(TaxYear y, CorporateBookedFlows booked, List<Retyped> retyped) {
        var all = new ArrayList<>(earlier);
        all.addAll(ofYear(y, booked, retyped));
        return all;
    }

    /** Closes the year: what it paid kept as received. */
    void close(TaxYear y, CorporateBookedFlows booked, List<Retyped> retyped) {
        earlier.addAll(ofYear(y, booked, retyped));
        household.remove(y);
    }

    private List<DividendReceived> ofYear(TaxYear y, CorporateBookedFlows booked, List<Retyped> retyped) {
        var received = new ArrayList<DividendReceived>();
        for (var flow : booked.flows()) {
            if (!(flow instanceof CorporateFlow.Dividend d)
                    || !d.corporationId().equals(corporation.getId())
                    || d.recipientId() != null
                    || d.holderId() == null
                    || d.origin() == FlowOrigin.MANDATORY) {
                continue;
            }
            d.holderId()
                    .findPerson()
                    .ifPresent(person -> received.add(DividendReceived.builder()
                            .personId(person)
                            .payerId(d.corporationId())
                            .date(d.date())
                            .shareClassId(d.findShareClassId().orElse(null))
                            .dividends(Dividends.of(d.type(), d.amount()))
                            .build()));
        }
        received.addAll(retyped(household.getOrDefault(y, List.of()), retyped));
        return received;
    }

    /**
     * The taxpayers' parts with what the year paid taxable of the day's capital dividends drawn (a part with no holder,
     * the taxpayers'), each day's shared among their dividends with capital in them that day as the household's books
     * share it.
     */
    private static List<DividendReceived> retyped(List<DividendReceived> received, List<Retyped> parts) {
        if (received.isEmpty()) {
            return received;
        }
        var typed = new ArrayList<>(received);
        for (var part : parts) {
            if (part.holderId() != null) {
                continue;
            }
            var capital = new LinkedHashMap<Integer, Money>();
            for (int i = 0; i < typed.size(); i++) {
                var r = typed.get(i);
                if (r.date().equals(part.date()) && r.dividends().capital().isPositive()) {
                    capital.put(i, r.dividends().capital());
                }
            }
            if (capital.isEmpty()) {
                continue;
            }
            part.shared(capital).forEach((i, moved) -> {
                var was = typed.get(i);
                var kinds = was.dividends();
                typed.set(
                        i,
                        was.toBuilder()
                                .dividends(kinds.toBuilder()
                                        .capital(kinds.capital().minus(moved.total()))
                                        .eligible(kinds.eligible().plus(moved.eligible()))
                                        .nonEligible(kinds.nonEligible().plus(moved.nonEligible()))
                                        .build())
                                .build());
            });
        }
        return typed;
    }

    /**
     * Each person's dividends on each class they hold at the closing ({@code heldAtClosing}), of {@code received}, as
     * DividendsOnClasses places them, and every class together; with a freeze in effect ({@code freeze}), those
     * received on the shares it exchanged apart (s. 112(7)), a redemption's own s. 84(3) dividend on none of them
     * (DividendsOnClasses.lessRedemptions). A capital dividend s. 112(3.01) leaves out at the closing on {@code closing}
     * counts none of its capital ({@link #lessExcluded}), and so the winding-up's own for those in {@code
     * PlanDividends.excludedAtTheClosing} and the opening's for those in {@code PlanDividends.excludedBefore}.
     */
    CorporateHolders.PlanDividends onClasses(
            List<DividendReceived> allReceived,
            Map<PartyId, Set<ShareClassId>> heldAtClosing,
            @Nullable ClosingFreezeClasses freeze,
            LocalDate closing) {
        var received = lessExcluded(DividendsOnClasses.lessRedemptions(allReceived, freeze), closing);
        var placed = onClasses.placed(received, heldAtClosing, freeze);
        return CorporateHolders.PlanDividends.builder()
                .total(total(received))
                .byClass(placed.byClass())
                .carried(placed.carried())
                .excludedAtTheClosing(heldAtClosing.keySet().stream()
                        .filter(id -> id.findPerson()
                                .filter(person -> excluded.leftOut(person, closing, closing))
                                .isPresent())
                        .collect(Collectors.toSet()))
                .excludedBefore(heldAtClosing.keySet().stream()
                        .filter(id -> id.findPerson()
                                .filter(person -> excluded.leftOutBefore(person, closing))
                                .isPresent())
                        .collect(Collectors.toSet()))
                .build();
    }

    /**
     * {@code received} with no capital in a capital dividend s. 112(3.01) leaves out of (3)(a)(i) at the disposition on
     * {@code closing}: received while the person and their circle held 5% or less of each class, on shares owned
     * throughout the 365 days before it (PersonsExcludedDividends). Its taxable kinds count as they are ((ii)).
     */
    private List<DividendReceived> lessExcluded(List<DividendReceived> received, LocalDate closing) {
        return received.stream()
                .map(r -> r.toBuilder()
                        .dividends(excluded.counted(r.personId(), r.date(), r.dividends(), closing))
                        .build())
                .toList();
    }

    /** Each person's dividends of {@code received}, every class together. */
    private static Map<PartyId, Dividends> total(List<DividendReceived> received) {
        var total = new LinkedHashMap<PartyId, Dividends>();
        received.forEach(r -> total.merge(r.personId(), r.dividends(), Dividends::plus));
        return total;
    }

    Snapshot snapshot() {
        return new Snapshot(List.copyOf(earlier), new HashMap<>(household));
    }

    void restore(Snapshot snapshot) {
        earlier.clear();
        earlier.addAll(snapshot.earlier);
        household.clear();
        household.putAll(snapshot.household);
    }

    @RequiredArgsConstructor
    static final class Snapshot {
        private final List<DividendReceived> earlier;
        private final Map<TaxYear, List<DividendReceived>> household;
    }
}
