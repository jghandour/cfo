package com.jagsits.financial.common.solver;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.solver.Optimum.Shape;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.TreeMap;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * {@link LeastUpTo}: never above the least of the function up to a cent, checked against every cent, from a search's
 * evaluations and from a sparse grid; at its evaluated cents, the least of their values.
 */
class LeastUpToTest implements WithAssertions {

    private static final Shape SHAPE = Shape.builder()
            .noise(WorkingMoney.of(new BigDecimal("0.10")))
            .steepest(BigDecimal.ONE)
            .floor(WorkingMoney.ZERO)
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
    void neverAboveTheLeastUpToAnyCentFromASearch() {
        Money most = Money.of(10_000);
        var values = new TreeMap<Money, WorkingMoney>();
        var solved = Optimum.lowest(
                x -> {
                    WorkingMoney v = tax(x);
                    values.put(x, v);
                    return v;
                },
                Money.ZERO,
                most,
                SHAPE,
                10_000);
        var envelope = LeastUpTo.of(values, SHAPE);

        assertEveryCent(envelope, most);
        assertThat(envelope.least()).isEqualTo(tax(solved.value()));
    }

    @Test
    void neverAboveTheLeastUpToAnyCentFromASparseGrid() {
        Money most = Money.of(10_000);
        var values = new TreeMap<Money, WorkingMoney>();
        for (Money x = Money.ZERO; !x.isGreaterThan(most); x = x.plus(Money.of("777.77"))) {
            values.put(x, tax(x));
        }
        values.put(most, tax(most));
        var envelope = LeastUpTo.of(values, SHAPE);

        assertEveryCent(envelope, most);
        values.forEach((x, v) -> assertThat(envelope.upTo(x)).isLessThanOrEqualTo(v));
    }

    /**
     * A V exactly as steep as the shape allows, its point between two sparse cents and a cent above it at every other
     * cent: the bound between them is exactly the slope's and the noise's, so a slope scaled wrong, the halving dropped or
     * the noise's two taken off fewer times puts it above the point.
     */
    @Test
    void theBoundBetweenTwoCentsIsNoHigherThanTheirDip() {
        var shape = Shape.builder()
                .noise(WorkingMoney.of(new BigDecimal("0.01")))
                .steepest(BigDecimal.ONE)
                .build();
        Money point = Money.of("500.00");
        Money low = Money.of("400.00");
        Money high = Money.of("600.00");
        var values = new TreeMap<Money, WorkingMoney>();
        values.put(low, vee(low, point));
        values.put(high, vee(high, point));
        var envelope = LeastUpTo.of(values, shape);

        assertThat(envelope.upTo(point)).isLessThanOrEqualTo(vee(point, point));
        assertThat(envelope.upTo(point))
                .isEqualTo(Money.of(100).toWorking().minus(WorkingMoney.of(new BigDecimal("0.01"))));
    }

    /** Two cents moving apart past the slope and noise: the premise fails, the floor alone bounds between, none refused. */
    @Test
    void aSlopePastTheShapeFallsToTheFloor() {
        var values = new TreeMap<Money, WorkingMoney>();
        values.put(Money.ZERO, Money.of(5_000).toWorking());
        values.put(Money.of(10), Money.of(100).toWorking());

        assertThat(LeastUpTo.of(values, SHAPE).upTo(Money.of(5))).isEqualTo(WorkingMoney.ZERO);
        assertThatIllegalStateException()
                .isThrownBy(
                        () -> LeastUpTo.of(values, SHAPE.toBuilder().floor(null).build()));
    }

    /** $100 plus a dollar a dollar from {@code point}, and a cent more anywhere but at it. */
    private static WorkingMoney vee(Money x, Money point) {
        Money noise = x.equals(point) ? Money.ZERO : Money.CENT;
        return Money.of(100).plus(x.minus(point).abs()).plus(noise).toWorking();
    }

    @Test
    void atLeastIsTheSameEverywhere() {
        var envelope = LeastUpTo.atLeast(Money.of(12).toWorking());

        assertThat(envelope.upTo(Money.of(5))).isEqualTo(Money.of(12).toWorking());
        assertThat(envelope.least()).isEqualTo(Money.of(12).toWorking());
    }

    @Test
    void refusesACentOutsideTheEvaluated() {
        var values = new TreeMap<Money, WorkingMoney>();
        values.put(Money.of(1), Money.of(3).toWorking());
        values.put(Money.of(2), Money.of(4).toWorking());
        var envelope = LeastUpTo.of(values, SHAPE);

        assertThatIllegalArgumentException().isThrownBy(() -> envelope.upTo(Money.ZERO));
        assertThatIllegalArgumentException().isThrownBy(() -> envelope.upTo(Money.of(3)));
    }

    private void assertEveryCent(LeastUpTo envelope, Money most) {
        WorkingMoney least = tax(Money.ZERO);
        for (Money x = Money.ZERO; !x.isGreaterThan(most); x = x.plus(Money.CENT)) {
            least = least.min(tax(x));
            assertThat(envelope.upTo(x)).as("up to %s", x).isLessThanOrEqualTo(least);
        }
    }
}
