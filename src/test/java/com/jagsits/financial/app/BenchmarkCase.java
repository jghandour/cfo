package com.jagsits.financial.app;

import static java.util.stream.Collectors.toSet;
import static org.apache.commons.lang3.StringUtils.isBlank;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * What the benchmarks run: the larger family over a longer horizon (the plan with the most of the engine's features),
 * the local plan when present, a small multi-goal search over it (what the optimizer adds to a projection, including
 * multi-goal comparison and cross-goal run reuse) and its stress cases on a crash at retirement and a change of law
 * (the paths whose rates vary year by year, where a corporation sells at a loss, and the law's changes).
 * {@code -Dbenchmark.plans=large-family,search} runs only those (by {@link #label}); the default is all.
 */
@RequiredArgsConstructor
enum BenchmarkCase {
    LARGE_FAMILY("large-family", Duration.ofSeconds(4)),
    CORPORATE_COUPLE_JUNE("corporate-couple-june", Duration.ofSeconds(4)),
    /** Timed without a budget. */
    LOCAL("local", Duration.ofDays(1)),
    SEARCH("search", Duration.ofSeconds(20)),
    STRESS("stress", Duration.ofSeconds(20));

    private static final String LARGE_FAMILY_PLAN = "src/test/resources/benchmark/large-family.json";
    private static final String CORPORATE_COUPLE_JUNE_PLAN = "src/test/resources/benchmark/corporate-couple-june.json";
    private static final String LOCAL_PLAN = "plans/local-plan.json";

    final String label;
    final Duration budget;

    static List<BenchmarkCase> selected() {
        var property = System.getProperty("benchmark.plans");
        Set<String> names = isBlank(property)
                ? Set.of()
                : Arrays.stream(property.split(",")).map(String::strip).collect(toSet());
        var unknown = names.stream()
                .filter(n -> Arrays.stream(values()).noneMatch(c -> c.label.equals(n)))
                .toList();
        if (!unknown.isEmpty()) {
            throw new IllegalArgumentException("benchmark.plans: unknown " + unknown);
        }
        return Arrays.stream(values())
                .filter(c -> names.isEmpty() || names.contains(c.label))
                .filter(c -> c != LOCAL || Files.exists(Path.of(LOCAL_PLAN)))
                .toList();
    }

    boolean isSearch() {
        return this == SEARCH;
    }

    boolean isStress() {
        return this == STRESS;
    }

    JsonNode request(JsonMapper json) {
        return switch (this) {
            case LARGE_FAMILY -> read(json, LARGE_FAMILY_PLAN);
            case CORPORATE_COUPLE_JUNE -> read(json, CORPORATE_COUPLE_JUNE_PLAN);
            case LOCAL -> read(json, LOCAL_PLAN);
            case SEARCH -> {
                var search = json.createObjectNode();
                search.set("plan", read(json, LARGE_FAMILY_PLAN));
                search.set("goals", json.readTree("""
                        ["MOST_TO_ESTATE", "EARLIEST_RETIREMENT"]"""));
                search.set("variables", json.readTree("""
                        [{"_type": "PENSION_SPLIT_SHARE", "fromId": "p1", "shares": [0.5, 1]},
                         {"_type": "DRAWDOWN_SPLIT", "splits": ["EQUALIZE", "PROPORTIONAL"]}]"""));
                yield search;
            }
            case STRESS -> {
                var stress = json.createObjectNode();
                stress.set("plan", read(json, LARGE_FAMILY_PLAN));
                stress.set("cases", json.readTree("""
                        [{"_type": "PRESET", "preset": "CRASH_AT_RETIREMENT"},
                         {"_type": "PRESET", "preset": "CAPITAL_GAINS_TWO_THIRDS"}]"""));
                yield stress;
            }
        };
    }

    private static JsonNode read(JsonMapper json, String path) {
        return json.readTree(Path.of(path).toFile());
    }

    @Override
    public String toString() {
        return label;
    }
}
