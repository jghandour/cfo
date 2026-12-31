package com.jagsits.financial.common;

import static java.util.Objects.requireNonNull;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A pure calculator with the elections it takes chosen where the request leaves them out, each by its policy. The
 * elections interact, so they're nested in a declared order: each is chosen around those before it, every result its
 * policy reads having them chosen again for it. An election that moves nothing the others read comes after them: held
 * at a neutral value while they're chosen, then chosen once from the filing they settle. A request giving every
 * election is one pure call.
 */
public final class OptimizingCalculator<Q, R> {

    private final Function<Elected<Q>, R> pure;
    private final Function<Elected<Q>, R> searchPure;
    private final List<Step<Q, R>> steps;
    private final List<After<Q, R>> after;
    private final List<Election<Q>> elections;

    /** @param steps innermost first */
    public OptimizingCalculator(Function<Elected<Q>, R> pure, List<Step<Q, R>> steps) {
        this(pure, pure, steps, List.of());
    }

    /**
     * @param steps innermost first
     * @param after in the order chosen, once {@code steps} are
     */
    public OptimizingCalculator(Function<Elected<Q>, R> pure, List<Step<Q, R>> steps, List<After<Q, R>> after) {
        this(pure, pure, steps, after);
    }

    /**
     * @param pure       for {@code after} and the final response
     * @param searchPure for intermediate evaluations during {@code steps} (may omit fields only {@code after} or the
     *                   final response read)
     * @param steps      innermost first
     * @param after      in the order chosen, once {@code steps} are
     */
    public OptimizingCalculator(
            Function<Elected<Q>, R> pure,
            Function<Elected<Q>, R> searchPure,
            List<Step<Q, R>> steps,
            List<After<Q, R>> after) {
        this.pure = pure;
        this.searchPure = searchPure;
        this.steps = List.copyOf(steps);
        this.after = List.copyOf(after);
        var all = new ArrayList<Election<Q>>();
        this.steps.forEach(step -> all.add(step.election()));
        this.after.forEach(a -> all.add(a.election()));
        this.elections = List.copyOf(all);
    }

    public Optimized<Q, R> calculate(Q request) {
        var left = after.stream().filter(a -> !a.election().given(request)).toList();
        Q held = request;
        for (var a : left) {
            held = a.neutral().apply(held);
        }
        Q set = chosen(steps.size(), held);
        for (var a : left) {
            set = a.policy().choose(set, q -> pure.apply(Elected.of(q, elections)));
        }
        var complete = Elected.of(set, elections);
        var chosen = new ArrayList<Chosen<Q>>();
        steps.forEach(step -> chosen.add(chosen(step.election(), step.policy(), request)));
        after.forEach(a -> chosen.add(chosen(a.election(), a.policy(), request)));
        return Optimized.<Q, R>builder()
                .request(complete)
                .result(pure.apply(complete))
                .elections(chosen)
                .build();
    }

    private static <Q, R> Chosen<Q> chosen(Election<Q> election, Policy<Q, R> policy, Q request) {
        return Chosen.<Q>builder()
                .election(election)
                .policy(election.given(request) ? null : policy.name())
                .build();
    }

    /** The request with the first {@code inner} steps' elections chosen, the outermost first. */
    private Q chosen(int inner, Q request) {
        if (inner == 0) {
            return request;
        }
        var step = steps.get(inner - 1);
        var set = step.election().given(request)
                ? request
                : step.policy().choose(request, candidate -> evaluated(inner - 1, candidate));
        return chosen(inner - 1, set);
    }

    private R evaluated(int inner, Q request) {
        return searchPure.apply(Elected.of(chosen(inner, request), elections));
    }

    @Builder(toBuilder = true)
    public record Step<Q, R>(Election<Q> election, Policy<Q, R> policy) {

        public Step {
            requireNonNull(election);
            requireNonNull(policy);
        }

        public static <Q, R> Step<Q, R> of(Election<Q> election, Policy<Q, R> policy) {
            return Step.<Q, R>builder().election(election).policy(policy).build();
        }
    }

    /**
     * An election chosen after the steps, since it moves nothing they read.
     *
     * @param neutral the request with the election set where it's left out to a value the steps' evaluations file with
     * @param policy  given the request with the steps' elections chosen, the election still at its neutral value
     */
    @Builder(toBuilder = true)
    public record After<Q, R>(Election<Q> election, UnaryOperator<Q> neutral, Policy<Q, R> policy) {

        public After {
            requireNonNull(election);
            requireNonNull(neutral);
            requireNonNull(policy);
        }

        public static <Q, R> After<Q, R> of(Election<Q> election, UnaryOperator<Q> neutral, Policy<Q, R> policy) {
            return After.<Q, R>builder()
                    .election(election)
                    .neutral(neutral)
                    .policy(policy)
                    .build();
        }
    }

    /**
     * An election as the calculation left it.
     *
     * @param policy the one that chose it; empty where the request gave it
     */
    @Builder(toBuilder = true)
    public record Chosen<Q>(Election<Q> election, @Nullable String policy) {

        public Chosen {
            requireNonNull(election);
        }
    }

    @Builder(toBuilder = true)
    public record Optimized<Q, R>(Elected<Q> request, R result, List<Chosen<Q>> elections) {

        public Optimized {
            requireNonNull(request);
            requireNonNull(result);
            elections = List.copyOf(elections);
        }
    }
}
