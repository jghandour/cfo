package com.jagsits.financial.common.solver;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.solver.Root.Side;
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
import java.util.function.LongFunction;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class RootReachingTest implements WithAssertions {

    @Property(tries = Tries.NORMAL)
    void matchesBruteForceOnKinkedRisingAndFallingFunctions(
            @ForAll("lows") long low,
            @ForAll("widths") long width,
            @ForAll boolean falling,
            @ForAll("slopes") int slope1Cents,
            @ForAll("slopes") int slope2Cents,
            @ForAll("kinkFractions") int kinkPct,
            @ForAll("targets") int targetCents,
            @ForAll Side side) {
        long high = low + width;
        long kink = low + (width * kinkPct) / 100;
        long sign = falling ? -1 : 1;
        LongFunction<WorkingMoney> f = x -> {
            long first = Math.min(x, kink) - low;
            long second = Math.max(0L, x - kink);
            long cents = sign * (first * slope1Cents + second * slope2Cents);
            return Money.CENT.times(cents).toWorking();
        };
        WorkingMoney target = Money.CENT.times(targetCents).toWorking();
        Set<Long> seen = new HashSet<>();

        var solved = Root.reaching(
                x -> {
                    assertThat(seen.add(x)).as("cached %s", x).isTrue();
                    return f.apply(x);
                },
                target,
                low,
                high,
                side,
                60);

        verifyAgainstEveryUnit(f, target, low, high, side, solved);
    }

    @Property(tries = Tries.NORMAL)
    void matchesBruteForceOnSteppedMonotonicFunctions(
            @ForAll("widths") long width,
            @ForAll boolean falling,
            @ForAll("kinkFractions") int stepPct,
            @ForAll("stepSizes") int stepCents,
            @ForAll("targets") int targetCents,
            @ForAll Side side) {
        long low = 0;
        long high = width;
        long stepAt = (width * stepPct) / 100;
        long sign = falling ? -1 : 1;
        LongFunction<WorkingMoney> f = x -> {
            long linear = x * 3L;
            long jump = x >= stepAt ? stepCents : 0L;
            return Money.CENT.times(sign * (linear + jump)).toWorking();
        };
        WorkingMoney target = Money.CENT.times(targetCents).toWorking();

        var solved = Root.reaching(f, target, low, high, side, 60);

        verifyAgainstEveryUnit(f, target, low, high, side, solved);
    }

    @Test
    void handlesEndpointsAndSidesExplicitly() {
        LongFunction<WorkingMoney> rising = x -> Money.of(30_000 + x).toWorking();
        WorkingMoney target = Money.of(50_000).toWorking();

        // Target below range (f(0) = 60,000 > 50,000).
        LongFunction<WorkingMoney> above = x -> Money.of(60_000 + x).toWorking();
        assertThat(Root.reaching(above, target, 0, 100, Side.AT_OR_ABOVE, 30)).satisfies(s -> {
            assertThat(s.value()).isEqualTo(0L);
            assertThat(s.convergence().settled()).isTrue();
        });
        assertThat(Root.reaching(above, target, 0, 100, Side.AT_OR_BELOW, 30)).satisfies(s -> {
            assertThat(s.value()).isEqualTo(0L);
            assertThat(s.convergence().settled()).isFalse();
            assertThat(s.convergence().missed()).isEqualTo(Money.of(10_000));
        });

        // Target above range (f(15_000) = 45_000 < 50_000).
        assertThat(Root.reaching(rising, target, 0, 15_000, Side.AT_OR_BELOW, 30))
                .satisfies(s -> {
                    assertThat(s.value()).isEqualTo(15_000L);
                    assertThat(s.convergence().settled()).isTrue();
                });
        assertThat(Root.reaching(rising, target, 0, 15_000, Side.AT_OR_ABOVE, 30))
                .satisfies(s -> {
                    assertThat(s.value()).isEqualTo(15_000L);
                    assertThat(s.convergence().settled()).isFalse();
                    assertThat(s.convergence().missed()).isEqualTo(Money.of(5_000));
                });

        // Exact hit at low takes 1 evaluation.
        var exactLow = Root.reaching(rising, Money.of(30_000).toWorking(), 0, 15_000, Side.NEAREST, 30);
        assertThat(exactLow.value()).isEqualTo(0L);
        assertThat(exactLow.convergence().settled()).isTrue();
        assertThat(exactLow.convergence().steps()).isEqualTo(1);
    }

    @Test
    void adjacentJumpRespectsSideAndTieOrder() {
        LongFunction<WorkingMoney> jump =
                x -> Money.of(x < 10 ? 45_000 : 55_000).toWorking();
        WorkingMoney target = Money.of(50_000).toWorking();

        var below = Root.reaching(jump, target, 0, 20, Side.AT_OR_BELOW, 30);
        assertThat(below.value()).isEqualTo(9L);
        assertThat(below.convergence().settled()).isTrue();
        assertThat(below.convergence().missed()).isEqualTo(Money.ZERO);

        var above = Root.reaching(jump, target, 0, 20, Side.AT_OR_ABOVE, 30);
        assertThat(above.value()).isEqualTo(10L);
        assertThat(above.convergence().settled()).isTrue();
        assertThat(above.convergence().missed()).isEqualTo(Money.ZERO);

        // Equal distance ($5,000 each): NEAREST breaks tie to smaller x (9) and reports $5,000 missed.
        var nearest = Root.reaching(jump, target, 0, 20, Side.NEAREST, 30);
        assertThat(nearest.value()).isEqualTo(9L);
        assertThat(nearest.convergence().settled()).isFalse();
        assertThat(nearest.convergence().missed()).isEqualTo(Money.of(5_000));
    }

    @Test
    void flatStretchAndFallingFunctionAndMoneyOverload() {
        // Flat up to 20,000 then rising: Illinois falls back to bisection cleanly.
        LongFunction<WorkingMoney> flatThenRising =
                x -> Money.of(30_000 + Math.max(0L, x - 20_000)).toWorking();
        var flatSolved = Root.reaching(flatThenRising, Money.of(50_000).toWorking(), 0, 100_000, Side.NEAREST, 40);
        assertThat(flatSolved.value()).isEqualTo(40_000L);
        assertThat(flatSolved.convergence().settled()).isTrue();

        // Falling function via Money convenience overload (cents).
        var fallingMoney = Root.reaching(
                m -> Money.of(100).toWorking().minus(m.times(new BigDecimal("0.3"))),
                Money.of(70).toWorking(),
                Money.ZERO,
                Money.of(200),
                Side.AT_OR_ABOVE,
                40);
        assertThat(fallingMoney.value()).isEqualTo(Money.of(100));
        assertThat(fallingMoney.convergence().settled()).isTrue();
    }

    @Test
    void edgeRangesLimitExhaustionAndNonMonotonicNeverThrow() {
        var single = Root.reaching(x -> Money.of(50).toWorking(), Money.of(50).toWorking(), 5, 5, Side.NEAREST, 10);
        assertThat(single.value()).isEqualTo(5L);
        assertThat(single.convergence().settled()).isTrue();
        assertThat(single.convergence().steps()).isEqualTo(1);

        // Same-sign endpoints: reports actual evaluation count (2), not limit (20).
        var sameSign =
                Root.reaching(x -> Money.of(x + 100).toWorking(), Money.of(50).toWorking(), 0, 10, Side.NEAREST, 20);
        assertThat(sameSign.value()).isEqualTo(0L);
        assertThat(sameSign.convergence().settled()).isFalse();
        assertThat(sameSign.convergence().steps()).isEqualTo(2);
        assertThat(sameSign.convergence().missed()).isEqualTo(Money.of(50));

        // Sub-half-cent endpoint residual rounds to zero and settles cleanly.
        var nearZero = Root.reaching(
                x -> WorkingMoney.of(new BigDecimal("50.004")), Money.of(50).toWorking(), 5, 5, Side.NEAREST, 20);
        assertThat(nearZero.value()).isEqualTo(5L);
        assertThat(nearZero.convergence().settled()).isTrue();
        assertThat(nearZero.convergence().steps()).isEqualTo(1);
        assertThat(nearZero.convergence().missed()).isEqualTo(Money.ZERO);

        var adjacent =
                Root.reaching(x -> Money.of(x * 10).toWorking(), Money.of(15).toWorking(), 1, 2, Side.NEAREST, 10);
        assertThat(adjacent.value()).isEqualTo(1L);

        var calls = new AtomicInteger();
        var exhausted = Root.reaching(
                x -> {
                    calls.incrementAndGet();
                    return Money.of(x < 500_000 ? 0 : 1_000_000).toWorking();
                },
                Money.of(500_000).toWorking(),
                0,
                1_000_000,
                Side.NEAREST,
                4);
        assertThat(calls).hasValue(4);
        assertThat(exhausted.convergence().settled()).isFalse();

        // Non-monotonic oscillation never throws.
        var osc = Root.reaching(
                x -> Money.of(x == 0 ? -100 : (x == 100 ? 100 : (x % 2 == 0 ? -50 : 50)))
                        .toWorking(),
                WorkingMoney.ZERO,
                0,
                100,
                Side.NEAREST,
                40);
        assertThat(osc.value()).isBetween(0L, 100L);
    }

    private void verifyAgainstEveryUnit(
            LongFunction<WorkingMoney> f, WorkingMoney target, long low, long high, Side side, Solved<Long> solved) {
        long x = solved.value();
        assertThat(x).isBetween(low, high);
        WorkingMoney fx = f.apply(x);

        // If exact hit, always optimal regardless of Side.
        if (fx.compareTo(target) == 0) {
            assertThat(solved.convergence().settled()).isTrue();
            assertThat(solved.convergence().missed()).isEqualTo(Money.ZERO);
            return;
        }

        // Otherwise check no unit in [low, high] beats x under the requested Side.
        boolean anyOnRequestedSide = false;
        WorkingMoney bestGap = null;
        for (long u = low; u <= high; u++) {
            WorkingMoney fu = f.apply(u);
            boolean onSide = switch (side) {
                case AT_OR_BELOW -> fu.compareTo(target) <= 0;
                case AT_OR_ABOVE -> fu.compareTo(target) >= 0;
                case NEAREST -> true;
            };
            if (onSide) {
                anyOnRequestedSide = true;
                WorkingMoney gap = fu.minus(target).abs();
                if (bestGap == null || gap.isLessThan(bestGap)) {
                    bestGap = gap;
                }
            }
        }
        if (anyOnRequestedSide) {
            assertThat(bestGap).isNotNull();
            WorkingMoney actualGap = fx.minus(target).abs();
            assertThat(actualGap).isEqualTo(bestGap);
            if (side == Side.AT_OR_BELOW) {
                assertThat(fx).isLessThanOrEqualTo(target);
                assertThat(solved.convergence().settled()).isTrue();
            } else if (side == Side.AT_OR_ABOVE) {
                assertThat(fx).isGreaterThanOrEqualTo(target);
                assertThat(solved.convergence().settled()).isTrue();
            } else {
                assertThat(solved.convergence().missed())
                        .isEqualTo(actualGap.toMoney(Precision.CENTS, RoundingMode.HALF_UP));
                // If tie in NEAREST on a strictly adjacent crossing, smaller x wins.
                if (x > low && f.apply(x - 1).minus(target).abs().compareTo(actualGap) == 0) {
                    // Only possible on a flat plateau; adjacent opposite-sign bracket picks smaller x.
                    assertThat(f.apply(x - 1).minus(target).signum())
                            .isEqualTo(fx.minus(target).signum());
                }
            }
        } else {
            // No unit in [low, high] satisfies requested side: closest endpoint returned stopped short.
            WorkingMoney closestGap = f.apply(low)
                    .minus(target)
                    .abs()
                    .min(f.apply(high).minus(target).abs());
            assertThat(fx.minus(target).abs()).isEqualTo(closestGap);
            assertThat(solved.convergence().missed())
                    .isEqualTo(closestGap.toMoney(Precision.CENTS, RoundingMode.HALF_UP));
        }
    }

    @Provide
    @SuppressWarnings("unused")
    Arbitrary<Long> lows() {
        return Arbitraries.longs().between(-100, 100);
    }

    @Provide
    @SuppressWarnings("unused")
    Arbitrary<Long> widths() {
        return Arbitraries.longs().between(0, 200);
    }

    @Provide
    @SuppressWarnings("unused")
    Arbitrary<Integer> slopes() {
        return Arbitraries.integers().between(0, 15);
    }

    @Provide
    @SuppressWarnings("unused")
    Arbitrary<Integer> kinkFractions() {
        return Arbitraries.integers().between(0, 100);
    }

    @Provide
    @SuppressWarnings("unused")
    Arbitrary<Integer> stepSizes() {
        return Arbitraries.integers().between(0, 200);
    }

    @Provide
    @SuppressWarnings("unused")
    Arbitrary<Integer> targets() {
        return Arbitraries.integers().between(-1_500, 1_500);
    }
}
