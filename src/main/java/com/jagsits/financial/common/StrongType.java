package com.jagsits.financial.common;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonValue;
import org.jspecify.annotations.Nullable;

/**
 * A value with a meaning of its own, such as one kind of id, so one kind can't be passed where another belongs. Equal
 * when the same kind with equal values.
 */
public abstract class StrongType<V> {

    private final V value;
    private final int hash;

    protected StrongType(V value) {
        this.value = requireNonNull(value);
        this.hash = this.value.hashCode();
    }

    @JsonValue
    public V value() {
        return value;
    }

    @Override
    // Ids of two kinds are never equal, even with the same value: each kind is its own final class.
    @SuppressWarnings("EqualsGetClass")
    public boolean equals(@Nullable Object o) {
        return this == o || (o != null && o.getClass() == getClass() && value.equals(((StrongType<?>) o).value));
    }

    @Override
    public int hashCode() {
        return hash;
    }

    @Override
    public String toString() {
        return String.valueOf(value);
    }
}
