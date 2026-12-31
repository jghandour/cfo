package com.jagsits.financial.planning.optimization;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
final class GridSearch implements SearchMethod {

    private final List<DecisionVariable> variables;

    @Override
    public void search(Trials trials) {
        var combinations = new ArrayList<List<Integer>>();
        combinations.add(List.of());
        for (var variable : variables) {
            var next = new ArrayList<List<Integer>>();
            for (var prefix : combinations) {
                for (int choice = 0; choice <= variable.size(); choice++) {
                    var combination = new ArrayList<>(prefix);
                    combination.add(choice);
                    next.add(combination);
                }
            }
            combinations = next;
        }
        trials.best(combinations);
    }

    @Override
    public boolean everyCombination() {
        return true;
    }

    @Override
    public long mostRuns() {
        return size(variables).longValueExact();
    }

    /**
     * Every combination of the variables' choices, each one's own among them: past a long with enough variables.
     */
    static BigInteger size(List<DecisionVariable> variables) {
        return variables.stream()
                .map(v -> BigInteger.valueOf(v.size() + 1L))
                .reduce(BigInteger.ONE, BigInteger::multiply);
    }
}
