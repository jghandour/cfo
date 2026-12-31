package com.jagsits.financial.planning.optimization;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.solver.Unimodal;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The listed values' search, then each stepped variable in turn (the others as the best has them): a Fibonacci search
 * (golden-section on whole steps) over the multiples of its step between the best value's neighbours on its line (the
 * values listed and the plan's own). The listed values are where the goal turns (a band's top, the OAS recovery
 * threshold), so between two of them it's taken to rise to one best and fall: where it doesn't, the search settles on a
 * local best, never below the best listed, which the runs keep.
 */
@RequiredArgsConstructor
final class SteppedSearch implements SearchMethod {

    private final SearchMethod listed;
    private final List<DecisionVariable> variables;
    private final ProjectionRequest plan;

    static boolean anyStepped(List<DecisionVariable> variables) {
        return variables.stream().anyMatch(v -> v.findStepped().isPresent());
    }

    @Override
    public void search(Trials trials) {
        listed.search(trials);
        for (int i = 0; i < variables.size(); i++) {
            int at = i;
            variables.get(i).findStepped().ifPresent(variable -> refine(trials, at, variable, variable.getStep()));
        }
    }

    @Override
    public boolean everyCombination() {
        return listed.everyCombination();
    }

    /**
     * The listed search's, and for each stepped variable the most its search can run in the widest bracket: the
     * Fibonacci search's probes and the bracket's ends and middle.
     */
    @Override
    public long mostRuns() {
        return listed.mostRuns()
                + variables.stream()
                        .flatMap(v -> v.findStepped().stream())
                        .mapToLong(v -> mostRuns(v, v.getStep()))
                        .sum();
    }

    private long mostRuns(SteppedVariable variable, BigDecimal step) {
        var positions = new ArrayList<>(line(variable).keySet());
        long widest = 0;
        for (int p = 0; p < positions.size(); p++) {
            var below = p == 0 ? null : positions.get(p - 1);
            var above = p == positions.size() - 1 ? null : positions.get(p + 1);
            widest = Math.max(
                    widest, bracket(positions.get(p), below, above, step).points());
        }
        return widest < 3 ? 0 : Unimodal.fibonacciIndex(widest - 1) + 2;
    }

    private void refine(Trials trials, int i, SteppedVariable variable, BigDecimal step) {
        var best = trials.ranked().getFirst();
        int choice = best.choices().get(i);
        var line = line(variable);
        var here = variable.position(plan, choice);
        if (here.isEmpty()) {
            return;
        }
        var bracket = bracket(here.get(), line.lowerKey(here.get()), line.higherKey(here.get()), step);
        if (bracket.points() < 3) {
            return;
        }
        var points = new AbstractList<List<Integer>>() {
            @Override
            public List<Integer> get(int index) {
                var choices = new ArrayList<>(best.choices());
                choices.set(i, bracket.choice(index, variable, line, choice));
                return choices;
            }

            @Override
            public int size() {
                return Math.toIntExact(bracket.points());
            }
        };
        // Taken to rise to one best and fall: narrowed to three, then the best of those, one new plan a step.
        trials.best(Unimodal.window(points, trials::ranksAbove));
    }

    /** The positions of the plan's own and the values listed, each the first choice there. */
    private NavigableMap<BigDecimal, Integer> line(SteppedVariable variable) {
        var line = new TreeMap<BigDecimal, Integer>();
        for (int choice = 0; choice <= variable.size(); choice++) {
            int c = choice;
            variable.position(plan, choice).ifPresent(p -> line.putIfAbsent(p, c));
        }
        return line;
    }

    private static Bracket bracket(
            BigDecimal here, @Nullable BigDecimal below, @Nullable BigDecimal above, BigDecimal step) {
        return Bracket.builder().below(below).here(here).above(above).step(step).build();
    }

    /**
     * From the neighbour below (if any), the multiples of the step up to {@code here}, {@code here}, the multiples up to
     * the neighbour above, and it (if any), in order.
     */
    @Builder(toBuilder = true)
    private record Bracket(
            @Nullable BigDecimal below,
            BigDecimal here,
            @Nullable BigDecimal above,
            BigDecimal step) {

        private Bracket {
            requireNonNull(here);
            requireNonNull(step);
        }

        long points() {
            return (below == null ? 0 : 1) + lowerMultiples() + 1 + upperMultiples() + (above == null ? 0 : 1);
        }

        int choice(int index, SteppedVariable variable, Map<BigDecimal, Integer> line, int hereChoice) {
            long at = index;
            if (below != null) {
                if (at == 0) {
                    return getRequired(line, below);
                }
                at--;
                if (at < lowerMultiples()) {
                    return variable.stepped(firstAbove(below) + at);
                }
                at -= lowerMultiples();
            }
            if (at == 0) {
                return hereChoice;
            }
            at--;
            if (at < upperMultiples() || above == null) {
                return variable.stepped(firstAbove(here) + at);
            }
            return getRequired(line, above);
        }

        private long lowerMultiples() {
            return below == null ? 0 : between(below, here);
        }

        private long upperMultiples() {
            return above == null ? 0 : between(here, above);
        }

        /** The multiples of the step strictly between. */
        private long between(BigDecimal low, BigDecimal high) {
            return Math.max(0, lastBelow(high) - firstAbove(low) + 1);
        }

        private long firstAbove(BigDecimal value) {
            return value.divide(step, 0, RoundingMode.FLOOR).longValueExact() + 1;
        }

        private long lastBelow(BigDecimal value) {
            return value.divide(step, 0, RoundingMode.CEILING).longValueExact() - 1;
        }
    }
}
