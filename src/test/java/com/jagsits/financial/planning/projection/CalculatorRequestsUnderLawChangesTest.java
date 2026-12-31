package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.planning.projection.ProjectionEngine.FromPlanRequest;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Year;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class CalculatorRequestsUnderLawChangesTest implements WithAssertions {

    private final FromPlan fromPlan = PlanningTestUtils.fromPlan();

    final JsonMapper json = Json.mapper();

    /** A request never reads a stress case's law changes from JSON, so none is made for a run under them. */
    @Test
    void noRequestsUnderChangesToTheLaw() {
        var request = json.readValue(
                Path.of("src/test/resources/benchmark/corporate-couple.json").toFile(), ProjectionRequest.class);
        var changed = RunInputs.builder()
                .lawChanges(LawChanges.builder()
                        .capitalGainsInclusion(LawChanges.CapitalGainsInclusion.builder()
                                .from(Year.of(2027))
                                .rate(Rate.of(new BigDecimal("0.6667")))
                                .lowerRateUpTo(Money.ZERO)
                                .build())
                        .build())
                .build();
        assertThatThrownBy(() -> fromPlan.calculatorRequests(
                        FromPlanRequest.builder()
                                .plan(request)
                                .subject(FromPlanRequest.Subject.OfYear.builder()
                                        .year(Year.of(2027))
                                        .build())
                                .build(),
                        changed))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
