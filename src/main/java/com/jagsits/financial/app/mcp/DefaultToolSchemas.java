package com.jagsits.financial.app.mcp;

import static java.util.Objects.requireNonNull;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.jagsits.financial.app.openapi.OpenApiSpec;
import com.jagsits.financial.app.openapi.SchemaNames;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The tools' input and output schemas from the live OpenAPI spec (docs/api.md, The OpenAPI spec), read once. A
 * tool's schema is self-contained, so every schema its request or response type reaches is copied into its own
 * {@code $defs}, and what only the spec's dialect holds is left out: a computed value ({@code readOnly}) is never sent
 * and a field only read ({@code writeOnly}) never answered, and {@code writeOnly}, {@code readOnly} and
 * {@code discriminator} are OpenAPI's keywords, not JSON Schema's, and {@code x-sources} the description's own source
 * structured (each kind's {@code _type} stays a required
 * {@code const}). An input object with properties takes none besides them, as the API's requests do; an output one
 * stays open, so a client that checks an answer still takes it once a response gains a field.
 */
final class DefaultToolSchemas implements ToolSchemas {

    private static final String SCHEMAS = "#/components/schemas/";
    private static final String DEFS = "#/$defs/";
    private static final String DIALECT = "https://json-schema.org/draft/2020-12/schema";

    private final Cache<List<Object>, Map<String, Object>> inputCache =
            Caffeine.newBuilder().maximumSize(256).build();
    private final Cache<Class<?>, Map<String, Object>> outputCache =
            Caffeine.newBuilder().maximumSize(256).build();

    private final Map<String, Object> schemas;
    private final Map<String, Map<String, Object>> operations;

    DefaultToolSchemas(OpenApiSpec spec) {
        var root = spec.root();
        schemas = child(child(root, "components"), "schemas");
        var byId = new HashMap<String, Map<String, Object>>();
        for (var path : child(root, "paths").values()) {
            for (var item : asSchema((Map<?, ?>) path).values()) {
                if (item instanceof Map<?, ?> map) {
                    var op = asSchema(map);
                    if (op.get("operationId") instanceof String id) {
                        byId.put(id, op);
                    }
                }
            }
        }
        operations = byId;
    }

    @Override
    public Map<String, Object> inputSchema(String operationId, Class<?> requestType) {
        return requireNonNull(inputCache.get(List.of(operationId, requestType), _ -> {
            var operation = operation(operationId);
            var body = operation.get("requestBody");
            if (body == null) {
                return freezeMap(new Bundle(Direction.INPUT).of(queryOf(operation)));
            }
            var name = SchemaNames.classNamed(requestType);
            var read = child(child(child(asSchema((Map<?, ?>) body), "content"), "application/json"), "schema")
                    .get("$ref");
            if (!(SCHEMAS + name).equals(read)) {
                throw new IllegalStateException(operationId + " reads " + read + ", not " + requestType.getName());
            }
            return freezeMap(new Bundle(Direction.INPUT).of(child(schemas, name)));
        }));
    }

    @Override
    public String summary(String operationId) {
        return text(operationId, "summary");
    }

    @Override
    public String description(String operationId) {
        return text(operationId, "description");
    }

    private String text(String operationId, String keyword) {
        var text = operation(operationId).get(keyword);
        if (!(text instanceof String string) || string.isBlank()) {
            throw new IllegalStateException("The spec's operation " + operationId + " has no " + keyword);
        }
        return string;
    }

    private Map<String, Object> operation(String operationId) {
        var operation = operations.get(operationId);
        if (operation == null) {
            throw new IllegalStateException("The spec has no operation " + operationId);
        }
        return operation;
    }

    /** A request a GET endpoint reads from its query has no schema of its own: its parameters are the properties. */
    private static Map<String, Object> queryOf(Map<String, Object> operation) {
        var properties = new LinkedHashMap<String, Object>();
        var required = new ArrayList<String>();
        for (var parameter : (List<?>) requireNonNull(operation.get("parameters"))) {
            var query = asSchema((Map<?, ?>) parameter);
            var name = (String) requireNonNull(query.get("name"));
            properties.put(name, requireNonNull(query.get("schema")));
            if (Boolean.TRUE.equals(query.get("required"))) {
                required.add(name);
            }
        }
        return objectOf(properties, required);
    }

    @Override
    public Map<String, Object> inputSchema(String property, Class<?> requestType, Map<String, Object> beside) {
        var properties = new LinkedHashMap<String, Object>();
        properties.put(property, Map.of("$ref", SCHEMAS + SchemaNames.classNamed(requestType)));
        properties.putAll(beside);
        return new Bundle(Direction.INPUT).of(objectOf(properties, List.of(property)));
    }

    @Override
    public Map<String, Object> outputSchema(Class<?> responseType) {
        return requireNonNull(outputCache.get(
                responseType,
                type -> freezeMap(new Bundle(Direction.OUTPUT).of(child(schemas, SchemaNames.classNamed(type))))));
    }

