package com.jagsits.financial.common.validation;

import static org.apache.commons.lang3.StringUtils.isNotEmpty;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.LoadingCache;
import java.util.HashMap;
import java.util.Map;
import org.hibernate.validator.spi.nodenameprovider.JavaBeanProperty;
import org.hibernate.validator.spi.nodenameprovider.Property;
import org.hibernate.validator.spi.nodenameprovider.PropertyNodeNameProvider;

/**
 * A violation's path names each property as the request's JSON does: a field its {@link JsonProperty} renames (an
 * account's kind, {@code _type}) by that name, so the path is one the request can be read by.
 */
public final class JsonPropertyNames implements PropertyNodeNameProvider {

    private final LoadingCache<Class<?>, Map<String, String>> cache =
            Caffeine.newBuilder().maximumSize(1_000).build(JsonPropertyNames::renamed);

    @Override
    public String getName(Property property) {
        // Hibernate Validator's own types: only a bean property is a class's field.
        if (property instanceof JavaBeanProperty bean) {
            return cache.get(bean.getDeclaringClass()).getOrDefault(property.getName(), property.getName());
        }
        return property.getName();
    }

    private static Map<String, String> renamed(Class<?> type) {
        var names = new HashMap<String, String>();
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            for (var field : c.getDeclaredFields()) {
                var json = field.getAnnotation(JsonProperty.class);
                if (json != null && isNotEmpty(json.value())) {
                    names.putIfAbsent(field.getName(), json.value());
                }
            }
        }
        return Map.copyOf(names);
    }
}
