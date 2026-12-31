package com.jagsits.financial.common.solver;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.function.LongFunction;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class ConvexTest implements WithAssertions {

    private static final WorkingMoney NOISE = WorkingMoney.of(new BigDecimal("0.20"));
    private static final WorkingMoney MARGIN = NOISE.times(6);
    private static final int LIMIT = 400;

    /** A tax written to the cent: {@code slope} dollars a dollar, from {@code at} cents on. */
    private static WorkingMoney ramp(long x, long at, String slope) {
        return WorkingMoney.of(BigDecimal.valueOf(x - at))
                .times(new BigDecimal(slope))
                .dividedBy(100)
                .toMoney(Money.CENT, RoundingMode.HALF_UP)
                .toWorking();
    }

    /** Every unit of the range against the least's promise, by brute force. */
    private void assertTheLeast(LongFunction<WorkingMoney> f, long low, long high) {
        var convex = Convex.over(f, low, high, NOISE);
        var least = convex.least(MARGIN, LIMIT);
        assertThat(least.convergence().settled()).isTrue();
        WorkingMoney chosen = f.apply(least.value());
        for (long x = low; x <= high; x++) {
            assertThat(f.apply(x)).as("at %d", x).isGreaterThanOrEqualTo(chosen.minus(MARGIN));
        }
    }

    @Test
    void piecewiseLinearConvexSteppedByCentsIsFoundAtItsKink() {
        LongFunction<WorkingMoney> f = x -> x < 314_159 ? ramp(x, 314_159, "-0.25") : ramp(x, 314_159, "0.205");
        var least = Convex.over(f, 0, 5_000_000, NOISE).least(MARGIN, LIMIT);

        assertThat(least.value()).isBetween(314_158L, 314_160L);
        assertThat(least.convergence().steps()).isLessThan(40);
    }

    @Test
    void piecewiseLinearConvexKeepsItsPromiseOverEveryCent() {
        assertTheLeast(x -> x < 41_000 ? ramp(x, 41_000, "-0.05") : ramp(x, 41_000, "0.33"), 0, 90_000);
    }

    @Test
    void aFlatPieceClosesAtOnceAndGivesItsSmallestCent() {
        var convex = Convex.over(_ -> WorkingMoney.of(BigDecimal.valueOf(1_000)), 0, 3_000_000, NOISE);
        var least = convex.least(MARGIN, LIMIT);

        assertThat(least.value()).isZero();
        assertThat(convex.filed()).hasSizeLessThan(6);
        assertThat(convex.leftEdge(WorkingMoney.of(new BigDecimal("1000.01")), MARGIN, LIMIT)
                        .value()
                        .map(Convex.Edge::within))
                .contains(0L);
    }

    /**
     * Under a ceiling a kink far above it is left unfound: its three first units filed prove every unit no lower than
     * the ceiling less the margin, where without one the kink is searched for.
     */
    @Test
    void aRangeProvedNoLowerThanACeilingIsLeftThere() {
        LongFunction<WorkingMoney> f = x -> WorkingMoney.of(BigDecimal.valueOf(5_000))
                .plus(x < 314_159 ? ramp(x, 314_159, "-0.25") : ramp(x, 314_159, "0.205"));
        WorkingMoney ceiling = WorkingMoney.of(BigDecimal.valueOf(1_000));
        var under = Convex.over(f, 0, 5_000_000, NOISE);
        var least = under.least(MARGIN, ceiling, LIMIT);

        assertThat(least.convergence().settled()).isTrue();
        assertThat(under.filed()).hasSize(3);
        for (long x = 0; x <= 5_000_000; x += 997) {
            assertThat(f.apply(x)).as("at %d", x).isGreaterThanOrEqualTo(ceiling.minus(MARGIN));
        }
        var alone = Convex.over(f, 0, 5_000_000, NOISE);
        alone.least(MARGIN, LIMIT);
        assertThat(alone.filed().size()).isGreaterThan(3);
    }

    /** A ceiling above the range's least changes nothing: the kink is found as without one. */
    @Test
    void aCeilingAboveTheLeastLeavesItFound() {
        LongFunction<WorkingMoney> f = x -> x < 314_159 ? ramp(x, 314_159, "-0.25") : ramp(x, 314_159, "0.205");
        var least = Convex.over(f, 0, 5_000_000, NOISE).least(MARGIN, WorkingMoney.of(BigDecimal.valueOf(100)), LIMIT);

        assertThat(least.value()).isBetween(314_158L, 314_160L);
    }

    @Test
    void aLeastAtAnEnd() {
        assertTheLeast(x -> ramp(x, 0, "0.15"), 0, 80_000);
        assertTheLeast(x -> ramp(x, 80_000, "-0.15"), 0, 80_000);
    }

    /** A ramp $4 past a cut: slope −0.10, then +0.15. */
    @Test
    void aLeastWithinAnEndsFirstSpan() {
        LongFunction<WorkingMoney> f = x -> x < 400 ? ramp(x, 400, "-0.10") : ramp(x, 400, "0.15");
        var least = Convex.over(f, 0, 3_000_000, NOISE).least(MARGIN, LIMIT);

        assertThat(f.apply(least.value())).isLessThanOrEqualTo(f.apply(400).plus(MARGIN));
        assertTheLeast(f, 0, 60_000);
    }

    /** Slopes of ±0.3% under noise of ±ε: the promise holds against every cent. */
    @Test
    void gentleSlopesUnderNoise() {
        LongFunction<WorkingMoney> f = x -> (x < 30_000 ? ramp(x, 30_000, "-0.003") : ramp(x, 30_000, "0.003"))
                .plus(WorkingMoney.of(BigDecimal.valueOf(Math.floorMod(x * 7_919, 41) - 20))
                        .dividedBy(100));
        assertTheLeast(f, 0, 70_000);
    }

    /**
     * The tie rule's left edge against every unit: the edge within the window; its outer point above the window by more
     * than twice the noise (or before the range), every unit left of it above the window; between the two, every unit
     * filed above the window and every unit at least the window less the margin.
     */
    private Convex.Edge assertTheLeftEdge(LongFunction<WorkingMoney> f, long low, long high) {
        var convex = Convex.over(f, low, high, NOISE);
        WorkingMoney best = f.apply(convex.least(MARGIN, LIMIT).value());
        WorkingMoney level = best.plus(Money.CENT.toWorking());
        var solved = convex.leftEdge(level, MARGIN, LIMIT);
        var edge = solved.value().orElseThrow();

        assertThat(solved.convergence().settled()).isTrue();
        assertThat(f.apply(edge.within())).isLessThanOrEqualTo(level);
        assertThat(edge.outside()).isLessThan(edge.within());
        if (edge.outside() >= low) {
            assertThat(f.apply(edge.outside())).isGreaterThan(level.plus(NOISE.times(2)));
        } else {
            assertThat(edge.outside()).isEqualTo(low - 1);
        }
        for (long x = low; x <= edge.outside(); x++) {
            assertThat(f.apply(x)).as("at %d, left of the outer point", x).isGreaterThan(level);
        }
        for (long x = Math.max(low, edge.outside() + 1); x < edge.within(); x++) {
            assertThat(f.apply(x)).as("at %d, before the edge", x).isGreaterThanOrEqualTo(level.minus(MARGIN));
            if (convex.filed().containsKey(x)) {
                assertThat(f.apply(x)).as("at %d, filed before the edge", x).isGreaterThan(level);
            }
        }
        return edge;
    }

    @Test
    void aLevelsLeftEdgeHasEveryUnitLeftOfItsOuterPointAboveTheLevel() {
        assertTheLeftEdge(x -> x < 50_000 ? ramp(x, 50_000, "-0.02") : WorkingMoney.ZERO, 0, 90_000);
    }

    /**
     * A flat least from $2,000 to $9,000, its least's filings well right of where it starts: the edge where the ramp
     * into it comes within a cent, 7 cents before its start (1.4 cents rounding to 1).
     */
    @Test
    void aFlatLeastStartingWellLeftOfTheBestsFilingsGivesItsStart() {
        LongFunction<WorkingMoney> f = x ->
                x < 200_000 ? ramp(x, 200_000, "-0.20") : x > 900_000 ? ramp(x, 900_000, "0.15") : WorkingMoney.ZERO;
        var edge = assertTheLeftEdge(f, 0, 1_500_000);

        assertThat(edge.within()).isEqualTo(199_993L);
    }

    /** The same under noise of ±ε: of the units filed, the smallest within a cent of the least. */
    @Test
    void aFlatLeastUnderNoiseKeepsTheLeftEdgesPromise() {
        assertTheLeftEdge(
                x -> (x < 200_000
                                ? ramp(x, 200_000, "-0.20")
                                : x > 900_000 ? ramp(x, 900_000, "0.15") : WorkingMoney.ZERO)
                        .plus(WorkingMoney.of(BigDecimal.valueOf(Math.floorMod(x * 7_919, 41) - 20))
                                .dividedBy(100)),
                0,
                1_500_000);
    }

    /**
     * A ramp into a flat least whose last $500 before it every other cent is at the window and the others above it by
     * less than twice the noise: a cent filed there proves nothing left of it, so the edge is halved toward the outer
     * point, where the ramp is above the window by more than that.
     */
    @Test
    void anEdgeAmongUnitsAboveTheWindowByLessThanTwiceTheNoiseIsHalvedTowardItsOuterPoint() {
        WorkingMoney window = Money.CENT.toWorking();
        LongFunction<WorkingMoney> f = x -> {
            if (x >= 200_000) {
                return WorkingMoney.ZERO;
            }
            WorkingMoney g = ramp(x, 200_000, "-0.0004");
            if (x < 150_000) {
                return g;
            }
            return x % 2 == 0 ? window : g.plus(NOISE).minus(window);
        };
        var edge = assertTheLeftEdge(f, 0, 300_000);

        assertThat(f.apply(edge.outside())).isGreaterThan(window.plus(NOISE.times(2)));
    }

    @Test
    void aPieceProvedAboveALevelHasNoLeftEdge() {
        var convex = Convex.over(x -> ramp(x, -10_000, "0.20"), 0, 50_000, NOISE);

        assertThat(convex.leftEdge(WorkingMoney.ZERO, MARGIN, LIMIT).value()).isEmpty();
    }
}
