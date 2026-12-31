package com.jagsits.financial.common.solver;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.solver.Convergence.Measure;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.LongFunction;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The least of a function over whole units {@code [low, high]} that is convex up to a declared noise: {@code |f − g| ≤
 * noise} for some convex {@code g} (a tax as income moves between the levels where a rate falls, its lines written to
 * the cent). Where {@link Optimum} bounds a gap by a slope, which can't close a flat range, this bounds it by convexity:
 * {@code g} on a gap lies above the line through the two points filed to its left, extended right, and above the line
 * through the two to its right, extended left, each line less what the noise can tip it. A gap whose bound is within a
 * margin of the best is done; the gap with the lowest bound is split where those lines meet (a kink of a piecewise
 * linear {@code g} is found at once), at least an eighth of the way in; spans of {@link #WALKED} units or fewer are
 * walked. Filings are kept, so the least and then a level's left edge ({@link #leftEdge}) share them.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class Convex {

    /** Gaps this wide or narrower are walked unit by unit. */
    static final long WALKED = 8;

    /** The lines an edge is guessed from before it is halved. */
    private static final int GUESSES = 8;

    private final LongFunction<WorkingMoney> f;
    private final long low;
    private final long high;
    private final WorkingMoney noise;
    private final TreeMap<Long, WorkingMoney> filed = new TreeMap<>();

    /** Each gap's bound by the four units it is read from: a unit's value is filed once, so the bound never changes. */
    private final Map<GapKey, Gap> bounds = new HashMap<>();

    /**
     * {@code f} over {@code [low, high]}, convex up to {@code noise}; nothing filed yet.
     *
     * @throws IllegalArgumentException where {@code high} is below {@code low} or the noise is negative
     */
    public static Convex over(LongFunction<WorkingMoney> f, long low, long high, WorkingMoney noise) {
        requireNonNull(f);
        requireNonNull(noise);
        if (high < low) {
            throw new IllegalArgumentException("high (" + high + ") is less than low (" + low + ")");
        }
        if (noise.isNegative()) {
            throw new IllegalArgumentException("noise must be non-negative: " + noise);
        }
        return new Convex(f, low, high, noise);
    }

    /** {@code f} at a unit of the range, filed once. */
    public WorkingMoney at(long x) {
        if (x < low || x > high) {
            throw new IllegalArgumentException(x + " is outside [" + low + ", " + high + "]");
        }
        return filed.computeIfAbsent(x, f::apply);
    }

    /** The units filed so far, with {@code f} at each. */
    public NavigableMap<Long, WorkingMoney> filed() {
        return Collections.unmodifiableNavigableMap(filed);
    }

    /**
     * The smallest unit filed at the least value filed, every unit of the range proved no lower than that value less
     * {@code margin}. Run out of {@code limit} filings, {@code missed} is how much further below that the lowest gap's
     * bound still leaves room for.
     */
    public Solved<Long> least(WorkingMoney margin, int limit) {
        return least(margin, null, limit);
    }

    /**
     * {@link #least(WorkingMoney, int)} under a {@code ceiling}, a value the function is known to reach elsewhere (the
     * least of another range searched with this one): every unit proved no lower than the lesser of the least value
     * filed and the ceiling, less {@code margin}, so a range that can't hold the least of them all is left once that
     * is shown.
     */
    public Solved<Long> least(WorkingMoney margin, @Nullable WorkingMoney ceiling, int limit) {
        start();
        int steps = 0;
        while (true) {
            WorkingMoney least = best().getValue();
            WorkingMoney floor = (ceiling == null ? least : least.min(ceiling)).minus(margin);
            var open = lowestGap();
            if (open == null || !open.bound().isLessThan(floor)) {
                return Solved.of(best().getKey(), Convergence.settledIn(Measure.UNEXPLORED, steps, limit));
            }
            if (steps >= limit) {
                return Solved.of(
                        best().getKey(),
                        Convergence.stoppedShort(Measure.UNEXPLORED, limit, toMissed(floor.minus(open.bound()))));
            }
            steps += split(open);
        }
    }

    /**
     * The smallest unit filed with {@code f} at most {@code level}, and its outer point ({@link Edge}); empty where
     * every unit of the range is proved above the level less {@code margin}. Until a unit within the level is filed,
     * the gaps whose bound is below the level less the margin are split, lowest first; once one is, the edge is halved
     * toward its outer point ({@link #narrowToEdge}), and the gaps left of it whose bound is below the level less the
     * margin are split as before, the edge halved again wherever that files a unit within the level. Run out of {@code
     * limit} filings, {@code missed} is how far below the level less the margin the lowest gap's bound still reaches,
     * and the edge, if one is filed, is the smallest filed so far.
     */
    public Solved<Optional<Edge>> leftEdge(WorkingMoney level, WorkingMoney margin, int limit) {
        start();
        WorkingMoney floor = level.minus(margin);
        int before = filed.size();
        while (true) {
            var within = smallestWithin(level);
            if (within.isPresent()) {
                narrowToEdge(level, within.get());
                within = smallestWithin(level);
            }
            var edge = within.map(
                    w -> Edge.builder().within(w).outside(outer(level, w)).build());
            var open = edge.map(e -> lowestGap(e.outside(), e.within())).orElseGet(this::lowestGap);
            int steps = filed.size() - before;
            if (open == null || !open.bound().isLessThan(floor)) {
                return Solved.of(edge, Convergence.settledIn(Measure.UNEXPLORED, steps, limit));
            }
            if (steps >= limit) {
                return Solved.of(
                        edge, Convergence.stoppedShort(Measure.UNEXPLORED, limit, toMissed(floor.minus(open.bound()))));
            }
            split(open);
        }
    }

    /**
     * Narrows the outer point left of {@code within} ({@link #outer}) and {@code within} to neighbouring units, one
     * above the level and one within it: a unit filed within the level is the span's right end from then on, one above
     * it its left end (above by twice the noise or less, it proves nothing left of it: the units between it and the
     * outer point are left to the gaps' bounds). Each step guesses where the line through the two units filed nearest
     * left of the span's left end, extended right, falls to the level (the convex {@code g} lies above that line, so
     * the edge is at or right of it, on it where {@code g} is straight to the edge), then steps 1, 2, 4, ... units
     * from the guess toward the other end until the edge is bracketed, and halves that bracket; where no such line
     * falls, halved.
     */
    private void narrowToEdge(WorkingMoney level, long within) {
        long left = outer(level, within);
        long right = within;
        WorkingMoney clear = level.plus(noise.times(2));
        int guesses = 0;
        while (right - left > 1) {
            Long guess = guesses >= GUESSES ? null : crossing(level, left, right);
            long probe = guess == null ? left + (right - left) / 2 : guess;
            boolean above = at(probe).isGreaterThan(level);
            long step = 1;
            while (true) {
                if (above) {
                    left = probe;
                } else {
                    right = probe;
                }
                if (guess == null || right - left <= 1) {
                    break;
                }
                if (above && at(probe).isGreaterThan(clear)) {
                    // Still clear of the level: the line through this unit and the last is nearer the edge's.
                    guesses++;
                    break;
                }
                probe = above ? Math.min(right - 1, left + step) : Math.max(left + 1, right - step);
                boolean next = at(probe).isGreaterThan(level);
                if (next != above) {
                    above = next;
                    guess = null;
                    guesses = GUESSES;
                }
                step *= 2;
            }
        }
    }

    /**
     * Where strictly between {@code left} and {@code right} the line through {@code left} and the unit filed before it
     * falls to the level; none where {@code left} isn't filed, nothing is filed before it, or the line doesn't fall.
     */
    private @Nullable Long crossing(WorkingMoney level, long left, long right) {
        var near = filed.get(left);
        var far = filed.lowerEntry(left);
        if (near == null || far == null || !far.getValue().isGreaterThan(near)) {
            return null;
        }
        long run = left - far.getKey();
        BigDecimal units = near.minus(level)
                .ratioTo(far.getValue().minus(near))
                .multiply(BigDecimal.valueOf(run))
                .setScale(0, RoundingMode.CEILING);
        if (units.compareTo(BigDecimal.valueOf(right - left)) >= 0) {
            return right - 1;
        }
        return Math.max(left + 1, left + units.longValueExact());
    }

    private Optional<Long> smallestWithin(WorkingMoney level) {
        for (var e : filed.entrySet()) {
            if (!e.getValue().isGreaterThan(level)) {
                return Optional.of(e.getKey());
            }
        }
        return Optional.empty();
    }

    /** The nearest unit filed left of {@code within} above the level by more than twice the noise; else before low. */
    private long outer(WorkingMoney level, long within) {
        WorkingMoney above = level.plus(noise.times(2));
        for (var e : filed.headMap(within, false).descendingMap().entrySet()) {
            if (e.getValue().isGreaterThan(above)) {
                return e.getKey();
            }
        }
        return low - 1;
    }

    /**
     * A level's left edge: {@code within} the smallest unit filed with {@code f} at most the level, {@code outside} the
     * nearest unit filed left of it with {@code f} above the level by more than twice the noise ({@code low − 1} where
     * none is). {@code g} is above the level plus the noise at {@code outside} and at most that at {@code within}, so,
     * convex, it rises leftward from {@code outside}: every unit left of it is above the level. Between the two, every
     * unit filed is above the level, and every unit is at least the level less the margin (each gap's bound, unless the
     * search ran out).
     */
    @Builder(toBuilder = true)
    public record Edge(long within, long outside) {}

    private void start() {
        if (!filed.isEmpty()) {
            return;
        }
        if (high - low <= WALKED) {
            for (long x = low; x <= high; x++) {
                at(x);
            }
            return;
        }
        at(low);
        at(low + (high - low) / 2);
        at(high);
    }

    private Map.Entry<Long, WorkingMoney> best() {
        Map.Entry<Long, WorkingMoney> best = null;
        for (var e : filed.entrySet()) {
            if (best == null || e.getValue().isLessThan(best.getValue())) {
                best = e;
            }
        }
        return requireNonNull(best);
    }

    private @Nullable Gap lowestGap() {
        return lowestGap(low, high);
    }

    /** The gap with the lowest bound among those within {@code [start, end]}. */
    private @Nullable Gap lowestGap(long start, long end) {
        int size = filed.size();
        if (size < 2) {
            return null;
        }
        var points = new ArrayList<Map.Entry<Long, WorkingMoney>>(size);
        points.addAll(filed.entrySet());
        Gap lowest = null;
        for (int i = 0; i + 1 < size; i++) {
            long from = points.get(i).getKey();
            if (from < start) {
                continue;
            }
            long to = points.get(i + 1).getKey();
            if (to > end) {
                break;
            }
            if (to - from <= 1) {
                continue;
            }
            long before = i > 0 ? points.get(i - 1).getKey() : Long.MIN_VALUE;
            long after = i + 2 < size ? points.get(i + 2).getKey() : Long.MAX_VALUE;
            var key = GapKey.builder()
                    .before(before)
                    .from(from)
                    .to(to)
                    .after(after)
                    .build();
            var gap = bounds.get(key);
            if (gap == null) {
                var left = i > 0 ? Line.through(points.get(i - 1), points.get(i)) : null;
                var right = i + 2 < size ? Line.through(points.get(i + 2), points.get(i + 1)) : null;
                gap = bounded(from, to, left, right);
                bounds.put(key, gap);
            }
            if (lowest == null || gap.lowerThan(lowest)) {
                lowest = gap;
            }
        }
        return lowest;
    }

    /**
     * The gap's bound: on each unit {@code x} inside, {@code g(x)} is at least each line through two filed points on one
     * side, extended across, its slope's noise and its point's taken off ({@link Line#below}), and {@code f(x)} at least
     * {@code g(x)} less the noise. The least over the gap of the larger of the two is where their difference changes
     * sign; with one line only, its lower end; with none, unbounded (the least of all the units filed less everything:
     * split at once).
     */
    private Gap bounded(long from, long to, @Nullable Line left, @Nullable Line right) {
        long first = from + 1;
        long last = to - 1;
        if (left == null && right == null) {
            return Gap.builder()
                    .from(from)
                    .to(to)
                    .bound(null)
                    .split(from + (to - from) / 2)
                    .build();
        }
        WorkingMoney bound = least(first, last, left, right, true).minus(noise);
        long split = left != null && right != null ? leastAt(first, last, left, right, false) : from + (to - from) / 2;
        long step = Math.max(1, (to - from) / 8);
        split = Math.max(from + step, Math.min(to - step, split));
        return Gap.builder().from(from).to(to).bound(bound).split(split).build();
    }

    /** The least over {@code [first, last]} of the larger of the lines present. */
    private WorkingMoney least(long first, long last, @Nullable Line left, @Nullable Line right, boolean noisy) {
        long x = leastAt(first, last, left, right, noisy);
        return larger(x, left, right, noisy);
    }

    /**
     * Where over {@code [first, last]} the larger of the lines is least, the smallest such unit: convex and in two
     * straight parts at most, so at an end or at a unit beside where the two lines meet.
     */
    private long leastAt(long first, long last, @Nullable Line left, @Nullable Line right, boolean noisy) {
        long best = first;
        WorkingMoney least = larger(first, left, right, noisy);
        if (left != null && right != null) {
            Long meet = meet(left, right, noisy, first, last);
            if (meet != null) {
                long m = meet;
                WorkingMoney vm = larger(m, left, right, noisy);
                if (vm.isLessThan(least)) {
                    best = m;
                    least = vm;
                }
                long m1 = Math.min(last, m + 1);
                if (m1 != m) {
                    WorkingMoney vm1 = larger(m1, left, right, noisy);
                    if (vm1.isLessThan(least)) {
                        best = m1;
                        least = vm1;
                    }
                }
            }
        }
        if (last != best) {
            WorkingMoney vl = larger(last, left, right, noisy);
            if (vl.isLessThan(least)) {
                best = last;
            }
        }
        return best;
    }

    /**
     * The unit of {@code [first, last]} at or just left of where the two lines meet (each less its noise where
     * {@code noisy}); none where they run alongside.
     */
    private @Nullable Long meet(Line left, Line right, boolean noisy, long first, long last) {
        BigDecimal leftSlope = left.slope(noisy, noise);
        BigDecimal rightSlope = right.slope(noisy, noise);
        BigDecimal apart = leftSlope.subtract(rightSlope);
        if (apart.signum() == 0) {
            return null;
        }
        BigDecimal x = right.base(noisy, noise)
                .subtract(left.base(noisy, noise))
                .add(leftSlope.multiply(BigDecimal.valueOf(left.near())))
                .subtract(rightSlope.multiply(BigDecimal.valueOf(right.near())))
                .divide(apart, MathContext.DECIMAL64)
                .setScale(0, RoundingMode.FLOOR);
        return x.max(BigDecimal.valueOf(first)).min(BigDecimal.valueOf(last)).longValueExact();
    }

    private WorkingMoney larger(long x, @Nullable Line left, @Nullable Line right, boolean noisy) {
        if (left != null && right != null) {
            WorkingMoney l = noisy ? left.below(x, noise) : left.at(x);
            WorkingMoney r = noisy ? right.below(x, noise) : right.at(x);
            return l.max(r);
        }
        var line = requireNonNull(left != null ? left : right);
        return noisy ? line.below(x, noise) : line.at(x);
    }

    /** Files the gap's split point, or every unit of a gap narrow enough to walk; how many were filed. */
    private int split(Gap gap) {
        if (gap.to() - gap.from() <= WALKED + 1) {
            int count = 0;
            for (long x = gap.from() + 1; x < gap.to(); x++) {
                at(x);
                count++;
            }
            return count;
        }
        at(gap.split());
        return 1;
    }

    private static Money toMissed(WorkingMoney below) {
        return below.atLeastZero().toMoney(Money.CENT, RoundingMode.CEILING);
    }

    /**
     * Two neighbouring units filed with units between them.
     *
     * @param bound the least {@code f} can be on a unit between, null where unbounded
     * @param split where to file next
     */
    @Builder(toBuilder = true)
    private record Gap(long from, long to, @Nullable WorkingMoney bound, long split) {

        /** Whether this gap's bound is lower than the other's, an unbounded gap lowest of all. */
        boolean lowerThan(Gap other) {
            if (bound == null) {
                return other.bound != null;
            }
            return other.bound != null && bound.isLessThan(other.bound);
        }

        @Override
        public WorkingMoney bound() {
            return bound == null ? UNBOUNDED : bound;
        }
    }

    /** A gap's units filed: its two ends and the units beyond them its lines run through (none: the extremes). */
    @Builder(toBuilder = true)
    private record GapKey(long before, long from, long to, long after) {}

    /** A bound below every value a function on cents of money can take. */
    private static final WorkingMoney UNBOUNDED = WorkingMoney.of(BigDecimal.valueOf(Long.MIN_VALUE));

    /**
     * The line through two filed points, {@code near} nearer the gap it bounds, extended past {@code near}.
     */
    @Builder(toBuilder = true)
    private record Line(long near, WorkingMoney nearValue, long far, WorkingMoney farValue) {

        static Line through(Map.Entry<Long, WorkingMoney> far, Map.Entry<Long, WorkingMoney> near) {
            return Line.builder()
                    .near(near.getKey())
                    .nearValue(near.getValue())
                    .far(far.getKey())
                    .farValue(far.getValue())
                    .build();
        }

        /** A unit's rise along the line, or along the least {@code g}'s can be ({@link #below}) where {@code noisy}. */
        BigDecimal slope(boolean noisy, WorkingMoney noise) {
            WorkingMoney rise = nearValue.minus(farValue);
            return (noisy ? rise.minus(noise.times(2)) : rise)
                    .amount()
                    .divide(BigDecimal.valueOf(near - far), MathContext.DECIMAL64);
        }

        /** The line's value at {@code near}, less the noise where {@code noisy}. */
        BigDecimal base(boolean noisy, WorkingMoney noise) {
            return (noisy ? nearValue.minus(noise) : nearValue).amount();
        }

        /** The line through the two values filed, at {@code x}. */
        WorkingMoney at(long x) {
            return nearValue.plus(nearValue.minus(farValue).proRata(x - near, near - far));
        }

        /**
         * The least {@code g} can be at {@code x} past {@code near}: {@code g} at {@code near} at least its value less
         * the noise, and its slope out at least the two values' less twice the noise over their distance.
         */
        WorkingMoney below(long x, WorkingMoney noise) {
            WorkingMoney rise = nearValue.minus(farValue).minus(noise.times(2));
            return nearValue.minus(noise).plus(rise.proRata(x - near, near - far));
        }
    }
}
