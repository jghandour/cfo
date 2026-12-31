package com.jagsits.financial.planning.person;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = UnionRelationship.class, name = "UNION"),
    @JsonSubTypes.Type(value = ParentRelationship.class, name = "PARENT")
})
public sealed interface Relationship permits UnionRelationship, ParentRelationship {

    /** None for a parent relationship (or one missing, which validation reads before it's reported). */
    static Optional<UnionRelationship> findUnion(@Nullable Relationship relationship) {
        return switch (relationship) {
            case UnionRelationship union -> Optional.of(union);
            case ParentRelationship _ -> Optional.empty();
            case null -> Optional.empty();
        };
    }

    static Optional<ParentRelationship> findParent(Relationship relationship) {
        return switch (relationship) {
            case ParentRelationship parent -> Optional.of(parent);
            case UnionRelationship _ -> Optional.empty();
        };
    }
}
