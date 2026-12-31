package com.jagsits.financial.common.validation;

import static java.util.stream.Collectors.joining;
import static org.apache.commons.collections4.CollectionUtils.isEmpty;

import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.LockedInJurisdiction;
import com.jagsits.financial.common.Province;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import org.apache.commons.lang3.Strings;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.InvalidFormatException;
import tools.jackson.databind.exc.InvalidTypeIdException;
import tools.jackson.databind.exc.UnrecognizedPropertyException;

public final class JsonErrors {

    private JsonErrors() {}

    /**
     * Malformed JSON, unknown fields, wrong types and missing or unknown type ids; {@code null} for a body that isn't
     * JSON at all.
     */
    public static Set<ValidationError> of(@Nullable JacksonException jackson) {
        if (jackson instanceof InvalidTypeIdException typeId) {
            // A polymorphic object (e.g. an account, or the request itself) without a type, or with one that has no
            // fields of its own.
            var typeInfo = findTypeInfo(typeId.getBaseType().getRawClass());
            var property = typeInfo != null && !typeInfo.property().isEmpty() ? typeInfo.property() : "_type";
            var path = path(jackson);
            return Set.of(ValidationError.of(
                    path.isEmpty() ? property : path + "." + property,
                    typeId.getTypeId() == null ? "must not be null" : "is not a recognized type"));
        }
        if (jackson == null || isEmpty(jackson.getPath())) {
            return Set.of(ValidationError.of("", "request body is not valid JSON"));
        }
        var message = jackson instanceof UnrecognizedPropertyException
                ? "is not a recognized field"
                : jackson instanceof InvalidFormatException format
                        ? notConvertible(format.getTargetType())
                        : "is not a valid value";
        return Set.of(ValidationError.of(path(jackson), message));
    }

    public static Set<ValidationError> ofParameter(String name, @Nullable Class<?> type) {
        return Set.of(ValidationError.of(name, type == null ? "is not a valid value" : notConvertible(type)));
    }

    // Not Jackson's or Spring's own message: they quote the input and name Java types.
    private static String notConvertible(Class<?> type) {
        if (type == Province.class) {
            return "must be one of "
                    + Arrays.stream(Province.values()).map(Enum::name).collect(joining(", "))
                    + ": no other province's rules are modelled";
        }
        if (type == LockedInJurisdiction.class) {
            return "must be one of "
                    + Arrays.stream(LockedInJurisdiction.values())
                            .map(Enum::name)
                            .collect(joining(", "))
                    + ": no other jurisdiction's locked-in rules are modelled";
        }
        return type.isEnum() ? "is not a recognized value" : "is not a valid value";
    }

    private static @Nullable JsonTypeInfo findTypeInfo(Class<?> root) {
        var visited = new HashSet<Class<?>>();
        var queue = new ArrayDeque<Class<?>>();
        queue.add(root);
        visited.add(root);
        while (!queue.isEmpty()) {
            var current = queue.removeFirst();
            var found = current.getAnnotation(JsonTypeInfo.class);
            if (found != null) {
                return found;
            }
            var sup = current.getSuperclass();
            if (sup != null && visited.add(sup)) {
                queue.add(sup);
            }
            for (var iface : current.getInterfaces()) {
                if (visited.add(iface)) {
                    queue.add(iface);
                }
            }
        }
        return null;
    }

    private static String path(JacksonException e) {
        var path = e.getPath().stream()
                .map(r -> r.getPropertyName() != null ? "." + r.getPropertyName() : "[" + r.getIndex() + "]")
                .collect(joining());
        return Strings.CS.removeStart(path, ".");
    }
}
