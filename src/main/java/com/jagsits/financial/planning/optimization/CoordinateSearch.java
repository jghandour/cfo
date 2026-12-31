package com.jagsits.financial.planning.optimization;

import static java.util.Collections.nCopies;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * From the plan as given, one variable at a time: each of its choices with the others held, keeping the best; sweeps
 * over the variables until one changes nothing. It finds a choice no single change improves, which interacting
 * variables can keep from the best overall, so it can start again from other choices: each a random one, drawn from a
 * fixed seed (the same request, the same starts), and from each choice of a variable that starts searches (each named
 * strategy), the others the plan's; the best of all the runs wins.
 */
@RequiredArgsConstructor
final class CoordinateSearch implements SearchMethod {

    private static final int MAX_SWEEPS = 5;
    private static final long SEED = 74;

    private final List<DecisionVariable> variables;
    private final int starts;

    @Override
    public void search(Trials trials) {
        search(new Steps() {
            @Override
            public List<Integer> plan() {
                return trials.plan();
            }

            @Override
            public List<Integer> effective(List<Integer> choices) {
                return trials.effective(choices);
            }

            @Override
            public void run(List<Integer> choices) {
                trials.run(choices);
            }

            @Override
            public List<Integer> best(Collection<List<Integer>> candidates) {
                return trials.best(candidates).choices();
            }
        });
    }

    void search(Steps steps) {
        var random = new Random(SEED);
        var visited = new HashMap<SweepState, Integer>();
        var settled = new HashSet<List<Integer>>();
        descend(steps, steps.plan(), visited, settled);
        for (var from : variableStarts()) {
            descend(steps, from, visited, settled);
        }
        for (int start = 1; start < starts; start++) {
            var choices = new ArrayList<Integer>();
            for (var variable : variables) {
                choices.add(random.nextInt(variable.size() + 1));
            }
            descend(steps, choices, visited, settled);
        }
    }

    @Override
    public boolean everyCombination() {
        return false;
    }

    @Override
    public long mostRuns() {
        long perStart = 1
                + (long) MAX_SWEEPS
                        * variables.stream().mapToLong(DecisionVariable::size).sum();
        return GridSearch.size(variables)
                .min(BigInteger.valueOf((starts + variableStarts().size()) * perStart))
                .longValueExact();
    }

    private List<List<Integer>> variableStarts() {
        var from = new ArrayList<List<Integer>>();
        for (int i = 0; i < variables.size(); i++) {
            if (variables.get(i).startsSearches()) {
                for (int choice = 1; choice <= variables.get(i).size(); choice++) {
                    var choices = new ArrayList<>(nCopies(variables.size(), 0));
                    choices.set(i, choice);
                    from.add(choices);
                }
            }
        }
        return from;
    }

    private void descend(
            Steps steps, List<Integer> from, Map<SweepState, Integer> visited, Set<List<Integer>> settled) {
        if (variables.isEmpty()) {
            steps.run(from);
            return;
        }
        List<Integer> current = steps.effective(from);
        if (settled.contains(current)) {
            return;
        }
        int totalSteps = MAX_SWEEPS * variables.size();
        int evaluated = 0;
        int unchanged = 0;
        for (int sweep = 0; sweep < MAX_SWEEPS; sweep++) {
            for (int i = 0; i < variables.size(); i++) {
                int remaining = totalSteps - sweep * variables.size() - i;
                var state =
                        SweepState.builder().variableIndex(i).choices(current).build();
                Integer explored = visited.get(state);
                if (explored != null && explored >= remaining) {
                    return;
                }
                visited.put(state, remaining);
                var candidates = new ArrayList<List<Integer>>();
                for (int choice = 0; choice <= variables.get(i).size(); choice++) {
                    var choices = new ArrayList<>(current);
                    choices.set(i, choice);
                    candidates.add(choices);
                }
                var next = steps.best(candidates);
                if (next.equals(current)) {
                    evaluated++;
                    unchanged++;
                } else {
                    boolean onlyCurrentChanged = differsOnlyAt(current, next, i);
                    current = next;
                    unchanged = 0;
                    // If DecisionVariable.effective collapsed another coordinate j != i, variable i's neighbourhood
                    // changed too, so all variables must be verified around the new point before declaring it settled.
                    evaluated = onlyCurrentChanged ? evaluated + 1 : 0;
                    if (settled.contains(current)) {
                        return;
                    }
                }
                if (evaluated >= variables.size() && unchanged >= variables.size() - 1) {
                    settled.add(current);
                    return;
                }
            }
        }
    }

    private static boolean differsOnlyAt(List<Integer> a, List<Integer> b, int index) {
        for (int j = 0; j < a.size(); j++) {
            if (j != index && !a.get(j).equals(b.get(j))) {
                return false;
            }
        }
        return true;
    }

    interface Steps {
        List<Integer> plan();

        List<Integer> effective(List<Integer> choices);

        void run(List<Integer> choices);

        List<Integer> best(Collection<List<Integer>> candidates);
    }

    @Builder(toBuilder = true)
    private record SweepState(int variableIndex, List<Integer> choices) {

        private SweepState {
            choices = List.copyOf(choices);
        }
    }
}
