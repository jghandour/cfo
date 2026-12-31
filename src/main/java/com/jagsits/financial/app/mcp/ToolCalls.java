package com.jagsits.financial.app.mcp;

import static java.util.Objects.requireNonNullElse;

import com.jagsits.financial.app.AmountPaths;
import com.jagsits.financial.app.AmountSources;
import com.jagsits.financial.app.guide.Guide;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.AmountsTaken;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.JsonErrors;
import com.jagsits.financial.common.validation.ValidationError;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncResourceSpecification;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.ReadResourceResult;
import io.modelcontextprotocol.spec.McpSchema.Resource;
import io.modelcontextprotocol.spec.McpSchema.TextResourceContents;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import io.modelcontextprotocol.spec.McpSchema.ToolAnnotations;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** What the calculators' tools and the plan's share: a call answered as its endpoint, and its amounts' resource. */
final class ToolCalls {

    static final String RESULTS = "cfo://results/";

    private ToolCalls() {}

    /** A tool that reads its request as the endpoint does and answers with what {@code run} gives. */
    static <Q> SyncToolSpecification tool(Tool definition, Class<Q> requestType, Function<Q, ?> run) {
        return SyncToolSpecification.builder()
                .tool(definition)
                .callHandler((_, call) -> call(requestType, run, call.arguments()))
                .build();
    }

    /**
     * Read with the API's mapper from the arguments as JSON, written plainly so an empty value stays as sent. The answer
     * is the endpoint's JSON twice: as the tool's structured content, which the SDK checks against its output schema,
     * and as text, for a client that reads only that.
     */
    static <Q> CallToolResult call(Class<Q> requestType, Function<Q, ?> run, @Nullable Map<String, Object> arguments) {
        Q request;
        var taken = new ArrayList<Warning>();
        try {
            request = AmountsTaken.recording(Json.mapper().readerFor(requestType), taken)
                    .readValue(JsonMapper.shared().writeValueAsString(requireNonNullElse(arguments, Map.of())));
        } catch (JacksonException e) {
            return invalid(JsonErrors.of(e));
        }
        try {
            var answer = Json.mapper().writeValueAsString(AmountsTaken.withWarnings(run.apply(request), taken));
            return CallToolResult.builder()
                    .structuredContent(Json.mapper().readValue(answer, Object.class))
                    .addTextContent(answer)
                    .build();
        } catch (InvalidRequestException e) {
            return invalid(e.getErrors());
        }
    }

    private static CallToolResult invalid(Collection<ValidationError> errors) {
        return CallToolResult.builder()
                .isError(true)
                .addTextContent(Json.mapper().writeValueAsString(Map.of("errors", errors)))
                .build();
    }

    static ToolAnnotations calculation(String title) {
        return ToolAnnotations.builder()
                .title(title)
                .readOnlyHint(true)
                .destructiveHint(false)
                .idempotentHint(true)
                .openWorldHint(false)
                .build();
    }

    /** The tool's description's last part: where a model reads what its inputs and amounts are. */
    static String sources(Guide guide, String name) {
        var section = guide.documenting(name)
                .orElseThrow(() -> new IllegalStateException("No guide section documents " + name));
        return " What each input means: the resource " + Guide.uri(section)
                + "; what each amount it answers is (its form line, statute or the planner's figure): the resource "
                + RESULTS + name + ".";
    }

    static SyncResourceSpecification results(AmountPaths amountPaths, String name, Class<?> responseType) {
        var resource = Resource.builder(RESULTS + name, name + " results")
                .description("What each amount " + name + " answers is, by its path in the response")
                .mimeType("text/plain")
                .build();
        return new SyncResourceSpecification(
                resource,
                (_, _) -> ReadResourceResult.builder(List.of(TextResourceContents.builder(
                                        resource.uri(),
                                        "What each amount " + name
                                                + " answers is, by its path in the response: a list's items are [], a map's values .*, a"
                                                + " part that differs by _type each type in parentheses.\n\n"
                                                + String.join("\n", lines(amountPaths, responseType)) + "\n")
                                .mimeType(resource.mimeType())
                                .build()))
                        .build());
    }

    /** Each amount's path and its sources' text ("netIncome: T1 23600, Net income"). */
    private static List<String> lines(AmountPaths amountPaths, Class<?> responseType) {
        return amountPaths.of(responseType).entrySet().stream()
                .map(path -> path.getKey() + ": "
                        + AmountSources.text(path.getValue()).orElseThrow())
                .toList();
    }
}
