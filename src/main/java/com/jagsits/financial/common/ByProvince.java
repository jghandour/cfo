package com.jagsits.financial.common;

import static java.util.Collections.unmodifiableMap;

import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** Asking for a province with no rules is an error: the engine never falls back to another's. */
public final class ByProvince<T> {

    private final Map<Province, T> byProvince;

    private ByProvince(Map<Province, T> byProvince) {
        this.byProvince = unmodifiableMap(byProvince);
    }

    public static <T> ByProvince<T> of(List<? extends T> strategies, Function<? super T, Province> province) {
        var byProvince = new EnumMap<Province, T>(Province.class);
        for (var strategy : strategies) {
            if (byProvince.put(province.apply(strategy), strategy) != null) {
                throw new IllegalArgumentException("Two strategies for " + province.apply(strategy));
            }
        }
        return new ByProvince<>(byProvince);
    }

    public T get(Province province) {
        var strategy = byProvince.get(province);
        if (strategy == null) {
            throw new IllegalArgumentException("No rules for " + province);
        }
        return strategy;
    }

    public Collection<T> all() {
        return byProvince.values();
    }
}
