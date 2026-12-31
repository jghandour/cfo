package com.jagsits.financial.planning.corporation.model;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.capital.ShareLoss;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.planning.event.LifeEvents;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The capital dividends a plan corporation pays a person that s. 112(3.01) leaves out of s. 112(3)(a)(i) at their
 * disposition of its shares. Every dividend a person receives on a share they hold is a qualified dividend (s.
 * 112(6.1): (a) one not received under s. 84(3); (b)(i) one received under it by the individual holding the share).
 * One is left out where (a) the person and those not dealing at arm's length with them (s. 251(1), {@link
 * Associations#notAtArmsLengthWithPersonOn}) owned 5% or less of each class of its shares when it was received, as the
 * plan has its holders that day ({@link Associations#shareholdingsReceivingOn}), and (b) the person owned their shares
 * throughout the 365 days that ended immediately before the disposition ({@link ShareLoss#ownedThroughout}): from the
 * day they last acquired any of its shares as the plan has them (a holder's heir from the day after the death, a
 * rollout's beneficiary from its day, a freeze's new shares from its day), else from the latest ownedSince of the
 * holdings they hold at the plan's start (one not given, the plan's start: all the plan knows of shares held then). The
 * frozen shares a freeze gives are the shares exchanged for them (s. 112(7)), so not acquired then. The capital
 * dividends received before the plan come without their days: (a) is read on the plan's holders at its start ({@link
 * #leftOutBefore}).
 */
public final class PersonsExcludedDividends {

    private final Corporation payer;
    private final Associations associations;
    private final Shareholders shareholders;
    private final LifeEvents events;
    private final LocalDate planStart;
    private final Rate smallHoldingThreshold;
    private final Map<PersonId, Map<LocalDate, Boolean>> small = new ConcurrentHashMap<>();

    public PersonsExcludedDividends(
            Corporation payer,
            Associations associations,
            Shareholders shareholders,
            LifeEvents events,
            LocalDate planStart,
            Rate smallHoldingThreshold) {
        this.payer = requireNonNull(payer);
        this.associations = requireNonNull(associations);
        this.shareholders = requireNonNull(shareholders);
        this.events = requireNonNull(events);
        this.planStart = requireNonNull(planStart);
        this.smallHoldingThreshold = requireNonNull(smallHoldingThreshold);
    }

    /**
     * Whether s. 112(3.01) leaves out of (3)(a)(i) a capital dividend the person received on {@code received}, at their
     * disposition on {@code disposition}: (a) on the day received, and (b).
     */
    public boolean leftOut(PersonId person, LocalDate received, LocalDate disposition) {
        return smallHolding(person, received)
                && ShareLoss.ownedThroughout(lastAcquired(person, disposition), disposition);
    }

    /**
     * Whether s. 112(3.01) leaves out of (3)(a)(i) the capital dividends the person received on its shares before the
     * plan, at their disposition on {@code disposition}: (a) on the plan's holders at its start, the plan having none
     * before (a convention: docs/model/corporations.md), and (b).
     */
    public boolean leftOutBefore(PersonId person, LocalDate disposition) {
        return leftOut(person, planStart, disposition);
    }

    /**
     * {@code dividends} the person received on {@code received}, as s. 112(3)(a) counts them at their disposition on
     * {@code disposition}: no capital where (3.01) leaves it out ({@link #leftOut}), the taxable kinds as they are
     * ((a)(ii)).
     */
    public Dividends counted(PersonId person, LocalDate received, Dividends dividends, LocalDate disposition) {
        return dividends.capital().isPositive() && leftOut(person, received, disposition)
                ? dividends.toBuilder().capital(Money.ZERO).build()
                : dividends;
    }

    /** (a): the person and their circle held 5% or less of each class of its shares on the day. */
    public boolean smallHolding(PersonId person, LocalDate day) {
        return small.computeIfAbsent(person, _ -> new ConcurrentHashMap<>())
                .computeIfAbsent(
                        day,
                        d -> associations
                                .shareholdingsReceivingOn(payer.getId(), d)
                                .map(shares -> ShareLoss.smallHolding(
                                        shares,
                                        person,
                                        associations.notAtArmsLengthWithPersonOn(
                                                person,
                                                d,
                                                shares.getShareholders().stream()
                                                        .map(Shareholding::getHolderId)
                                                        .toList()),
                                        smallHoldingThreshold))
                                .orElse(false));
    }

    /**
     * (b): owned throughout the 365 days ended immediately before {@code disposition}: no shares acquired from the day
     * 365 days before it.
     */
    public boolean ownedThroughout(PersonId person, LocalDate disposition) {
        return ShareLoss.ownedThroughout(lastAcquired(person, disposition), disposition);
    }

    /**
     * The last day before {@code disposition} from which the person holds more of a class of its shares than the day
     * before, as the plan has its holders; none, when they acquired those they hold at the plan's start ({@link
     * #enteredSince}).
     */
    private LocalDate lastAcquired(PersonId person, LocalDate disposition) {
        var days = new TreeSet<LocalDate>(shareholders.changes(payer));
        payer.findFreeze().ifPresent(f -> days.add(f.getYear().atDay(1)));
        var holders = new LinkedHashSet<PersonId>();
        for (var day : days) {
            shareholders
                    .on(payer, day)
                    .forEach(h -> h.getHolderId().findPerson().ifPresent(holders::add));
        }
        shareholders
                .on(payer, planStart)
                .forEach(h -> h.getHolderId().findPerson().ifPresent(holders::add));
        holders.forEach(p -> events.findDeath(p)
                .filter(death -> death.isBefore(disposition))
                .ifPresent(death -> days.add(death.plusDays(1))));
        for (var day : days.descendingSet()) {
            if (day.isAfter(planStart) && day.isBefore(disposition) && acquiredOn(person, day)) {
                return day;
            }
        }
        return enteredSince(person);
    }

    /**
     * The latest ownedSince of the holdings the person holds at the plan's start (a holding without one, or none held:
     * the plan's start).
     */
    private LocalDate enteredSince(PersonId person) {
        LocalDate since = null;
        for (var h : shareholders.on(payer, planStart)) {
            if (h.getHolderId().findPerson().filter(person::equals).isEmpty()) {
                continue;
            }
            for (var holding : h.getHoldings()) {
                LocalDate acquired = holding.findOwnedSince().orElse(planStart);
                if (since == null || acquired.isAfter(since)) {
                    since = acquired;
                }
            }
        }
        return since == null ? planStart : since;
    }

    private boolean acquiredOn(PersonId person, LocalDate day) {
        var before = held(person, day.minusDays(1));
        return held(person, day).entrySet().stream()
                .anyMatch(e -> e.getValue().compareTo(before.getOrDefault(e.getKey(), BigDecimal.ZERO)) > 0);
    }

    /** The person's shares of each class on the day, a holder dead before it their heir's, and the freeze's new shares. */
    private Map<ShareClassId, BigDecimal> held(PersonId person, LocalDate day) {
        var shares = new LinkedHashMap<ShareClassId, BigDecimal>();
        for (var h : shareholders.on(payer, day)) {
            var holder = h.getHolderId().findPerson();
            if (holder.isEmpty()) {
                continue;
            }
            PersonId p = holder.get();
            while (events.findDeath(p).filter(death -> death.isBefore(day)).isPresent()) {
                var heir = events.findHeir(p);
                if (heir.isEmpty()) {
                    break;
                }
                p = heir.get();
            }
            if (p.equals(person)) {
                h.getHoldings()
                        .forEach(holding ->
                                shares.merge(holding.getShareClassId(), holding.getShares(), BigDecimal::add));
            }
        }
        var newShares = shareholders.newShares(payer, day).get(person);
        if (newShares != null) {
            shares.merge(Associations.NEW_SHARES, newShares.getShares(), BigDecimal::add);
        }
        return shares;
    }
}
