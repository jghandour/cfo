package com.jagsits.financial.common.solver;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warning;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Which solvers' misses leave a year's books approximate (what makes a search's plan infeasible). A unit test because
 * no plan makes each solver stop short cleanly (RootTest says why for the fill).
 */
class SolverTest implements WithAssertions {

    private static final Year YEAR = Year.of(2030);

    @Test
    void paymentsThatDidNotSettleLeaveTheBooksApproximate() {
        assertThat(List.of(Solver.TAX, Solver.CORPORATE_TAX, Solver.WIND_UP, Solver.LOSS_YEAR_RATE, Solver.REFUND_KEPT))
                .allMatch(s -> Solver.leavesBooksApproximate(missed(s)));
    }

    @Test
    void aTargetMissedLeavesEveryAmountAsBooked() {
        assertThat(List.of(
                        Solver.FILL,
                        Solver.PENSION_SPLIT,
                        Solver.CAPITAL_DIVIDEND,
                        Solver.LOSS_CARRIED_BACK,
                        Solver.FOREIGN_TAX_DEDUCTION))
                .noneMatch(s -> Solver.leavesBooksApproximate(missed(s)))
                .allMatch(s -> Solver.isNotSettled(missed(s)));
    }

    @Test
    void anotherWarningIsNoSolvers() {
        var warning = Warning.of(YEAR, "SHORTFALL", List.of(), "Spending couldn't be fully paid.");

        assertThat(Solver.leavesBooksApproximate(warning)).isFalse();
    }

    @Test
    void aWarningIsOnlyItsOwnSolversMiss() {
        var rounds = Convergence.stoppedShort(Convergence.Measure.LAST_CHANGE, 30, Money.of(135));

        assertThatThrownBy(() -> Solver.FILL.notSettled(YEAR, List.of(), rounds))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static Warning missed(Solver solver) {
        return solver.notSettled(YEAR, List.of(), Convergence.stoppedShort(solver.measure(), 30, Money.of(135)));
    }
}
