package com.jagsits.financial.common.solver;

import com.jagsits.financial.common.solver.Convergence.Measure;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** The best of a short list of values: every one tried, each value evaluated once however often it's listed. */
public final class Choice {

    private Choice() {}

    /**
     * The value whose objective is least, a tie going to the first in {@code tieOrder}.
     *
     * @param values not empty
     */
    public static <T, V extends Comparable<? super V>> Solved<T> best(
            List<T> values, Function<? super T, V> objective, Comparator<? super T> tieOrder) {
        if (values.isEmpty()) {
            throw new IllegalArgumentException("A choice needs a value to choose");
        }
        Map<T, V> evaluated = new LinkedHashMap<>();
        values.forEach(value -> evaluated.computeIfAbsent(value, objective));
        var best = evaluated.entrySet().stream()
                .min(Map.Entry.<T, V>comparingByValue().thenComparing(Map.Entry.comparingByKey(tieOrder)))
                .orElseThrow()
                .getKey();
        return Solved.of(best, Convergence.settledIn(Measure.EVERY_VALUE, evaluated.size(), evaluated.size()));
    }
}
