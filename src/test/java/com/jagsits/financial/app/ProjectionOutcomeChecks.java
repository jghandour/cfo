package com.jagsits.financial.app;

import static net.javacrumbs.jsonunit.assertj.JsonAssertions.assertThatJson;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.planning.projection.Milestone;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.RunInputs;
import java.time.Year;
import org.assertj.core.api.WithAssertions;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.json.JsonMapper;

/** A plan's outcome, worked out without its report, holds the same figures as its response. */
final class ProjectionOutcomeChecks implements WithAssertions {

    @Autowired
    ProjectionEngine engine;

    final JsonMapper json = Json.mapper();

    void sameAsTheResponse(PlanCase plan) {
        var request = plan.request();
        var response = plan.projection();
        var summary = response.summary();
        var outcome = engine.outcome(request, RunInputs.PLAN);
        var end = summary.milestones().stream()
                .filter(m -> m.type() == Milestone.Type.END_OF_PLAN)
                .findFirst()
                .orElseThrow();
        assertThat(outcome.startYear()).isEqualTo(Year.from(summary.startDate()));
        assertThat(outcome.lastYear()).isEqualTo(summary.lastYear());
        assertThat(outcome.firstShortfallYear()).isEqualTo(summary.totals().firstShortfallYear());
        assertThatJson(write(outcome.end().nominal())).isEqualTo(write(end.nominal()));
        assertThatJson(write(outcome.end().real())).isEqualTo(write(end.real()));
        assertThatJson(write(outcome.totals().nominal()))
                .isEqualTo(write(summary.totals().nominal()));
        assertThatJson(write(outcome.totals().real()))
                .isEqualTo(write(summary.totals().real()));
        assertThat(outcome.unsettled())
                .allSatisfy(w -> assertThat(response.warnings())
                        .anySatisfy(r -> assertThat(r.nominal()).isEqualTo(w)));
    }

    private static String write(Object value) {
        return Json.mapper().writeValueAsString(value);
    }
}
