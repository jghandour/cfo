package com.jagsits.financial.common.solver;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.solver.Convergence.Measure;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import lombok.Builder;

/**
 * Rounds until one finds nothing to change: each round takes the last one's value, runs with it what differs from what
 * ran before, and returns its own value and how much changed; it settles on a round that changes nothing, with
 * that round's value. Run out of rounds, {@code missed} is what the last one still changed.
 */
public final class FixedPoint {

    private FixedPoint() {}

    @Builder(toBuilder = true)
    public record Round<T>(T value, Money changed) {

        public Round {
            requireNonNull(value);
            requireNonNull(changed);
        }

        public static <T> Round<T> of(T value, Money changed) {
            return Round.<T>builder().value(value).changed(changed).build();
        }

        /**
         * A round whose figures are compared whole, to the cent, not by an amount ({@link FixedPoint#exactly}): one that
         * found what it ran with changed nothing, any other a cent, the least there is.
         */
        public static <T> Round<T> ofSame(T value, boolean same) {
            return of(value, same ? Money.ZERO : Money.CENT);
        }
    }

    public static <T> Solved<T> run(T start, int limit, Function<T, Round<T>> round) {
        return run(start, limit, round, Measure.LAST_CHANGE);
    }

    /**
     * Rounds until one changes nothing: for a figure the law fixes exactly.
     */
    public static <T> Solved<T> exactly(T start, int limit, Function<T, Round<T>> round) {
        return run(start, limit, round, Measure.NO_CHANGE);
    }

    private static <T> Solved<T> run(T start, int limit, Function<T, Round<T>> round, Measure measure) {
        T value = start;
        Money changed = Money.ZERO;
        boolean detectCycles = measure == Measure.NO_CHANGE && limit > 2;
        List<T> visited = null;
        List<Money> changes = null;
        Map<T, Integer> indexByValue = null;
        T first = start;
        Money firstChanged = Money.ZERO;
        for (int i = 1; i <= limit; i++) {
            var next = round.apply(value);
            value = next.value();
            changed = next.changed();
            if (measure.settles(changed)) {
                return Solved.of(value, Convergence.settledIn(measure, i, limit));
            }
            if (detectCycles) {
                if (i == 1) {
                    if (value.equals(start)) {
                        return Solved.of(start, Convergence.stoppedShort(measure, limit, changed));
                    }
                    first = value;
                    firstChanged = changed;
                } else {
                    if (visited == null || changes == null || indexByValue == null) {
                        visited = new ArrayList<>();
                        changes = new ArrayList<>();
                        indexByValue = new HashMap<>();
                        visited.add(start);
                        changes.add(Money.ZERO);
                        indexByValue.put(start, 0);
                        visited.add(first);
                        changes.add(firstChanged);
                        indexByValue.put(first, 1);
                    }
                    Integer prior = indexByValue.get(value);
                    if (prior != null) {
                        int cycleLen = visited.size() - prior;
                        int atLimit = prior + ((limit - prior) % cycleLen);
                        Money missedAtLimit = atLimit == prior ? changed : changes.get(atLimit);
                        return Solved.of(visited.get(atLimit), Convergence.stoppedShort(measure, limit, missedAtLimit));
                    }
                    indexByValue.put(value, visited.size());
                    visited.add(value);
                    changes.add(changed);
                }
            }
        }
        return Solved.of(value, Convergence.stoppedShort(measure, limit, changed));
    }
}
