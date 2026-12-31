package com.jagsits.financial.app;

import com.jagsits.financial.common.Maps;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.springframework.core.MethodParameter;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * What each amount an operation reads and answers is, by its path in the JSON (AmountPaths), for a page to label its
 * inputs and results with (docs/ui.md, Conventions, Form lines): the operation by its operationId, its method
 * and path from the commands' table (api/commands.tsv, the spec's), its types from the handler method serving it.
 */
@RestController
@RequiredArgsConstructor
// Built by WebBeanConfig (nothing is scanned), not autowired.
@SuppressWarnings("SpringJavaInjectionPointsAutowiringInspection")
class SourcesController {

    private final AmountPaths amountPaths;
    private final Map<String, Endpoint> endpoints;
    private final RequestMappingHandlerMapping mappings;

    /** An operation as the commands' table has it. */
    @Builder(toBuilder = true)
    record Endpoint(RequestMethod method, String path) {}

    /**
     * @param request  each amount the request takes, by its path; left out for an operation with no body
     * @param response each amount the response answers, by its path
     */
    @Builder(toBuilder = true)
    record Sources(Map<String, List<AmountSource>> request, Map<String, List<AmountSource>> response) {

        Sources {
            request = Maps.copyOf(request);
            response = Maps.copyOf(response);
        }
    }

    @ApiResponse(responseCode = "200", description = "The operation's amounts' sources")
    @ApiResponse(responseCode = "404", description = "No operation has the id", content = @Content)
    @Operation(
            summary = "Amount sources",
            description = "What each amount an operation reads and answers is, by its path in the JSON: its"
                    + " form line, statute or the planner's figure, for the operation named by its"
                    + " operationId. 404 when no operation has the id.")
    @GetMapping("/api/v1/sources/{operationId}")
    public ResponseEntity<Sources> sources(@PathVariable String operationId) {
        return ResponseEntity.of(Optional.ofNullable(endpoints.get(operationId))
                .flatMap(this::handler)
                .map(handler -> Sources.builder()
                        .request(body(handler).map(amountPaths::of).orElse(Map.of()))
                        .response(answer(handler).map(amountPaths::of).orElse(Map.of()))
                        .build()));
    }

    private Optional<HandlerMethod> handler(Endpoint endpoint) {
        return mappings.getHandlerMethods().entrySet().stream()
                .filter(mapping ->
                        mapping.getKey().getMethodsCondition().getMethods().contains(endpoint.method())
                                && mapping.getKey().getPatternValues().contains(endpoint.path()))
                .map(Map.Entry::getValue)
                .findFirst();
    }

    private static Optional<Type> body(HandlerMethod handler) {
        return Arrays.stream(handler.getMethodParameters())
                .filter(parameter -> parameter.hasParameterAnnotation(RequestBody.class))
                .map(MethodParameter::getGenericParameterType)
                .findFirst();
    }

    /** What the method returns, a {@code ResponseEntity}'s body; none for nothing. */
    private static Optional<Type> answer(HandlerMethod handler) {
        Type returned = handler.getMethod().getGenericReturnType();
        if (returned instanceof ParameterizedType entity && entity.getRawType() == ResponseEntity.class) {
            returned = entity.getActualTypeArguments()[0];
        }
        return returned == void.class || returned == Void.class ? Optional.empty() : Optional.of(returned);
    }
}