    private static Map<String, Object> freezeMap(Map<?, ?> source) {
        var copy = new LinkedHashMap<String, Object>(source.size());
        source.forEach((k, v) -> copy.put((String) k, freezeValue(v)));
        return Collections.unmodifiableMap(copy);
    }

    private static @Nullable Object freezeValue(@Nullable Object value) {
        if (value instanceof Map<?, ?> map) {
            return freezeMap(map);
        }
        if (value instanceof List<?> list) {
            var copy = new ArrayList<@Nullable Object>(list.size());
            for (var item : list) {
                copy.add(freezeValue(item));
            }
            return Collections.unmodifiableList(copy);
        }
        return value;
    }

    /** In the order the spec's own schemas have, so the tools' schemas read alike. */
    private static Map<String, Object> objectOf(Map<String, Object> properties, List<String> required) {
        var object = new LinkedHashMap<String, Object>();
        object.put("type", "object");
        object.put("properties", properties);
        if (!required.isEmpty()) {
            object.put("required", required);
        }
        return object;
    }

    /** Which way a schema's values go: a property only the other way has is left out. */
    @RequiredArgsConstructor
    private enum Direction {
        INPUT("readOnly"),
        OUTPUT("writeOnly");

        private final String leftOut;

        boolean keeps(@Nullable Object property) {
            return !(property instanceof Map<?, ?> map && Boolean.TRUE.equals(map.get(leftOut)));
        }

        /**
         * A field the spec requires, as validation holds it, is required of a request; an answer leaves out what is
         * empty (the API's mapper, {@code NON_EMPTY}), as an optimization's own choice its values, so it is held to a
         * kind's {@code _type} alone.
         */
        boolean requires(String name, @Nullable Object property) {
            return this == INPUT ? keeps(property) : name.equals("_type");
        }
    }

    @RequiredArgsConstructor
    private final class Bundle {

        private final Direction direction;
        private final Map<String, Object> defs = new TreeMap<>();
        private final Set<String> reached = new HashSet<>();
        private final ArrayDeque<String> pending = new ArrayDeque<>();

        Map<String, Object> of(Map<String, Object> root) {
            var schema = schema(root);
            while (!pending.isEmpty()) {
                var name = pending.poll();
                defs.put(name, schema(child(schemas, name)));
            }
            var bundle = new LinkedHashMap<String, Object>();
            bundle.put("$schema", DIALECT);
            if (!defs.isEmpty()) {
                bundle.put("$defs", defs);
            }
            bundle.putAll(schema);
            return bundle;
        }

        /** A schema's keywords: its subschemas converted, every other keyword (an enum, a const) as it is. */
        private Map<String, Object> schema(Map<String, Object> node) {
            var converted = new LinkedHashMap<String, Object>();
            node.forEach((keyword, value) -> {
                switch (keyword) {
                    case "readOnly", "writeOnly", "discriminator", "x-sources" -> {}
                    case "$ref" -> converted.put(keyword, reference((String) value));
                    case "properties" -> converted.put(keyword, properties(node));
                    case "required" -> {
                        var required = required(node);
                        if (!required.isEmpty()) {
                            converted.put(keyword, required);
                        }
                    }
                    case "items", "additionalProperties", "not" -> converted.put(keyword, subschema(value));
                    case "oneOf", "anyOf", "allOf", "prefixItems" ->
                        converted.put(
                                keyword,
                                ((List<?>) value).stream().map(this::subschema).toList());
                    default -> converted.put(keyword, value);
                }
            });
            if (direction == Direction.INPUT
                    && node.containsKey("properties")
                    && !node.containsKey("additionalProperties")) {
                converted.put("additionalProperties", false);
            }
            return converted;
        }

        private Object subschema(Object value) {
            return value instanceof Map<?, ?> map ? schema(asSchema(map)) : value;
        }

        private Map<String, Object> properties(Map<String, Object> node) {
            var kept = new LinkedHashMap<String, Object>();
            child(node, "properties").forEach((name, property) -> {
                if (direction.keeps(property)) {
                    kept.put(name, subschema(property));
                }
            });
            return kept;
        }

        /** What goes this way, so a computed value's name is not required of the model. */
        private List<?> required(Map<String, Object> node) {
            var properties = node.get("properties") == null ? Map.<String, Object>of() : child(node, "properties");
            return ((List<?>) requireNonNull(node.get("required")))
                    .stream()
                            .filter(name -> direction.requires((String) name, properties.get(name)))
                            .toList();
        }

        private String reference(String ref) {
            var name = ref.substring(SCHEMAS.length());
            if (reached.add(name)) {
                pending.add(name);
            }
            return DEFS + name;
        }
    }

    // The spec is JSON: an object is a map by string.
    @SuppressWarnings("unchecked")
    private static Map<String, Object> asSchema(Map<?, ?> map) {
        return (Map<String, Object>) map;
    }

    private static Map<String, Object> child(Map<String, Object> node, String name) {
        return asSchema((Map<?, ?>) requireNonNull(node.get(name), name));
    }
}
