package com.jagsits.financial.common.reference;

import static java.util.Collections.unmodifiableCollection;
import static java.util.Collections.unmodifiableList;
import static java.util.Collections.unmodifiableMap;
import static java.util.Collections.unmodifiableNavigableMap;
import static java.util.Collections.unmodifiableNavigableSet;
import static java.util.Collections.unmodifiableSequencedCollection;
import static java.util.Collections.unmodifiableSequencedMap;
import static java.util.Collections.unmodifiableSequencedSet;
import static java.util.Collections.unmodifiableSet;
import static java.util.Collections.unmodifiableSortedMap;
import static java.util.Collections.unmodifiableSortedSet;
import static org.apache.commons.collections4.CollectionUtils.isEmpty;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import com.jagsits.financial.common.Json;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Year;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.NavigableSet;
import java.util.SequencedCollection;
import java.util.SequencedMap;
import java.util.SequencedSet;
import java.util.Set;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourcePatternResolver;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.BeanDescription;
import tools.jackson.databind.DeserializationConfig;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.deser.ValueDeserializerModifier;
import tools.jackson.databind.deser.std.DelegatingDeserializer;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.jsontype.TypeDeserializer;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.type.CollectionType;
import tools.jackson.databind.type.MapType;

@RequiredArgsConstructor
class DefaultReferenceData implements ReferenceData {

