package com.jagsits.financial.app.openapi;

import static java.util.stream.Collectors.counting;
import static java.util.stream.Collectors.groupingBy;
import static org.apache.commons.lang3.StringUtils.lowerCase;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.PathItem;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.springdoc.core.customizers.OpenApiCustomizer;

/**
 * Each operation's id from its path, so a new endpoint has its name with nothing written on it, and the MCP tools and
 * the command line name it alike (docs/api.md, The OpenAPI spec): the path after the API's prefix, its segments joined
 * by {@code -}, path variables left out ({@code /api/v1/corporate/tax/years} is {@code corporate-tax-years}). Where two
 * operations would share a name, each takes its HTTP method after it ({@code plans-get}, {@code plans-put}), and a
 * collection {@code GET} beside an item {@code GET} takes {@code -list} ({@code plans-list}).
 */
final class OperationIds implements OpenApiCustomizer {

    private static final String PREFIX = "/api/v1/";

    @Override
    public void customise(OpenAPI api) {
        Map<String, Long> shared = api.getPaths().entrySet().stream()
                .flatMap(path -> path.getValue().readOperations().stream().map(_ -> name(path.getKey())))
                .collect(groupingBy(name -> name, counting()));
        Map<String, Long> sharedByMethod = api.getPaths().entrySet().stream()
                .flatMap(path -> path.getValue().readOperationsMap().keySet().stream()
                        .map(method -> name(path.getKey()) + "-" + method(method)))
                .collect(groupingBy(key -> key, counting()));
        api.getPaths()
                .forEach((path, item) -> item.readOperationsMap().forEach((method, operation) -> {
                    var name = name(path);
                    var methodName = method(method);
                    var key = name + "-" + methodName;
                    String id;
                    if (method == PathItem.HttpMethod.GET
                            && !path.contains("{")
                            && sharedByMethod.getOrDefault(key, 0L) > 1) {
                        id = name + "-list";
                    } else if (shared.getOrDefault(name, 0L) > 1) {
                        id = key;
                    } else {
                        id = name;
                    }
                    operation.setOperationId(id);
                }));
    }

    static String name(String path) {
        if (!path.startsWith(PREFIX)) {
            throw new IllegalStateException(path + " isn't under " + PREFIX);
        }
        return Arrays.stream(path.substring(PREFIX.length()).split("/"))
                .filter(segment -> !segment.startsWith("{"))
                .collect(Collectors.joining("-"));
    }

    private static String method(PathItem.HttpMethod method) {
        return lowerCase(method.name(), Locale.ROOT);
    }
}
