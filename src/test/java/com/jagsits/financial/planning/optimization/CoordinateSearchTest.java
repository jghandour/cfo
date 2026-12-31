package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.IncomeTargetId;
import com.jagsits.financial.common.id.PersonId;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import java.util.function.UnaryOperator;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Direct tests of {@link CoordinateSearch}'s early-stop, settled-optimum, visited-trajectory, and effective-collapse
 * invariants.
 */
class CoordinateSearchTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("p1");
    private static final IncomeTargetId TARGET = IncomeTargetId.of("meltdown");

    @Test
    void stopsOnceRemainingVariablesLeaveCurrentUnchanged() {
        var vars = List.<DecisionVariable>of(
                PensionSplitShare.builder()
                        .fromId(ALEX)
                        .shares(List.of(Rate.of("0.5")))
                        .build(),
                IncomeFloor.builder()
                        .targetId(TARGET)
                        .floors(List.of(Money.of(1_000)))
                        .build());
        var search = new CoordinateSearch(vars, 1);
        var bestCalls = new AtomicInteger();
        var steps = recordingSteps(
                List.of(0, 0), UnaryOperator.identity(), c -> c.equals(List.of(1, 0)) ? 500 : 100, bestCalls);

        search.search(steps);

        // Sweep 0: var 0 moves (0,0) -> (1,0), var 1 stays at (1,0). All remaining variables (1) left (1,0) unchanged,
        // so sweep 1 is skipped (2 best() calls instead of 4).
        assertThat(bestCalls.get()).isEqualTo(2);
    }

    @Test
    void prunesSubsequentStartThatReachesSettledOptimum() {
        var vars = List.<DecisionVariable>of(
                PensionSplitShare.builder()
                        .fromId(ALEX)
                        .shares(List.of(Rate.of("0.25"), Rate.of("0.5")))
                        .build(),
                IncomeFloor.builder()
                        .targetId(TARGET)
                        .floors(List.of(Money.of(1_000), Money.of(2_000)))
                        .build());
        var search = new CoordinateSearch(vars, 3);
        var bestCalls = new AtomicInteger();
        // Global optimum at (1, 0) = 500; every other choice with var 0 = 1 scores 300; rest score 100.
        var steps = recordingSteps(
                List.of(0, 0),
                UnaryOperator.identity(),
                c -> {
                    if (c.equals(List.of(1, 0))) {
                        return 500;
                    }
                    return c.get(0) == 1 ? 300 : 100;
                },
                bestCalls);

        search.search(steps);

        // Start 0: 2 calls -> settles (1, 0).
        // Each random start: at most 2 calls (var 0 -> (1, f), var 1 -> (1, 0) in settled -> immediate stop, no sweep
        // 1).
        // Without settled pruning, each start reaching (1, 0) would also re-sweep var 0.
        assertThat(bestCalls.get()).isLessThanOrEqualTo(6);
    }

    @Test
    void prunesSubsequentStartThatReachesPreviouslyVisitedState() {
        // Two variables with sizes 2 and 2; a cycling score table is impossible under a strict total order, so test
        // that two starts visiting the same intermediate (variableIndex=0, choices=(1, 1)) share the rest of the path.
        var vars = List.<DecisionVariable>of(
                PensionSplitShare.builder()
                        .fromId(ALEX)
                        .shares(List.of(Rate.of("0.25"), Rate.of("0.5")))
                        .build(),
                IncomeFloor.builder()
                        .targetId(TARGET)
                        .floors(List.of(Money.of(1_000), Money.of(2_000)))
                        .build());
        // With starts=10 over 3x3=9 states, several random starts duplicate earlier starting states (0, c).
        var search = new CoordinateSearch(vars, 10);
        var bestCalls = new AtomicInteger();
        var steps = recordingSteps(List.of(0, 0), UnaryOperator.identity(), c -> c.get(0) * 10 + c.get(1), bestCalls);

        search.search(steps);

        // Start 0 settles (2, 2) in 2 calls; every other start reaches (2, 2) in <= 2 calls or prunes on entry.
        // Without visited+settled pruning, 10 starts x 4 calls = 40 calls.
        assertThat(bestCalls.get()).isLessThan(15);
    }

    @Test
    void resetsEvaluatedWhenEffectiveCollapsesAnotherCoordinate() {
        // Regression test for EstateFreeze + FreezePayout: when var 0 moves 1 -> 0, effective collapses var 1 from 2 ->
        // 0,
        // opening a new var-0 neighbourhood [(0, 0), (1, 0)] that was never evaluated before.
        var vars = List.<DecisionVariable>of(
                PensionSplitShare.builder()
                        .fromId(ALEX)
                        .shares(List.of(Rate.of("0.5")))
                        .build(),
                IncomeFloor.builder()
                        .targetId(TARGET)
                        .floors(List.of(Money.of(1_000), Money.of(2_000)))
                        .build());
        var search = new CoordinateSearch(vars, 1);
        var scores = Map.of(
                List.of(1, 2), 100,
                List.of(0, 0), 200,
                List.of(1, 0), 300,
                List.of(1, 1), 50);
        UnaryOperator<List<Integer>> effective = c -> c.get(0) == 0 ? List.of(0, 0) : c;
        var winner = new java.util.concurrent.atomic.AtomicReference<List<Integer>>();
        var bestCalls = new AtomicInteger();
        var steps = new CoordinateSearch.Steps() {
            @Override
            public List<Integer> plan() {
                return List.of(1, 2);
            }

            @Override
            public List<Integer> effective(List<Integer> choices) {
                return effective.apply(choices);
            }

            @Override
            public void run(List<Integer> choices) {}

            @Override
            public List<Integer> best(Collection<List<Integer>> candidates) {
                bestCalls.incrementAndGet();
                var chosen = candidates.stream()
                        .map(effective)
                        .distinct()
                        .max(Comparator.comparingInt(c -> scores.getOrDefault(c, 0)))
                        .orElseThrow();
                winner.set(chosen);
                return chosen;
            }
        };

        search.search(steps);

        // Sweep 0: var 0 moves (1, 2) -> (0, 0) (collapsing var 1: 2 -> 0, resetting evaluated to 0);
        //          var 1 stays at (0, 0) (evaluated=1 < 2, does NOT prematurely settle (0, 0));
        // Sweep 1: var 0 evaluates [(0, 0), (1, 0)] and finds (1, 0) = 300!
        assertThat(winner.get()).isEqualTo(List.of(1, 0));
        assertThat(bestCalls.get()).isEqualTo(4);
    }

    private static CoordinateSearch.Steps recordingSteps(
            List<Integer> plan,
            UnaryOperator<List<Integer>> effective,
            ToIntFunction<List<Integer>> score,
            AtomicInteger bestCalls) {
        Function<List<Integer>, List<Integer>> eff = effective;
        return new CoordinateSearch.Steps() {
            @Override
            public List<Integer> plan() {
                return plan;
            }

            @Override
            public List<Integer> effective(List<Integer> choices) {
                return eff.apply(choices);
            }

            @Override
            public void run(List<Integer> choices) {}

            @Override
            public List<Integer> best(Collection<List<Integer>> candidates) {
                bestCalls.incrementAndGet();
                return candidates.stream()
                        .map(eff)
                        .distinct()
                        .max(Comparator.comparingInt(score))
                        .orElseThrow();
            }
        };
    }
}
