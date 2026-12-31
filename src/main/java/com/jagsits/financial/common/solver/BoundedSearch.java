package com.jagsits.financial.common.solver;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.solver.Convergence.Measure;
import com.jagsits.financial.common.solver.Optimum.Bounds;
import com.jagsits.financial.common.solver.Optimum.Shape;
import com.jagsits.financial.common.solver.Optimum.TieOrder;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.TreeMap;
import java.util.function.Function;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * {@link Optimum#lowestBounded}'s search, over whole cents: each unit's bound read first, {@code f} only where the
 * bound and its floor leave the unit possibly below the target. The target is the anchor less {@code within} until
 * a unit is found below it, then the least found (to the unit, ties by the shape's order).
 */
final class BoundedSearch {

    /** Intervals at or below this width are walked unit by unit. */
    private static final long WALK_WIDTH = 4;

    /** A unit read: its bound, its tooth, its bound onward and, where evaluated, {@code f}. */
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    private static final class Unit {
        private final WorkingMoney bound;
        private final long tooth;
        private final @Nullable WorkingMoney onward;
        private @Nullable WorkingMoney exact;
    }

    @Builder(toBuilder = true)
    private record Interval(long a, long b, @Nullable WorkingMoney lowerBound) {}

    private final Bounds bounds;
    private final Function<Money, WorkingMoney> f;
    private final Shape shape;
    private final Shape boundShape;
    private final WorkingMoney within;
    private final int limit;
    private final TreeMap<Long, Unit> units = new TreeMap<>();

    /** The highest floor already asked for at each unit ({@link Bounds#tighter}), so none is asked twice. */
    private final Map<Long, WorkingMoney> asked = new HashMap<>();

    private final PriorityQueue<Interval> open;
    private int evaluations;
    private int toothDirection;
    private boolean failed;

    private long anchor;
    private WorkingMoney anchorValue = WorkingMoney.ZERO;

    /** Whether a unit was found below the anchor less {@code within}: the search is then for the least. */
    private boolean beaten;

    private long bestX;
    private WorkingMoney bestValue = WorkingMoney.ZERO;

    BoundedSearch(
            Bounds bounds,
            Function<Money, WorkingMoney> f,
            Shape shape,
            Shape boundShape,
            WorkingMoney within,
            int limit) {
        this.bounds = bounds;
        this.f = f;
        this.shape = shape;
        this.boundShape = boundShape;
        this.within = within;
        this.limit = limit;
        // Unbounded intervals first, then the lowest bound; null sorts first.
        this.open = new PriorityQueue<>(Comparator.comparing(
                Interval::lowerBound, Comparator.nullsFirst(Comparator.<WorkingMoney>naturalOrder())));
    }

    Solved<Long> solve(List<Long> anchors, long low, long high) {
        for (long x : anchors) {
            Unit unit = bound(x);
            unit.exact = f.apply(Cents.toMoney(x));
            evaluations++;
            if (x == anchors.getFirst() || better(x, unit.exact, anchor, anchorValue)) {
                anchor = x;
                anchorValue = unit.exact;
            }
        }
        bestX = anchor;
        bestValue = anchorValue;
        int intervals = (int) Math.min(shape.gridSteps(), Math.max(1, high - low));
        for (int i = 0; i <= intervals && !failed; i++) {
            long x = low
                    + BigDecimal.valueOf(high - low)
                            .multiply(BigDecimal.valueOf(i))
                            .divide(BigDecimal.valueOf(intervals), 0, RoundingMode.HALF_UP)
                            .longValueExact();
            visit(x);
        }
        Long previous = null;
        for (long x : units.keySet()) {
            if (x >= low && x <= high && previous != null) {
                push(previous, x);
            }
            if (x >= low && x <= high) {
                previous = x;
            }
        }
        while (!open.isEmpty() && !failed && evaluations < limit) {
            var popped = open.poll();
            var current = interval(popped.a(), popped.b());
            if (closes(current)) {
                continue;
            }
            if (tighten(current)) {
                continue;
            }
            if (worked(current)) {
                continue;
            }
            if (evaluations >= limit) {
                // Run out in worked: the interval stays open, for the miss to count it.
                open.add(current);
                break;
            }
            long a = current.a();
            long b = current.b();
            if (b - a <= WALK_WIDTH) {
                for (long x = a + 1; x < b && !failed; x++) {
                    visit(x);
                }
                if (unread(a, b)) {
                    open.add(current);
                }
                continue;
            }
            long mid = a + ((b - a) >>> 1);
            visit(mid);
            push(a, mid);
            push(mid, b);
        }
        long chosen = beaten ? bestX : anchor;
        WorkingMoney reported = beaten ? bestValue : anchorValue;
        // An end the grid left unread (run out before it) leaves the cents beyond the units read unbounded.
        if (failed || !bounds.holds() || !units.containsKey(low) || !units.containsKey(high)) {
            return Solved.of(
                    chosen, Convergence.stoppedShort(Measure.UNEXPLORED, limit, ceiling(rangeDrop(low, high))));
        }
        WorkingMoney missed = WorkingMoney.ZERO;
        for (var iv : open) {
            var current = interval(iv.a(), iv.b());
            if (closes(current)) {
                continue;
            }
            WorkingMoney lowerBound = current.lowerBound();
            WorkingMoney gap = lowerBound == null
                    ? rangeDrop(low, high)
                    : reported.minus(lowerBound).atLeastZero();
            missed = missed.max(gap);
        }
        for (var entry : units.entrySet()) {
            if (entry.getValue().exact == null && !excluded(entry.getKey(), lower(entry.getKey()))) {
                WorkingMoney lower = lower(entry.getKey());
                missed = missed.max(
                        lower == null
                                ? rangeDrop(low, high)
                                : reported.minus(lower).atLeastZero());
            }
        }
        if (failed) {
            return Solved.of(
                    chosen, Convergence.stoppedShort(Measure.UNEXPLORED, limit, ceiling(rangeDrop(low, high))));
        }
        if (open.isEmpty() && !missed.isPositive()) {
            return Solved.of(chosen, Convergence.settledIn(Measure.UNEXPLORED, evaluations, limit));
        }
        return Solved.of(chosen, Convergence.stoppedShort(Measure.UNEXPLORED, limit, ceiling(missed)));
    }

    /** Whether a cent strictly between {@code a} and {@code b} wasn't read: the budget ran out walking them. */
    private boolean unread(long a, long b) {
        var read = units.subMap(a, false, b, false);
        return read.size() < b - a - 1;
    }

    /** Reads {@code x}'s bound, and {@code f} there unless the bound and its floor show it can't be the answer. */
    private void visit(long x) {
        Unit unit = units.get(x);
        if (unit == null) {
            if (evaluations >= limit) {
                return;
            }
            unit = bound(x);
        }
        if (unit.exact != null || failed) {
            return;
        }
        if (excluded(x, lower(x))) {
            return;
        }
        WorkingMoney floor = bounds.floorOnward(Cents.toMoney(x));
        WorkingMoney wanted = target().minus(base(unit));
        if (floor == null || floor.isLessThan(wanted)) {
            ask(x, wanted);
            if (excluded(x, lower(x))) {
                return;
            }
        }
        work(x, unit);
    }

    /**
     * Works {@code f} at the ends of {@code iv} where only their bounds were read and those leave an end within the
     * bounds' twice noise of the target, so no interval beside it closes on the bounds however narrow (the floor
     * proved no higher): {@code f}'s own values bound one with no floor's gap. Whether it then closes.
     */
    private boolean worked(Interval iv) {
        WorkingMoney la = lower(iv.a());
        WorkingMoney lb = lower(iv.b());
        if (la != null && lb != null && !la.min(lb).minus(target()).isLessThan(twoNoise(boundShape))) {
            return false;
        }
        boolean any = false;
        for (long x : List.of(iv.a(), iv.b())) {
            Unit unit = units.get(x);
            if (unit != null && unit.exact == null && evaluations < limit) {
                work(x, unit);
                any = true;
            }
        }
        return any && closes(interval(iv.a(), iv.b()));
    }

    /** {@code f} at {@code x}, the best and whether the anchor is beaten updated. */
    private void work(long x, Unit unit) {
        if (evaluations >= limit) {
            return;
        }
        WorkingMoney value = f.apply(Cents.toMoney(x));
        unit.exact = value;
        evaluations++;
        if (!beaten && value.isLessThan(target())) {
            beaten = true;
            bestX = x;
            bestValue = value;
        } else if (beaten && better(x, value, bestX, bestValue)) {
            bestX = x;
            bestValue = value;
        }
    }

    private Unit bound(long x) {
        var at = bounds.at(Cents.toMoney(x));
        var unit = new Unit(at.value(), Cents.of(at.tooth()), at.onward());
        units.put(x, unit);
        evaluations++;
        var below = units.lowerEntry(x);
        var above = units.higherEntry(x);
        if (below != null) {
            turn(Long.signum(unit.tooth - below.getValue().tooth));
        }
        if (above != null) {
            turn(Long.signum(above.getValue().tooth - unit.tooth));
        }
        return unit;
    }

    private void turn(int direction) {
        if (direction == 0) {
            return;
        }
        if (toothDirection == 0) {
            toothDirection = direction;
        } else if (direction != toothDirection) {
            // The tooth turned: the steps counted between units are no longer bounded by their teeth.
            failed = true;
        }
    }

    /** What {@code f} is known never below at {@code x}: its value, else its bound with the floor from it. */
    private @Nullable WorkingMoney lower(long x) {
        Unit unit = units.get(x);
        if (unit == null) {
            return null;
        }
        if (unit.exact != null) {
            return unit.exact;
        }
        WorkingMoney floor = bounds.floorOnward(Cents.toMoney(x));
        WorkingMoney known = floor == null ? null : base(unit).plus(floor);
        WorkingMoney shapeFloor = shape.floor();
        if (shapeFloor == null) {
            return known;
        }
        return known == null ? shapeFloor : known.max(shapeFloor);
    }

    /** What a unit's floor onward is added to for {@code f}'s least there: its bound, or its bound onward if higher. */
    private static WorkingMoney base(Unit unit) {
        return unit.onward == null ? unit.bound : unit.bound.max(unit.onward);
    }

    private WorkingMoney target() {
        return beaten ? bestValue : anchorValue.minus(within);
    }

    /** Whether a unit at {@code x} never below {@code value} can't be the answer. */
    private boolean excluded(long x, @Nullable WorkingMoney value) {
        if (value == null) {
            return false;
        }
        if (!beaten) {
            return !value.isLessThan(target());
        }
        int cmp = value.compareTo(bestValue);
        return cmp > 0 || (cmp == 0 && !preferred(x, bestX));
    }

    private boolean better(long x, WorkingMoney value, long thanX, WorkingMoney than) {
        int cmp = value.compareTo(than);
        return cmp < 0 || (cmp == 0 && preferred(x, thanX));
    }

    private boolean preferred(long x, long over) {
        return shape.tieOrder() == TieOrder.SMALLEST_X ? x < over : x > over;
    }

    private void push(long a, long b) {
        if (b - a <= 1) {
            return;
        }
        var iv = interval(a, b);
        if (!closes(iv)) {
            open.add(iv);
        }
    }

    /**
     * {@code [a, b]} with the least {@code f} can be strictly between its ends: from the bounds at its ends and the
     * floor from {@code a}, which holds at every unit above it, and from what {@code f} is known never below at its
     * ends, each through the shape's slope, steps and noise; the shape's floor under both. Null where nothing bounds
     * it. Two ends seen further apart than the shape allows fail the search.
     */
    private Interval interval(long a, long b) {
        Unit ua = units.get(a);
        Unit ub = units.get(b);
        if (ua == null || ub == null) {
            throw new IllegalStateException("an interval's ends are read first");
        }
        WorkingMoney change = maxChange(a, b, shape);
        WorkingMoney boundChange = maxChange(a, b, boundShape);
        if (ua.bound.minus(ub.bound).abs().isGreaterThan(boundChange.plus(twoNoise(boundShape)))
                || (ua.exact != null
                        && ub.exact != null
                        && ua.exact.minus(ub.exact).abs().isGreaterThan(change.plus(twoNoise(shape))))) {
            failed = true;
        }
        WorkingMoney lowerBound = shape.floor();
        WorkingMoney floor = bounds.floorOnward(Cents.toMoney(a));
        if (floor != null) {
            lowerBound = max(
                    lowerBound,
                    between(ua.bound, ub.bound, boundChange, boundShape).plus(floor));
            if (ua.onward != null) {
                lowerBound = max(lowerBound, ua.onward.plus(floor));
            }
        }
        WorkingMoney la = lower(a);
        WorkingMoney lb = lower(b);
        if (la != null && lb != null) {
            lowerBound = max(lowerBound, between(la, lb, change, shape));
        }
        return Interval.builder().a(a).b(b).lowerBound(lowerBound).build();
    }

    private static WorkingMoney between(WorkingMoney fa, WorkingMoney fb, WorkingMoney change, Shape shape) {
        return fa.plus(fb).minus(change).dividedBy(2).minus(twoNoise(shape));
    }

    private static WorkingMoney twoNoise(Shape shape) {
        return shape.noise().times(2);
    }

    private static @Nullable WorkingMoney max(@Nullable WorkingMoney a, WorkingMoney b) {
        return a == null ? b : a.max(b);
    }

    /** Whether nothing strictly inside {@code iv} can be the answer. */
    private boolean closes(Interval iv) {
        WorkingMoney lowerBound = iv.lowerBound();
        if (lowerBound == null || iv.b() - iv.a() <= 1) {
            return iv.b() - iv.a() <= 1;
        }
        if (!beaten) {
            return !lowerBound.isLessThan(target());
        }
        int cmp = lowerBound.compareTo(bestValue);
        if (cmp != 0) {
            return cmp > 0;
        }
        return shape.tieOrder() == TieOrder.SMALLEST_X ? iv.a() + 1 >= bestX : iv.b() - 1 <= bestX;
    }

    /**
     * Asks a higher floor from {@code iv}'s left end where its bounds' part misses closing it: whether it then
     * closes.
     */
    private boolean tighten(Interval iv) {
        Unit ua = units.get(iv.a());
        Unit ub = units.get(iv.b());
        if (ua == null || ub == null) {
            return false;
        }
        WorkingMoney base = between(ua.bound, ub.bound, maxChange(iv.a(), iv.b(), boundShape), boundShape);
        WorkingMoney wanted = target().minus(ua.onward == null ? base : base.max(ua.onward));
        WorkingMoney floor = bounds.floorOnward(Cents.toMoney(iv.a()));
        if (floor != null && !floor.isLessThan(wanted)) {
            return false;
        }
        ask(iv.a(), wanted);
        return closes(interval(iv.a(), iv.b()));
    }

    private void ask(long x, WorkingMoney wanted) {
        WorkingMoney before = asked.get(x);
        if (before != null && !before.isLessThan(wanted)) {
            return;
        }
        asked.put(x, wanted);
        bounds.tighter(Cents.toMoney(x), wanted);
    }

    /** How far a function of {@code shape} can move from {@code a} to {@code b}: its slope and its tooth's steps. */
    private WorkingMoney maxChange(long a, long b, Shape shape) {
        Unit ua = units.get(a);
        Unit ub = units.get(b);
        long steps = ua == null || ub == null ? b - a : Math.abs(ub.tooth - ua.tooth);
        return WorkingMoney.of(shape.steepest().movePointLeft(2).multiply(BigDecimal.valueOf(b - a)))
                .plus(shape.stepJump().times(steps));
    }

    /** How far {@code f} can be below anything across {@code [low, high]} on its shape alone. */
    private WorkingMoney rangeDrop(long low, long high) {
        return WorkingMoney.of(shape.steepest().movePointLeft(2).multiply(BigDecimal.valueOf(high - low)))
                .plus(shape.stepJump().times(high - low))
                .plus(twoNoise(shape));
    }

    private static Money ceiling(WorkingMoney amount) {
        return Money.of(amount.amount().setScale(2, RoundingMode.CEILING));
    }
}
