package com.jagsits.financial.common.solver;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * Proofs that a function over whole cents is never below a level over a range, from its values and its {@link
 * Optimum.Shape}: between two cents {@code a} and {@code b}, nothing below {@code (f(a) + f(b) − steepest·(b − a)) / 2 −
 * 2·noise} (the bound {@link Optimum} prunes on), nor below the shape's floor. Where two values move apart by more than
 * the slope and noise allow, the shape is seen not to hold, so no bound on it does, those already proved included: from
 * then on nothing is proved but where the floor is at or above the level, and the caller searches instead, as {@link
 * Optimum} leaves a search unsettled on a premise seen to fail. A part whose bound is below the level is split
 * at the cent between its ends that's a multiple of the greatest power of two, the same cent whatever range it falls
 * in, so what one ask proves of a part (its values, and the least it's proved never below) serves the next. Every ask
 * is of the same function.
 */
public final class NeverBelow {

    private final BigDecimal perCent;
    private final WorkingMoney twoNoise;
    private final @Nullable WorkingMoney floor;
    private final Map<Long, WorkingMoney> values = new HashMap<>();

    /** Each part proved, by its ends: the least it's proved never below. */
    private final Map<List<Long>, WorkingMoney> proved = new HashMap<>();

    /** Whether two values were seen further apart than the shape allows, so nothing its slope bounds is proved. */
    private boolean shapeFailed;

    public NeverBelow(Optimum.Shape shape) {
        requireNonNull(shape);
        this.perCent = shape.steepest().movePointLeft(2);
        this.twoNoise = shape.noise().times(2);
        this.floor = shape.floor();
    }

    /**
     * Whether {@code f} is proved never below {@code level} over the cents from {@code low} to {@code high}: false at a
     * value below it, once {@code limit} cents not evaluated before are, or once the shape is seen not to hold (in
     * this ask or one before it).
     */
    public boolean over(Function<Money, WorkingMoney> f, Money low, Money high, WorkingMoney level, int limit) {
        return leastOver(f, low, high, level, limit) != null;
    }

    /**
     * The least {@code f} is proved never below over the cents from {@code low} to {@code high}, at least {@code
     * level}: null where {@link #over} is false. Where the floor is at or above the level, the floor.
     */
    public @Nullable WorkingMoney leastOver(
            Function<Money, WorkingMoney> f, Money low, Money high, WorkingMoney level, int limit) {
        return leastOver(f, low, high, level, limit, null);
    }

    /**
     * {@link #leastOver}, {@code f} also known never below {@code rangeFloor} over the cents from {@code low} to {@code
     * high}: a floor of that range alone, which bounds each part of it as the shape's floor does.
     */
    public @Nullable WorkingMoney leastOver(
            Function<Money, WorkingMoney> f,
            Money low,
            Money high,
            WorkingMoney level,
            int limit,
            @Nullable WorkingMoney rangeFloor) {
        WorkingMoney under = floor == null ? rangeFloor : rangeFloor == null ? floor : floor.max(rangeFloor);
        if (under != null && !under.isLessThan(level)) {
            return under;
        }
        if (shapeFailed) {
            return null;
        }
        int[] left = {limit};
        Function<Long, @Nullable WorkingMoney> at = cents -> {
            WorkingMoney known = values.get(cents);
            if (known != null) {
                return known;
            }
            if (left[0]-- <= 0) {
                return null;
            }
            WorkingMoney value = f.apply(Cents.toMoney(cents));
            values.put(cents, value);
            return value;
        };
        WorkingMoney least = least(at, Cents.of(low), Cents.of(high), level, under);
        return least != null && !least.isLessThan(level) ? least : null;
    }

    /**
     * Whether two values were seen further apart than the shape allows: what was proved before is then on a premise
     * that doesn't hold, and nothing more is proved but by the floor.
     */
    public boolean failed() {
        return shapeFailed;
    }

    /**
     * The least {@code f} is proved never below from {@code a} to {@code b}, at least {@code level}; else a value below
     * the level, or null once the cents to evaluate run out or the shape is seen not to hold.
     */
    private @Nullable WorkingMoney least(
            Function<Long, @Nullable WorkingMoney> at,
            long a,
            long b,
            WorkingMoney level,
            @Nullable WorkingMoney under) {
        var part = List.of(a, b);
        WorkingMoney known = proved.get(part);
        if (known != null && !known.isLessThan(level)) {
            return known;
        }
        WorkingMoney fa = at.apply(a);
        WorkingMoney fb = at.apply(b);
        if (fa == null || fb == null || fa.isLessThan(level) || fb.isLessThan(level)) {
            return fa == null || fb == null ? null : fa.min(fb);
        }
        WorkingMoney slope = WorkingMoney.of(perCent.multiply(BigDecimal.valueOf(b - a)));
        if (fb.minus(fa).abs().isGreaterThan(slope.plus(twoNoise))) {
            shapeFailed = true;
            return null;
        }
        WorkingMoney least = fa.min(fb);
        if (b - a > 1) {
            WorkingMoney bound = fa.plus(fb).minus(slope).dividedBy(2).minus(twoNoise);
            if (under != null) {
                bound = bound.max(under);
            }
            if (!bound.isLessThan(level)) {
                least = least.min(bound);
            } else {
                long split = coarsest(a, b);
                WorkingMoney below = least(at, a, split, level, under);
                if (below == null || below.isLessThan(level)) {
                    return below;
                }
                WorkingMoney above = least(at, split, b, level, under);
                if (above == null || above.isLessThan(level)) {
                    return above;
                }
                least = below.min(above);
            }
        }
        proved.put(part, least);
        return least;
    }

    /** The cent strictly between {@code a} and {@code b}, two or more apart, that's a multiple of the greatest power of two. */
    private static long coarsest(long a, long b) {
        for (int k = 62; k > 0; k--) {
            long step = 1L << k;
            long m = Math.floorDiv(a, step) * step + step;
            if (m < b) {
                return m;
            }
        }
        return a + 1;
    }
}
