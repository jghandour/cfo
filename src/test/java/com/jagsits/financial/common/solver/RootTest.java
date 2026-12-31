package com.jagsits.financial.common.solver;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Precision;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.UnaryOperator;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The search for where a rising function reaches a target, as FILL_BRACKET uses it. A unit test because its shapes (a
 * bend where splitting starts, a flat stretch that falls back to bisection, a jump it can't land on) need taxable
 * income as a chosen function of the withdrawal, which no plan gives cleanly; the scenarios fill-federal-bracket and
 * fill-provincial-bracket cover the search in a plan.
 */
class RootTest implements WithAssertions {

    private static final Money TARGET = Money.of(50_000);
    private static final Money AVAILABLE = Money.of(100_000);
    private static final int STEPS = 30;

    @Test
    void nothingWhenAlreadyAtTheTarget() {
        assertThat(solve(w -> Money.of(60_000).plus(w), AVAILABLE).value()).isEqualTo(Money.ZERO);
    }

    @Test
    void everythingWhenThatIsNotEnough() {
        // The first step, capped at what's available, tries it: f at nothing and there, once each.
        var tried = new AtomicInteger();
        var solution = solve(
                w -> {
                    tried.incrementAndGet();
                    return Money.of(30_000).plus(w);
                },
                Money.of(15_000));

        assertThat(solution)
                .isEqualTo(
                        Solved.of(Money.of(15_000), Convergence.settledIn(Convergence.Measure.OFF_TARGET, 1, STEPS)));
        assertThat(tried).hasValue(2);
    }

    @Test
    void oneForOne() {
        assertFills(w -> Money.of(30_000).plus(w), "20000");
    }

    @Test
    void halfCountsWhenPensionSplittingMovesTheOtherHalf() {
        assertFills(w -> Money.of(30_000).plus(w.dividedBy(2).toMoney(Precision.CENTS, RoundingMode.HALF_UP)), "40000");
    }

    @Test
    void aBend() {
        // One for one up to 10,000, then half (splitting starts).
        assertFills(
                w -> w.isGreaterThan(Money.of(10_000))
                        ? Money.of(40_000)
                                .plus(w.minus(Money.of(10_000))
                                        .dividedBy(2)
                                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        : Money.of(30_000).plus(w),
                "30000");
    }

    @Test
    void aFlatStretchFallsBackToBisection() {
        // The first 20,000 doesn't count (the first guess lands on the flat part, slope zero).
        assertFills(w -> Money.of(30_000).plus(w.minus(Money.of(20_000)).atLeastZero()), "40000");
    }

    @Test
    void aJumpOverTheTargetIsReportedAsMissed() {
        // Taxable income leaps from 45,000 to 55,000 at a 20,000 withdrawal, over the target.
        var solution = solve(
                w -> w.compareTo(Money.of(20_000)) < 0
                        ? Money.of(25_000).plus(w)
                        : Money.of(35_000).plus(w),
                AVAILABLE);

        assertThat(solution.value().amount()).isCloseTo(new BigDecimal("20000"), within(new BigDecimal("0.01")));
        assertThat(solution.convergence().settled()).isFalse();
        assertThat(solution.convergence().steps()).isEqualTo(STEPS);
    }

    @Test
    void aJumpInABracketNarrowedToNothingIsReportedAsMissed() {
        // A cent available, taxable income leaping over the target at it: the bracket narrows to Money's last cent
        // within the steps, where the next step can't move.
        var solution = solve(w -> w.isLessThan(Money.CENT) ? Money.of(49_999) : Money.of(50_001), Money.CENT);

        assertThat(solution.value()).isIn(Money.ZERO, Money.CENT);
        assertThat(solution.convergence().settled()).isFalse();
    }

    @Test
    void aJumpOfCentsAtTheTargetSettles() {
        // Taxable income steps up 16 cents at a 20,000 withdrawal, the target 8 cents into the step.
        var solution = solve(
                w -> w.compareTo(Money.of(20_000)) < 0
                        ? Money.of(30_000).plus(w)
                        : Money.of("30000.16").plus(w),
                Money.of("50000.08"),
                AVAILABLE);

        assertThat(solution.convergence().missed().amount())
                .isCloseTo(new BigDecimal("0.08"), within(new BigDecimal("0.01")));
        assertThat(solution.convergence().settled()).isTrue();
    }

    private static Solved<Money> solve(UnaryOperator<Money> taxable, Money available) {
        return solve(taxable, TARGET, available);
    }

    private static Solved<Money> solve(UnaryOperator<Money> taxable, Money target, Money available) {
        return Root.rising(taxable, target, Money.ZERO, available, STEPS);
    }

    private void assertFills(UnaryOperator<Money> taxable, String expected) {
        var solution = solve(taxable, AVAILABLE);
        Money w = solution.value();

        assertThat(w.amount()).isCloseTo(new BigDecimal(expected), within(new BigDecimal("0.01")));
        assertThat(taxable.apply(w).minus(TARGET).isZero()).isTrue();
        assertThat(solution.convergence().settled()).isTrue();
    }
}
