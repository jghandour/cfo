package com.jagsits.financial.app;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.planning.optimization.OptimizationEngine;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.simulation.StressEngine;
import java.lang.management.ManagementFactory;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.util.ClassUtils;
import tools.jackson.databind.json.JsonMapper;

/**
 * What each {@link BenchmarkCase} costs without timing it, so it doesn't drift with the machine: its calls to every
 * bean with logic in one run (CALLS, the count to drive down; calls a bean makes within itself, the pension split
 * search's returns, aren't seen) and the bytes it allocates (ALLOC, the least of a few warm runs; maps and streams are
 * what it tracks), a search's runs and the stress cases' on one thread. {@code tools/benchmark/counts.sh} runs it
 * without escape analysis ({@code -XX:-DoEscapeAnalysis}), so every allocation the code makes counts whatever the JIT
 * made of it, and saves the base once to diff a change with: seconds a change, no second run of the base. The warm-up
 * runs are validated (ValidatingCalculatorsBeanConfig), the measured ones not.
 */
@Tag("benchmark")
@SpringBootTest(classes = CfoApplication.class)
@Import(ProjectionCountsTest.CountingCalls.class)
class ProjectionCountsTest {

    /**
     * A plan's warm-up and measured runs; {@code counts.sh verify} and {@code baseline} take one of each
     * ({@code -Dcounts.warmUp=1 -Dcounts.runs=1}), within 0.07% of the default's least and so far inside their 5%, at
     * an eighth of the time.
     */
    private static final int WARM_UP = Integer.getInteger("counts.warmUp", 20);

    private static final int RUNS = Integer.getInteger("counts.runs", 5);
    /**
     * A search's or stress case's warm-up and measured runs; {@code counts.sh verify} and {@code baseline} take one of
     * each ({@code -Dcounts.searchWarmUp=1 -Dcounts.searchRuns=1}), within 0.03% of the default's least and so far
     * inside their 5%, at about half the time.
     */
    private static final int SEARCH_WARM_UP = Integer.getInteger("counts.searchWarmUp", 2);

    private static final int SEARCH_RUNS = Integer.getInteger("counts.searchRuns", 3);
    private static final Map<String, LongAdder> CALLS = new ConcurrentHashMap<>();
    /** Off while allocation is measured: the count's own keys and adders allocate. */
    private static volatile boolean counting;

    /**
     * Wraps every bean with logic (a {@code Default*} implementation) in a proxy that counts its calls, and runs a
     * search's runs one at a time: in parallel, which runs prepare a plan and which wait for it, and so the calls,
     * depend on the threads' timing.
     */
    @NullMarked
    @TestConfiguration(proxyBeanMethods = false)
    static class CountingCalls {

        @Bean
        @Primary
        AsyncTaskExecutor oneRunAtATime() {
            return Runnable::run;
        }

        @Bean
        static BeanPostProcessor countingCalculators() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String name) {
                    // a calculator's bean is its Default implementation or, where it optimizes, the wrapper
                    // choosing for it (docs/testing.md, A calculator, complete, (10))
                    var simpleName = bean.getClass().getSimpleName();
                    if (!(simpleName.startsWith("Default") || simpleName.startsWith("Electing"))
                            || !bean.getClass().getPackageName().startsWith("com.jagsits.financial")) {
                        return bean;
                    }
                    var interfaces = ClassUtils.getAllInterfaces(bean);
                    return Proxy.newProxyInstance(bean.getClass().getClassLoader(), interfaces, (_, method, args) -> {
                        if (counting) {
                            CALLS.computeIfAbsent(
                                            method.getDeclaringClass().getSimpleName() + "." + method.getName(),
                                            _ -> new LongAdder())
                                    .increment();
                        }
                        try {
                            return method.invoke(bean, args);
                        } catch (InvocationTargetException e) {
                            throw e.getCause();
                        }
                    });
                }
            };
        }
    }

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
    void count(BenchmarkCase benchmark) {
        var request = benchmark.request(json);
        boolean search = benchmark.isSearch() || benchmark.isStress();
        Runnable run = benchmark.isStress()
                ? () -> stress.stress(json.treeToValue(request, StressEngine.StressRequest.class))
                : benchmark.isSearch()
                        ? () -> optimizer.optimize(
                                json.treeToValue(request, OptimizationEngine.OptimizationRequest.class))
                        : () -> engine.project(json.treeToValue(request, ProjectionRequest.class), false);
        for (int i = 0; i < (search ? SEARCH_WARM_UP : WARM_UP); i++) {
            run.run();
        }
        long[] bytes = new long[search ? SEARCH_RUNS : RUNS];
        ValidatingCalculatorsBeanConfig.unvalidated(() -> {
            var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
            for (int i = 0; i < bytes.length; i++) {
                long start = threads.getTotalThreadAllocatedBytes();
                run.run();
                bytes[i] = threads.getTotalThreadAllocatedBytes() - start;
            }
            CALLS.clear();
            counting = true;
            try {
                run.run();
            } finally {
                counting = false;
            }
        });
        Arrays.sort(bytes);
        System.out.printf("ALLOC     %-20s %,15d bytes (max %,d)%n", benchmark, bytes[0], bytes[bytes.length - 1]);
        CALLS.entrySet().stream()
                .filter(e -> !e.getKey().endsWith(".tablesUsed"))
                .sorted(Map.Entry.comparingByKey())
                .forEach(e -> System.out.printf(
                        "CALLS     %-20s %-60s %8d%n",
                        benchmark, e.getKey(), e.getValue().sum()));
    }
}
