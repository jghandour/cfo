package com.jagsits.financial.planning.household.drawdown;

import static com.jagsits.financial.common.Maps.getRequired;
import static com.jagsits.financial.common.Money.MC;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.id.FundingSourceId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.funding.FundingContext;
import com.jagsits.financial.planning.funding.FundingPolicy;
import com.jagsits.financial.planning.funding.Offer;
import java.math.BigDecimal;
import java.util.*;
import java.util.function.BiFunction;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The accounts whose withdrawals are taxable to a living owner are one group, drawn where the first of them is listed:
 * the group's part is shared between the owners (equalizing their incomes, or by their balances), and each owner's
 * share comes from their own accounts in order.
 */
@RequiredArgsConstructor
class GroupedFunding implements FundingPolicy {

    /**
     * Pieces narrower than this (in t: dollars of income, or a fraction of a balance) are skipped, and the answer lands
     * this far above the exact crossing, so what's drawn still covers the amount after rounding.
     */
    private static final BigDecimal PRECISION = new BigDecimal("1e-9");

    private static final BigDecimal TWO = BigDecimal.valueOf(2);
    private static final BigDecimal THREE = BigDecimal.valueOf(3);

    private final List<FundingSourceId> order;
    private final GroupShare share;

    @Override
    public Map<FundingSourceId, Money> allocate(
            Money amount, Map<FundingSourceId, Offer> offers, FundingContext context) {
        var taken = new LinkedHashMap<FundingSourceId, Money>();
        Money remaining = amount;
        boolean grouped = false;
        for (var id : order) {
            if (!remaining.isPositive()) {
                break;
            }
            var offer = offers.get(id);
            if (offer == null) {
                continue;
            }
            if (offer.findTaxableOwner().isPresent()) {
                if (!grouped) {
                    grouped = true;
                    remaining = remaining.minus(shareGroup(remaining, offers, context, taken));
                }
                continue;
            }
            Money take = offer.fundable().min(remaining);
            taken.put(id, take);
            remaining = remaining.minus(take);
        }
        return taken;
    }

    @Override
    public Map<FundingSourceId, Money> allocate(
            Money amount,
            Map<FundingSourceId, Offer> accountOffers,
            BiFunction<FundingSourceId, Money, @Nullable Offer> otherOffer,
            Collection<? extends FundingSourceId> otherIds,
            FundingContext context) {
        var taken = new LinkedHashMap<FundingSourceId, Money>();
        Money remaining = amount;
        boolean grouped = false;
        for (int i = 0; i < order.size() && remaining.isPositive(); i++) {
            var id = order.get(i);
            var offer = accountOffers.get(id);
            if (offer == null) {
                offer = otherOffer.apply(id, remaining);
                if (offer == null || !offer.fundable().isPositive()) {
                    continue;
                }
            }
            if (offer.findTaxableOwner().isPresent()) {
                if (!grouped) {
                    grouped = true;
                    remaining = remaining.minus(shareGroup(remaining, accountOffers, context, taken));
                }
                continue;
            }
            Money take = offer.fundable().min(remaining);
            taken.put(id, take);
            remaining = remaining.minus(take);
        }
        return taken;
    }

    private Money shareGroup(
            Money amount,
            Map<FundingSourceId, Offer> offers,
            FundingContext context,
            Map<FundingSourceId, Money> taken) {
        var accountsByOwner = new LinkedHashMap<PersonId, List<FundingSourceId>>();
        var room = new LinkedHashMap<PersonId, Money>();
        for (var id : order) {
            var offer = offers.get(id);
            if (offer != null) {
                offer.findTaxableOwner().ifPresent(owner -> {
                    accountsByOwner
                            .computeIfAbsent(owner, _ -> new ArrayList<>())
                            .add(id);
                    room.merge(owner, offer.fundable(), Money::plus);
                });
            }
        }
        var income = new LinkedHashMap<PersonId, Money>();
        room.keySet().forEach(owner -> income.put(owner, context.committedIncome(owner)));
        var group = GroupShare.Group.builder()
                .accountsByOwner(accountsByOwner)
                .room(room)
                .income(income)
                .build();
        BigDecimal t = solve(amount, group, offers);
        Money total = Money.ZERO;
        for (var owner : room.keySet()) {
            for (var draw : draws(getRequired(accountsByOwner, owner), share.gross(group, owner, t), offers)
                    .entrySet()) {
                taken.put(draw.getKey(), draw.getValue());
                total = total.plus(draw.getValue());
            }
        }
        return total;
    }

