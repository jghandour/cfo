package com.jagsits.financial.planning.optimization;

import static java.util.Comparator.*;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptimizationResponse.StressShortfall;
import com.jagsits.financial.planning.projection.ProjectionOutcome;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;
import lombok.Builder;

/**
 * @param belowMinimumEstate  left less after-tax estate than asked for
 * @param belowMinimumReserve kept less than asked for where it can draw it without tax, some year end
 * @param tables              what its runs read, the stress cases' too
 * @param extraSpending       the extra spending a year its plan was run with: the highest spending's answer, else zero
 */
@Builder(toBuilder = true)
record Trial(
        List<Integer> choices,
        ProjectionOutcome outcome,
        Money score,
        Money amount,
        Standing standing,
        boolean belowMinimumEstate,
        boolean belowMinimumReserve,
        List<StressShortfall> stressShortfalls,
        TablesUsed tables,
        Money extraSpending) {

    /**
     * Scores in the same whole dollar are ties: half-cent cut-offs make a goal step slightly.
     */
    private static final Money DOLLAR = Money.of(1);

    enum Standing {
        FEASIBLE,
        STRESS_PENDING,
        INFEASIBLE
    }

    static final Comparator<Trial> HIGHER_SCORE =
            comparing((Trial t) -> t.score().roundedTo(DOLLAR, RoundingMode.FLOOR), reverseOrder());

    /**
     * Performance only: standing then the goal's own order, without choice tie-breakers (so tied candidates neither
     * dominate one another nor hide tied goal winners).
     */
    static Comparator<Trial> byPerformance(Goal goal) {
        return comparing(Trial::standing).thenComparing(goal.order());
    }

    /**
     * Best first: feasible ones, then those whose stress cases were skipped, then by the goal; a tie goes to the fewer
     * changes from the plan, then the earlier choices listed, so the plan's own wins a tie.
     */
    static Comparator<Trial> bestFirst(Goal goal) {
        return comparing(Trial::standing).thenComparing(byGoal(goal));
    }

    /**
     * The order stress cases are run in: as bestFirst, a plan not yet run under them taken as passing.
     */
    static Comparator<Trial> stressFirst(Goal goal) {
        return comparing((Trial t) -> t.standing() == Standing.INFEASIBLE).thenComparing(byGoal(goal));
    }

    private static Comparator<Trial> byGoal(Goal goal) {
        return goal.order().thenComparingLong(Trial::changes).thenComparing(Trial::choices, Trial::lexicographic);
    }

    Trial {
        choices = List.copyOf(choices);
        requireNonNull(outcome);
        requireNonNull(score);
        requireNonNull(amount);
        requireNonNull(standing);
        stressShortfalls = List.copyOf(stressShortfalls);
        requireNonNull(tables);
        requireNonNull(extraSpending);
    }

    private long changes() {
        return choices.stream().filter(c -> c != 0).count();
    }

    boolean feasible() {
        return standing == Standing.FEASIBLE;
    }

    boolean stressSkipped() {
        return standing == Standing.STRESS_PENDING;
    }

    private static int lexicographic(List<Integer> a, List<Integer> b) {
        for (int i = 0; i < a.size(); i++) {
            int c = Integer.compare(a.get(i), b.get(i));
            if (c != 0) {
                return c;
            }
        }
        return 0;
    }
}
