package com.jagsits.financial.planning.optimization;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Futures;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.planning.optimization.DecisionVariable.Variant;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptimizationResponse.StressShortfall;
import com.jagsits.financial.planning.projection.PreparedPlans;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionOutcome;
import com.jagsits.financial.planning.projection.RunInputs;
import com.jagsits.financial.planning.simulation.StressEngine;
import com.jagsits.financial.planning.stress.StressCase;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.core.task.AsyncTaskExecutor;

/**
 * A search's runs of a candidate's plan: on its own, then under each stress case, held to the least estate and reserve
 * asked for. The runs made for one candidate go in parallel, each checking as it starts whether the search has stopped.
 */
@RequiredArgsConstructor
final class Evaluation {

    private final ProjectionEngine projections;
    private final StressEngine stress;
    private final AsyncTaskExecutor parallelRuns;
    private final List<StressCase> stressCases;
    /**
     * The least after-tax estate (real) a feasible plan leaves; none: any.
     */
    private final @Nullable Money minimumEstate;
    /**
     * The least the household keeps where it can draw it without tax, every year end (real); none: any.
     */
    private final @Nullable Money minimumReserve;

    private final SearchControl control;
    /**
     * The plan as given's choices, every variable's 0: its evaluation runs to the end, stopped or not.
     */
    private final List<Integer> asGiven;

    private final PreparedPlans prepared;
    /** What every run's law changes start from (a law sweep's point), a stress case's laid over it. */
    private final LawChanges law;

    /** The shares-at-death objective aligned with the search's goal. */
    private final RunInputs.EstateObjective estateObjective;

    boolean isAsGiven(List<Integer> choices) {
        return choices.equals(asGiven);
    }

    /**
     * A stopped search runs nothing more but the plan as given's evaluation, always among its results: each run made
     * for a candidate (its projection, a spending guess, a stress case) checks, as it starts, whose evaluation it's in.
     */
    void checkStopped(List<Integer> choices) {
        if (control.isStopped() && !isAsGiven(choices)) {
            throw new SearchStopped();
        }
    }

    <T> CompletableFuture<T> submit(List<Integer> choices, Supplier<T> run) {
        return parallelRuns.submitCompletable(() -> {
            checkStopped(choices);
            return run.get();
        });
    }

    Run alone(Variant variant) {
        var outcome = outcome(variant, RunInputs.PLAN);
        boolean belowEstate = belowMinimumEstate(outcome);
        boolean belowReserve = belowMinimumReserve(outcome);
        return Run.builder()
                .outcome(outcome)
                .shortfalls(List.of())
                .stressSkipped(!stressCases.isEmpty() && feasible(outcome) && !belowEstate && !belowReserve)
                .belowMinimumEstate(belowEstate)
                .belowMinimumReserve(belowReserve)
                .tables(outcome.tables())
                .build();
    }

    Run underStress(List<Integer> choices, Variant variant) {
        return underStress(choices, variant, outcome(variant, RunInputs.PLAN));
    }

    Run underStress(List<Integer> choices, Variant variant, ProjectionOutcome outcome) {
        var shortfalls = new ArrayList<StressShortfall>();
        var tables = outcome.tables();
        boolean belowEstate = belowMinimumEstate(outcome);
        boolean belowReserve = belowMinimumReserve(outcome);
        if (feasible(outcome) && !belowEstate && !belowReserve) {
            // A stress case follows the variant's calendar (an early death counts from the retirement it decided).
            var stressRuns = stress.runs(variant.decided(), variant.startYear(), stressCases);
            var stressed = Futures.joinAll(stressRuns.stream()
                    .map(r -> submit(choices, () -> outcome(variant, r.inputs())))
                    .toList());
            for (int i = 0; i < stressRuns.size(); i++) {
                var run = stressRuns.get(i).run();
                var stressedOutcome = stressed.get(i);
                tables = tables.plus(run.tables()).plus(stressedOutcome.tables());
                var firstShortfall = stressedOutcome.findFirstFailureYear();
                if (firstShortfall.isPresent()) {
                    shortfalls.add(StressShortfall.builder()
                            .stressCase(stressRuns.get(i).stressCase())
                            .personId(run.personId())
                            .startYear(run.startYear())
                            .firstShortfallYear(firstShortfall.get())
                            .build());
                }
            }
        }
        return Run.builder()
                .outcome(outcome)
                .shortfalls(shortfalls)
                .stressSkipped(false)
                .belowMinimumEstate(belowEstate)
                .belowMinimumReserve(belowReserve)
                .tables(tables)
                .build();
    }

    StressEngine.CaseOutcomes outcomes(Variant variant, ProjectionOutcome against, List<StressCase> cases) {
        return stress.outcomes(
                variant.decided(), variant.startYear(), cases, against, inputs -> outcome(variant, inputs));
    }

    private ProjectionOutcome outcome(Variant variant, RunInputs inputs) {
        return projections.outcome(
                variant.plan(),
                inputs.toBuilder()
                        .decisions(variant.decisions())
                        .plans(prepared)
                        .lawChanges(law.then(inputs.lawChanges()))
                        .estateObjective(estateObjective)
                        .build());
    }

    private boolean belowMinimumEstate(ProjectionOutcome outcome) {
        Money estate = outcome.end().real().afterTaxEstate();
        return minimumEstate != null && (estate == null || minimumEstate.isGreaterThan(estate));
    }

    private boolean belowMinimumReserve(ProjectionOutcome outcome) {
        return minimumReserve != null && minimumReserve.isGreaterThan(outcome.lowestReserve());
    }

    /**
     * Paid everything, the household and its corporations, its books settled: a fill or pension split short of its
     * target leaves every amount as booked.
     */
    private static boolean feasible(ProjectionOutcome outcome) {
        return outcome.findFirstFailureYear().isEmpty();
    }

    /**
     * @param stressSkipped       feasible on its own, its stress cases not run
     * @param belowMinimumEstate  left less after-tax estate than asked for
     * @param belowMinimumReserve kept less than asked for where it can draw it without tax, some year end
     */
    @Builder(toBuilder = true)
    record Run(
            ProjectionOutcome outcome,
            List<StressShortfall> shortfalls,
            boolean stressSkipped,
            boolean belowMinimumEstate,
            boolean belowMinimumReserve,
            TablesUsed tables) {

        Run {
            requireNonNull(outcome);
            shortfalls = List.copyOf(shortfalls);
            requireNonNull(tables);
        }

        boolean feasible() {
            return Evaluation.feasible(outcome)
                    && !stressSkipped
                    && shortfalls.isEmpty()
                    && !belowMinimumEstate
                    && !belowMinimumReserve;
        }

        /**
         * The candidate it's a run of, scored for the goal; {@code tables}: what its other runs read (a spending
         * guess's).
         */
        Trial trial(Goal goal, List<Integer> choices, Money extraSpending, TablesUsed tables) {
            return Trial.builder()
                    .choices(choices)
                    .outcome(outcome)
                    .score(goal.score(outcome, extraSpending))
                    .amount(goal.amount(outcome, extraSpending))
                    .standing(
                            stressSkipped
                                    ? Trial.Standing.STRESS_PENDING
                                    : feasible() ? Trial.Standing.FEASIBLE : Trial.Standing.INFEASIBLE)
                    .belowMinimumEstate(belowMinimumEstate)
                    .belowMinimumReserve(belowMinimumReserve)
                    .stressShortfalls(shortfalls)
                    .tables(tables.plus(this.tables))
                    .extraSpending(extraSpending)
                    .build();
        }
    }
}
