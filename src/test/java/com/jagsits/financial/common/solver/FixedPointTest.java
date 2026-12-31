package com.jagsits.financial.common.solver;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Rounds that settle and rounds that run out. A unit test because no plan runs out of rounds: running out needs rounds
 * chosen not to settle.
 */
class FixedPointTest implements WithAssertions {

    @Test
    void settlesOnTheRoundThatChangesNothing() {
        // Each round pays a tenth of what's left of 1,000, at the cent; settles on the first round whose tenth rounds
        // to
        // nothing, what's left 4 cents or less.
        var solved = FixedPoint.run(
                Money.of(1_000),
                100,
                left -> FixedPoint.Round.of(
                        left.minus(left.dividedBy(10).toMoney(Precision.CENTS, RoundingMode.HALF_UP)),
                        left.dividedBy(10).toMoney(Precision.CENTS, RoundingMode.HALF_UP)));

        assertThat(solved.convergence().settled()).isTrue();
        assertThat(solved.convergence().steps()).isEqualTo(94);
        assertThat(solved.convergence().missed()).isEqualTo(Money.ZERO);
    }

    @Test
    void runOutReportsWhatTheLastRoundStillChanged() {
        // A ping-pong between 0 and 1 that never settles.
        var solved = FixedPoint.run(
                Money.ZERO, 5, last -> FixedPoint.Round.of(Money.of(1).minus(last), Money.of(1)));

        assertThat(solved.value()).isEqualTo(Money.of(1));
        assertThat(solved.convergence())
                .isEqualTo(Convergence.stoppedShort(Convergence.Measure.LAST_CHANGE, 5, Money.of(1)));
        assertThat(Solver.TAX.notSettled(Year.of(2030), List.of(), solved.convergence()))
                .satisfies(w -> {
                    assertThat(w.code()).isEqualTo("TAX_NOT_SETTLED");
                    assertThat(w.amount()).isEqualTo(Money.of(1));
                    assertThat(Solver.isNotSettled(w)).isTrue();
                });
    }
}
