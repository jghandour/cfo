package com.jagsits.financial.common;

import java.util.LinkedHashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Each type deflates its own amounts and nested results by hand, down to {@link Money#deflate}; the rest stays as it
 * is.
 */
public interface Deflatable<T> {

    T deflate(Factor inflationFactor);

    static <T extends Deflatable<T>> @Nullable T deflateNullable(@Nullable T value, Factor inflationFactor) {
        return value == null ? null : value.deflate(inflationFactor);
    }

    static <K, V extends Deflatable<V>> Map<K, V> deflateEach(Map<K, V> values, Factor inflationFactor) {
        var deflated = new LinkedHashMap<K, V>();
        values.forEach((k, v) -> deflated.put(k, v.deflate(inflationFactor)));
        return deflated;
    }
}
