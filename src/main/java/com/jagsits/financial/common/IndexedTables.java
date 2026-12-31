package com.jagsits.financial.common;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Each table set's cache (an IndexedByYear, an IndexedByQuarter), kept with the index and found without a lock other
 * runs share.
 */
public final class IndexedTables {

    private final Map<Object, Object> tablesCache = new ConcurrentHashMap<>();

    // Each owner keeps one type of cache under itself, so what's stored under it is what it asks for.
    @SuppressWarnings("unchecked")
    public <C> C of(Object owner, Supplier<C> empty) {
        return (C) tablesCache.computeIfAbsent(owner, _ -> empty.get());
    }
}
