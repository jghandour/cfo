package com.jagsits.financial.app.openapi;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springdoc.core.customizers.OpenApiCustomizer;

/**
 * The 400 every operation that reads a body or a query answers an invalid one with (app.ApiExceptionHandler): the
 * problem, its {@code errors} each a field's path and what's wrong with it.
 */
final class ErrorResponses implements OpenApiCustomizer {

    private static final String PROBLEM = "Problem";
    private static final String ERROR = "ValidationError";
    private static final String PROBLEM_JSON = "application/problem+json";
    private static final String SCHEMAS = "#/components/schemas/";

    @Override
    public void customise(OpenAPI api) {
        api.getComponents().addSchemas(ERROR, error()).addSchemas(PROBLEM, problem());
        api.getPaths()
                .values()
                .forEach(item -> item.readOperations().stream()
                        .filter(ErrorResponses::readsInput)
                        .forEach(operation -> operation.getResponses().addApiResponse("400", badRequest())));
    }

    private static boolean readsInput(Operation operation) {
        return operation.getRequestBody() != null
                || (operation.getParameters() != null
                        && operation.getParameters().stream().anyMatch(p -> "query".equals(p.getIn())));
    }

    private static ApiResponse badRequest() {
        return new ApiResponse()
                .description("The request is invalid: each error by its field's path")
                .content(new Content()
                        .addMediaType(PROBLEM_JSON, new MediaType().schema(new Schema<>().$ref(SCHEMAS + PROBLEM))));
    }

    private static Schema<?> problem() {
        return object(
                Map.of(
                        "type", typed("string"),
                        "title", typed("string"),
                        "status", typed("integer"),
                        "detail", typed("string"),
                        "instance", typed("string"),
                        "errors", typed("array").items(new Schema<>().$ref(SCHEMAS + ERROR))),
                List.of("status", "errors"));
    }

    private static Schema<?> error() {
        return object(
                Map.of(
                        "field", typed("string").description("The field's path in the request"),
                        "message", typed("string").description("What's wrong with it")),
                List.of("field", "message"));
    }

    /** The spec's writer orders an object's properties by name, so the map's order is no matter. */
    private static Schema<Object> object(Map<String, Schema<?>> properties, List<String> required) {
        var object = typed("object");
        properties.forEach(object::addProperty);
        object.setRequired(required);
        return object;
    }

    /** As OpenAPI 3.1 writes a type, which springdoc's 3.1 spec reads (not the 3.0 {@code type}). */
    private static Schema<Object> typed(String type) {
        Schema<Object> schema = new Schema<>();
        schema.setTypes(Set.of(type));
        return schema;
    }
}
