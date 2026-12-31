package com.jagsits.financial.app.mcp;

import static java.util.function.Function.identity;
import static java.util.stream.Collectors.toMap;

import com.jagsits.financial.app.AmountPaths;
import com.jagsits.financial.app.guide.Guide;
import com.jagsits.financial.common.reference.CalculatorYears;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.common.tool.CalculatorTool;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncResourceSpecification;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import jakarta.validation.constraints.NotNull;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
final class DefaultCalculatorTools implements CalculatorTools {

    private static final String YEARS = "calculator-years";

    private final ToolSchemas schemas;
    private final PublishedYears publishedYears;
    private final AmountPaths amountPaths;
    private final Guide guide;

    @Override
    public List<SyncToolSpecification> specifications(List<CalculatorTool<?, ?>> tools) {
        return Stream.concat(tools.stream().map(this::specification), Stream.of(years(tools)))
                .toList();
    }

    private <Q, R> SyncToolSpecification specification(CalculatorTool<Q, R> tool) {
        var definition = Tool.builder(tool.name(), schemas.inputSchema(tool.name(), tool.requestType()))
                .outputSchema(schemas.outputSchema(tool.responseType()))
                .title(schemas.summary(tool.name()))
                .description(schemas.description(tool.name()) + ToolCalls.sources(guide, tool.name())
                        + " The years it computes and the provinces it has rules for: " + YEARS + ".")
                .annotations(ToolCalls.calculation(schemas.summary(tool.name())))
                .build();
        return ToolCalls.tool(definition, tool.requestType(), tool.run());
    }

    @Override
    public List<SyncResourceSpecification> results(List<CalculatorTool<?, ?>> tools) {
        return tools.stream()
                .map(tool -> ToolCalls.results(amountPaths, tool.name(), tool.responseType()))
                .toList();
    }

    private SyncToolSpecification years(List<CalculatorTool<?, ?>> tools) {
        // toMap's inferred type arguments read as nullable; every tool has a name and none is null.
        @SuppressWarnings("NullableProblems")
        Map<String, CalculatorTool<?, ?>> byName = tools.stream().collect(toMap(CalculatorTool::name, identity()));
        var definition = Tool.builder(
                        YEARS, yearsSchema(byName.keySet().stream().sorted().toList()))
                .outputSchema(schemas.outputSchema(CalculatorYears.class))
                .title("Calculator years")
                .description("The years a calculator computes, each estimated when a table it reads isn't published for"
                        + " it (the latest earlier one stands in, grown with inflation where indexed), with the provinces"
                        + " whose rules it has; and the province a request that names none is taken to be in.")
                .annotations(ToolCalls.calculation("Calculator years"))
                .build();
        return ToolCalls.tool(definition, YearsRequest.class, request -> {
            if (request.tool() == null) {
                throw new InvalidRequestException(List.of(ValidationError.of("tool", "must not be null")));
            }
            CalculatorTool<?, ?> tool = byName.get(request.tool());
            if (tool == null) {
                throw new InvalidRequestException(List.of(ValidationError.of("tool", "is not a recognized value")));
            }
            return publishedYears.of(tool.calculator());
        });
    }

    /** In a fixed order, so the tool list reads the same on every run. */
    private static Map<String, Object> yearsSchema(List<String> toolNames) {
        var tool = new LinkedHashMap<String, Object>();
        tool.put("type", "string");
        tool.put("enum", toolNames);
        var schema = new LinkedHashMap<String, Object>();
        schema.put("type", "object");
        schema.put("properties", Map.of("tool", tool));
        schema.put("required", List.of("tool"));
        schema.put("additionalProperties", false);
        return schema;
    }

    @Builder(toBuilder = true)
    record YearsRequest(@NotNull String tool) {}
}
