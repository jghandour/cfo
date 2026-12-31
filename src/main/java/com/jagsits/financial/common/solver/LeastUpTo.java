package com.jagsits.financial.common.solver;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.NavigableMap;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The least a function over whole cents can be from the first cent it was evaluated at up to any cent, proved from its
 * values where it was evaluated and its {@link Optimum.Shape}: at an evaluated cent, its value; between two evaluated
 * cents {@code a} and {@code b}, nothing below {@code (f(a) + f(b) − steepest·(b − a)) / 2 − 2·noise} (the bound {@link
 * Optimum} prunes on), nor below the shape's floor; where the two move apart by more than the slope and noise allow, the
 * premise fails there and the floor alone bounds the cents between (none, refused). So the figure up to {@code x} is never above the least of {@code f}
 * over the cents from the first to {@code x}, however few were evaluated; the more were, the closer.
 */
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class LeastUpTo {

    private final List<Money> at;

    /** The least up to and at each evaluated cent. */
    private final List<WorkingMoney> through;

    /** The least strictly between each evaluated cent and the next (null where they're adjacent: no cent between). */
    private final List<@Nullable WorkingMoney> between;

    private final @Nullable WorkingMoney constant;

    /** A function known never below {@code least} anywhere: that, up to every cent. */
    public static LeastUpTo atLeast(WorkingMoney least) {
        requireNonNull(least);
        return new LeastUpTo(List.of(), List.of(), List.of(), least);
    }

    /**
     * From {@code values}, a function's values at the cents it was evaluated at (at least one), and its {@code shape}:
     * the slope per dollar and the noise its values were searched on, and its floor.
     */
    public static LeastUpTo of(NavigableMap<Money, WorkingMoney> values, Optimum.Shape shape) {
        if (values.isEmpty()) {
            throw new IllegalArgumentException("no values");
        }
        BigDecimal perCent = shape.steepest().movePointLeft(2);
        WorkingMoney twoNoise = shape.noise().times(2);
        WorkingMoney floor = shape.floor();
        var at = new ArrayList<Money>();
        var through = new ArrayList<WorkingMoney>();
        var between = new ArrayList<@Nullable WorkingMoney>();
        Money previous = null;
        WorkingMoney previousValue = null;
        WorkingMoney least = null;
        for (var entry : values.entrySet()) {
            Money x = entry.getKey();
            WorkingMoney value = entry.getValue();
            if (previous != null && previousValue != null && least != null) {
                long width = Cents.of(x) - Cents.of(previous);
                WorkingMoney gap = null;
                if (width > 1) {
                    WorkingMoney slope = WorkingMoney.of(perCent.multiply(BigDecimal.valueOf(width)));
                    if (value.minus(previousValue).abs().isGreaterThan(slope.plus(twoNoise))) {
                        // Steeper than the shape allows: its premise doesn't hold there, so only the floor bounds the
                        // cents between, as Optimum takes a jump.
                        if (floor == null) {
                            throw new IllegalStateException("from " + previous + " to " + x + " the function moves "
                                    + value.minus(previousValue) + ", past its slope and noise, and has no floor");
                        }
                        gap = floor;
                    } else {
                        gap = previousValue
                                .plus(value)
                                .minus(slope)
                                .dividedBy(2)
                                .minus(twoNoise);
                        if (floor != null) {
                            gap = gap.max(floor);
                        }
                    }
                    least = least.min(gap);
                }
                between.add(gap);
            }
            least = least == null ? value : least.min(value);
            at.add(x);
            through.add(least);
            previous = x;
            previousValue = value;
        }
        return new LeastUpTo(List.copyOf(at), List.copyOf(through), between, null);
    }

    /**
     * Never above the least of the function over the cents from the first evaluated to {@code x}, which is within the
     * evaluated ones.
     */
    public WorkingMoney upTo(Money x) {
        if (constant != null) {
            return constant;
        }
        int i = indexAtOrBelow(x);
        if (i < 0) {
            throw new IllegalArgumentException(x + " is below the first cent evaluated, " + at.getFirst());
        }
        WorkingMoney least = through.get(i);
        if (at.get(i).equals(x)) {
            return least;
        }
        if (i == at.size() - 1) {
            throw new IllegalArgumentException(x + " is past the last cent evaluated, " + at.getLast());
        }
        WorkingMoney gap = between.get(i);
        return gap == null ? least : least.min(gap);
    }

    /** The least over every cent the function was evaluated over. */
    public WorkingMoney least() {
        return constant != null ? constant : through.getLast();
    }

    private int indexAtOrBelow(Money x) {
        int low = 0;
        int high = at.size() - 1;
        int found = -1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            if (at.get(mid).isGreaterThan(x)) {
                high = mid - 1;
            } else {
                found = mid;
                low = mid + 1;
            }
        }
        return found;
    }
}
