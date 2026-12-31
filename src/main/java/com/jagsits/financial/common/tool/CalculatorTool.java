package com.jagsits.financial.common.tool;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.reference.Calculator;
import java.util.function.Function;
import lombok.Builder;

/**
 * A calculator offered to an AI assistant (the app's MCP server), declared by its vertical beside its controller.
 *
 * @param name        its endpoint's operationId in the API's spec, which names the tool too and whose summary and
 *                    description are the tool's title and description (docs/api.md)
 * @param run         what its endpoint calls: validates the request, then calculates
 * @param calculator  what says the years it computes
 */
@Builder(toBuilder = true)
public record CalculatorTool<Q, R>(
        String name, Class<Q> requestType, Class<R> responseType, Function<Q, R> run, Calculator calculator) {

    public CalculatorTool {
        requireNonNull(name);
        requireNonNull(requestType);
        requireNonNull(responseType);
        requireNonNull(run);
        requireNonNull(calculator);
    }
}
