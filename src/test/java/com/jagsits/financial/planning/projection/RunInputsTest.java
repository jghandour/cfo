package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;
import static net.javacrumbs.jsonunit.assertj.JsonAssertions.assertThatJson;
import static net.javacrumbs.jsonunit.core.ConfigurationWhen.path;
import static net.javacrumbs.jsonunit.core.ConfigurationWhen.then;
import static net.javacrumbs.jsonunit.core.Option.IGNORING_ARRAY_ORDER;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.ExpenseId;
import com.jagsits.financial.common.id.PersonId;
import java.nio.file.Path;
import java.time.Year;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * A run's own mortality (a simulation's draw): Alex dies a year earlier than the plan says, and what ends at Alex's
 * death (the care, Sam's job) ends with it, as in a plan that gave the earlier age itself.
 */
class RunInputsTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("p1");

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();
    private final JsonMapper json = Json.mapper();

    @Test
    void whatEndsAtADeathMovesWithTheRunsDeath() {
        var path = Path.of("src/test/resources/scenarios/projections/household/ends-at-events/request.json");
        var plan = json.readValue(path.toFile(), ProjectionRequest.class);
        var run = engine.project(
                plan, RunInputs.builder().lifeExpectancies(Map.of(ALEX, 76)).build(), false);
        var years = run.years();
        assertThat(years.getFirst().year()).isEqualTo(Year.of(2026));
        assertThat(care(years.get(0))).isEqualTo(Money.of(6000));
        assertThat(care(years.get(1)).isZero()).isTrue();
        assertThat(years.get(1).nominal().flows().income().isZero()).isTrue();

        var given = (ObjectNode) json.readTree(path.toFile());
        ((ObjectNode) given.withArray("people").get(0)).put("lifeExpectancy", 76);
        // The engine's tables are a set: listed in any order.
        assertThatJson(Json.mapper().writeValueAsString(run))
                .when(path("engine.tables"), then(IGNORING_ARRAY_ORDER))
                .isEqualTo(Json.mapper()
                        .writeValueAsString(engine.project(json.treeToValue(given, ProjectionRequest.class), false)));
    }

    private static Money care(YearProjection year) {
        return requireNonNull(year.household().spending()).nominal().getOrDefault(ExpenseId.of("care"), Money.ZERO);
    }
}