    private Money netAt(BigDecimal t, GroupShare.Group group, Map<FundingSourceId, Offer> offers) {
        Money net = Money.ZERO;
        for (var owner : group.room().keySet()) {
            Money left = share.gross(group, owner, t);
            for (var id : getRequired(group.accountsByOwner(), owner)) {
                if (nothingLeft(left)) {
                    break;
                }
                var offer = getRequired(offers, id);
                Money take = offer.fundable().min(left);
                net = net.plus(offer.withholding().netOf(take));
                left = left.minus(take);
            }
        }
        return net;
    }

    /**
     * Between break points (an owner starting to draw or reaching their room, moving to their next account, crossing a
     * withholding threshold) what the withdrawals deliver is a straight line in t, so the pieces are solved in order,
     * each from two points inside it, until one reaches the amount: usually a few evaluations. Withholding's rate is
     * set by a withdrawal's size, so the total can drop at a threshold; the first crossing is the smallest withdrawal
     * that covers the amount.
     */
    private BigDecimal solve(Money amount, GroupShare.Group group, Map<FundingSourceId, Offer> offers) {
        BigDecimal low = share.low(group);
        BigDecimal high = share.high(group);
        var points = new TreeSet<BigDecimal>();
        points.add(high);
        group.room().forEach((owner, max) -> {
            points.add(share.levelFor(group, owner, Money.ZERO));
            points.add(share.levelFor(group, owner, max));
            Money offset = Money.ZERO;
            for (var id : getRequired(group.accountsByOwner(), owner)) {
                var offer = getRequired(offers, id);
                Money balance = offer.fundable();
                for (var limit : offer.withholding().breaks()) {
                    if (limit.isPositive() && limit.compareTo(balance) < 0) {
                        points.add(share.levelFor(group, owner, offset.plus(limit)));
                    }
                }
                offset = offset.plus(balance);
                points.add(share.levelFor(group, owner, offset));
            }
        });
        BigDecimal previous = low;
        for (var point : points.subSet(low, false, high, true)) {
            BigDecimal width = point.subtract(previous);
            if (width.compareTo(PRECISION) > 0) {
                BigDecimal first = previous.add(width.divide(THREE, MC));
                BigDecimal second = previous.add(width.multiply(TWO).divide(THREE, MC));
                Money atFirst = netAt(first, group, offers);
                WorkingMoney slope = netAt(second, group, offers).minus(atFirst).dividedBy(second.subtract(first));
                if (slope.isPositive()
                        && atFirst.toWorking()
                                        .plus(slope.times(point.subtract(first)))
                                        .compareTo(amount.toWorking())
                                >= 0) {
                    // Just above the crossing, so what's drawn covers the amount after rounding.
                    BigDecimal t =
                            first.add(amount.minus(atFirst).ratioTo(slope)).add(PRECISION);
                    var covering = covering(t.max(previous).min(point), point, amount, group, offers);
                    if (covering != null) {
                        return covering;
                    }
                }
            }
            if (netAt(point, group, offers).compareTo(amount) >= 0) {
                return point;
            }
            previous = point;
        }
        return high;
    }

    /**
     * The draws are at the cent, so the straight line's t can fall a cent or two short: then the least t up to
     * {@code point} whose draws cover the amount, halving between; none where even {@code point}'s don't.
     */
    private @Nullable BigDecimal covering(
            BigDecimal t, BigDecimal point, Money amount, GroupShare.Group group, Map<FundingSourceId, Offer> offers) {
        if (!netAt(t, group, offers).isLessThan(amount)) {
            return t;
        }
        if (netAt(point, group, offers).isLessThan(amount)) {
            return null;
        }
        BigDecimal low = t;
        BigDecimal high = point;
        while (high.subtract(low).compareTo(PRECISION) > 0) {
            BigDecimal middle = low.add(high).divide(TWO, MC);
            if (netAt(middle, group, offers).isLessThan(amount)) {
                low = middle;
            } else {
                high = middle;
            }
        }
        return high;
    }

    private static Map<FundingSourceId, Money> draws(
            List<FundingSourceId> ids, Money gross, Map<FundingSourceId, Offer> offers) {
        var net = new LinkedHashMap<FundingSourceId, Money>();
        Money left = gross;
        for (var id : ids) {
            if (nothingLeft(left)) {
                break;
            }
            Money take = getRequired(offers, id).fundable().min(left);
            net.put(id, getRequired(offers, id).withholding().netOf(take));
            left = left.minus(take);
        }
        return net;
    }

    /**
     * An owner's gross share that rounds to nothing (incomes tied but for rounding) draws nothing.
     */
    private static boolean nothingLeft(Money left) {
        return !left.isPositive();
    }
}
