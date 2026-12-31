package com.jagsits.financial.common;

import static java.util.stream.Collectors.joining;

import com.fasterxml.jackson.annotation.JsonTypeInfo;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.DatabindContext;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.annotation.JsonTypeIdResolver;
import tools.jackson.databind.jsontype.impl.TypeIdResolverBase;

/**
 * A polymorphic request part each province has its own type of, picked by {@code _type}, the province's code: the
 * province's type is the base's in its package, named for the province in place of "Provincial", so the shared base
 * names no province and a province adds its type by adding its class. On a base:
 * {@code @JsonTypeInfo(use = NAME, property = "_type")} with {@code @JsonTypeIdResolver(ProvincialTypes.class)}, each
 * province's type {@code @JsonTypeName} its code.
 */
public final class ProvincialTypes extends TypeIdResolverBase {

    private static final String SHARED_PREFIX = "Provincial";

    @Nullable
    private JavaType base;

    @Override
    public void init(JavaType baseType) {
        base = baseType;
    }

    public static List<Class<?>> subtypes(Class<?> base) {
        return Arrays.stream(Province.values())
                .flatMap(province -> find(base, province).stream())
                .toList();
    }

    @Override
    public String idFromValue(DatabindContext context, Object value) {
        return idFromValueAndType(context, value, value.getClass());
    }

    @Override
    public String idFromValueAndType(DatabindContext context, @Nullable Object value, Class<?> type) {
        var base = declaringBase(baseType().getRawClass());
        return Arrays.stream(Province.values())
                .filter(province -> type.getName().equals(name(base, province)))
                .findFirst()
                .map(Province::name)
                .orElseThrow(() -> new IllegalArgumentException(type + " is no province's type of " + base));
    }

    @Override
    public @Nullable JavaType typeFromId(DatabindContext context, String id) {
        var base = baseType();
        return Arrays.stream(Province.values())
                .filter(province -> province.name().equals(id))
                .findFirst()
                .flatMap(province -> find(declaringBase(base.getRawClass()), province))
                .map(type -> context.constructSpecializedType(base, type))
                .orElse(null);
    }

    @Override
    public JsonTypeInfo.Id getMechanism() {
        return JsonTypeInfo.Id.NAME;
    }

    private JavaType baseType() {
        if (base == null) {
            throw new IllegalStateException("Not initialized with its base type");
        }
        return base;
    }

    /**
     * The shared type that names this resolver: a value written on its own (its own type the root) is resolved from its
     * province's type, which only inherits the annotation.
     */
    private static Class<?> declaringBase(Class<?> type) {
        var annotation = type.getDeclaredAnnotation(JsonTypeIdResolver.class);
        if (annotation != null && annotation.value() == ProvincialTypes.class) {
            return type;
        }
        return Arrays.stream(type.getInterfaces())
                .filter(i -> i.isAnnotationPresent(JsonTypeIdResolver.class))
                .findFirst()
                .<Class<?>>map(ProvincialTypes::declaringBase)
                .orElse(type);
    }

    private static Optional<Class<?>> find(Class<?> base, Province province) {
        try {
            return Optional.of(Class.forName(name(base, province), false, base.getClassLoader()));
        } catch (ClassNotFoundException e) {
            return Optional.empty();
        }
    }

    private static String name(Class<?> base, Province province) {
        String prefix = Arrays.stream(province.getTitle().split("[^\\p{L}]+"))
                .map(StringUtils::capitalize)
                .collect(joining());
        return base.getPackageName() + "." + prefix + Strings.CS.removeStart(base.getSimpleName(), SHARED_PREFIX);
    }
}
