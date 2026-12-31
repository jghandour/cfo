package com.jagsits.financial.app;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.planning.optimization.OptimizationEngine;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.projection.RunInputs;
import com.jagsits.financial.planning.simulation.StressEngine;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * How long each {@link BenchmarkCase} takes, warm: a projection with its report (BENCHMARK), the same plan's outcome
 * alone (what a search compares, OUTCOME), a search (SEARCH), the stress cases (STRESS). Run with
 * {@code ./mvnw test -Pbenchmark} on a quiet machine, or {@code tools/benchmark/time.sh} against a base; the budgets
 * are generous, to catch big regressions, not small drifts. What a change costs in
 * calls and allocation, without timing, is {@link ProjectionCountsTest}'s.
 */
@Tag("benchmark")
@SpringBootTest(classes = CfoApplication.class)
class ProjectionBenchmarkTest implements WithAssertions {

    private static final int WARM_UP = 10;
    private static final int RUNS = 15;
    private static final int SEARCH_WARM_UP = 3;
    private static final int SEARCH_RUNS = 9;

    @Autowired
    ProjectionEngine engine;

    @Autowired
    OptimizationEngine optimizer;

    @Autowired
    StressEngine stress;

    final JsonMapper json = Json.mapper();

    static List<BenchmarkCase> cases() {
        return BenchmarkCase.selected();
    }

    @ParameterizedTest
    @MethodSource("cases")
    void time(BenchmarkCase benchmark) {
        var request = benchmark.request(json);
        Duration median;
        if (benchmark.isStress()) {
            median = median(
                    "STRESS",
                    benchmark,
                    SEARCH_WARM_UP,
                    SEARCH_RUNS,
                    request,
                    stress::stress,
                    StressEngine.StressRequest.class);
        } else if (benchmark.isSearch()) {
            median = median(
                    "SEARCH",
                    benchmark,
                    SEARCH_WARM_UP,
                    SEARCH_RUNS,
                    request,
                    optimizer::optimize,
                    OptimizationEngine.OptimizationRequest.class);
        } else {
            median = median(
                    "BENCHMARK",
                    benchmark,
                    WARM_UP,
                    RUNS,
                    request,
                    r -> engine.project(r, false),
                    ProjectionRequest.class);
            median(
                    "OUTCOME",
                    benchmark,
                    0,
                    RUNS,
                    request,
                    r -> engine.outcome(r, RunInputs.PLAN),
                    ProjectionRequest.class);
        }
        assertThat(median).isLessThan(benchmark.budget);
    }

    /**
     * Each run a request of its own, read outside the time, as each call to the API is: a run reuses what an earlier
     * run of the same request instance prepared (a search's).
     */
    private <T> Duration median(
            String kind,
            BenchmarkCase benchmark,
            int warmUps,
            int runs,
            JsonNode request,
            Consumer<T> run,
            Class<T> type) {
        for (int i = 0; i < warmUps; i++) {
            run.accept(json.treeToValue(request, type));
        }
        long[] nanos = new long[runs];
        ValidatingCalculatorsBeanConfig.unvalidated(() -> {
            for (int i = 0; i < runs; i++) {
                var value = json.treeToValue(request, type);
                long start = System.nanoTime();
                run.accept(value);
                nanos[i] = System.nanoTime() - start;
            }
        });
        Arrays.sort(nanos);
        var median = Duration.ofNanos(nanos[runs / 2]);
        System.out.printf(
                "%-9s %-20s median %5d ms (min %d, max %d)%n",
                kind,
                benchmark,
                median.toMillis(),
                Duration.ofNanos(nanos[0]).toMillis(),
                Duration.ofNanos(nanos[runs - 1]).toMillis());
        return median;
    }
}
