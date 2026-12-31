package com.jagsits.financial.common.solver;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.solver.Convergence.Measure;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.NavigableSet;
import java.util.PriorityQueue;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.LongFunction;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Global minimum or maximum of a function over whole units using Piyavskii–Shubert lower bounds with rounding noise
 * ({@code L·|x − y| + 2ε}) and kink-crossing splits near candidates. Intervals whose observed slope exceeds the
 * declared bound are force-split with priority rather than pruned or thrown on. Evaluations are cached by unit.
 *
 * <p>A function with teeth ({@link #highestToothed}) also reports, at each unit, its tooth: a whole figure that moves
 * one way across the range and steps where {@code f} jumps. Between two units {@code f} then moves by at most {@code
 * steepest} a unit plus {@code stepJump} for each step of the tooth between them (the steps counted from the teeth at
 * the two ends, the tooth moving one way), plus twice the noise: inside a tooth the bound is the slope's alone, so a
 * jump is never folded into the noise. That the tooth moves one way is the caller's to prove: the search sees it only
 * at the units it evaluates, so a turn inside an interval never evaluated goes unseen. A turn it sees voids the count
 * from then on (every unit a step) and, since what was pruned before it was pruned on the premise, leaves the search
 * unsettled unless it evaluated every unit, its {@code missed} the whole range's bound.
 *
 * <p>A function with levels ({@link #lowestLevelled}) also reports, at each unit, its level: whole figures that {@code
 * f} is a function of alone, compared in order (the first, then the next where it ties), the list moving one way across
 * the range: each later figure moves the same way as the list wherever the ones before it hold still. Two units at one
 * level then have every unit between them at it too, so {@code f} is the ends' value across them exactly, noise and all: such an interval holds nothing
 * lower and no earlier unit at its value, and is done. That is how a least that is a plateau (a tax no longer moved by
 * a claim past a cap) is proved: Lipschitz bounds alone never close an interval whose ends are at the best, the slope's
 * room and the noise always leaving it possibly lower. Its tooth may step where {@code f} jumps by any amount ({@link
 * Shape#anyJump}), and a {@link Shape#floor} is a value {@code f} never goes below: no bound is lower, and once the
 * best is at it, only an earlier unit (or a later one, by the tie order) at it is left to find. A unit may also report a
 * floor onward ({@link Levelled#floorOnward}): a value {@code f} never goes below there and at every unit above it, so
 * an interval from it is bounded by it, as by the shape's floor: a caller's bound that tightens along the range (the
 * most a function can be past a point, known only once the point is evaluated) prunes what lies past it. A value seen
 * below a floor reported at or below its unit leaves the search unsettled, as a turn of the tooth does. The level's one-way
 * move is the caller's to prove, as the tooth's; a turn or two units at one level with different values seen leaves
 * the search unsettled as a turn of the tooth does.
 */
public final class Optimum {

    /** Default number of initial coarse grid intervals. */
    public static final int DEFAULT_GRID_STEPS = 16;

    /** Intervals at or below this width are walked unit by unit so rounding noise never hides a 1-unit dip. */
    private static final long WALK_WIDTH = 4;

    private static final BigDecimal NOISE_SPAN_FACTOR = BigDecimal.valueOf(100);

    private Optimum() {}

    /** Which argument wins when two units have equal objective values. */
    public enum TieOrder {
        SMALLEST_X,
        LARGEST_X
    }

    /**
     * {@code f}'s value at a unit and its tooth there ({@link #highestToothed}).
     *
     * @param value {@code f} at the unit
     * @param tooth the figure, in whole cents, whose steps are {@code f}'s jumps, moving one way across the range
     */
    @Builder(toBuilder = true)
    public record Toothed(WorkingMoney value, Money tooth) {

        public Toothed {
            requireNonNull(value);
            requireNonNull(tooth);
        }
    }

    /**
     * {@code f}'s value at a unit, its level and its tooth there ({@link #lowestLevelled}).
     *
     * @param value {@code f} at the unit
     * @param level the figures, in whole cents, that {@code f} is a function of alone, compared in order (the first,
     *              then the next where it ties) and moving one way across the range: each later figure moves the same
     *              way as the list wherever the ones before it hold still, and may move either way elsewhere
     * @param tooth the figure, in whole cents, whose steps are {@code f}'s jumps, moving one way across the range
     *              (nil throughout without jumps)
     * @param floorOnward a value {@code f} never goes below at this unit or any above it in the range, if known: an
     *              interval from this unit is bounded by it as by the shape's floor
     */
    @Builder(toBuilder = true)
    public record Levelled(
            WorkingMoney value,
            List<Money> level,
            Money tooth,
            @Nullable WorkingMoney floorOnward) {

        public Levelled {
            requireNonNull(value);
            level = List.copyOf(level);
            if (level.isEmpty()) {
                throw new IllegalArgumentException("a level has at least one figure");
            }
            requireNonNull(tooth);
        }
    }

    /**
     * Caller-declared bounds on {@code f}'s behaviour.
     *
     * @param noise     how far line rounding can move {@code f} (non-negative)
     * @param steepest  maximum {@code |df/dx|} in dollars per unit of {@code x} (per dollar on the {@link Money}
     *                  overloads, per unit on the {@code long} overloads); positive. With teeth, the slope inside a
     *                  tooth
     * @param stepJump  with teeth, how far {@code f} can jump for each cent its tooth steps (non-negative; nil without)
     * @param anyJump   with teeth, whether {@code f} can jump by any amount where its tooth steps ({@code stepJump} then
     *                  unread): an interval it steps in is bounded by the floor alone, or split, never pruned, without
     * @param floor     a value {@code f} never goes below, if any
     * @param gridSteps initial coarse grid intervals across the range; positive
     * @param margin    how far below the best an interval's bound may reach and still be closed: nil proves every unit
     *                  no lower than the best; a caller whose promise is a margin above the least gives it, so a flat
     *                  least, which a slope bound can't close at nil, closes once each interval's bound is within it
     */
    @Builder(toBuilder = true)
    public record Shape(
            WorkingMoney noise,
            BigDecimal steepest,
            WorkingMoney stepJump,
            boolean anyJump,
            @Nullable WorkingMoney floor,
            TieOrder tieOrder,
            int gridSteps,
            WorkingMoney margin) {

        public Shape {
            requireNonNull(noise);
            requireNonNull(margin);
            if (margin.isNegative()) {
                throw new IllegalArgumentException("margin must be non-negative: " + margin);
            }
            requireNonNull(steepest);
            requireNonNull(stepJump);
            requireNonNull(tieOrder);
            if (stepJump.isNegative()) {
                throw new IllegalArgumentException("stepJump must be non-negative: " + stepJump);
            }
            if (noise.isNegative()) {
                throw new IllegalArgumentException("noise must be non-negative: " + noise);
            }
            if (steepest.signum() <= 0) {
                throw new IllegalArgumentException("steepest must be positive: " + steepest);
            }
            if (gridSteps <= 0) {
                throw new IllegalArgumentException("gridSteps must be positive: " + gridSteps);
            }
        }

        public static ShapeBuilder builder() {
            return new ShapeBuilder()
                    .noise(WorkingMoney.ZERO)
                    .stepJump(WorkingMoney.ZERO)
                    .tieOrder(TieOrder.SMALLEST_X)
                    .gridSteps(DEFAULT_GRID_STEPS)
                    .margin(WorkingMoney.ZERO);
        }
    }

    /**
     * The unit in {@code [low, high]} where {@code f} is least, ties broken by {@code shape.tieOrder()}. Run out of
     * {@code limit} evaluations, {@code missed} is how much lower unexplored intervals could still be under the bound.
     */
    public static Solved<Long> lowest(LongFunction<WorkingMoney> f, long low, long high, Shape shape, int limit) {
        requireNonNull(f);
        requireNonNull(shape);
        if (high < low) {
            throw new IllegalArgumentException("high (" + high + ") is less than low (" + low + ")");
        }
        if (limit <= 0) {
            return Solved.of(low, Convergence.stoppedShort(Measure.UNEXPLORED, limit, Money.DOLLAR));
        }
        return new Search(x -> At.builder().value(f.apply(x)).build(), shape, limit).solve(low, high);
    }

    /**
     * The whole cent in {@code [low, high]} where {@code f}'s value is greatest, {@code f} with teeth: {@code
     * shape.steepest()} per dollar within a tooth, {@code shape.stepJump()} at each step of the tooth.
     */
    public static Solved<Money> highestToothed(
            Function<Money, Toothed> f, Money low, Money high, Shape shape, int limit) {
        requireNonNull(f);
        requireNonNull(shape);
        if (Cents.of(high) < Cents.of(low)) {
            throw new IllegalArgumentException("high (" + high + ") is less than low (" + low + ")");
        }
        Shape perCent =
                shape.toBuilder().steepest(shape.steepest().movePointLeft(2)).build();
        if (limit <= 0) {
            return Solved.of(low, Convergence.stoppedShort(Measure.UNEXPLORED, limit, Money.DOLLAR));
        }
        return Cents.toMoney(new Search(
                        x -> {
                            var at = f.apply(Cents.toMoney(x));
                            return At.builder()
                                    .value(at.value().negate())
                                    .tooth(Cents.of(at.tooth()))
                                    .build();
                        },
                        perCent,
                        limit)
                .solve(Cents.of(low), Cents.of(high)));
    }

    /**
     * The whole cent in {@code [low, high]} where {@code f}'s value is least, ties broken by {@code shape.tieOrder()},
     * {@code f} with levels and teeth: {@code shape.steepest()} per dollar between two units within a tooth, a jump at
     * each step of the tooth, nothing between two units at one level, nothing below a unit's floor onward from it. Run
     * out of {@code limit} evaluations, {@code missed} is how much lower unexplored intervals could still be under the
     * bound.
     */
    public static Solved<Money> lowestLevelled(
            Function<Money, Levelled> f, Money low, Money high, Shape shape, int limit) {
        requireNonNull(f);
        requireNonNull(shape);
        if (Cents.of(high) < Cents.of(low)) {
            throw new IllegalArgumentException("high (" + high + ") is less than low (" + low + ")");
        }
        if (limit <= 0) {
            return Solved.of(low, Convergence.stoppedShort(Measure.UNEXPLORED, limit, Money.DOLLAR));
        }
        Shape perCent =
                shape.toBuilder().steepest(shape.steepest().movePointLeft(2)).build();
        return Cents.toMoney(new Search(
                        x -> {
                            var at = f.apply(Cents.toMoney(x));
                            return At.builder()
                                    .value(at.value())
                                    .tooth(Cents.of(at.tooth()))
                                    .level(at.level().stream().map(Cents::of).toList())
                                    .floorOnward(at.floorOnward())
                                    .build();
                        },
                        perCent,
                        limit,
                        List.of(),
                        null)
                .solve(Cents.of(low), Cents.of(high)));
    }

    /**
     * Same as {@link #lowestLevelled}, electing the best of {@code anchoring.anchors()} (ties by {@code
     * shape.tieOrder()}) unless a whole cent in {@code [low, high]} is strictly below that anchor's value less {@code
     * anchoring.within()}, in which case the cent where {@code f} is least to the cent is returned. Intervals proved at
     * or above the anchor threshold are pruned without walking cent-by-cent around the anchor, and if any point beats
     * the threshold every previously pruned interval remains strictly above it so the search transitions seamlessly to
     * exact optimization.
     */
    public static Solved<Money> lowestLevelledAnchored(
            Function<Money, Levelled> f, Anchoring anchoring, Money low, Money high, Shape shape, int limit) {
        requireNonNull(f);
        requireNonNull(anchoring);
        requireNonNull(shape);
        var anchors = anchoring.anchors();
        var within = anchoring.within();
        long lo = Cents.of(low);
        long hi = Cents.of(high);
        if (hi < lo) {
            throw new IllegalArgumentException("high (" + high + ") is less than low (" + low + ")");
        }
        if (anchors.isEmpty() || anchors.stream().anyMatch(a -> Cents.of(a) < lo || Cents.of(a) > hi)) {
            throw new IllegalArgumentException("anchors " + anchors + " not within " + low + " to " + high);
        }
        if (limit <= 0) {
            return Solved.of(low, Convergence.stoppedShort(Measure.UNEXPLORED, limit, Money.DOLLAR));
        }
        Shape perCent =
                shape.toBuilder().steepest(shape.steepest().movePointLeft(2)).build();
        return Cents.toMoney(new Search(
                        x -> {
                            var at = f.apply(Cents.toMoney(x));
                            return At.builder()
                                    .value(at.value())
                                    .tooth(Cents.of(at.tooth()))
                                    .level(at.level().stream().map(Cents::of).toList())
                                    .floorOnward(at.floorOnward())
                                    .build();
                        },
                        perCent,
                        limit,
                        anchors.stream().map(Cents::of).toList(),
                        within)
                .solve(lo, hi));
    }

    /**
     * A cheap bound's reading at a unit ({@link #lowestBounded}).
     *
     * @param value what {@code f} is never below there once the floor onward from a unit at or below it is added
     * @param tooth as {@link Toothed#tooth}, the same as {@code f}'s
     * @param onward where known, what {@code f} is never below at this unit and every unit above it once the floor
     *     onward from this unit is added: an interval from it is bounded by it, no slope or noise taken off
     */
    @Builder(toBuilder = true)
    public record Bounded(
            WorkingMoney value, Money tooth, @Nullable WorkingMoney onward) {

        public Bounded {
            requireNonNull(value);
            requireNonNull(tooth);
        }
    }

    /**
     * A cheap bound {@code b} under an expensive {@code f} ({@link #lowestBounded}): {@code b} has a shape of its own
     * (its slope, steps and noise; its floor and tie order {@code f}'s), and from each unit {@code x} on, {@code f(y) ≥ b(y) + floorOnward(x)} for every
     * {@code y ≥ x} in the range.
     */
    public interface Bounds {

        Bounded at(Money x);

        /** The floor onward from {@code x} as now proved, if any; never falling as more is proved. */
        @Nullable
        WorkingMoney floorOnward(Money x);

        /** Tries to prove a floor onward from {@code x} of at least {@code wanted}, given after by {@link #floorOnward}. */
        void tighter(Money x, WorkingMoney wanted);

        /** Whether every floor given so far still holds: false once its premise is seen to fail. */
        boolean holds();
    }

    /**
     * Anchors to prefer over other units unless a unit is proved lower by more than {@code within}
     * ({@link #lowestBounded}).
     */
    @Builder(toBuilder = true)
    public record Anchoring(List<Money> anchors, WorkingMoney within) {

        public Anchoring {
            anchors = List.copyOf(anchors);
            requireNonNull(within);
            if (within.isNegative()) {
                throw new IllegalArgumentException("within must be non-negative: " + within);
            }
        }

        public static AnchoringBuilder builder() {
            return new AnchoringBuilder().within(WorkingMoney.ZERO);
        }
    }

    /** Inclusive search range {@code [low, high]} over whole cents ({@link #lowestBounded}). */
    @Builder(toBuilder = true)
    public record Range(Money low, Money high) {

        public Range {
            requireNonNull(low);
            requireNonNull(high);
            if (Cents.of(high) < Cents.of(low)) {
                throw new IllegalArgumentException("high (" + high + ") is less than low (" + low + ")");
            }
        }
    }

    /** The shapes for {@link #lowestBounded}: {@code f}'s own ({@code value}) and the cheap bound's ({@code bound}). */
    @Builder(toBuilder = true)
    public record BoundedShapes(Shape value, Shape bound) {

        public BoundedShapes {
            requireNonNull(value);
            requireNonNull(bound);
        }
    }

    /**
     * The whole cent in {@code [range.low(), range.high()]} to elect: the best of {@code anchoring.anchors()} by {@code
     * f} (ties by {@code shapes.value().tieOrder()}) unless a cent is proved below its value less {@code
     * anchoring.within()}; then the cent where {@code f} is least. Each cent's bound is read first ({@link Bounds}),
     * {@code f} only where the bound and its floor leave it possibly below the target; between read cents, Lipschitz
     * bounds on {@code f}'s values ({@code shapes.value()}) and on the bounds' with the left end's floor ({@code
     * shapes.bound()}), each through its slope per dollar, its tooth's steps and noise, and a floor asked higher
     * ({@link Bounds#tighter}) where it could close an interval. A tooth seen to turn, two cents further apart than the
     * shape allows, or a floor whose premise fails ({@link Bounds#holds}) leaves the search unsettled, its miss the
     * whole range's bound, as run out of {@code limit} evaluations (bounds and values alike) leaves it with how much
     * lower the open intervals could still be.
     */
    public static Solved<Money> lowestBounded(
            Bounds bounds,
            Function<Money, WorkingMoney> f,
            Anchoring anchoring,
            Range range,
            BoundedShapes shapes,
            int limit) {
        requireNonNull(bounds);
        requireNonNull(f);
        requireNonNull(anchoring);
        requireNonNull(range);
        requireNonNull(shapes);
        var anchors = anchoring.anchors();
        var within = anchoring.within();
        Money low = range.low();
        Money high = range.high();
        if (anchors.isEmpty()
                || anchors.stream().anyMatch(a -> Cents.of(a) < Cents.of(low) || Cents.of(a) > Cents.of(high))) {
            throw new IllegalArgumentException("anchors " + anchors + " not within " + low + " to " + high);
        }
        return Cents.toMoney(new BoundedSearch(bounds, f, shapes.value(), shapes.bound(), within, limit)
                .solve(anchors.stream().map(Cents::of).toList(), Cents.of(low), Cents.of(high)));
    }

    /** The unit in {@code [low, high]} where {@code f} is greatest, keeping {@code shape.tieOrder()} intact. */
    public static Solved<Long> highest(LongFunction<WorkingMoney> f, long low, long high, Shape shape, int limit) {
        requireNonNull(f);
        return lowest(x -> f.apply(x).negate(), low, high, shape, limit);
    }

    /** Over whole cents; {@code shape.steepest()} is per dollar and scaled to per cent for the cent search. */
    public static Solved<Money> lowest(Function<Money, WorkingMoney> f, Money low, Money high, Shape shape, int limit) {
        requireNonNull(f);
        requireNonNull(shape);
        Shape perCent =
                shape.toBuilder().steepest(shape.steepest().movePointLeft(2)).build();
        return Cents.toMoney(lowest(x -> f.apply(Cents.toMoney(x)), Cents.of(low), Cents.of(high), perCent, limit));
    }

    /** Over whole cents; {@code shape.steepest()} is per dollar and scaled to per cent for the cent search. */
    public static Solved<Money> highest(
            Function<Money, WorkingMoney> f, Money low, Money high, Shape shape, int limit) {
        requireNonNull(f);
        requireNonNull(shape);
        Shape perCent =
                shape.toBuilder().steepest(shape.steepest().movePointLeft(2)).build();
        return Cents.toMoney(highest(x -> f.apply(Cents.toMoney(x)), Cents.of(low), Cents.of(high), perCent, limit));
    }

    /**
     * What the search reads at a unit: {@code f}, its tooth, its level when it has levels, and the value {@code f}
     * never goes below from it up, if known.
     */
    @Builder(toBuilder = true)
    private record At(
            WorkingMoney value,
            long tooth,
            @Nullable List<Long> level,
            @Nullable WorkingMoney floorOnward) {

        private At {
            requireNonNull(value);
            level = level == null ? null : List.copyOf(level);
        }
    }

    @Builder(toBuilder = true)
    private record Interval(long a, long b, WorkingMoney fa, WorkingMoney fb, WorkingMoney lowerBound, boolean jumped) {

        private Interval {
            requireNonNull(fa);
            requireNonNull(fb);
            requireNonNull(lowerBound);
        }
    }

    private static final class Search {

        private final LongFunction<At> f;
        private final Shape shape;
        private final WorkingMoney twoNoise;
        private final long desiredSpan;
        private final int limit;
        private final Map<Long, WorkingMoney> evaluationsCache = new HashMap<>();
        private final TreeMap<Long, Long> teeth = new TreeMap<>();
        private final TreeMap<Long, List<Long>> levels = new TreeMap<>();
        private final Map<Long, WorkingMoney> floorsOnward = new HashMap<>();

        /** Prefix-max envelope of reported floors onward: strictly increasing keys and values, O(log N) query. */
        private final TreeMap<Long, WorkingMoney> maxFloorUpTo = new TreeMap<>();

        /** Suffix-min envelope of evaluated values, kept from the first floor onward reported, O(log N) query. */
        private @Nullable TreeMap<Long, WorkingMoney> minValueFrom;

        private int toothDirection;
        private int levelDirection;
        private boolean toothTurned;
        private final PriorityQueue<Interval> open;
        private final List<Long> anchors;
        private final @Nullable WorkingMoney anchorWithin;
        private long bestAnchorX;
        private @Nullable WorkingMoney bestAnchorVal;
        private @Nullable WorkingMoney anchorTarget;
        private int evaluations;
        private long bestX;
        private WorkingMoney bestVal = WorkingMoney.ZERO;

        private Search(LongFunction<At> f, Shape shape, int limit) {
            this(f, shape, limit, List.of(), null);
        }

        private Search(
                LongFunction<At> f, Shape shape, int limit, List<Long> anchors, @Nullable WorkingMoney anchorWithin) {
            this.f = f;
            this.shape = shape;
            this.twoNoise = shape.noise().times(2);
            this.desiredSpan = computeDesiredSpan(shape);
            this.limit = limit;
            this.anchors = anchors;
            this.anchorWithin = anchorWithin;
            Comparator<Interval> byPosition = shape.tieOrder() == TieOrder.SMALLEST_X
                    ? Comparator.comparingLong(Interval::a)
                    : Comparator.comparingLong(Interval::b).reversed();
            this.open = new PriorityQueue<>(Comparator.comparing(Interval::jumped)
                    .reversed()
                    .thenComparing(Interval::lowerBound)
                    .thenComparing(byPosition));
        }

        private void evaluateAnchors(NavigableSet<Long> evaluated) {
            if (anchors.isEmpty() || anchorWithin == null) {
                return;
            }
            for (long a : anchors) {
                WorkingMoney val = eval(a);
                if (val == null) {
                    continue;
                }
                evaluated.add(a);
                if (bestAnchorVal == null || isBetter(a, val, bestAnchorX, bestAnchorVal)) {
                    bestAnchorX = a;
                    bestAnchorVal = val;
                }
            }
            if (bestAnchorVal != null) {
                anchorTarget = bestAnchorVal.minus(anchorWithin);
            }
        }

        private boolean isBetter(long x, WorkingMoney val, long currentX, WorkingMoney currentVal) {
            int cmp = val.compareTo(currentVal);
            if (cmp < 0) {
                return true;
            }
            if (cmp > 0) {
                return false;
            }
            return shape.tieOrder() == TieOrder.SMALLEST_X ? x < currentX : x > currentX;
        }

        private boolean anchoring() {
            return anchorTarget != null && !bestVal.isLessThan(anchorTarget);
        }

        private long chosenX() {
            return anchoring() ? bestAnchorX : bestX;
        }

        private WorkingMoney chosenRefVal() {
            return anchoring() ? requireNonNull(anchorTarget) : bestVal;
        }

        private Solved<Long> solve(long low, long high) {
            if (low == high) {
                eval(low);
                return Solved.of(low, Convergence.settledIn(Measure.UNEXPLORED, evaluations, limit));
            }
            long totalGap = high - low;
            if (Long.compareUnsigned(totalGap, Math.min((long) limit - 1, shape.gridSteps())) <= 0) {
                evaluateAnchors(new TreeSet<>());
                for (long x = low; ; x++) {
                    eval(x);
                    if (x == high) {
                        break;
                    }
                }
                return Solved.of(chosenX(), Convergence.settledIn(Measure.UNEXPLORED, evaluations, limit));
            }

            seedGrid(low, high);
            if (evaluations >= limit && evaluations == 1) {
                Money missed = missedCeiling(rangeDrop(low, high));
                return Solved.of(chosenX(), Convergence.stoppedShort(Measure.UNEXPLORED, limit, missed));
            }

            while (!open.isEmpty() && evaluations < limit) {
                Interval current = open.poll();
                if (canPrune(current)) {
                    continue;
                }
                long width = current.b() - current.a();
                if (Long.compareUnsigned(width, WALK_WIDTH) <= 0) {
                    walkInterval(current);
                } else if (current.jumped()) {
                    splitAtMidpoint(current);
                } else if (nearBest(current)) {
                    splitWithKink(current);
                } else {
                    splitAtMidpoint(current);
                }
            }

            WorkingMoney minOpen = minRemainingLowerBound();
            WorkingMoney refVal = chosenRefVal();
            WorkingMoney gap =
                    minOpen == null ? WorkingMoney.ZERO : refVal.minus(minOpen).atLeastZero();
            if (toothTurned && !walkedEvery(low, high)) {
                // The tooth or the level turned (or a level held two values, or a floor onward was seen not to hold):
                // the steps counted, the levels closed and the floors before it was seen pruned on the caller's
                // premise, which no longer holds, so what they pruned could
                // hold anything the whole range's bound allows.
                return Solved.of(
                        chosenX(),
                        Convergence.stoppedShort(
                                Measure.UNEXPLORED, limit, missedCeiling(gap.max(rangeDrop(low, high)))));
            }
            if (minOpen == null) {
                return Solved.of(chosenX(), Convergence.settledIn(Measure.UNEXPLORED, evaluations, limit));
            }
            return Solved.of(chosenX(), Convergence.stoppedShort(Measure.UNEXPLORED, limit, missedCeiling(gap)));
        }

        /**
         * How far below the best anything in {@code [low, high]} could be on the whole range's bound: its slope's room,
         * its steps' jumps and the noise; with jumps of any size, down to the floor (unbounded without one).
         */
        private WorkingMoney rangeDrop(long low, long high) {
            if (shape.anyJump()) {
                WorkingMoney floor = shape.floor();
                return floor == null
                        ? MAX_MISSED.toWorking()
                        : bestVal.minus(floor).atLeastZero();
            }
            return maxChange(low, high).plus(twoNoise);
        }

        /** Whether every unit of {@code [low, high]} was evaluated, so nothing was pruned. */
        private boolean walkedEvery(long low, long high) {
            return Long.compareUnsigned(high - low, evaluationsCache.size() - 1L) <= 0;
        }

        private void seedGrid(long low, long high) {
            var evaluated = new TreeSet<Long>();
            evaluateAnchors(evaluated);
            if (eval(low) != null) {
                evaluated.add(low);
            }
            if (eval(high) != null) {
                evaluated.add(high);
            }
            int intervals = shape.gridSteps();
            long gap = high - low;
            if (Long.compareUnsigned(gap, intervals) < 0) {
                intervals = (int) gap;
            }
            BigDecimal span = BigDecimal.valueOf(high).subtract(BigDecimal.valueOf(low));
            BigDecimal stepsBd = BigDecimal.valueOf(intervals);
            for (int i = 1; i < intervals && evaluations < limit; i++) {
                long x = BigDecimal.valueOf(low)
                        .add(span.multiply(BigDecimal.valueOf(i)).divide(stepsBd, 0, RoundingMode.HALF_UP))
                        .longValueExact();
                if (eval(x) != null) {
                    evaluated.add(x);
                }
            }
            addSubIntervals(evaluated);
        }

        private void walkInterval(Interval iv) {
            long last = iv.a();
            for (long x = iv.a() + 1; x < iv.b(); x++) {
                if (eval(x) == null) {
                    pushIfOpen(last, iv.b());
                    return;
                }
                last = x;
            }
        }

        private void splitAtMidpoint(Interval iv) {
            long mid = iv.a() + ((iv.b() - iv.a()) >>> 1);
            if (eval(mid) == null) {
                open.add(iv);
                return;
            }
            pushIfOpen(iv.a(), mid);
            pushIfOpen(mid, iv.b());
        }

        private void splitWithKink(Interval iv) {
            long a = iv.a();
            long b = iv.b();
            long width = b - a;
            long h = Math.max(1L, Math.min(desiredSpan, width >>> 2));
            long leftProbe = a + h;
            long rightProbe = b - h;

            var points = new TreeSet<Long>();
            points.add(a);
            points.add(b);

            WorkingMoney fLeft = eval(leftProbe);
            if (fLeft == null) {
                open.add(iv);
                return;
            }
            points.add(leftProbe);

            WorkingMoney fRight = eval(rightProbe);
            if (fRight == null) {
                addSubIntervals(points);
                return;
            }
            points.add(rightProbe);

            long split = kinkIntersection(iv, h, fLeft, fRight);
            boolean usedKink = split > leftProbe && split < rightProbe;
            if (!usedKink) {
                split = a + (width >>> 1);
            }
            WorkingMoney fSplit = eval(split);
            if (fSplit == null) {
                addSubIntervals(points);
                return;
            }
            points.add(split);

            // Walk immediate neighbours of a promising kink so cent-level rounding noise cannot mask a 1-unit dip.
            if (usedKink && !fSplit.minus(bestVal).isGreaterThan(twoNoise)) {
                if (split - 1 > a && eval(split - 1) != null) {
                    points.add(split - 1);
                }
                if (split + 1 < b && eval(split + 1) != null) {
                    points.add(split + 1);
                }
            }
            addSubIntervals(points);
        }

        private long kinkIntersection(Interval iv, long h, WorkingMoney fLeft, WorkingMoney fRight) {
            long a = iv.a();
            WorkingMoney fa = iv.fa();
            long b = iv.b();
            WorkingMoney fb = iv.fb();
            BigDecimal hBd = BigDecimal.valueOf(h);
            BigDecimal slopeA = fLeft.minus(fa).amount().divide(hBd, Money.MC);
            BigDecimal slopeB = fb.minus(fRight).amount().divide(hBd, Money.MC);
            BigDecimal turning = slopeB.subtract(slopeA);
            if (turning.signum() <= 0) {
                return a;
            }
            BigDecimal widthBd = BigDecimal.valueOf(b).subtract(BigDecimal.valueOf(a));
            BigDecimal d = slopeB.multiply(widthBd, Money.MC)
                    .subtract(fb.minus(fa).amount(), Money.MC)
                    .divide(turning, Money.MC);
            BigDecimal candidate = BigDecimal.valueOf(a).add(d.setScale(0, RoundingMode.HALF_UP));
            if (candidate.compareTo(BigDecimal.valueOf(a + h)) <= 0
                    || candidate.compareTo(BigDecimal.valueOf(b - h)) >= 0) {
                return a;
            }
            return candidate.longValueExact();
        }

        private boolean nearBest(Interval iv) {
            return iv.a() == bestX
                    || iv.b() == bestX
                    || !iv.fa().minus(bestVal).isGreaterThan(twoNoise)
                    || !iv.fb().minus(bestVal).isGreaterThan(twoNoise);
        }

        private void addSubIntervals(NavigableSet<Long> points) {
            var sorted = new ArrayList<Long>(points);
            for (int i = 0; i < sorted.size() - 1; i++) {
                pushIfOpen(sorted.get(i), sorted.get(i + 1));
            }
        }

        private void pushIfOpen(long a, long b) {
            if (Long.compareUnsigned(b - a, 1L) <= 0) {
                return;
            }
            WorkingMoney fa = evaluationsCache.get(a);
            WorkingMoney fb = evaluationsCache.get(b);
            if (fa == null || fb == null) {
                return;
            }
            Interval iv = interval(a, b, fa, fb);
            if (!canPrune(iv)) {
                open.add(iv);
            }
        }

        private Interval interval(long a, long b, WorkingMoney fa, WorkingMoney fb) {
            if (atOneLevel(a, b)) {
                if (fa.compareTo(fb) == 0) {
                    // One level throughout: f is the ends' value at every unit between them, exactly.
                    return Interval.builder()
                            .a(a)
                            .b(b)
                            .fa(fa)
                            .fb(fb)
                            .lowerBound(fa)
                            .jumped(false)
                            .build();
                }
                toothTurned = true;
            }
            WorkingMoney rise = fb.minus(fa).abs();
            if (shape.anyJump() && steps(a, b).signum() > 0) {
                // A step of the tooth in between: f can jump there by any amount, so only the floor bounds it.
                WorkingMoney floor = floorFrom(a);
                return Interval.builder()
                        .a(a)
                        .b(b)
                        .fa(fa)
                        .fb(fb)
                        .lowerBound(
                                floor != null ? floor : fa.min(fb).minus(rise).minus(twoNoise))
                        .jumped(floor == null)
                        .build();
            }
            WorkingMoney maxDrop = maxChange(a, b);
            boolean jumped = rise.isGreaterThan(maxDrop.plus(twoNoise));
            WorkingMoney lowerBound = atFloor(
                    a,
                    jumped
                            ? fa.min(fb).minus(rise).minus(twoNoise)
                            : fa.plus(fb).minus(maxDrop).dividedBy(2).minus(twoNoise));
            return Interval.builder()
                    .a(a)
                    .b(b)
                    .fa(fa)
                    .fb(fb)
                    .lowerBound(lowerBound)
                    .jumped(jumped)
                    .build();
        }

        /** Whether {@code a} and {@code b} are at one level, so every unit between them is too. */
        private boolean atOneLevel(long a, long b) {
            List<Long> la = levels.get(a);
            List<Long> lb = levels.get(b);
            return la != null && la.equals(lb);
        }

        /** {@code bound} raised to the floor from {@code a}, if any: {@code f} is never below it there. */
        private WorkingMoney atFloor(long a, WorkingMoney bound) {
            WorkingMoney floor = floorFrom(a);
            return floor == null ? bound : bound.max(floor);
        }

        /**
         * The value {@code f} never goes below at {@code a} and every unit above it: the greater of the shape's floor
         * and the one {@code f} reported at {@code a}, if any.
         */
        private @Nullable WorkingMoney floorFrom(long a) {
            WorkingMoney floor = shape.floor();
            WorkingMoney onward = floorsOnward.get(a);
            if (onward == null) {
                return floor;
            }
            return floor == null ? onward : floor.max(onward);
        }

        private boolean canPrune(Interval iv) {
            // A jumped interval's bound is a guess (the jump's size unbounded), so only the floor prunes it.
            WorkingMoney bound = iv.jumped() ? floorFrom(iv.a()) : iv.lowerBound();
            if (bound == null) {
                return false;
            }
            if (anchoring()) {
                return !bound.isLessThan(requireNonNull(anchorTarget));
            }
            int cmp = bound.compareTo(bestVal.minus(shape.margin()));
            if (cmp > 0) {
                return true;
            }
            if (cmp == 0) {
                return shape.tieOrder() == TieOrder.SMALLEST_X ? iv.a() + 1 >= bestX : iv.b() - 1 <= bestX;
            }
            return false;
        }

        private static final Money MAX_MISSED = Money.of(BigDecimal.valueOf(Long.MAX_VALUE, 2));

        private static Money missedCeiling(WorkingMoney amount) {
            BigDecimal rounded = amount.amount().setScale(2, RoundingMode.CEILING);
            if (rounded.compareTo(MAX_MISSED.amount()) >= 0) {
                return MAX_MISSED;
            }
            return Money.of(rounded);
        }

        private @Nullable WorkingMoney minRemainingLowerBound() {
            WorkingMoney lowest = null;
            for (Interval iv : open) {
                if (canPrune(iv)) {
                    continue;
                }
                if (lowest == null || iv.lowerBound().isLessThan(lowest)) {
                    lowest = iv.lowerBound();
                }
            }
            return lowest;
        }

        private @Nullable WorkingMoney eval(long x) {
            WorkingMoney cached = evaluationsCache.get(x);
            if (cached != null) {
                return cached;
            }
            if (evaluations >= limit) {
                return null;
            }
            evaluations++;
            At at = f.apply(x);
            WorkingMoney value = at.value();
            evaluationsCache.put(x, value);
            tooth(x, at.tooth());
            List<Long> level = at.level();
            if (level != null) {
                level(x, level);
            }
            WorkingMoney onward = at.floorOnward();
            if (onward != null && minValueFrom == null) {
                minValueFrom = new TreeMap<>();
                for (var entry : evaluationsCache.entrySet()) {
                    recordMinValueFrom(minValueFrom, entry.getKey(), entry.getValue());
                }
            } else if (minValueFrom != null) {
                recordMinValueFrom(minValueFrom, x, value);
            }
            if (minValueFrom != null) {
                floorOnwardHolds(x, value, onward);
            }
            if (onward != null) {
                floorsOnward.put(x, onward);
                recordMaxFloorUpTo(x, onward);
            }
            if (evaluations == 1 || isBetter(x, value)) {
                bestX = x;
                bestVal = value;
            }
            return value;
        }

        /**
         * Checks the floors onward against {@code x}'s value: none reported at or below {@code x} above it, and {@code
         * x}'s own ({@code onward}) above no value evaluated above it. One that fails is a premise of the caller's that
         * doesn't hold, so what it pruned could hold anything: the search is left unsettled, as a turn of the tooth
         * leaves it.
         */
        private void floorOnwardHolds(long x, WorkingMoney value, @Nullable WorkingMoney onward) {
            if (toothTurned) {
                return;
            }
            var prevFloor = maxFloorUpTo.floorEntry(x);
            if (prevFloor != null && prevFloor.getValue().isGreaterThan(value)) {
                toothTurned = true;
                return;
            }
            if (onward == null || minValueFrom == null) {
                return;
            }
            var nextValue = minValueFrom.ceilingEntry(x);
            if (nextValue != null && onward.isGreaterThan(nextValue.getValue())) {
                toothTurned = true;
            }
        }

        private void recordMaxFloorUpTo(long x, WorkingMoney floor) {
            var prev = maxFloorUpTo.floorEntry(x);
            if (prev != null && !floor.isGreaterThan(prev.getValue())) {
                return;
            }
            maxFloorUpTo.put(x, floor);
            var tail = maxFloorUpTo.tailMap(x, false).entrySet().iterator();
            while (tail.hasNext() && !tail.next().getValue().isGreaterThan(floor)) {
                tail.remove();
            }
        }

        private static void recordMinValueFrom(NavigableMap<Long, WorkingMoney> envelope, long x, WorkingMoney value) {
            var next = envelope.ceilingEntry(x);
            if (next != null && !value.isLessThan(next.getValue())) {
                return;
            }
            envelope.put(x, value);
            var head = envelope.headMap(x, false).descendingMap().entrySet().iterator();
            while (head.hasNext() && !head.next().getValue().isLessThan(value)) {
                head.remove();
            }
        }

        private boolean isBetter(long x, WorkingMoney value) {
            int cmp = value.compareTo(bestVal);
            if (cmp != 0) {
                return cmp < 0;
            }
            return shape.tieOrder() == TieOrder.SMALLEST_X ? x < bestX : x > bestX;
        }

        /**
         * Records {@code x}'s tooth, checking it moves one way: against the evaluated units either side, the first
         * difference seen fixing the direction. A turn voids the step count ({@link #steps}).
         */
        private void tooth(long x, long at) {
            teeth.put(x, at);
            var below = teeth.lowerEntry(x);
            var above = teeth.higherEntry(x);
            if (below != null) {
                turn(Long.signum(at - below.getValue()));
            }
            if (above != null) {
                turn(Long.signum(above.getValue() - at));
            }
        }

        /** Records {@code x}'s level, checking it moves one way as {@link #tooth} does the tooth. */
        private void level(long x, List<Long> at) {
            levels.put(x, at);
            var below = levels.lowerEntry(x);
            var above = levels.higherEntry(x);
            if (below != null) {
                levelTurn(compare(at, below.getValue()));
            }
            if (above != null) {
                levelTurn(compare(above.getValue(), at));
            }
        }

        /** The sign of {@code a} less {@code b}, their figures compared in order. */
        private static int compare(List<Long> a, List<Long> b) {
            if (a.size() != b.size()) {
                throw new IllegalArgumentException("levels of " + a.size() + " and " + b.size() + " figures");
            }
            for (int i = 0; i < a.size(); i++) {
                int c = Long.compare(a.get(i), b.get(i));
                if (c != 0) {
                    return c;
                }
            }
            return 0;
        }

        private void levelTurn(int direction) {
            if (direction == 0) {
                return;
            }
            if (levelDirection == 0) {
                levelDirection = direction;
            } else if (direction != levelDirection) {
                toothTurned = true;
            }
        }

        private void turn(int direction) {
            if (direction == 0) {
                return;
            }
            if (toothDirection == 0) {
                toothDirection = direction;
            } else if (direction != toothDirection) {
                toothTurned = true;
            }
        }

        /**
         * The steps of the tooth between {@code a} and {@code b}: the difference of their teeth, the tooth moving one
         * way; every unit between them where it was seen to turn (or a tooth is missing).
         */
        private BigDecimal steps(long a, long b) {
            Long ta = teeth.get(a);
            Long tb = teeth.get(b);
            if (toothTurned || ta == null || tb == null) {
                return BigDecimal.valueOf(b).subtract(BigDecimal.valueOf(a)).abs();
            }
            return BigDecimal.valueOf(tb).subtract(BigDecimal.valueOf(ta)).abs();
        }

        private WorkingMoney maxChange(long a, long b) {
            BigDecimal width = BigDecimal.valueOf(b).subtract(BigDecimal.valueOf(a));
            WorkingMoney slope = WorkingMoney.of(shape.steepest().multiply(width));
            if (!shape.stepJump().isPositive()) {
                return slope;
            }
            return slope.plus(WorkingMoney.of(shape.stepJump().amount().multiply(steps(a, b))));
        }

        private static long computeDesiredSpan(Shape shape) {
            if (!shape.noise().isPositive()) {
                return 1L;
            }
            BigDecimal raw = shape.noise()
                    .amount()
                    .multiply(NOISE_SPAN_FACTOR)
                    .divide(shape.steepest(), 0, RoundingMode.CEILING);
            if (raw.compareTo(BigDecimal.valueOf(Long.MAX_VALUE)) >= 0) {
                return Long.MAX_VALUE;
            }
            return Math.max(1L, raw.longValueExact());
        }
    }
}
