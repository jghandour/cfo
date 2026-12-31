package com.jagsits.financial.app.openapi;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Json;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Discriminator;
import io.swagger.v3.oas.models.media.JsonSchema;
import io.swagger.v3.oas.models.media.Schema;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.customizers.OpenApiCustomizer;
import tools.jackson.databind.JavaType;

/**
 * A polymorphic part as {@code oneOf} its kinds, picked by {@code _type}, in place of what swagger writes (a base with
 * a bare discriminator, each kind an {@code allOf} back to it, and no kinds at all for a part each province has its own
 * type of): the base is the {@code oneOf} of its kinds' {@code $ref}s with a discriminator whose mapping is each kind's
 * {@code _type} id, and each kind is an object of its own properties with {@code _type} a required {@code const} of its
 * id. A kind two bases share is one schema both refer to. The ids are Jackson's own (the type serializer's resolver, as
 * the response is written); the kinds are the concrete types the main code has of the base.
 */
@RequiredArgsConstructor
// swagger's Schema is raw throughout its API
@SuppressWarnings("rawtypes")
final class PolymorphicSchemas implements OpenApiCustomizer {

    private static final String TYPE = "_type";
    private static final String REFS = "#/components/schemas/";

    private final SchemaNames names;
    private final Function<Class<?>, List<Class<?>>> kindsOf;

    @Override
    public void customise(OpenAPI api) {
        Map<String, Schema> schemas = api.getComponents().getSchemas();
        var bases = new TreeMap<String, Map<Class<?>, String>>();
        var seen = new HashSet<String>();
        // A kind's schema can name more bases: until no name is new.
        while (!seen.containsAll(names.types().keySet())) {
            names.types().forEach((name, type) -> {
                if (seen.add(name)) {
                    kinds(type).ifPresent(kinds -> bases.put(name, kinds));
                }
            });
            bases.values().stream()
                    .flatMap(kinds -> kinds.keySet().stream())
                    .distinct()
                    .filter(kind ->
                            names.find(kind).filter(schemas::containsKey).isEmpty())
                    .forEach(kind ->
                            ModelConverters.getInstance(true).readAll(kind).forEach(schemas::putIfAbsent));
        }
        // Each kind is built from the schemas as swagger wrote them, before its bases are rewritten.
        var rewritten = new TreeMap<String, Schema>();
        idsOfKinds(bases).forEach((kind, id) -> {
            var name = names.nameOf(kind);
            rewritten.put(name, kindSchema(schemas, name, id));
        });
        bases.forEach((name, kinds) -> rewritten.put(name, baseSchema(kinds)));
        schemas.putAll(rewritten);
    }

    /** A kind two bases share is written with one {@code _type}: where they differ is an error. */
    private static Map<Class<?>, String> idsOfKinds(Map<String, Map<Class<?>, String>> bases) {
        var ids = new HashMap<Class<?>, String>();
        bases.forEach((base, kinds) -> kinds.forEach((kind, id) -> {
            var other = ids.putIfAbsent(kind, id);
            if (other != null && !other.equals(id)) {
                throw new IllegalStateException(
                        kind.getName() + " is " + other + " in one base and " + id + " in " + base);
            }
        }));
        return ids;
    }

    private Optional<Map<Class<?>, String>> kinds(JavaType type) {
        Class<?> base = type.getRawClass();
        if (!(base.isInterface() || Modifier.isAbstract(base.getModifiers()))) {
            return Optional.empty();
        }
        var context = Json.mapper()._serializationContext();
        var typed = context.findTypeSerializer(type);
        var kinds = kindsOf.apply(base);
        if (typed == null || kinds.isEmpty()) {
            return Optional.empty();
        }
        var ids = new TreeMap<Class<?>, String>(Comparator.comparing(Class::getName));
        kinds.forEach(kind -> ids.put(kind, typed.getTypeIdResolver().idFromValueAndType(context, null, kind)));
        return Optional.of(ids);
    }

    private Schema<?> baseSchema(Map<Class<?>, String> kinds) {
        var schema = new JsonSchema();
        var discriminator = new Discriminator().propertyName(TYPE);
        var byId = new TreeMap<String, Class<?>>();
        kinds.forEach((kind, id) -> byId.put(id, kind));
        byId.forEach((id, kind) -> {
            var ref = REFS + names.nameOf(kind);
            discriminator.mapping(id, ref);
            schema.addOneOfItem(new JsonSchema().$ref(ref));
        });
        schema.setDiscriminator(discriminator);
        return schema;
    }

    /** A kind's own properties and those of the bases it came to swagger through, with its {@code _type}. */
    private static Schema<?> kindSchema(Map<String, Schema> schemas, String name, String id) {
        var properties = new TreeMap<String, Schema>();
        var required = new LinkedHashSet<String>();
        gather(schemas, requireNonNull(schemas.get(name)), properties, required);
        var type = new JsonSchema();
        type.addType("string");
        type.setConst(id);
        properties.put(TYPE, type);
        required.add(TYPE);
        var schema = new JsonSchema();
        schema.addType("object");
        schema.setProperties(properties);
        schema.setRequired(new ArrayList<>(required));
        return schema;
    }

    private static void gather(
            Map<String, Schema> schemas, Schema<?> schema, Map<String, Schema> properties, Set<String> required) {
        if (schema.get$ref() != null) {
            gather(
                    schemas,
                    requireNonNull(schemas.get(schema.get$ref().substring(REFS.length()))),
                    properties,
                    required);
            return;
        }
        if (schema.getAllOf() != null) {
            schema.getAllOf().forEach(part -> gather(schemas, (Schema<?>) part, properties, required));
        }
        if (schema.getProperties() != null) {
            properties.putAll(schema.getProperties());
        }
        if (schema.getRequired() != null) {
            required.addAll(schema.getRequired());
        }
        properties.remove(TYPE);
    }
}
