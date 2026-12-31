package com.jagsits.financial.planning.simulation;

import com.jagsits.financial.planning.projection.ProjectionComparator.ProjectionComparison;
import com.jagsits.financial.planning.projection.ProjectionEngine.ProjectionResponse;
import com.jagsits.financial.planning.simulation.StressEngine.PresetsResponse;
import com.jagsits.financial.planning.simulation.StressEngine.ProjectRequest;
import com.jagsits.financial.planning.simulation.StressEngine.StressRequest;
import com.jagsits.financial.planning.simulation.StressEngine.StressResponse;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/simulations")
@RequiredArgsConstructor
class StressController {

    private final StressEngine engine;

    @Operation(
            summary = "Stress test",
            description = "A plan run again under each stress case (a preset by name, from the resource"
                    + " cfo://reference/stress-presets, or a case of its own: market returns"
                    + " and inflation, history's returns, a longer life, an early death, other tax"
                    + " rules), each case's outcome beside the plan's: whether it's still funded, the"
                    + " first shortfall year, the shortfall and what it leaves the heirs.")
    @PostMapping("/stress")
    public StressResponse stress(@RequestBody StressRequest request) {
        return engine.stress(request);
    }

    @Operation(
            summary = "Stress presets",
            description = "The stress presets a stress test takes by name: each one's name and what it" + " changes.")
    @GetMapping("/stress/presets")
    public PresetsResponse presets() {
        return engine.presets();
    }

    @Operation(
            summary = "Project one stress case",
            description = "A plan projected in full under one stress case (optionally picking a taxpayer or"
                    + " historical start year), returning the same year-by-year response as a baseline projection.")
    @PostMapping("/stress/project")
    public ProjectionResponse project(@RequestBody ProjectRequest request) {
        return engine.project(request);
    }

    @Operation(
            summary = "Compare one stress case",
            description = "A plan compared side by side against one stress case (optionally picking a taxpayer or"
                    + " historical start year), returning nominal and real deltas across KPIs, estates, and aligned"
                    + " calendar years.")
    @PostMapping("/stress/compare")
    public ProjectionComparison compare(@RequestBody ProjectRequest request) {
        return engine.compare(request);
    }
}
