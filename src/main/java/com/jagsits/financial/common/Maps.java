package com.jagsits.financial.common;

import static java.util.Collections.emptyMap;
import static java.util.Collections.emptySortedMap;
import static java.util.Collections.unmodifiableMap;
import static java.util.Collections.unmodifiableSortedMap;

import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.SortedMap;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;

/** Lookups and order-preserving defensive copies for maps. */
public final class Maps {

    private Maps() {}

    /** A lookup in a map built for the keys asked of it, where a missing key is a bug, not "none". */
    public static <K, V> V getRequired(Map<K, V> map, K key) {
        V value = map.get(key);
        if (value == null) {
            throw new NoSuchElementException("No entry for " + key);
        }
        return value;
    }

    /** An unmodifiable copy preserving iteration order, with no allocation when empty. */
    public static <K, V extends @Nullable Object> Map<K, V> copyOf(Map<K, V> map) {
        return map.isEmpty() ? emptyMap() : unmodifiableMap(new LinkedHashMap<>(map));
    }

    /** An unmodifiable identity-keyed copy, with no allocation when empty. */
    @SuppressWarnings("IdentityHashMapUsage") // Keys distinguish equal instances by reference identity.
    public static <K, V extends @Nullable Object> Map<K, V> copyOfIdentity(Map<K, V> map) {
        return map.isEmpty() ? emptyMap() : unmodifiableMap(new IdentityHashMap<>(map));
    }

    /** An unmodifiable sorted copy preserving comparator order, with no allocation when empty and natural-ordered. */
    public static <K, V extends @Nullable Object> SortedMap<K, V> copyOfSorted(SortedMap<K, V> map) {
        if (map.isEmpty() && map.comparator() == null) {
            return emptySortedMap();
        }
        return unmodifiableSortedMap(new TreeMap<>(map));
    }
}
