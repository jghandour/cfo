package com.jagsits.financial.common;

import com.jagsits.financial.common.solver.Choice;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import lombok.Builder;
import lombok.With;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * A toy calculator with two elections, b set by a rule from a, and a chosen around it as the least result: the nesting,
 * the pure calls, and what the response says was chosen.
 */
class OptimizingCalculatorTest implements WithAssertions {

    @With
    @Builder(toBuilder = true)
    record Request(@Nullable Integer a, @Nullable Integer b) {}

    private static final Election<Request> A = election("a", r -> r.a() != null);
    private static final Election<Request> B = election("b", r -> r.b() != null);

    private final List<Request> filed = new ArrayList<>();

    private final OptimizingCalculator<Request, Integer> calculator = new OptimizingCalculator<>(
            elected -> {
                var request = elected.request();
                filed.add(request);
                return requireValue(request.a()) * requireValue(request.b()) + Math.abs(requireValue(request.a()) - 3);
            },
            List.of(
                    OptimizingCalculator.Step.of(
                            B, Policy.Rule.of("TEN_LESS_A", (r, evaluate) -> r.withB(10 - requireValue(r.a())))),
                    OptimizingCalculator.Step.of(
                            A,
                            Policy.Rule.of(
                                    "LEAST",
                                    (r, evaluate) -> r.withA(Choice.best(
                                                    List.of(1, 2, 3, 4, 5, 6, 7, 8, 9),
                                                    a -> evaluate.apply(r.withA(a)),
                                                    Comparator.<Integer>naturalOrder())
                                            .value())))));

    @Test
    void everyElectionGivenIsOnePureCall() {
        var optimized = calculator.calculate(new Request(2, 5));

        assertThat(optimized.result()).isEqualTo(11);
        assertThat(filed).containsExactly(new Request(2, 5));
        assertThat(optimized.elections())
                .extracting(OptimizingCalculator.Chosen::policy)
                .containsOnlyNulls();
    }

    @Test
    void theInnerElectionIsChosenAgainForEachValueTheOuterTries() {
        var optimized = calculator.calculate(new Request(null, null));

        // a(10 - a) + |a - 3| over 1 to 9 is least at a = 1: 9 + 2 = 11. Nine evaluations, then the filing.
        assertThat(optimized.request().request()).isEqualTo(new Request(1, 9));
        assertThat(optimized.result()).isEqualTo(11);
        assertThat(filed).hasSize(10).contains(new Request(5, 5), new Request(9, 1));
        assertThat(optimized.elections())
                .extracting(OptimizingCalculator.Chosen::policy)
                .containsExactly("TEN_LESS_A", "LEAST");
    }

    @Test
    void aGivenOuterElectionLeavesOnlyTheInnerToChoose() {
        var optimized = calculator.calculate(new Request(4, null));

        assertThat(optimized.request().request()).isEqualTo(new Request(4, 6));
        assertThat(filed).containsExactly(new Request(4, 6));
        assertThat(optimized.elections())
                .extracting(OptimizingCalculator.Chosen::policy)
                .containsExactly("TEN_LESS_A", null);
    }

    /** c moves nothing a and b read: held at nil while they're chosen, then set to the result they settle. */
    @With
    @Builder(toBuilder = true)
    record Later(int a, @Nullable Integer b, @Nullable Integer c) {}

    @Test
    void anElectionAfterTheStepsIsChosenOnceFromTheFilingTheySettle() {
        var later = new ArrayList<Later>();
        var calculator = new OptimizingCalculator<Later, Integer>(
                elected -> {
                    var request = elected.request();
                    later.add(request);
                    return request.a() * requireValue(request.b()) + requireValue(request.c()) * 0;
                },
                List.of(OptimizingCalculator.Step.of(
                        election("b", (Later r) -> r.b() != null),
                        Policy.Rule.of("TEN_LESS_A", (r, evaluate) -> r.withB(10 - r.a())))),
                List.of(OptimizingCalculator.After.of(
                        election("c", (Later r) -> r.c() != null),
                        r -> r.withC(0),
                        Policy.Rule.<Later, Integer>of("THE_RESULT", (r, evaluate) -> r.withC(evaluate.apply(r))))));

        var optimized = calculator.calculate(new Later(2, null, null));

        assertThat(optimized.request().request()).isEqualTo(new Later(2, 8, 16));
        assertThat(later).containsExactly(new Later(2, 8, 0), new Later(2, 8, 16));
        assertThat(optimized.elections())
                .extracting(OptimizingCalculator.Chosen::policy)
                .containsExactly("TEN_LESS_A", "THE_RESULT");

        later.clear();
        var given = calculator.calculate(new Later(2, null, 5));

        assertThat(later).containsExactly(new Later(2, 8, 5));
        assertThat(given.elections())
                .extracting(OptimizingCalculator.Chosen::policy)
                .containsExactly("TEN_LESS_A", null);
    }

    @Test
    void aRequestWithAnElectionMissingIsNoElectedRequest() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> Elected.of(new Request(1, null), List.of(A, B)))
                .withMessageContaining("b");
    }

    private static int requireValue(@Nullable Integer value) {
        if (value == null) {
            throw new IllegalStateException("not chosen");
        }
        return value;
    }

    private static <Q> Election<Q> election(String formLine, Function<Q, Boolean> given) {
        return new Election<>() {
            @Override
            public String formLine() {
                return formLine;
            }

            @Override
            public boolean given(Q request) {
                return given.apply(request);
            }
        };
    }
}
