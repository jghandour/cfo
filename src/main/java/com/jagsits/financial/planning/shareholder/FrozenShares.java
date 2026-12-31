package com.jagsits.financial.planning.shareholder;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;
import static java.util.Collections.unmodifiableSortedMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import lombok.Builder;
import lombok.With;

/**
 * A freeze as it took effect: the freezors' parts of its value and its new shares by holder, as the freeze names them.
 *
 * @param frozenShares        each freezor's growth shares on the freeze's day, the shares they froze: by number, so
 *                            growth shares they receive after it (a trust's rollout) aren't frozen with them
 * @param redeemed            what a wasting freeze has redeemed of each part by then (at most the part)
 * @param payouts             how the corporation pays the freezors after it (its freezePayouts)
 * @param newShares           the freeze's new common shares by holder
 * @param newCostBases        what each new holder paid for them: their cost base and paid-up capital
 * @param initialPaidUpCapital paid-up capital inherited by the frozen preferred shares from the exchanged growth shares
 *                            (ITA s. 86(2.1)(a))
 * @param initialCostBases    each freezor's initial adjusted cost base in the frozen preferred shares (ITA s. 86(1)(b))
 * @param initialDividends    each freezor's dividends received before the plan on the shares exchanged for the frozen
 *                            ones, their frozen part: received on the frozen shares (ITA s. 112(7)(a))
 * @param initialStatedCapital the stated capital the frozen preferred shares took from the exchanged growth shares'
 *                            classes, their part of each class's account (as its corporations statute moves it on a
 *                            change of shares)
 * @param paidUpCapitalRemoved paid-up capital removed from the frozen preferred shares by redemptions (s. 84(3))
 * @param statedCapitalRemoved stated capital removed from the frozen preferred shares by redemptions, the class's
 *                            account by the shares redeemed over its issued shares (its corporations statute's)
 * @param costBaseRemoved     by freezor, net adjusted cost base removed from their frozen shares by redemptions (after
 *                            any s. 40(3.6)(b) add-backs to remaining frozen shares)
 * @param costBaseAdded       by holder and non-freeze share class, adjusted cost base added under s. 40(3.6)(b) when a
 *                            redemption loss was denied
 * @param deemedDividends     by recipient and day, the dividends s. 84(3) deemed received on the frozen shares
 *                            redemptions redeemed (received on those shares, none on those left)
 * @param valueLeft           by freezor and day, the value of their frozen shares left after the day's redemptions:
 *                            what a dividend on the frozen shares that day was received on
 * @param frozenCostBases     by freezor, what their frozen shares cost where it isn't what the freeze gave them
 *                            (initialCostBases): a dead freezor's the spouse took at a first death, what they cost the
 *                            spouse from the death (s. 70(5)(b), 70(6)(d)), costBaseRemoved then what redemptions
 *                            removed since; the deceased's left immediately before the death, at it (atDeath)
 * @param newShareCostBases   by holder, what their new shares cost where it isn't what they paid (newCostBases, which
 *                            stays their paid-up capital): a deceased's the spouse took at a first death, from the death
 */
