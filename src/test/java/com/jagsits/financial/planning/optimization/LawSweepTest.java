package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.planning.optimization.OptimizationEngine.SweepRequest;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import com.jagsits.financial.planning.simulation.StressEngine;
import com.jagsits.financial.planning.simulation.StressEngine.StressRequest;
import java.nio.file.Path;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A law sweep's points against the stress cases' runs of the same change: the plan as given under it as the stress test
 * runs it, and the best as the search reports it under the case (bestUnderStress, the same choices winning under either
 * law); the law as written's point as the search alone.
 */
class LawSweepTest implements WithAssertions {

    private static final Path REQUEST =
            Path.of("src/test/resources/scenarios/optimizations-sweeps/wire-contract-law/request.json");

    private final OptimizationEngine optimizer = PlanningTestUtils.optimizationEngine();
    private final StressEngine stress = PlanningTestUtils.stressEngine();

    @Test
    void eachPointIsTheSearchUnderItsLaw() {
        var request = Json.mapper().readValue(REQUEST.toFile(), SweepRequest.class);
        var lawChange =
                ((OptimizationEngine.LawSweep) request.getSweep()).getCases().getFirst();
        var points = optimizer.sweep(request).points();
        var asWritten = optimizer.optimize(request.getOptimization());
        var underTheChange = optimizer.optimize(request.getOptimization().withReportedStressCases(List.of(lawChange)));
        var stressed = Json.mapper()
                .valueToTree(stress.stress(StressRequest.builder()
                        .plan(request.getOptimization().getPlan())
                        .cases(List.of(lawChange))
                        .build()));

        assertThat(points.getFirst().plan().amount()).isEqualTo(asWritten.plan().amount());
        assertThat(points.getFirst().best().amount()).isEqualTo(asWritten.best().amount());
        assertThat(points.get(1).plan().amount())
                .isEqualTo(Money.of(
                        stressed.at("/cases/0/outcome/amounts/real/toHeirs").asString()))
                .isNotEqualTo(asWritten.plan().amount());
        // The same choices win under either law here, so the best as written, run under the case, is the point's.
        assertThat(points.get(1).best().choices())
                .isEqualTo(underTheChange.best().choices());
        var bestUnderTheChange = Json.mapper().valueToTree(underTheChange.bestUnderStress());
        assertThat(points.get(1).best().amount())
                .isEqualTo(Money.of(bestUnderTheChange
                        .at("/cases/0/outcome/amounts/real/toHeirs")
                        .asString()));
    }
}
