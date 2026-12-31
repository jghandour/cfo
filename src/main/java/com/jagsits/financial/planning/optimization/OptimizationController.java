package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.id.SearchId;
import com.jagsits.financial.planning.optimization.OptimizationEngine.*;
import com.jagsits.financial.planning.projection.ProjectionComparator.ProjectionComparison;
import com.jagsits.financial.planning.projection.ProjectionEngine.ProjectionResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/optimizations")
@RequiredArgsConstructor
class OptimizationController {

    private final OptimizationEngine engine;
    private final RunningSearches searches;

    @Operation(
            summary = "Plan search",
            description = "A search over a plan's decisions (retirement dates, CPP and OAS start ages,"
                    + " pension splitting, a freeze, an income's amount and end, insurance, the"
                    + " drawdown and conversions) for the best plan by one or more goals (the after-tax estate,"
                    + " what reaches the heirs, the earliest retirement, the most it can spend, the"
                    + " least lifetime tax, the latest shortfall), feasible only if funded to the end,"
                    + " under any stress cases too: the plan as given, the best, the next best,"
                    + " each of the best's decisions changed alone, and (when goals are given) a"
                    + " cross-scored comparison table.")
    @PostMapping
    public OptimizationResponse optimize(@RequestBody OptimizationRequest request) {
        return engine.optimize(request);
    }

    @Operation(
            summary = "Search options",
            description = "What a plan's search can vary: each decision it could change with the choices it"
                    + " offers (those the plan's start leaves open), and the rates a sweep offers for"
                    + " each assumption, the plan's own among them.")
    @PostMapping("/options")
    public OptionsResponse options(@RequestBody OptionsRequest request) {
        return engine.options(request);
    }

    @Operation(
            summary = "Search size",
            description = "How many plans a search of the plan would project: every combination of the"
                    + " decisions' choices, whether it tries each or changes one decision at a time,"
                    + " and the most runs it makes.")
    @PostMapping("/size")
    public SizeResponse size(@RequestBody OptimizationRequest request) {
        return engine.size(request);
    }

    @Operation(
            summary = "Rate sweeps",
            description = "Each rate's search over a plan, in the order asked for: the best plan the search"
                    + " finds at each point of an assumption's rates.")
    @PostMapping("/sweeps")
    public SweepResponse sweep(@RequestBody SweepRequest request) {
        return engine.sweep(request);
    }

    @Operation(
            summary = "Project optimizer choices",
            description = "A plan projected in full with a candidate's chosen decisions applied, returning the"
                    + " same year-by-year response as a baseline projection.")
    @PostMapping("/project")
    public ProjectionResponse project(@RequestBody ChoicesRequest request) {
        return engine.project(request);
    }

    @Operation(
            summary = "Compare optimizer choices",
            description = "Two sets of optimizer choices on a plan compared side by side (empty baselineChoices"
                    + " compares against the plan as given), returning nominal and real deltas across KPIs, estates,"
                    + " and aligned calendar years.")
    @PostMapping("/compare")
    public ProjectionComparison compare(@RequestBody CompareChoicesRequest request) {
        return engine.compare(request);
    }

    /** 404 when none runs under the id. */
    @ApiResponse(responseCode = "200", description = "The search's progress")
    @ApiResponse(responseCode = "404", description = "No search runs under the id", content = @Content)
    @Operation(
            summary = "Search progress",
            description =
                    "A running search's progress, by the id its request gave; 404 when none runs" + " under the id.")
    @GetMapping("/searches/{id}")
    public ResponseEntity<RunningSearches.Progress> progress(@PathVariable String id) {
        return ResponseEntity.of(searches.findProgress(SearchId.of(id)));
    }

    @ApiResponse(responseCode = "204", description = "The search is stopped")
    @ApiResponse(responseCode = "404", description = "No search runs under the id", content = @Content)
    @Operation(
            summary = "Stop a search",
            description = "Stops the search running under the id; its request answers with the best plan"
                    + " found by then. 404 when none runs under the id.")
    @DeleteMapping("/searches/{id}")
    public ResponseEntity<Void> stop(@PathVariable String id) {
        return searches.stop(SearchId.of(id))
                ? ResponseEntity.noContent().build()
                : ResponseEntity.notFound().build();
    }
}
