package com.jagsits.financial.app;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Not a check: writes whole projections to compare before and after a change meant to keep results identical
 * (`tools/dumps/compare.sh base`, change, `compare.sh check`). Runs only with -Pdump. The plans: the example, the
 * corporate couple, the same with PROPORTIONAL funding, the large family, and the local plan when present, each
 * explained (with every year's booked flows). A plan without a start date gets a fixed one, so dumps from different
 * days compare. ProjectionScenarioChecksTest checks the same plans.
 */
@Tag("dump")
@SpringBootTest(classes = CfoApplication.class)
class PlanDumpTest {

    private static final LocalDate START = LocalDate.parse("2026-10-13");
    private static final String CORPORATE = "src/test/resources/benchmark/corporate-couple.json";

    @Autowired
    ProjectionEngine engine;

    final JsonMapper json = Json.mapper();

    @Test
    void dump() throws Exception {
        var out = Path.of("target/dumps", System.getProperty("dump.label", "current"));
        Files.createDirectories(out);
        for (var plan : plans(json).entrySet()) {
            Files.writeString(
                    out.resolve(plan.getKey() + ".json"),
                    Json.mapper()
                            .writerWithDefaultPrettyPrinter()
                            .writeValueAsString(engine.project(request(json, plan.getValue()), true)));
        }
    }

    static Map<String, ObjectNode> plans(JsonMapper json) {
        var plans = new LinkedHashMap<String, ObjectNode>();
        plans.put("example", read(json, "src/main/resources/ui/planning/example.json"));
        plans.put("corporate", read(json, CORPORATE));
        plans.put("corporate-june", read(json, "src/test/resources/benchmark/corporate-couple-june.json"));
        var proportional = read(json, CORPORATE);
        ((ObjectNode) proportional.get("drawdown")).put("split", "PROPORTIONAL");
        plans.put("proportional", proportional);
        plans.put("large-family", read(json, "src/test/resources/benchmark/large-family.json"));
        var local = Path.of("plans/local-plan.json");
        if (Files.exists(local)) {
            plans.put("local", read(json, local.toString()));
        }
        return plans;
    }

    static ProjectionRequest request(JsonMapper json, ObjectNode plan) {
        var request = json.treeToValue(plan, ProjectionRequest.class);
        return request.findStartDate().isEmpty() ? request.withStartDate(START) : request;
    }

    private static ObjectNode read(JsonMapper json, String path) {
        return (ObjectNode) json.readTree(Path.of(path).toFile());
    }
}
