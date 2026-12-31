package com.jagsits.financial.common.solver;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.solver.Convergence.Measure;
import com.jagsits.financial.common.solver.Optimum.Shape;
import com.jagsits.financial.common.solver.Optimum.TieOrder;
import com.jagsits.financial.common.specification.Tries;
import com.jagsits.financial.common.specification.property.Arbitraries;
import com.jagsits.financial.common.specification.property.Arbitrary;
import com.jagsits.financial.common.specification.property.ForAll;
import com.jagsits.financial.common.specification.property.Property;
import com.jagsits.financial.common.specification.property.Provide;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.function.LongFunction;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class OptimumTest implements WithAssertions {

    @Property(tries = Tries.NORMAL)
    void findsGlobalMinimumOnNoisyTwoValleyFunctions(
            @ForAll("lows") long low,
            @ForAll("widths") long width,
            @ForAll("fractions") int v1Pct,
            @ForAll("fractions") int v2Pct,
            @ForAll("depths") int d1Cents,
            @ForAll("depths") int d2Cents,
            @ForAll("slopeValues") int slopeCents,
            @ForAll TieOrder tieOrder) {
        long high = low + width;
        long v1 = low + (width * v1Pct) / 100;
        long v2 = low + (width * v2Pct) / 100;
        BigDecimal slope = BigDecimal.valueOf(slopeCents, 2);
        LongFunction<WorkingMoney> f = x -> {
            WorkingMoney branch1 = Money.CENT
                    .times(d1Cents)
                    .toWorking()
                    .plus(WorkingMoney.of(slope.multiply(BigDecimal.valueOf(Math.abs(x - v1)))));
            WorkingMoney branch2 = Money.CENT
                    .times(d2Cents)
                    .toWorking()
                    .plus(WorkingMoney.of(slope.multiply(BigDecimal.valueOf(Math.abs(x - v2)))));
            // Round to cents to introduce cent-level rounding noise.
            return branch1.min(branch2)
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                    .toWorking();
        };
        Shape shape = Shape.builder()
                .noise(Money.CENT.toWorking())
                .steepest(slope.max(new BigDecimal("0.01")))
                .tieOrder(tieOrder)
                .build();
        Set<Long> seen = new HashSet<>();

        var solved = Optimum.lowest(
                x -> {
                    assertThat(seen.add(x)).as("cached %s", x).isTrue();
                    return f.apply(x);
                },
                low,
                high,
                shape,
                1_000);

        long expected = bruteForceLowest(f, low, high, tieOrder);
        assertThat(solved.value()).isEqualTo(expected);
        assertThat(solved.convergence().settled()).isTrue();
        assertThat(solved.convergence().measure()).isEqualTo(Measure.UNEXPLORED);
    }

    /**
     * A sawtooth as the 50% solution's heirs' amount over line 100 is: a payout stepping down a dollar every {@code
     * toothCents} as the line rises, the value rising {@code slopeCents} a dollar inside a tooth and falling all it
     * rose at the step (the step's bound), its tops on a tent, and cent noise within the declared $0.05. The toothed search finds the
     * greatest cent an exhaustive walk does (the largest of equals) without running out of evaluations.
     */
    @Property(tries = Tries.NORMAL)
    void findsTheGreatestCentOfASawtooth(
            @ForAll("toothWidths") int toothCents,
            @ForAll("risings") int slopeCents,
            @ForAll("fractions") int peakPct,
            @ForAll("noiseSeeds") int noiseSeed) {
        long low = 0;
        long high = 3_000;
        long peak = high * peakPct / 100;
        LongFunction<Optimum.Toothed> f = x -> {
            long steps = x / toothCents;
            BigDecimal rising = BigDecimal.valueOf(slopeCents).multiply(BigDecimal.valueOf(x % toothCents));
            BigDecimal tent = BigDecimal.valueOf(-Math.abs(x - peak)).multiply(new BigDecimal("0.4"));
            long noise = Math.floorMod((x * 2_654_435_761L) ^ noiseSeed, 9L) - 4;
            BigDecimal value = rising.movePointLeft(4)
                    .add(tent.movePointLeft(2))
                    .add(BigDecimal.valueOf(noise, 2))
                    .setScale(2, RoundingMode.HALF_UP);
            return Optimum.Toothed.builder()
                    .value(WorkingMoney.of(value))
                    .tooth(Money.DOLLAR.times(1_000 - steps))
                    .build();
        };
        Shape shape = Shape.builder()
                .noise(Money.of("0.05").toWorking())
                .steepest(BigDecimal.ONE)
                .stepJump(WorkingMoney.of(
                        BigDecimal.valueOf((long) slopeCents * toothCents).movePointLeft(6)))
                .tieOrder(TieOrder.LARGEST_X)
                .build();

        var solved = Optimum.highestToothed(at -> f.apply(Cents.of(at)), Money.ZERO, Cents.toMoney(high), shape, 4_000);

        long best = low;
        for (long x = low; x <= high; x++) {
            if (!f.apply(x).value().isLessThan(f.apply(best).value())) {
                best = x;
            }
        }
        assertThat(solved.convergence().settled()).isTrue();
        assertThat(Cents.of(solved.value())).isEqualTo(best);
    }

    @Provide
    Arbitrary<Integer> toothWidths() {
        return Arbitraries.integers().between(100, 300);
    }

    @Provide
    Arbitrary<Integer> risings() {
        return Arbitraries.integers().between(0, 30);
    }

    @Provide
    Arbitrary<Integer> noiseSeeds() {
        return Arbitraries.integers();
    }

    @Property(tries = Tries.NORMAL)
    void findsGlobalMaximumPreservingTieOrder(
            @ForAll("lows") long low,
            @ForAll("widths") long width,
            @ForAll("fractions") int p1Pct,
            @ForAll("fractions") int p2Pct,
            @ForAll("depths") int h1Cents,
            @ForAll("depths") int h2Cents,
            @ForAll TieOrder tieOrder) {
        long high = low + width;
        long p1 = low + (width * p1Pct) / 100;
        long p2 = low + (width * p2Pct) / 100;
        BigDecimal slope = new BigDecimal("0.25");
        LongFunction<WorkingMoney> f = x -> {
            WorkingMoney peak1 = Money.CENT
                    .times(h1Cents)
                    .toWorking()
                    .minus(WorkingMoney.of(slope.multiply(BigDecimal.valueOf(Math.abs(x - p1)))));
            WorkingMoney peak2 = Money.CENT
                    .times(h2Cents)
                    .toWorking()
                    .minus(WorkingMoney.of(slope.multiply(BigDecimal.valueOf(Math.abs(x - p2)))));
            return peak1.max(peak2)
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                    .toWorking();
        };
        Shape shape = Shape.builder()
                .noise(Money.CENT.toWorking())
                .steepest(slope)
                .tieOrder(tieOrder)
                .build();

        var solved = Optimum.highest(f, low, high, shape, 1_000);

        long expected = bruteForceHighest(f, low, high, tieOrder);
        assertThat(solved.value()).isEqualTo(expected);
        assertThat(solved.convergence().settled()).isTrue();
    }

    /**
     * Regression (shares at death, seed 1085018755141709019): a $12 ramp over 55¢ ($21,109.51 to $21,110.06, slope 21.6,
     * past the declared bound of 3 where the search {@code Optimum} replaced threw) on a gentle 0.30 slope: the highest is
     * the ramp's top.
     */
    @Test
    void stepPastTheSlopeBoundFindsTheRampsTop() {
        BigDecimal rampStart = new BigDecimal("21109.51");
        BigDecimal rampEnd = new BigDecimal("21110.06");
        BigDecimal rampSpan = rampEnd.subtract(rampStart);
        Function<Money, WorkingMoney> f = at -> {
            BigDecimal x = at.amount();
            BigDecimal base =
                    new BigDecimal("100000").subtract(x.subtract(rampEnd).abs().multiply(new BigDecimal("0.30")));
            if (x.compareTo(rampEnd) >= 0) {
                base = base.add(new BigDecimal("12.00"));
            } else if (x.compareTo(rampStart) > 0) {
                BigDecimal frac = x.subtract(rampStart).divide(rampSpan, Money.MC);
                base = base.add(new BigDecimal("12.00").multiply(frac));
            }
            return WorkingMoney.of(base);
        };
        var shape = Shape.builder()
                .noise(Money.of("0.12").toWorking())
                .steepest(new BigDecimal("3"))
                .tieOrder(TieOrder.LARGEST_X)
                .build();
        var solved = Optimum.highest(f, Money.ZERO, Money.of("50000.00"), shape, 4_000);
        assertThat(solved.value()).isEqualTo(Money.of("21110.06"));
    }

    @Test
    void flatPlateauBreaksTiesByTieOrder() {
        LongFunction<WorkingMoney> plateau = x -> {
            if (x < 30) {
                return Money.of(30 - x).toWorking();
            }
            if (x <= 70) {
                return WorkingMoney.ZERO;
            }
            return Money.of(x - 70).toWorking();
        };

        var smallest = Optimum.lowest(
                plateau,
                0,
                100,
                Shape.builder()
                        .steepest(BigDecimal.ONE)
                        .tieOrder(TieOrder.SMALLEST_X)
                        .build(),
                500);
        assertThat(smallest.value()).isEqualTo(30L);
        assertThat(smallest.convergence().settled()).isTrue();

        var largest = Optimum.lowest(
                plateau,
                0,
                100,
                Shape.builder()
                        .steepest(BigDecimal.ONE)
                        .tieOrder(TieOrder.LARGEST_X)
                        .build(),
                500);
        assertThat(largest.value()).isEqualTo(70L);
        assertThat(largest.convergence().settled()).isTrue();

        // highest on an inverted plateau keeps TieOrder intact.
        var highestSmallest = Optimum.highest(
                x -> plateau.apply(x).negate(),
                0,
                100,
                Shape.builder()
                        .steepest(BigDecimal.ONE)
                        .tieOrder(TieOrder.SMALLEST_X)
                        .build(),
                500);
        assertThat(highestSmallest.value()).isEqualTo(30L);

        var highestLargest = Optimum.highest(
                x -> plateau.apply(x).negate(),
                0,
                100,
                Shape.builder()
                        .steepest(BigDecimal.ONE)
                        .tieOrder(TieOrder.LARGEST_X)
                        .build(),
                500);
        assertThat(highestLargest.value()).isEqualTo(70L);
    }

    @Test
    void neverThrowsOnJumpPastSteepestAndFindsTrueOptimum() {
        // Steep step cliff of $500 at x = 137 when steepest is only $0.10/unit.
        LongFunction<WorkingMoney> cliff = x -> {
            WorkingMoney base = WorkingMoney.of(new BigDecimal("0.05").multiply(BigDecimal.valueOf(Math.abs(x - 137))));
            return x >= 137 ? base : base.plus(Money.of(500).toWorking());
        };
        Shape shape = Shape.builder()
                .noise(Money.CENT.toWorking())
                .steepest(new BigDecimal("0.10"))
                .tieOrder(TieOrder.SMALLEST_X)
                .build();

        var solved = Optimum.lowest(cliff, 0, 500, shape, 500);

        assertThat(solved.value()).isEqualTo(137L);
        assertThat(solved.convergence().settled()).isTrue();
    }

    @Test
    void findsOneUnitDipHiddenByRoundingNoise() {
        // Flat near x = 250 except a 1-unit dip of $0.01 right at x = 251.
        LongFunction<WorkingMoney> dip = x -> {
            if (x == 251) {
                return Money.of("9.99").toWorking();
            }
            return Money.of(10)
                    .toWorking()
                    .plus(WorkingMoney.of(new BigDecimal("0.02").multiply(BigDecimal.valueOf(Math.abs(x - 250)))));
        };
        Shape shape = Shape.builder()
                .noise(Money.CENT.toWorking())
                .steepest(new BigDecimal("0.05"))
                .tieOrder(TieOrder.SMALLEST_X)
                .build();

        var solved = Optimum.lowest(dip, 0, 500, shape, 500);

        assertThat(solved.value()).isEqualTo(251L);
        assertThat(solved.convergence().settled()).isTrue();
    }

    @Test
    void findsKinkOnWideCentRangeEfficiently() {
        // Two-bracket tax split over $0..$10,000 (1,000,000 cents), exact kink at $3,712.34 ($1,714.3830).
        // Rounded half-up to cents, $1,714.38 holds from $3,712.31 (SMALLEST_X) through $3,712.53 (LARGEST_X).
        Money kink = Money.of("3712.34");
        Function<Money, WorkingMoney> unroundedTax = split -> {
            WorkingMoney below = split.min(kink).times(new BigDecimal("0.14"));
            WorkingMoney above = split.minus(kink).atLeastZero().times(new BigDecimal("0.20"));
            WorkingMoney other = Money.of(10_000).minus(split).times(new BigDecimal("0.19"));
            return below.plus(above).plus(other);
        };
        Function<Money, WorkingMoney> roundedTax = split -> unroundedTax
                .apply(split)
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                .toWorking();

        var calls = new AtomicInteger();
        var smallest = Optimum.lowest(
                split -> {
                    calls.incrementAndGet();
                    return roundedTax.apply(split);
                },
                Money.ZERO,
                Money.of(10_000),
                Shape.builder()
                        .noise(Money.CENT.toWorking())
                        .steepest(new BigDecimal("0.50"))
                        .tieOrder(TieOrder.SMALLEST_X)
                        .build(),
                2_000);

        assertThat(smallest.value()).isEqualTo(Money.of("3712.31"));
        assertThat(roundedTax.apply(smallest.value()))
                .isEqualTo(Money.of("1714.38").toWorking());
        assertThat(roundedTax.apply(Money.of("3712.30")))
                .isEqualTo(Money.of("1714.39").toWorking());
        assertThat(smallest.convergence().settled()).isTrue();
        assertThat(calls.get()).isLessThan(1_000);

        var largest = Optimum.lowest(
                roundedTax,
                Money.ZERO,
                Money.of(10_000),
                Shape.builder()
                        .noise(Money.CENT.toWorking())
                        .steepest(new BigDecimal("0.50"))
                        .tieOrder(TieOrder.LARGEST_X)
                        .build(),
                2_000);
        assertThat(largest.value()).isEqualTo(Money.of("3712.53"));
        assertThat(largest.convergence().settled()).isTrue();

        var exact = Optimum.lowest(
                unroundedTax,
                Money.ZERO,
                Money.of(10_000),
                Shape.builder().steepest(new BigDecimal("0.50")).build(),
                2_000);
        assertThat(exact.value()).isEqualTo(kink);
        assertThat(exact.convergence().settled()).isTrue();
    }

    @Test
    void limitExhaustionReportsAccurateUnexploredBound() {
        // Wide flat-ish range with steepest = $1/unit and tiny budget: bound must upper-bound the true gap.
        LongFunction<WorkingMoney> hiddenValley = x -> Money.of(100)
                .toWorking()
                .minus(Money.CENT.times(Math.max(0L, 500 - Math.abs(x - 3_333))).toWorking());
        Shape shape = Shape.builder()
                .noise(WorkingMoney.ZERO)
                .steepest(BigDecimal.ONE)
                .tieOrder(TieOrder.SMALLEST_X)
                .build();
        var calls = new AtomicInteger();

        var solved = Optimum.lowest(
                x -> {
                    calls.incrementAndGet();
                    return hiddenValley.apply(x);
                },
                0,
                10_000,
                shape,
                25);

        assertThat(calls).hasValue(25);
        assertThat(solved.convergence().measure()).isEqualTo(Measure.UNEXPLORED);
        assertThat(solved.convergence().steps()).isEqualTo(25);
        assertThat(solved.convergence().settled()).isFalse();
        WorkingMoney trueGap = hiddenValley.apply(solved.value()).minus(hiddenValley.apply(3_333));
        assertThat(solved.convergence().missed().toWorking()).isGreaterThanOrEqualTo(trueGap);
    }

    @Test
    void edgeRangesAndMoneyHighestOverload() {
        Shape shape = Shape.builder()
                .noise(WorkingMoney.ZERO)
                .steepest(BigDecimal.ONE)
                .tieOrder(TieOrder.LARGEST_X)
                .build();

        var single = Optimum.lowest(x -> Money.of(42).toWorking(), 5, 5, shape, 10);
        assertThat(single.value()).isEqualTo(5L);
        assertThat(single.convergence().settled()).isTrue();
        assertThat(single.convergence().steps()).isEqualTo(1);

        var adjacent = Optimum.lowest(x -> Money.of(x == 5 ? 10 : 8).toWorking(), 5, 6, shape, 10);
        assertThat(adjacent.value()).isEqualTo(6L);
        assertThat(adjacent.convergence().settled()).isTrue();
        assertThat(adjacent.convergence().steps()).isEqualTo(2);

        // Money.highest scales steepest per dollar to per cent cleanly.
        Money peak = Money.of("12.34");
        var moneyHigh = Optimum.highest(
                m -> Money.of(100).toWorking().minus(m.minus(peak).abs().times(new BigDecimal("2"))),
                Money.ZERO,
                Money.of(50),
                Shape.builder()
                        .steepest(BigDecimal.valueOf(4))
                        .tieOrder(TieOrder.LARGEST_X)
                        .build(),
                500);
        assertThat(moneyHigh.value()).isEqualTo(peak);
        assertThat(moneyHigh.convergence().settled()).isTrue();
    }

    private static long bruteForceLowest(LongFunction<WorkingMoney> f, long low, long high, TieOrder tieOrder) {
        long bestX = low;
        WorkingMoney best = f.apply(low);
        for (long x = low + 1; x <= high; x++) {
            WorkingMoney v = f.apply(x);
            int cmp = v.compareTo(best);
            if (cmp < 0 || (cmp == 0 && tieOrder == TieOrder.LARGEST_X)) {
                bestX = x;
                best = v;
            }
        }
        return bestX;
    }

    private static long bruteForceHighest(LongFunction<WorkingMoney> f, long low, long high, TieOrder tieOrder) {
        return bruteForceLowest(x -> f.apply(x).negate(), low, high, tieOrder);
    }

    @Provide
    @SuppressWarnings("unused")
    Arbitrary<Long> lows() {
        return Arbitraries.longs().between(-100, 100);
    }

    @Provide
    @SuppressWarnings("unused")
    Arbitrary<Long> widths() {
        return Arbitraries.longs().between(0, 250);
    }

    @Provide
    @SuppressWarnings("unused")
    Arbitrary<Integer> fractions() {
        return Arbitraries.integers().between(0, 100);
    }

    @Provide
    @SuppressWarnings("unused")
    Arbitrary<Integer> depths() {
        return Arbitraries.integers().between(0, 500);
    }

    @Provide
    @SuppressWarnings("unused")
    Arbitrary<Integer> slopeValues() {
        return Arbitraries.integers().between(1, 50);
    }

    /**
     * A tooth that turns inside an interval the coarse grid doesn't evaluate: falling a dollar every $1 of x but jumping
     * up by $1,000 between $16.00 and $16.50, by the peak of a tent at $16.25. The turn is seen only once the search
     * evaluates there, after it pruned intervals on the premise that the tooth moves one way, so the search can't
     * claim to have settled.
     */
    @Test
    void aToothSeenTurningLeavesTheSearchUnsettled() {
        long peak = 1_625;
        LongFunction<Optimum.Toothed> f = x -> {
            long tooth = 1_000 - x / 100 + (x >= 1_600 && x <= 1_650 ? 1_000 : 0);
            return Optimum.Toothed.builder()
                    .value(WorkingMoney.of(BigDecimal.valueOf(-Math.abs(x - peak))
                            .multiply(new BigDecimal("0.4"))
                            .movePointLeft(2)))
                    .tooth(Money.DOLLAR.times(tooth))
                    .build();
        };
        Shape shape = Shape.builder()
                .noise(Money.CENT.toWorking())
                .steepest(BigDecimal.ONE)
                .stepJump(Money.CENT.toWorking())
                .tieOrder(TieOrder.LARGEST_X)
                .build();

        var solved =
                Optimum.highestToothed(at -> f.apply(Cents.of(at)), Money.ZERO, Cents.toMoney(3_000), shape, 2_000);

        assertThat(Cents.of(solved.value())).isEqualTo(peak);
        assertThat(solved.convergence().settled()).isFalse();
    }
}
