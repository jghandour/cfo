package com.jagsits.financial.app;

import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.planning.projection.FromPlan;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionEngine.CalculatorRequests;
import com.jagsits.financial.planning.projection.ProjectionEngine.FromPlanRequest;
import com.jagsits.financial.planning.projection.ProjectionEngine.FromPlanRequest.Subject;
import com.jagsits.financial.planning.projection.ProjectionEngine.ProjectionResponse;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.projection.RunInputs;
import java.nio.file.Path;
import java.time.Year;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * One plan the projection checks run on: a projection scenario's request, a benchmark plan or the local plan. What more
 * than one check needs of it (the request as read, the projection as the endpoint gives it and as JSON, the
 * calculators' requests for a subject) is worked out the first time a check asks and kept for the others, so the plan
 * is projected once however many checks run on it: the run itself is shared by the projection plain and explained and
 * the requests ({@link SharedRuns}), and made first by {@link #projection()}, so the calls it records are the run's.
 */
final class PlanCase {

    enum Kind {
        SCENARIO,
        BENCHMARK,
        LOCAL
    }

    private final Kind kind;
    private final String label;
    private final Path file;
    private final ProjectionEngine engine;
    private final FromPlan fromPlan;
    private final JsonMapper json;
    private final UnaryOperator<JsonNode> edit;
    private final Map<String, Object> shared = new HashMap<>();

    PlanCase(Kind kind, String label, Path file, ProjectionEngine engine, FromPlan fromPlan, JsonMapper json) {
        this(kind, label, file, UnaryOperator.identity(), engine, fromPlan, json);
    }

    /** A plan that is a file's with an edit made to it (a benchmark plan drawn down another way). */
    PlanCase(
            Kind kind,
            String label,
            Path file,
            UnaryOperator<JsonNode> edit,
            ProjectionEngine engine,
            FromPlan fromPlan,
            JsonMapper json) {
        this.kind = kind;
        this.label = label;
        this.file = file;
        this.edit = edit;
        this.engine = engine;
        this.fromPlan = fromPlan;
        this.json = json;
    }

    /** A scenario's folder under the projections' ({@code household/couple-survivor}); a plan's path otherwise. */
    String label() {
        return label;
    }

    Path file() {
        return file;
    }

    Kind kind() {
        return kind;
    }

    /** A scenario whose request the endpoint answers (not an {@code invalid-} one). */
    boolean isValidScenario() {
        return kind == Kind.SCENARIO
                && !file.getParent().getFileName().toString().startsWith("invalid-");
    }

    /** A scenario's topic folder; empty for the other plans. */
    String topic() {
        return kind == Kind.SCENARIO ? label.substring(0, label.indexOf('/')) : "";
    }

    /** The valid scenarios and the example and benchmark plans (not the local plan). */
    boolean isValidScenarioOrBenchmark() {
        return isValidScenario() || kind == Kind.BENCHMARK;
    }

    ProjectionRequest request() {
        return memo("request", () -> json.treeToValue(raw(), ProjectionRequest.class));
    }

    /** The plan's calendar: its events (the deaths, who inherits), from the plan normalized. */
    ProjectionEngine.PlanCalendar calendar() {
        return memo("calendar", () -> engine.calendar(request()));
    }

    /** The plan as JSON: the file as written, with the plan's edit if it has one. */
    JsonNode raw() {
        return memo("raw", () -> edit.apply(json.readTree(file.toFile())));
    }

    /** {@code engine.project(request, false)}. */
    ProjectionResponse projection() {
        return memo("projection", () -> {
            RecordedCalls.clear();
            var projection = engine.project(request(), false);
            shared.put("recorded", RecordedCalls.snapshot());
            return projection;
        });
    }

    /** What the recording calculators were asked of this type while {@link #projection()} ran. */
    @SuppressWarnings("unchecked") // written with the projection, a list of what was recorded
    <T> List<T> recorded(Class<T> type) {
        projection();
        return RecordedCalls.of((List<Object>) shared.get("recorded"), type);
    }

    /** {@code engine.project(request, true)}. */
    ProjectionResponse projectionWithExplanation() {
        projection();
        return memo("explained", () -> engine.project(request(), true));
    }

    /** The projection as JSON. */
    JsonNode projectionTree() {
        return memo("projectionTree", () -> json.valueToTree(projection()));
    }

    /** The projection with its explanation, as JSON. */
    JsonNode projectionWithExplanationTree() {
        return memo("explainedTree", () -> json.valueToTree(projectionWithExplanation()));
    }

    /** The calculators' requests for the subject (the plan's start for none), from one projection of the plan. */
    CalculatorRequests calculatorRequests(@Nullable Subject subject) {
        projection();
        return memo(
                "calculatorRequests:" + subject,
                () -> fromPlan.calculatorRequests(FromPlanRequest.builder()
                        .plan(request())
                        .subject(subject)
                        .build()));
    }

    /** Every year's requests from one run of the plan. */
    Map<Year, CalculatorRequests> calculatorRequestsOfEachYear() {
        projection();
        return memo("eachYear", () -> fromPlan.calculatorRequestsOfEachYear(request(), RunInputs.PLAN));
    }

    /** The corporations' requests as filed, each year's, from one run of the plan. */
    Map<Year, List<CorporateTaxRequest>> corporateTaxRequestsAsFiled() {
        projection();
        return memo("filed", () -> fromPlan.corporateTaxRequestsAsFiled(request()));
    }

    /** Lets go of what was worked out, once the plan's last check has run: a shard's plans aren't all held to its end. */
    void forget() {
        shared.clear();
    }

    @SuppressWarnings("unchecked") // a key always holds what its supplier makes
    private <T> T memo(String key, Supplier<T> work) {
        if (!shared.containsKey(key)) {
            shared.put(key, work.get());
        }
        return (T) shared.get(key);
    }

    @Override
    public String toString() {
        return label;
    }
}