    private static final String ROOT = "classpath*:reference/";
    private static final String YEAR = "{year}";
    /**
     * The project's JSON, read through each class's constructor: a field a file leaves out fails at load. A null is
     * written out where a field has none ({@code "upTo": null}, the top tier), and read as one: a file's null isn't a
     * request's field left out.
     */
    private static final JsonMapper MAPPER = Json.mapper()
            .rebuild()
            .addModule(unmodifiableCollections())
            .changeDefaultVisibility(
                    visibility -> visibility.withCreatorVisibility(JsonAutoDetect.Visibility.NON_PRIVATE))
            .changeDefaultNullHandling(nulls -> JsonSetter.Value.forValueNulls(Nulls.DEFAULT))
            .enable(
                    DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES,
                    DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
            .build();

    private final ResourcePatternResolver resolver;
    private final Map<ReferenceTable, ByYear<? extends ReferenceFile>> published = new ConcurrentHashMap<>();
    private final Map<String, ReferenceFile> undated = new ConcurrentHashMap<>();

    @Override
    public <T extends ReferenceFile> Undated<T> read(ReferenceTable table, String path, Class<T> type) {
        var matches = resources(path);
        if (matches.length != 1) {
            throw new IllegalStateException("Expected one reference/" + path + ", found " + matches.length);
        }
        var file = parse(matches[0], type);
        undated.put(path, file);
        return Undated.<T>builder()
                .file(file)
                .used(TablesUsed.of(PublishedTable.builder()
                        .type(table.type())
                        .jurisdiction(table.jurisdiction())
                        .status(file.getStatus())
                        .build()))
                .build();
    }

    @Override
    public <T extends ReferenceFile> ByYear<T> byYear(ReferenceTable table, String pattern, Class<T> type) {
        if (!pattern.contains(YEAR)) {
            throw new IllegalArgumentException("No " + YEAR + " in " + pattern);
        }
        var ending = Pattern.compile(Pattern.quote(pattern).replace(YEAR, "\\E(\\d{4})\\Q") + "$");
        var tables = new HashMap<Year, T>();
        // Listed by the same four digits (AntPathMatcher's {name:regex}, no backslash: the resolver reads one as a
        // separator), so a file beside them that names no year (cpp/retirement-pension.json) isn't listed.
        for (var resource : resources(pattern.replace(YEAR, "{year:[0-9]{4}}"))) {
            var matcher = ending.matcher(url(resource));
            if (!matcher.find()) {
                throw new IllegalStateException("Not a year's reference/" + pattern + ": " + resource);
            }
            if (tables.put(Year.parse(matcher.group(1)), parse(resource, type)) != null) {
                throw new IllegalStateException("Two reference/" + pattern + " files for " + matcher.group(1));
            }
        }
        if (tables.isEmpty()) {
            throw new IllegalStateException("Missing reference data: reference/" + pattern);
        }
        var byYear = ByYear.published(table, tables);
        if (published.putIfAbsent(table, byYear) != null) {
            throw new IllegalStateException("Two patterns for " + table + ": reference/" + pattern);
        }
        return byYear;
    }

    @Override
    public Map<ReferenceTable, ByYear<? extends ReferenceFile>> yearTables() {
        return Map.copyOf(published);
    }

    @Override
    public Map<String, ReferenceFile> undatedFiles() {
        return Map.copyOf(undated);
    }

    private Resource[] resources(String path) {
        try {
            return resolver.getResources(ROOT + path);
        } catch (IOException e) {
            throw new UncheckedIOException("Can't list reference data: reference/" + path, e);
        }
    }

    private static String url(Resource resource) {
        try {
            return resource.getURL().toString();
        } catch (IOException e) {
            throw new UncheckedIOException("Can't locate " + resource, e);
        }
    }

    private static <T extends ReferenceFile> T parse(Resource resource, Class<T> type) {
        T file;
        try (var in = resource.getInputStream()) {
            file = MAPPER.readValue(in, type);
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read reference data: " + resource, e);
        } catch (JacksonException e) {
            throw new IllegalStateException("Invalid reference data: " + resource, e);
        }
        // Jackson reads a status written as null (the type says none is null), so it is checked here.
        //noinspection ConstantValue
        if (file.getStatus() == null || isEmpty(file.getSources())) {
            throw new IllegalStateException("Reference data needs a status and its sources: " + resource);
        }
        return file;
    }

    /** Wraps every deserialized collection and map in an unmodifiable view so shared reference files cannot mutate. */
    private static SimpleModule unmodifiableCollections() {
        var module = new SimpleModule();
        module.setDeserializerModifier(new ValueDeserializerModifier() {
            @Override
            public ValueDeserializer<?> modifyCollectionDeserializer(
                    DeserializationConfig config,
                    CollectionType type,
                    BeanDescription.Supplier beanDescRef,
                    ValueDeserializer<?> deserializer) {
                return new FreezingDeserializer(deserializer);
            }

            @Override
            public ValueDeserializer<?> modifyMapDeserializer(
                    DeserializationConfig config,
                    MapType type,
                    BeanDescription.Supplier beanDescRef,
                    ValueDeserializer<?> deserializer) {
                return new FreezingDeserializer(deserializer);
            }
        });
        return module;
    }

    private static final class FreezingDeserializer extends DelegatingDeserializer {

        FreezingDeserializer(ValueDeserializer<?> delegatee) {
            super(delegatee);
        }

        @Override
        protected ValueDeserializer<?> newDelegatingInstance(ValueDeserializer<?> newDelegatee) {
            return new FreezingDeserializer(newDelegatee);
        }

        @Override
        public @Nullable Object deserialize(JsonParser p, DeserializationContext ctxt) {
            return freeze(super.deserialize(p, ctxt));
        }

        @Override
        public @Nullable Object deserialize(JsonParser p, DeserializationContext ctxt, Object intoValue) {
            return freeze(super.deserialize(p, ctxt, intoValue));
        }

        @Override
        public @Nullable Object deserializeWithType(
                JsonParser p, DeserializationContext ctxt, TypeDeserializer typeDeserializer) {
            return freeze(super.deserializeWithType(p, ctxt, typeDeserializer));
        }

        @Override
        public @Nullable Object getNullValue(DeserializationContext ctxt) {
            return freeze(super.getNullValue(ctxt));
        }

        @Override
        public @Nullable Object getEmptyValue(DeserializationContext ctxt) {
            return freeze(super.getEmptyValue(ctxt));
        }

        @Override
        public @Nullable Object getAbsentValue(DeserializationContext ctxt) {
            return freeze(super.getAbsentValue(ctxt));
        }

        private static @Nullable Object freeze(@Nullable Object value) {
            return switch (value) {
                case null -> null;
                case NavigableSet<?> s -> unmodifiableNavigableSet(s);
                case SortedSet<?> s -> unmodifiableSortedSet(s);
                case SequencedSet<?> s -> unmodifiableSequencedSet(s);
                case Set<?> s -> unmodifiableSet(s);
                case List<?> l -> unmodifiableList(l);
                case SequencedCollection<?> c -> unmodifiableSequencedCollection(c);
                case Collection<?> c -> unmodifiableCollection(c);
                case NavigableMap<?, ?> m -> unmodifiableNavigableMap(m);
                case SortedMap<?, ?> m -> unmodifiableSortedMap(m);
                case SequencedMap<?, ?> m -> unmodifiableSequencedMap(m);
                case Map<?, ?> m -> unmodifiableMap(m);
                default -> value;
            };
        }
    }
}
