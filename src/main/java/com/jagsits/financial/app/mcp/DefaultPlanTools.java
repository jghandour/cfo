package com.jagsits.financial.app.mcp;

import static java.util.Objects.requireNonNullElse;

import com.jagsits.financial.app.AmountPaths;
import com.jagsits.financial.app.guide.Guide;
import com.jagsits.financial.common.id.SearchId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.planning.optimization.OptimizationEngine;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptimizationRequest;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptimizationResponse;
import com.jagsits.financial.planning.optimization.RunningSearches;
import com.jagsits.financial.planning.projection.ProjectionComparator;
import com.jagsits.financial.planning.projection.ProjectionComparator.CompareRequest;
import com.jagsits.financial.planning.projection.ProjectionComparator.ProjectionComparison;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionEngine.ProjectionResponse;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.projection.YearRange;
import com.jagsits.financial.planning.simulation.StressEngine;
import com.jagsits.financial.planning.simulation.StressEngine.StressRequest;
import com.jagsits.financial.planning.simulation.StressEngine.StressResponse;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncResourceSpecification;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import jakarta.validation.Validator;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

@RequiredArgsConstructor
final class DefaultPlanTools implements PlanTools {

    private static final String PROJECT = "projections";
    private static final String COMPARE = "projections-compare";
    private static final String STRESS = "simulations-stress";
    private static final String OPTIMIZE = "optimizations";
    /** A call can't be followed or stopped as the page's search is (…/searches/{id}), so it stops itself. */
    private static final long SEARCH_SECONDS = 60;
    /** Each about 2 KB: every plan tried would be over 100 KB in a large search. */
    private static final int RUNNERS_UP = 5;

    private final ToolSchemas schemas;
    private final AmountPaths amountPaths;
    private final ProjectionEngine projections;
    private final ProjectionComparator comparator;
    private final StressEngine stress;
    private final OptimizationEngine optimizations;
    private final RunningSearches searches;
    private final Validator validator;
    private final Guide guide;

    @Override
    public List<SyncToolSpecification> specifications() {
        return List.of(project(), compare(), stress(), optimize());
    }

    @Override
    public List<SyncResourceSpecification> results() {
        return List.of(
                ToolCalls.results(amountPaths, PROJECT, ProjectionResponse.class),
                ToolCalls.results(amountPaths, COMPARE, ProjectionComparison.class),
                ToolCalls.results(amountPaths, STRESS, StressResponse.class),
                ToolCalls.results(amountPaths, OPTIMIZE, OptimizationResponse.class));
    }

    /** POST /api/v1/projections: a year in full is about 60 KB, so none unless asked. */
    private SyncToolSpecification project() {
        var definition = Tool.builder(
                        PROJECT,
                        schemas.inputSchema("plan", ProjectionRequest.class, Map.of("years", Map.of("type", "string"))))
                .outputSchema(schemas.outputSchema(ProjectionResponse.class))
                .title(schemas.summary(PROJECT))
                .description(schemas.description(PROJECT)
                        + " years (all, none, a year or a range, 2040-2045; none when left out) adds those years in"
                        + " full, about 60 KB each, for a closer look where the summary points."
                        + ToolCalls.sources(guide, PROJECT))
                .annotations(ToolCalls.calculation(schemas.summary(PROJECT)))
                .build();
        return ToolCalls.tool(definition, ProjectRequest.class, this::project);
    }

    private ProjectionResponse project(ProjectRequest request) {
        InvalidRequestException.throwIfInvalid(validator, request);
        var range = YearRange.parse(requireNonNullElse(request.years(), "none"), "years");
        try {
            return projections.project(request.plan(), false).within(range);
        } catch (InvalidRequestException e) {
            throw e.under("plan.");
        }
    }

    @Builder(toBuilder = true)
    record ProjectRequest(
            @NotNull ProjectionRequest plan, @Nullable String years) {}

    /** POST /api/v1/projections/compare: side-by-side summary and aligned year-by-year deltas. */
    private SyncToolSpecification compare() {
        var definition = Tool.builder(COMPARE, schemas.inputSchema(COMPARE, CompareRequest.class))
                .outputSchema(schemas.outputSchema(ProjectionComparison.class))
                .title(schemas.summary(COMPARE))
                .description(schemas.description(COMPARE) + ToolCalls.sources(guide, COMPARE))
                .annotations(ToolCalls.calculation(schemas.summary(COMPARE)))
                .build();
        return ToolCalls.tool(definition, CompareRequest.class, comparator::compare);
    }

    /** POST /api/v1/simulations/stress, as it answers: each case's outcome is a few figures. */
    private SyncToolSpecification stress() {
        var definition = Tool.builder(STRESS, schemas.inputSchema(STRESS, StressRequest.class))
                .outputSchema(schemas.outputSchema(StressResponse.class))
                .title(schemas.summary(STRESS))
                .description(schemas.description(STRESS) + ToolCalls.sources(guide, STRESS))
                .annotations(ToolCalls.calculation(schemas.summary(STRESS)))
                .build();
        return ToolCalls.tool(definition, StressRequest.class, stress::stress);
    }

    /**
     * POST /api/v1/optimizations, with the best few of the other plans tried, and stopped after a minute: the best of
     * the plans projected by then ({@code stopped}).
     */
    private SyncToolSpecification optimize() {
        var definition = Tool.builder(OPTIMIZE, schemas.inputSchema(OPTIMIZE, OptimizationRequest.class))
                .outputSchema(schemas.outputSchema(OptimizationResponse.class))
                .title(schemas.summary(OPTIMIZE))
                // The spec's description is the endpoint's, every other plan tried; the tool keeps the best few.
                .description(schemas.description(OPTIMIZE).replace("the next best", "the next " + RUNNERS_UP + " best")
                        + " It stops after "
                        + SEARCH_SECONDS + " seconds with the best found by then (stopped); searchId is the tool's"
                        + " own." + ToolCalls.sources(guide, OPTIMIZE))
                .annotations(ToolCalls.calculation(schemas.summary(OPTIMIZE)))
                .build();
        return ToolCalls.tool(definition, OptimizationRequest.class, this::optimize);
    }

    private OptimizationResponse optimize(OptimizationRequest request) {
        var id = SearchId.of("mcp-" + UUID.randomUUID());
        // Stopping a search that has ended does nothing.
        CompletableFuture.delayedExecutor(SEARCH_SECONDS, TimeUnit.SECONDS).execute(() -> searches.stop(id));
        var response = optimizations.optimize(request.withSearchId(id));
        var runnersUp = response.runnersUp();
        return response.toBuilder()
                .runnersUp(runnersUp.subList(0, Math.min(RUNNERS_UP, runnersUp.size())))
                .build();
    }
}
