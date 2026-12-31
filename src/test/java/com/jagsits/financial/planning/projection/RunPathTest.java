package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;
import static net.javacrumbs.jsonunit.assertj.JsonAssertions.assertThatJson;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.ExpenseId;
import com.jagsits.financial.planning.person.Markets;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Year;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * A run on its own path (a stress case): a crash year moves investments, not cash, and the path's inflation moves
 * what's indexed. Worked by hand: a fund expected at 5% earns 1.05 × 0.75 − 1 = −21.25% in 2026 (100,000 → 78,750),
 * then 5% in 2027 (82,687.50); cash at 2% earns 2% either way; an expense indexed from 2026 costs 10% more in 2027 at
 * 10% inflation. A path that gives no year is the plan.
 */
class RunPathTest implements WithAssertions {

    private static final Year Y2026 = Year.of(2026);
    private static final Year Y2027 = Year.of(2027);

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();
    private final JsonMapper json = Json.mapper();

    @Test
    void aCrashYearMovesInvestmentsAndThePathsInflationMovesWhatsIndexed() {
        var plan = plan("src/test/resources/markets/stress.json");
        var crash = RunInputs.builder()
                .market(Markets.path(Map.of(Y2027, Rate.of("0.10")), Map.of(Y2026, Rate.of("-0.25"))))
                .build();
        var years = engine.project(plan, crash, false).years();
        assertThat(tfsa(years.getFirst())).isEqualTo(Money.of(78_750));
        assertThat(tfsa(years.get(1))).isEqualTo(Money.of(new BigDecimal("82687.50")));
        var cash = engine.project(plan, false).years();
        assertThat(spent(years.getFirst())).isEqualTo(Money.of(1000));
        assertThat(spent(years.get(1))).isEqualTo(Money.of(1100));
        // Cash: what it earned is the plan's, the crash aside (the expense comes from it in both).
        assertThat(interest(years.getFirst())).isEqualTo(interest(cash.getFirst()));
    }

    @Test
    void aPathThatGivesNoYearIsThePlan() {
        var paths = java.util.List.of(
                "src/test/resources/markets/stress.json",
                "src/main/resources/ui/planning/example.json",
                "src/test/resources/benchmark/corporate-couple.json",
                "src/test/resources/benchmark/large-family.json");
        paths.parallelStream().forEach(path -> {
            var plan = plan(path);
            var plans = PreparedPlans.shared();
            var none = RunInputs.builder()
                    .market(Markets.path(Map.of(), Map.of()))
                    .plans(plans)
                    .build();
            var baseline = RunInputs.builder().plans(plans).build();
            var actual = Json.mapper().writeValueAsString(engine.outcome(plan, none));
            var expected = Json.mapper().writeValueAsString(engine.outcome(plan, baseline));
            assertThatJson(actual).as(path).isEqualTo(expected);
        });
    }

    private ProjectionRequest plan(String path) {
        return json.readValue(Path.of(path).toFile(), ProjectionRequest.class);
    }

    private static Money tfsa(YearProjection year) {
        // To the cent, as the response has it: the year grows in parts between the dates money moves.
        return requireNonNull(year.household().accounts().get(AccountId.of("tfsa")))
                .nominal()
                .closing();
    }

    private static Money spent(YearProjection year) {
        return requireNonNull(year.household().spending()).nominal().getOrDefault(ExpenseId.of("living"), Money.ZERO);
    }

    private static Money interest(YearProjection year) {
        return requireNonNull(year.household().accounts().get(AccountId.of("chequing")))
                .nominal()
                .growth();
    }
}