@With
@Builder(toBuilder = true)
public record FrozenShares(
        Year year,
        Corporation.FreezePayouts payouts,
        Map<PersonId, Money> frozen,
        Map<PersonId, BigDecimal> frozenShares,
        Map<PersonId, Money> redeemed,
        Map<PartyId, BigDecimal> newShares,
        Map<PartyId, Money> newCostBases,
        Money initialPaidUpCapital,
        Map<PersonId, Money> initialCostBases,
        Map<PersonId, Dividends> initialDividends,
        Money initialStatedCapital,
        Money paidUpCapitalRemoved,
        Money statedCapitalRemoved,
        Map<PersonId, Money> costBaseRemoved,
        Map<PartyId, Map<ShareClassId, Money>> costBaseAdded,
        Map<PersonId, SortedMap<LocalDate, Money>> deemedDividends,
        Map<PersonId, SortedMap<LocalDate, Money>> valueLeft,
        Map<PersonId, Money> frozenCostBases,
        Map<PartyId, Money> newShareCostBases) {

    public static FrozenSharesBuilder builder() {
        return new FrozenSharesBuilder()
                .initialPaidUpCapital(Money.ZERO)
                .initialCostBases(Map.of())
                .initialDividends(Map.of())
                .initialStatedCapital(Money.ZERO)
                .paidUpCapitalRemoved(Money.ZERO)
                .statedCapitalRemoved(Money.ZERO)
                .costBaseRemoved(Map.of())
                .costBaseAdded(Map.of())
                .deemedDividends(Map.of())
                .valueLeft(Map.of())
                .frozenCostBases(Map.of())
                .newShareCostBases(Map.of());
    }

    public FrozenShares {
        requireNonNull(year);
        requireNonNull(payouts);
        frozen = unmodifiableMap(new LinkedHashMap<>(frozen));
        frozenShares = unmodifiableMap(new LinkedHashMap<>(frozenShares));
        redeemed = unmodifiableMap(new LinkedHashMap<>(redeemed));
        newShares = unmodifiableMap(new LinkedHashMap<>(newShares));
        newCostBases = unmodifiableMap(new LinkedHashMap<>(newCostBases));
        initialPaidUpCapital = initialPaidUpCapital == null ? Money.ZERO : initialPaidUpCapital;
        initialCostBases = initialCostBases == null ? Map.of() : unmodifiableMap(new LinkedHashMap<>(initialCostBases));
        initialDividends = initialDividends == null ? Map.of() : unmodifiableMap(new LinkedHashMap<>(initialDividends));
        initialStatedCapital = initialStatedCapital == null ? Money.ZERO : initialStatedCapital;
        paidUpCapitalRemoved = paidUpCapitalRemoved == null ? Money.ZERO : paidUpCapitalRemoved;
        statedCapitalRemoved = statedCapitalRemoved == null ? Money.ZERO : statedCapitalRemoved;
        costBaseRemoved = costBaseRemoved == null ? Map.of() : unmodifiableMap(new LinkedHashMap<>(costBaseRemoved));
        if (costBaseAdded == null) {
            costBaseAdded = Map.of();
        } else {
            var copied = new LinkedHashMap<PartyId, Map<ShareClassId, Money>>();
            costBaseAdded.forEach(
                    (holder, byClass) -> copied.put(holder, unmodifiableMap(new LinkedHashMap<>(byClass))));
            costBaseAdded = unmodifiableMap(copied);
        }
        deemedDividends = deemedDividends == null ? Map.of() : byDay(deemedDividends);
        valueLeft = valueLeft == null ? Map.of() : byDay(valueLeft);
        frozenCostBases = frozenCostBases == null ? Map.of() : unmodifiableMap(new LinkedHashMap<>(frozenCostBases));
        newShareCostBases =
                newShareCostBases == null ? Map.of() : unmodifiableMap(new LinkedHashMap<>(newShareCostBases));
    }

    /** Each of these with its new shares' holders on the day (Shareholders.newShares). */
    public static Map<CorporationId, FrozenShares> on(
            Map<CorporationId, FrozenShares> frozen,
            List<Corporation> corporations,
            Shareholders shareholders,
            LocalDate date) {
        if (shareholders.rollouts().isEmpty()
                && shareholders.inherited().isEmpty()
                && shareholders.redeemed().isEmpty()) {
            return frozen;
        }
        var on = new LinkedHashMap<CorporationId, FrozenShares>(frozen);
        corporations.stream()
                .filter(c -> frozen.containsKey(c.getId()))
                .forEach(c -> on.put(c.getId(), getRequired(frozen, c.getId()).on(c, shareholders, date)));
        return on;
    }

    /**
     * These with the new shares' holders on the day: a trust's distributed from its rollout (Shareholders); and a
     * first death's frozen and new shares the spouse took before the day costing what they cost the spouse
     * (Shareholders.inherited); and a dead freezor's frozen shares an earlier estate held, redeemed by the day whole
     * (Shareholders.redeemed, s. 84(3)): their part redeemed, so no later payment redeems them again.
     */
    public FrozenShares on(Corporation corporation, Shareholders shareholders, LocalDate date) {
        var holders = shareholders.newShares(corporation, date);
        var shares = new LinkedHashMap<PartyId, BigDecimal>();
        var costBases = new LinkedHashMap<PartyId, Money>();
        holders.forEach((holder, h) -> {
            shares.put(holder, h.getShares());
            costBases.put(holder, h.getAdjustedCostBase());
        });
        var frozenCosts = new LinkedHashMap<>(frozenCostBases);
        frozen.keySet()
                .forEach(freezor -> shareholders
                        .findInheritedBefore(freezor, date)
                        .flatMap(i -> i.findCost(corporation.getId(), ShareValues.FREEZE))
                        .ifPresent(cost -> frozenCosts.put(freezor, cost)));
        var newCosts = new LinkedHashMap<>(newShareCostBases);
        shares.keySet()
                .forEach(holder -> shareholders
                        .findInheritedBefore(holder, date)
                        .flatMap(i -> i.findCost(corporation.getId(), ShareValues.GROWTH))
                        .ifPresent(cost -> newCosts.put(holder, cost)));
        var redeemedBy = new LinkedHashMap<>(redeemed);
        frozen.forEach((freezor, part) -> {
            if (shareholders.findRedeemedBy(corporation.getId(), freezor, date).isPresent()) {
                redeemedBy.put(freezor, part);
            }
        });
        return toBuilder()
                .newShares(shares)
                .newCostBases(costBases)
                .frozenCostBases(frozenCosts)
                .newShareCostBases(newCosts)
                .redeemed(redeemedBy)
                .build();
    }

    /**
     * These as they stood immediately before {@code deceased}'s death on {@code day}, from {@code through}, the
     * redemptions through its year: each part less what the redemptions to the day redeemed (valueLeft), and the
     * deceased's frozen shares costing what the redemptions to the death left of their cost (costBaseLeftAtDeath).
     */
    public FrozenShares atDeath(PersonId deceased, LocalDate day, Redemptions through) {
        var redeemedBy = new LinkedHashMap<PersonId, Money>();
        frozen.forEach((freezor, part) -> {
            var left = through.valueLeft()
                    .getOrDefault(freezor, Collections.emptySortedMap())
                    .headMap(day.plusDays(1));
            redeemedBy.put(freezor, left.isEmpty() ? Money.ZERO : part.minus(getRequired(left, left.lastKey())));
        });
        var costs = new LinkedHashMap<>(frozenCostBases);
        var removed = new LinkedHashMap<>(through.costBaseRemoved());
        var leftAtDeath = through.costBaseLeftAtDeath().get(deceased);
        if (leftAtDeath != null) {
            costs.put(deceased, leftAtDeath);
            removed.remove(deceased);
        }
        return toBuilder()
                .redeemed(redeemedBy)
                .paidUpCapitalRemoved(through.paidUpCapitalRemoved())
                .statedCapitalRemoved(through.statedCapitalRemoved())
                .costBaseRemoved(removed)
                .costBaseAdded(through.costBaseAdded())
                .deemedDividends(through.deemedDividends())
                .valueLeft(through.valueLeft())
                .frozenCostBases(costs)
                .build();
    }

    /**
     * What the freezor's frozen shares left cost: {@code asExchanged}, the frozen part of the cost of the shares they
     * took the place of (s. 86(1)(b)), or frozenCostBases', less what redemptions removed.
     */
    Money frozenCostLeft(PersonId freezor, Money asExchanged) {
        return frozenCostBases
                .getOrDefault(freezor, asExchanged)
                .minus(costBaseRemoved.getOrDefault(freezor, Money.ZERO))
                .atLeastZero();
    }

    /** What the holder's new shares cost: what they paid, or newShareCostBases'. */
    Money newSharesCost(PartyId holder) {
        return newShareCostBases.getOrDefault(holder, newCostBases.getOrDefault(holder, Money.ZERO));
    }

    public Corporation.FreezePayouts.Type type() {
        return payouts.getType();
    }

    public Map<PersonId, Money> parts() {
        var parts = new LinkedHashMap<PersonId, Money>();
        frozen.forEach((person, part) -> parts.put(person, part.minus(redeemed.getOrDefault(person, Money.ZERO))));
        return parts;
    }

    public Money value() {
        return Money.sum(parts().values());
    }

    Money subscriptions() {
        return Money.sum(newCostBases.values());
    }

    /** Total s. 40(3.6)(b) ACB added to this holder's non-freeze shares. */
    Money addedCostBaseFor(PartyId holder) {
        var byClass = costBaseAdded.get(holder);
        return byClass == null ? Money.ZERO : Money.sum(byClass.values());
    }

    /**
     * Redemption outcomes from a run for a corporation at or through a year end.
     *
     * @param costBaseRemoved     by freezor, the cost their frozen shares' redemptions removed; a dead freezor's the
     *                            spouse took at a first death costing them otherwise (frozenCostBases), since the death
     * @param costBaseLeftAtDeath by dead freezor, their frozen shares' cost immediately before their death
     */
    @Builder(toBuilder = true)
    public record Redemptions(
            Money paidUpCapitalRemoved,
            Money statedCapitalRemoved,
            Map<PersonId, Money> costBaseRemoved,
            Map<PartyId, Map<ShareClassId, Money>> costBaseAdded,
            Map<PersonId, SortedMap<LocalDate, Money>> deemedDividends,
            Map<PersonId, SortedMap<LocalDate, Money>> valueLeft,
            Map<PersonId, Money> costBaseLeftAtDeath) {

        public static final Redemptions NONE = Redemptions.builder()
                .paidUpCapitalRemoved(Money.ZERO)
                .statedCapitalRemoved(Money.ZERO)
                .costBaseRemoved(Map.of())
                .costBaseAdded(Map.of())
                .deemedDividends(Map.of())
                .valueLeft(Map.of())
                .costBaseLeftAtDeath(Map.of())
                .build();

        public Redemptions {
            requireNonNull(paidUpCapitalRemoved);
            requireNonNull(statedCapitalRemoved);
            costBaseRemoved = unmodifiableMap(new LinkedHashMap<>(costBaseRemoved));
            var copied = new LinkedHashMap<PartyId, Map<ShareClassId, Money>>();
            costBaseAdded.forEach(
                    (holder, byClass) -> copied.put(holder, unmodifiableMap(new LinkedHashMap<>(byClass))));
            costBaseAdded = unmodifiableMap(copied);
            deemedDividends = byDay(deemedDividends);
            valueLeft = byDay(valueLeft);
            costBaseLeftAtDeath = unmodifiableMap(new LinkedHashMap<>(costBaseLeftAtDeath));
        }
    }

    private static Map<PersonId, SortedMap<LocalDate, Money>> byDay(
            Map<PersonId, ? extends SortedMap<LocalDate, Money>> byPerson) {
        var copied = new LinkedHashMap<PersonId, SortedMap<LocalDate, Money>>();
        byPerson.forEach((person, days) -> copied.put(person, unmodifiableSortedMap(new TreeMap<>(days))));
        return unmodifiableMap(copied);
    }
}
