package com.jagsits.financial.app.openapi;

import io.swagger.v3.core.jackson.TypeNameResolver;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import tools.jackson.databind.JavaType;

/** The names the spec gives its schemas (docs/api.md, The OpenAPI spec). */
public interface SchemaNames {

    /** The name of a class's schema, by the class alone: the enclosing classes and its own name, joined by dots. */
    static String classNamed(Class<?> type) {
        var name = type.getSimpleName();
        for (var enclosing = type.getEnclosingClass(); enclosing != null; enclosing = enclosing.getEnclosingClass()) {
            name = enclosing.getSimpleName() + "." + name;
        }
        return name;
    }

    /** What names the schemas for swagger. */
    TypeNameResolver resolver();

    /** Each schema named so far, by its name: the types the spec's schemas are of. */
    Map<String, JavaType> types();

    /** A schema of a type left in a form of its own (a field that ignores some of its properties). */
    void alias(String name, JavaType type);

    /** What {@link #alias} was given, by name. */
    Map<String, JavaType> aliases();

    /** The name of a class's schema (not a generic type's), once it has one. */
    Optional<String> find(Class<?> type);

    String nameOf(Class<?> type);

    /** Each name given to two types, as a sentence; empty when every schema has a name of its own. */
    Set<String> collisions();
}
