package com.jagsits.financial.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.jagsits.financial.app.mcp.ToolSchemas;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.planning.projection.ProjectionEngine.ProjectionResponse;
import io.modelcontextprotocol.json.schema.jackson3.DefaultJsonSchemaValidator;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.json.JsonMapper;

/**
 * Every projection scenario's, benchmark's and local plan's response conforms to the MCP {@code projections} tool's
 * output schema (reusing each plan's already-computed run from {@link SharedRuns} across the shards, rather than
 * projecting every plan a second time single-threaded in {@code McpServerTest}).
 */
@RequiredArgsConstructor
class ProjectionOutputSchemaChecks {

    private final ToolSchemas toolSchemas;
    private final DefaultJsonSchemaValidator validator = new DefaultJsonSchemaValidator();
    private final JsonMapper json = Json.mapper();

    private @Nullable Map<String, Object> schema;

    void theResponseConformsToTheMcpOutputSchema(PlanCase plan) {
        if (schema == null) {
            schema = toolSchemas.outputSchema(ProjectionResponse.class);
        }
        boolean explained = plan.file().getParent().getFileName().toString().startsWith("explained");
        var tree = explained ? plan.projectionWithExplanationTree() : plan.projectionTree();
        var answer = json.treeToValue(tree, Object.class);
        var validation = validator.validate(schema, answer);
        assertThat(validation.valid())
                .as("%s: %s", plan.label(), validation.errorMessage())
                .isTrue();
    }
}
