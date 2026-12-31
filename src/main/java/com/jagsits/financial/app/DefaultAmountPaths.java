package com.jagsits.financial.app;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.annotation.JsonTypeName;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.OnForm;
import java.lang.reflect.Modifier;
import java.lang.reflect.Type;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.BeanProperty;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.jsonFormatVisitors.JsonArrayFormatVisitor;
import tools.jackson.databind.jsonFormatVisitors.JsonFormatVisitable;
import tools.jackson.databind.jsonFormatVisitors.JsonFormatVisitorWrapper;
import tools.jackson.databind.jsonFormatVisitors.JsonMapFormatVisitor;
import tools.jackson.databind.jsonFormatVisitors.JsonObjectFormatVisitor;

/**
 * A polymorphic part's types aren't registered with Jackson (each province's own, named by {@code @JsonTypeName}), so
 * they're found on the classpath (WebBeanConfig).
 */
@RequiredArgsConstructor
final class DefaultAmountPaths implements AmountPaths {

    private static final Set<Class<?>> AMOUNTS = Set.of(Money.class, Rate.class, Factor.class);

    private final Function<Class<?>, List<Class<?>>> kinds;
    private final Cache<Type, Map<String, List<AmountSource>>> pathsCache =
            Caffeine.newBuilder().maximumSize(512).build();

    @Override
    public Map<String, List<AmountSource>> of(Type type) {
        return requireNonNull(pathsCache.get(type, t -> {
            var walk = new Walk();
            walk.walk(Json.mapper().constructType(t), "", null, List.of());
            return Collections.unmodifiableMap(walk.paths);
        }));
    }

    private final class Walk {
        private final Map<String, List<AmountSource>> paths = new LinkedHashMap<>();
        private final Set<List<AmountSource>> inherited = Collections.newSetFromMap(new IdentityHashMap<>());
        private final Deque<JavaType> inside = new ArrayDeque<>();

        private void walk(JavaType type, String path, @Nullable Form scope, List<AmountSource> held) {
            Class<?> raw = type.getRawClass();
            if (inside.contains(type)) {
                return;
            }
            if (raw.isAnnotationPresent(JsonTypeInfo.class)
                    && (raw.isInterface() || Modifier.isAbstract(raw.getModifiers()))) {
                var context = Json.mapper()._serializationContext();
                var typed = context.findTypeSerializer(type);
                for (Class<?> kind : kinds.apply(raw)) {
                    var name = typed != null
                            ? typed.getTypeIdResolver().idFromValueAndType(context, null, kind)
                            : kind.isAnnotationPresent(JsonTypeName.class)
                                    ? kind.getAnnotation(JsonTypeName.class).value()
                                    : kind.getSimpleName();
                    walk(Json.mapper().constructType(kind), path + "(" + name + ")", scope, held);
                }
                return;
            }
            inside.push(type);
            Json.mapper().acceptJsonFormatVisitor(type, new JsonFormatVisitorWrapper.Base() {
                @Override
                public JsonObjectFormatVisitor expectObjectFormat(JavaType t) {
                    return new JsonObjectFormatVisitor.Base(getContext()) {
                        @Override
                        // Jackson returns null for an annotation the accessor lacks; IntelliJ takes it as never null.
                        @SuppressWarnings("ConstantValue")
                        public void property(BeanProperty property) {
                            String field = path.isEmpty() ? property.getName() : path + "." + property.getName();
                            var own = AmountSources.of(property::getAnnotation, scope);
                            // A record's amounts with no sources of their own take its holder's.
                            var holder = !own.isEmpty() && property.getType().isRecordType();
                            boolean takesHeld = own.isEmpty()
                                    && AMOUNTS.contains(property.getType().getRawClass());
                            var sources = takesHeld ? held : own;
                            if (!sources.isEmpty()) {
                                if (paths.putIfAbsent(field, sources) == null && takesHeld) {
                                    inherited.add(held);
                                }
                            }
                            var onForm = property.getAnnotation(OnForm.class);
                            walk(
                                    property.getType(),
                                    field,
                                    onForm == null ? scope : onForm.value(),
                                    holder ? own : held);
                            // Its amounts say it, so it isn't a line of its own.
                            if (holder && inherited.contains(own)) {
                                paths.remove(field, own);
                            }
                        }

                        @Override
                        public void optionalProperty(BeanProperty property) {
                            property(property);
                        }
                    };
                }

                @Override
                public JsonArrayFormatVisitor expectArrayFormat(JavaType t) {
                    return new JsonArrayFormatVisitor.Base(getContext()) {
                        @Override
                        public void itemsFormat(JsonFormatVisitable handler, JavaType element) {
                            walk(element, path + "[]", scope, held);
                        }
                    };
                }

                @Override
                public JsonMapFormatVisitor expectMapFormat(JavaType t) {
                    return new JsonMapFormatVisitor.Base(getContext()) {
                        @Override
                        public void valueFormat(JsonFormatVisitable handler, JavaType value) {
                            walk(value, path + ".*", scope, held);
                        }
                    };
                }
            });
            inside.pop();
        }
    }
}
