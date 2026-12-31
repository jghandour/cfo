package com.jagsits.financial.common;

import static java.util.Objects.requireNonNull;

import java.util.function.BiFunction;
import java.util.function.Function;
import lombok.Builder;

/**
 * How an {@link OptimizingCalculator} chooses an election the request leaves out: the user's, named by the request and
 * in the response. How the choice is searched for follows from the election, never the user's.
 */
public sealed interface Policy<Q, R> {

    String name();

    /**
     * The request with the election set.
     *
     * @param evaluate the result of a request, the elections inside this one chosen for it
     */
    Q choose(Q request, Function<Q, R> evaluate);

    /** A stated rule that sets the election from the request, or from what filing it shows. */
    @Builder(toBuilder = true)
    record Rule<Q, R>(String name, BiFunction<Q, Function<Q, R>, Q> sets) implements Policy<Q, R> {

        public Rule {
            requireNonNull(name);
            requireNonNull(sets);
        }

        public static <Q, R> Rule<Q, R> of(String name, BiFunction<Q, Function<Q, R>, Q> sets) {
            return Rule.<Q, R>builder().name(name).sets(sets).build();
        }

        @Override
        public Q choose(Q request, Function<Q, R> evaluate) {
            return sets.apply(request, evaluate);
        }
    }
}
