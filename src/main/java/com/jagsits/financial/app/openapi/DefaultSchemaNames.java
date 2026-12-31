package com.jagsits.financial.app.openapi;

import io.swagger.v3.core.jackson.TypeNameResolver;
import io.swagger.v3.core.util.PrimitiveType;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import tools.jackson.databind.JavaType;

/**
 * How the spec names a schema, by the class and nothing else (a class's simple name alone is shared by many nested
 * records, and one schema then overwrites another): a top-level class by its simple name ({@code Money}), a nested one
 * by its enclosing classes and its own name ({@code PayrollRequest.Employee}), a generic type by its class and its type
 * arguments, each joined by an underscore ({@code NominalAndReal_Map_AccountId_Money}). Two types given one name is an
 * error, not an overwrite: thrown, and kept in {@link #collisions()} too, since springdoc logs an exception from a
 * schema and goes on without it.
 */
final class DefaultSchemaNames extends TypeNameResolver implements SchemaNames {

    private final Map<String, String> typeOfName = new ConcurrentHashMap<>();
    private final Map<String, JavaType> typeNamed = new ConcurrentHashMap<>();
    private final Map<String, JavaType> aliasedTypes = new ConcurrentHashMap<>();
    private final Set<String> collisions = ConcurrentHashMap.newKeySet();

    @Override
    public void alias(String name, JavaType type) {
        aliasedTypes.put(name, type);
    }

    @Override
    public Map<String, JavaType> aliases() {
        return new TreeMap<>(aliasedTypes);
    }

    @Override
    public TypeNameResolver resolver() {
        return this;
    }

    @Override
    public Map<String, JavaType> types() {
        return new TreeMap<>(typeNamed);
    }

    @Override
    public Optional<String> find(Class<?> type) {
        return typeNamed.entrySet().stream()
                .filter(entry -> entry.getValue().getRawClass() == type
                        && !entry.getValue().hasGenericTypes())
                .map(Map.Entry::getKey)
                .findFirst();
    }

    @Override
    public String nameOf(Class<?> type) {
        return find(type).orElseThrow(() -> new IllegalStateException("No schema is named for " + type));
    }

    @Override
    public Set<String> collisions() {
        return Set.copyOf(collisions);
    }

    @Override
    public String nameForType(JavaType type, Set<Options> options) {
        var name = super.nameForType(type, options);
        if (findStdName(type) != null) {
            return name;
        }
        var canonical = type.toCanonical();
        // A name for the same type again is the same schema; a different type with this name is a collision.
        typeNamed.putIfAbsent(name, type);
        var other = typeOfName.putIfAbsent(name, canonical);
        if (other != null && !other.equals(canonical)) {
            var message = "Schema name " + name + " is two types: " + other + " and " + canonical + "; rename one";
            collisions.add(message);
            throw new IllegalStateException(message);
        }
        return name;
    }

    @Override
    protected String getNameOfClass(Class<?> type) {
        return SchemaNames.classNamed(type);
    }

    @Override
    protected String nameForGenericType(JavaType type, Set<Options> options) {
        return nameForClass(type, options)
                + IntStream.range(0, type.containedTypeCount())
                        .mapToObj(i -> "_" + argument(type.containedType(i), options))
                        .collect(Collectors.joining());
    }

    private String argument(JavaType type, Set<Options> options) {
        return PrimitiveType.fromType(type) != null ? nameForClass(type, options) : nameForType(type, options);
    }
}
