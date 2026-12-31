package com.jagsits.financial.app.openapi;

import com.jagsits.financial.common.Json;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.providers.ObjectMapperProvider;
import org.springdoc.webmvc.api.OpenApiWebMvcResource;
import org.springframework.util.function.SingletonSupplier;
import tools.jackson.core.type.TypeReference;

/**
 * Builds the live OpenAPI 3.1 spec from springdoc (the same document served at {@code /v3/api-docs}), lazily caching
 * the parsed deep-frozen document on the bean instance.
 */
final class DefaultOpenApiSpec implements OpenApiSpec {

    private final SingletonSupplier<Map<String, Object>> rootSupplier;

    DefaultOpenApiSpec(OpenApiWebMvcResource resource, ObjectMapperProvider mappers) {
        this.rootSupplier = SingletonSupplier.of(() -> {
            var bytes = mappers.jsonMapper().writeValueAsBytes(resource.getOpenApiDocument(Locale.ENGLISH));
            Map<String, Object> parsed = Json.mapper().readValue(bytes, new TypeReference<>() {});
            return freezeMap(parsed);
        });
    }

    @Override
    public Map<String, Object> root() {
        return rootSupplier.obtain();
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
}
