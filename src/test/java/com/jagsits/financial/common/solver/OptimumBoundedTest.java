package com.jagsits.financial.common.solver;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.solver.Optimum.Anchoring;
import com.jagsits.financial.common.solver.Optimum.Bounded;
import com.jagsits.financial.common.solver.Optimum.Bounds;
import com.jagsits.financial.common.solver.Optimum.Shape;
import com.jagsits.financial.common.solver.Optimum.TieOrder;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * {@link Optimum#lowestBounded}: the anchor kept where no cent is below it by more than {@code within}, checked against
 * every cent, with {@code f} asked only near it; the least to the cent once the anchor is beaten; and a premise seen to
 * fail leaving it unsettled.
 */
class OptimumBoundedTest implements WithAssertions {

    private static final Money HIGH = Money.of(10_000);

    private static final Shape SHAPE = Shape.builder()
            .noise(WorkingMoney.of(new BigDecimal("0.05")))
            .steepest(BigDecimal.ONE)
            .build();

    /** Falling 40 cents a dollar to 6,543.21 and rising 11.16 cents a dollar past it, written at the cent. */
    private static WorkingMoney vee(Money x) {
        Money point = Money.of("6543.21");
        BigDecimal rate = x.isLessThan(point) ? new BigDecimal("0.40") : new BigDecimal("0.1116");
        return Money.of(500)
                .plus(x.minus(point).abs().times(rate).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .toWorking();
    }

    /**
     * A bound three dollars under {@code f}, its floor onward proved {@code start} at each unit (a dollar unless
     * given) and raised to what's asked, up to the three; {@code holds} as given.
     */
    private static final class Under implements Bounds {
        private final Function<Money, WorkingMoney> f;
        private final Function<Money, Money> tooth;
        private Function<Money, WorkingMoney> start = _ -> Money.of(1).toWorking();
        private WorkingMoney floor = WorkingMoney.ZERO;
        private boolean holds = true;
        private int tightened;
        private @Nullable Money onward;

        private Under(Function<Money, WorkingMoney> f, Function<Money, Money> tooth) {
            this.f = f;
            this.tooth = tooth;
        }

        @Override
        public Bounded at(Money x) {
            return Bounded.builder()
                    .value(f.apply(x).minus(Money.of(3).toWorking()))
                    .tooth(tooth.apply(x))
                    .onward(onward == null ? null : onward.toWorking())
                    .build();
        }

        @Override
        public @Nullable WorkingMoney floorOnward(Money x) {
            return start.apply(x).max(floor);
        }

        @Override
        public void tighter(Money x, WorkingMoney wanted) {
            tightened++;
            floor = floor.max(wanted.min(Money.of(3).toWorking()));
        }

        @Override
        public boolean holds() {
            return holds;
        }
    }

    private static Function<Money, WorkingMoney> counted(Function<Money, WorkingMoney> f, AtomicInteger calls) {
        return x -> {
            calls.incrementAndGet();
            return f.apply(x);
        };
    }

    /** The least of {@code f} over every cent, ties by {@code order}. */
    private static Money everyCent(Function<Money, WorkingMoney> f, TieOrder order) {
        long best = 0;
        WorkingMoney bestValue = f.apply(Money.ZERO);
        for (long c = 1; c <= Cents.of(HIGH); c++) {
            var value = f.apply(Cents.toMoney(c));
            int cmp = value.compareTo(bestValue);
            if (cmp < 0 || (cmp == 0 && order == TieOrder.LARGEST_X)) {
                best = c;
                bestValue = value;
            }
        }
        return Cents.toMoney(best);
    }

    @Test
    void theAnchorStandsWhereNoCentIsBelowItByMoreThanWithin() {
        var calls = new AtomicInteger();
        var bounds = new Under(OptimumBoundedTest::vee, _ -> Money.ZERO);
        Money anchor = Money.of("6543.00");
        WorkingMoney within = Money.of("0.50").toWorking();

        var found = Optimum.lowestBounded(
                bounds,
                counted(OptimumBoundedTest::vee, calls),
                Anchoring.builder()
                        .anchors(List.of(Money.ZERO, anchor, HIGH))
                        .within(within)
                        .build(),
                Optimum.Range.builder().low(Money.ZERO).high(HIGH).build(),
                Optimum.BoundedShapes.builder().value(SHAPE).bound(SHAPE).build(),
                100_000);

        assertThat(found.value()).isEqualTo(anchor);
        assertThat(found.convergence().missed()).isEqualTo(Money.ZERO);
        WorkingMoney least = vee(everyCent(OptimumBoundedTest::vee, TieOrder.SMALLEST_X));
        assertThat(least).isGreaterThanOrEqualTo(vee(anchor).minus(within));
        assertThat(bounds.tightened).isPositive();
        assertThat(calls.get())
                .as("f asked only where the bound leaves a cent possibly below")
                .isLessThan(200);
    }

    @Test
    void aBeatenAnchorGivesTheLeastToTheCent() {
        var found = Optimum.lowestBounded(
                new Under(OptimumBoundedTest::vee, _ -> Money.ZERO),
                OptimumBoundedTest::vee,
                Anchoring.builder()
                        .anchors(List.of(Money.of(5_000)))
                        .within(Money.of("0.50").toWorking())
                        .build(),
                Optimum.Range.builder().low(Money.ZERO).high(HIGH).build(),
                Optimum.BoundedShapes.builder().value(SHAPE).bound(SHAPE).build(),
                100_000);

        assertThat(found.value()).isEqualTo(everyCent(OptimumBoundedTest::vee, TieOrder.SMALLEST_X));
        assertThat(found.convergence().missed()).isEqualTo(Money.ZERO);
    }

    @Test
    void equalLeastsTieByTheShapesOrder() {
        Function<Money, WorkingMoney> twoDips = x -> Money.of(100)
                .plus(x.minus(Money.of(2_000))
                        .abs()
                        .min(x.minus(Money.of(7_000)).abs())
                        .times(new BigDecimal("0.3"))
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .toWorking();
        for (var order : TieOrder.values()) {
            var ordered = SHAPE.toBuilder().tieOrder(order).build();
            var found = Optimum.lowestBounded(
                    new Under(twoDips, _ -> Money.ZERO),
                    twoDips,
                    Anchoring.builder().anchors(List.of(Money.ZERO)).build(),
                    Optimum.Range.builder().low(Money.ZERO).high(HIGH).build(),
                    Optimum.BoundedShapes.builder()
                            .value(ordered)
                            .bound(ordered)
                            .build(),
                    100_000);

            assertThat(found.value()).as("%s", order).isEqualTo(everyCent(twoDips, order));
            assertThat(found.convergence().missed()).isEqualTo(Money.ZERO);
        }
    }

    /**
     * A plateau at the anchor: no Lipschitz bound closes an interval whose ends are at the target within twice the
     * noise, but a bound onward (what {@code f} is never below from a unit up, the floor added) closes it whole.
     */
    @Test
    void aPlateauClosesOnTheBoundOnward() {
        Function<Money, WorkingMoney> flat = _ -> Money.of(100).toWorking();
        var calls = new AtomicInteger();
        var bounds = new Under(flat, _ -> Money.ZERO);
        bounds.onward = Money.of("96.60");

        var found = Optimum.lowestBounded(
                bounds,
                counted(flat, calls),
                Anchoring.builder()
                        .anchors(List.of(HIGH))
                        .within(Money.of("0.50").toWorking())
                        .build(),
                Optimum.Range.builder().low(Money.ZERO).high(HIGH).build(),
                Optimum.BoundedShapes.builder().value(SHAPE).bound(SHAPE).build(),
                100_000);

        assertThat(found.value()).isEqualTo(HIGH);
        assertThat(found.convergence().missed()).isEqualTo(Money.ZERO);
        assertThat(found.convergence().steps()).isLessThan(100);
    }

    @Test
    void aFloorWhosePremiseFailsLeavesItUnsettled() {
        var bounds = new Under(OptimumBoundedTest::vee, _ -> Money.ZERO);
        bounds.holds = false;

        var found = Optimum.lowestBounded(
                bounds,
                OptimumBoundedTest::vee,
                Anchoring.builder()
                        .anchors(List.of(Money.of("6543.00")))
                        .within(Money.of("0.50").toWorking())
                        .build(),
                Optimum.Range.builder().low(Money.ZERO).high(HIGH).build(),
                Optimum.BoundedShapes.builder().value(SHAPE).bound(SHAPE).build(),
                100_000);

        assertThat(found.convergence().settled()).isFalse();
    }

    @Test
    void aToothSeenToTurnLeavesItUnsettled() {
        Function<Money, Money> turning = x -> x.isLessThan(Money.of(5_000)) ? x : HIGH.minus(x);

        var stepped = SHAPE.toBuilder().stepJump(Money.CENT.toWorking()).build();
        var found = Optimum.lowestBounded(
                new Under(OptimumBoundedTest::vee, turning),
                OptimumBoundedTest::vee,
                Anchoring.builder()
                        .anchors(List.of(Money.of("6543.00")))
                        .within(Money.of("0.50").toWorking())
                        .build(),
                Optimum.Range.builder().low(Money.ZERO).high(HIGH).build(),
                Optimum.BoundedShapes.builder().value(stepped).bound(stepped).build(),
                100_000);

        assertThat(found.convergence().settled()).isFalse();
    }

    @Test
    void runOutItSaysHowMuchLowerTheOpenIntervalsCouldBe() {
        var found = Optimum.lowestBounded(
                new Under(OptimumBoundedTest::vee, _ -> Money.ZERO),
                OptimumBoundedTest::vee,
                Anchoring.builder().anchors(List.of(Money.of(5_000))).build(),
                Optimum.Range.builder().low(Money.ZERO).high(HIGH).build(),
                Optimum.BoundedShapes.builder().value(SHAPE).bound(SHAPE).build(),
                30);

        assertThat(found.convergence().missed()).isGreaterThan(Money.ZERO);
    }
    /** A floor onward rising with x from a dollar to the three, and a bound's shape twice as steep as f's. */
    @Test
    void aFloorVaryingWithXAndASteeperBoundShape() {
        Shape steeper = SHAPE.toBuilder().steepest(BigDecimal.TWO).build();
        for (Money anchor : List.of(Money.of("6543.00"), Money.of(5_000))) {
            var bounds = new Under(OptimumBoundedTest::vee, _ -> Money.ZERO);
            bounds.start = x -> Money.of(1)
                    .toWorking()
                    .plus(x.times(new BigDecimal("0.0002")))
                    .min(Money.of(3).toWorking());
            WorkingMoney within = Money.of("0.50").toWorking();

            var found = Optimum.lowestBounded(
                    bounds,
                    OptimumBoundedTest::vee,
                    Anchoring.builder().anchors(List.of(anchor)).within(within).build(),
                    Optimum.Range.builder().low(Money.ZERO).high(HIGH).build(),
                    Optimum.BoundedShapes.builder().value(SHAPE).bound(steeper).build(),
                    100_000);

            Money least = everyCent(OptimumBoundedTest::vee, TieOrder.SMALLEST_X);
            Money expected = vee(least).isLessThan(vee(anchor).minus(within)) ? least : anchor;
            assertThat(found.value()).as("anchored at %s", anchor).isEqualTo(expected);
            assertThat(found.convergence().missed()).isEqualTo(Money.ZERO);
        }
    }

    /**
     * {@code f} below its smooth bound by up to a margin at every third cent near its least (a choice flipping
     * between neighbouring units), its shape's noise taking half the margin: the least found as every cent has it.
     */
    @Test
    void aJumpUpToTheMarginIsBoundedByTheNoise() {
        WorkingMoney margin = Money.of("0.60").toWorking();
        Function<Money, WorkingMoney> jumping = x -> {
            long c = Cents.of(x);
            boolean jumps = c % 3 == 0 && c >= 650_000 && c <= 660_000;
            return jumps ? vee(x).minus(margin) : vee(x);
        };
        var bounds = new Under(x -> vee(x).minus(margin), _ -> Money.ZERO);
        Shape jumpy =
                SHAPE.toBuilder().noise(SHAPE.noise().plus(margin.dividedBy(2))).build();
        Money anchor = Money.of("6541.00");
        WorkingMoney within = SHAPE.noise().times(2).plus(margin);

        var found = Optimum.lowestBounded(
                bounds,
                jumping,
                Anchoring.builder().anchors(List.of(anchor)).within(within).build(),
                Optimum.Range.builder().low(Money.ZERO).high(HIGH).build(),
                Optimum.BoundedShapes.builder().value(jumpy).bound(SHAPE).build(),
                100_000);

        Money least = everyCent(jumping, TieOrder.SMALLEST_X);
        assertThat(jumping.apply(least)).isLessThan(jumping.apply(anchor).minus(within));
        assertThat(found.value()).isEqualTo(least);
        assertThat(found.convergence().missed()).isEqualTo(Money.ZERO);
    }

    /**
     * Run out anywhere, in the grid, a halving, a walk or working an interval's ends (a plateau at the target, so
     * the ends are worked), over ten dollars so every limit is tried: never an interval with an end unread, and
     * settled only on the value the whole search gives (a cent tied with it may be taken where the budget ran out
     * before the tie order was proved: what's missed is a value).
     */
    @Test
    void aLimitRunOutAnywhereSettlesOnlyOnTheAnswer() {
        record Run(Function<Money, WorkingMoney> f, Money low, Money high, Money anchor) {}
        var runs = List.of(
                new Run(_ -> Money.of(100).toWorking(), Money.ZERO, Money.of(10), Money.of("4.10")),
                new Run(OptimumBoundedTest::vee, Money.of("6538.21"), Money.of("6548.21"), Money.of("6541.00")));
        for (var run : runs) {
            var anchoring = Anchoring.builder().anchors(List.of(run.anchor())).build();
            var range = Optimum.Range.builder().low(run.low()).high(run.high()).build();
            var shapes =
                    Optimum.BoundedShapes.builder().value(SHAPE).bound(SHAPE).build();
            var whole = Optimum.lowestBounded(
                    new Under(run.f(), _ -> Money.ZERO), run.f(), anchoring, range, shapes, 100_000);
            assertThat(whole.convergence().settled()).isTrue();
            for (int limit = 1; limit <= whole.convergence().steps(); limit++) {
                var found = Optimum.lowestBounded(
                        new Under(run.f(), _ -> Money.ZERO), run.f(), anchoring, range, shapes, limit);
                if (found.convergence().settled()) {
                    assertThat(run.f().apply(found.value()))
                            .as("at %s evaluations", limit)
                            .isEqualTo(run.f().apply(whole.value()));
                }
            }
        }
    }
}
