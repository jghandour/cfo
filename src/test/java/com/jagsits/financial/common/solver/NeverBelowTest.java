package com.jagsits.financial.common.solver;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.solver.Optimum.Shape;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * {@link NeverBelow}: a level proved only where every cent is at or above it, checked against every cent; proved where
 * the least is above it by the bound's room; and what one ask proves serving the next.
 */
class NeverBelowTest implements WithAssertions {

    private static final Shape SHAPE = Shape.builder()
            .noise(WorkingMoney.of(new BigDecimal("0.10")))
            .steepest(BigDecimal.ONE)
            .build();

    /** A tax falling 40 cents a dollar to a V's point and rising 11.16 cents a dollar past it, written at the cent. */
    private static WorkingMoney tax(Money x) {
        Money point = Money.of("6543.21");
        BigDecimal rate = x.isLessThan(point) ? new BigDecimal("0.40") : new BigDecimal("0.1116");
        return Money.of(500)
                .plus(x.minus(point).abs().times(rate).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .toWorking();
    }

    @Test
    void provedOnlyWhereEveryCentIsAtOrAboveTheLevel() {
        Money high = Money.of(10_000);
        for (String level : new String[] {"499.99", "500.00", "500.01", "450", "300"}) {
            var proved = new NeverBelow(SHAPE)
                    .over(NeverBelowTest::tax, Money.ZERO, high, WorkingMoney.of(new BigDecimal(level)), 1_000_000);
            assertThat(proved)
                    .as("level %s", level)
                    .isEqualTo(new BigDecimal(level).compareTo(new BigDecimal(500)) <= 0);
        }
    }

    @Test
    void theLeastProvedIsAtTheLevelAndNeverAboveTheFunction() {
        Money end = Money.of(5_000);
        WorkingMoney level = tax(end).minus(Money.of("0.40").toWorking());
        var proofs = new NeverBelow(SHAPE);

        WorkingMoney least = proofs.leastOver(NeverBelowTest::tax, Money.ZERO, end, level, 100_000);

        assertThat(least).isNotNull();
        assertThat(least).isGreaterThanOrEqualTo(level).isLessThanOrEqualTo(tax(end));
        assertThat(proofs.leastOver(NeverBelowTest::tax, Money.ZERO, end, tax(end).plus(Money.CENT.toWorking()), 100))
                .isNull();
        assertThat(proofs.failed()).isFalse();
    }

    /** A flat function at the level less its noise walks every few cents; a floor of the range proves it unasked. */
    @Test
    void aFloorOfTheRangeProvesAFlatFunctionWithoutWalking() {
        var calls = new AtomicInteger();
        Function<Money, WorkingMoney> flat = _ -> {
            calls.incrementAndGet();
            return Money.of(500).toWorking();
        };
        WorkingMoney level = Money.of("499.90").toWorking();

        assertThat(new NeverBelow(SHAPE).leastOver(flat, Money.ZERO, Money.of(10_000), level, 1_000))
                .isNull();
        calls.set(0);
        assertThat(new NeverBelow(SHAPE)
                        .leastOver(
                                flat,
                                Money.ZERO,
                                Money.of(10_000),
                                level,
                                1_000,
                                Money.of(500).toWorking()))
                .isEqualTo(Money.of(500).toWorking());
        assertThat(calls.get()).isZero();
    }

    @Test
    void aRangeStoppingBeforeTheLeastIsProvedAtItsEnd() {
        Money end = Money.of(5_000);
        var proved = new NeverBelow(SHAPE);

        assertThat(proved.over(
                        NeverBelowTest::tax,
                        Money.ZERO,
                        end,
                        tax(end).minus(Money.of("0.40").toWorking()),
                        100_000))
                .isTrue();
        assertThat(proved.over(NeverBelowTest::tax, Money.ZERO, end, tax(end).plus(Money.CENT.toWorking()), 100_000))
                .isFalse();
    }

    @Test
    void whatOneAskProvesServesTheNext() {
        var asked = new AtomicInteger();
        Function<Money, WorkingMoney> counted = x -> {
            asked.incrementAndGet();
            return tax(x);
        };
        var proved = new NeverBelow(SHAPE);
        WorkingMoney level = WorkingMoney.of(new BigDecimal("499.60"));
        assertThat(proved.over(counted, Money.ZERO, Money.of(10_000), level, 100_000))
                .isTrue();
        int first = asked.get();

        assertThat(proved.over(counted, Money.ZERO, Money.of(10_000), level, 100_000))
                .isTrue();
        assertThat(asked.get()).isEqualTo(first);
        assertThat(proved.over(counted, Money.ZERO, Money.of("9999.99"), level, 100_000))
                .isTrue();
        assertThat(asked.get() - first).isLessThan(first / 10);
    }

    /**
     * A step of $50 at $50.00, far past the slope: every cent is at or above the level, but the step seen once, no bound
     * the shape gives holds, so nothing is proved, in that ask or the next, over a range the step isn't in.
     */
    @Test
    void aStepSeenSteeperThanTheShapeProvesNothingAfter() {
        Function<Money, WorkingMoney> stepped =
                x -> (x.isLessThan(Money.of(50)) ? Money.of(100) : Money.of(150)).toWorking();
        var proved = new NeverBelow(SHAPE);
        WorkingMoney level = WorkingMoney.of(new BigDecimal(99));

        assertThat(proved.over(stepped, Money.ZERO, Money.of(100), level, 100_000))
                .isFalse();
        assertThat(proved.over(stepped, Money.ZERO, Money.of(40), level, 100_000))
                .isFalse();
        assertThat(new NeverBelow(SHAPE).over(stepped, Money.ZERO, Money.of(40), level, 100_000))
                .isTrue();
    }

    @Test
    void runOutOfCentsItProvesNothing() {
        assertThat(new NeverBelow(SHAPE)
                        .over(
                                NeverBelowTest::tax,
                                Money.ZERO,
                                Money.of(10_000),
                                WorkingMoney.of(new BigDecimal("499.90")),
                                5))
                .isFalse();
    }
}
