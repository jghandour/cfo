package com.jagsits.financial.app.mcp;

import java.util.Map;

/**
 * What a tool is from the API's spec: its title and description, the operation's summary and description, and its
 * input and output schemas, those of its request and response types, bundled to stand alone.
 */
public interface ToolSchemas {

    /**
     * The arguments of the tool that calls the operation: its request body's schema, which must be the request type's,
     * or its query's parameters.
     */
    Map<String, Object> inputSchema(String operationId, Class<?> requestType);

    /**
     * A tool whose arguments are a request type under a property of its own, with others beside it.
     *
     * @param beside the other properties' schemas, by name; none is required
     */
    Map<String, Object> inputSchema(String property, Class<?> requestType, Map<String, Object> beside);

    Map<String, Object> outputSchema(Class<?> responseType);

    /** The operation's summary in the spec: the tool's title. */
    String summary(String operationId);

    /** The operation's description in the spec: the tool's own, a plan tool's with what it adds. */
    String description(String operationId);
}
