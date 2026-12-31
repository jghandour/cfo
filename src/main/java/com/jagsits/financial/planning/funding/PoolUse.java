package com.jagsits.financial.planning.funding;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.planning.funding.DividendCapacity.Tranche;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * What a corporation's funding dividends of a year have used of its pools so far, by type, each dividend typed once on
 * the day it's paid (s. 89(14) designates an eligible dividend when it's paid; s. 83(2)'s election is made by the day
 * it's payable). Typing a dividend against the pools' opening figures less what earlier ones took of them is the plan's
 * designation policy; the year-end reconciliation is DividendElections'. A dividend is typed only on or after the
 * latest day one was: what's typed is never retyped by one dated before it.
 */
public final class PoolUse {

    private final EnumMap<DividendType, Money> used;
    private @Nullable LocalDate latest;
    /** What the dividends typed on the latest day paid in all: the corporation's cash that day the CDA's room reads. */
    private Money paidOnLatest = Money.ZERO;

    public PoolUse() {
        used = new EnumMap<>(DividendType.class);
    }

    private PoolUse(PoolUse other) {
        used = new EnumMap<>(other.used);
        latest = other.latest;
        paidOnLatest = other.paidOnLatest;
    }

    /** What the dividends typed so far on the day paid in all. */
    public Money paidOn(LocalDate date) {
        return date.equals(latest) ? paidOnLatest : Money.ZERO;
    }

    /** What the dividends typed so far have used of {@code type}. */
    public Money used(DividendType type) {
        return used.getOrDefault(type, Money.ZERO);
    }

    /** A copy to try a dividend on, as though paid, leaving this one as it is. */
    public PoolUse copy() {
        return new PoolUse(this);
    }

    /**
     * What a dividend paid on the day could still be typed of the run's tranches: each no more than its own amount nor
     * than its type has left (its type's tranches through it, less what's used of the type so far and what the run's
     * earlier tranches took), as {@link #type} would type it, every dividend before it, draws and top-ups alike,
     * counted. It agrees with {@link #type} only while the runs are paid in order: {@code type} takes every tranche in
     * turn, an earlier run's before this one's, where this skips them; IncomeFills lists and allocates the runs in the
     * funding order, so an earlier run's room is used before a later one's is paid.
     */
    public Money room(LocalDate date, List<Tranche> tranches, int run) {
        return room(date, tranches, run, paidOn(date));
    }

    /** As {@link #room(LocalDate, List, int)}, the corporation paying {@code paid} in dividends that day in all. */
    public Money room(LocalDate date, List<Tranche> tranches, int run, Money paid) {
        var limit = new EnumMap<DividendType, Money>(DividendType.class);
        var taken = new EnumMap<DividendType, Money>(DividendType.class);
        Money room = Money.ZERO;
        for (var tranche : tranches) {
            Money own = tranche.amountOn(date, paid);
            Money cumulative = requireNonNull(limit.merge(tranche.type(), own, Money::plus));
            if (tranche.run() != run) {
                continue;
            }
            Money left = cumulative
                    .minus(used.getOrDefault(tranche.type(), Money.ZERO))
                    .minus(taken.getOrDefault(tranche.type(), Money.ZERO));
            Money take = own.min(left).atLeastZero();
            if (take.isPositive()) {
                taken.merge(tranche.type(), take, Money::plus);
                room = room.plus(take);
            }
        }
        return room;
    }

    /**
     * Types a dividend paid on the day: each tranche in the caller's order taking what its type has left (its type's
     * tranches through it as payable that day, less what's used of the type so far, every type's dividends drawing on
     * the same use: GRIP and the RDTOH a dividend recovers are spent by whichever pays first); the rest non-eligible.
     * Throws where a dividend was typed on a later day.
     */
    public Dividends type(LocalDate date, Money amount, List<Tranche> tranches) {
        requireNonNull(date);
        if (latest != null && date.isBefore(latest)) {
            throw new IllegalStateException(
                    "A dividend on %s typed after one on %s: a dividend's type is fixed when".formatted(date, latest)
                            + " it's paid, so none is booked before one already typed");
        }
        Money paid = paidOn(date).plus(amount.atLeastZero());
        latest = date;
        paidOnLatest = paid;
        var limit = new EnumMap<DividendType, Money>(DividendType.class);
        var byType = new EnumMap<DividendType, Money>(DividendType.class);
        Money left = amount.atLeastZero();
        for (var tranche : tranches) {
            if (!left.isPositive()) {
                break;
            }
            Money cumulative = limit.merge(tranche.type(), tranche.amountOn(date, paid), Money::plus);
            Money take = left.min(requireNonNull(cumulative)
                    .minus(used.getOrDefault(tranche.type(), Money.ZERO))
                    .atLeastZero());
            if (take.isPositive()) {
                used.merge(tranche.type(), take, Money::plus);
                byType.merge(tranche.type(), take, Money::plus);
                left = left.minus(take);
            }
        }
        if (left.isPositive()) {
            used.merge(DividendType.NON_ELIGIBLE, left, Money::plus);
            byType.merge(DividendType.NON_ELIGIBLE, left, Money::plus);
        }
        return Dividends.builder()
                .capital(byType.getOrDefault(DividendType.CAPITAL, Money.ZERO))
                .eligible(byType.getOrDefault(DividendType.ELIGIBLE, Money.ZERO))
                .nonEligible(byType.getOrDefault(DividendType.NON_ELIGIBLE, Money.ZERO))
                .build();
    }
}
