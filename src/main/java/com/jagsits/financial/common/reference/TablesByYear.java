package com.jagsits.financial.common.reference;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Year;
import java.util.Collection;
import java.util.function.BiFunction;
import java.util.function.Function;

/** Each year's worked out once: its own and every strategy's it may read whatever the request. */
public final class TablesByYear {

    /** Years kept: more than a plan spans, or the years a calculator offers. */
    private static final int YEARS_LIMIT = 512;

    private final Cache<Year, TablesUsed> cache =
            Caffeine.newBuilder().maximumSize(YEARS_LIMIT).build();

    public TablesUsed get(Year year, Function<Year, TablesUsed> tables) {
        return cache.get(year, tables);
    }

    public <T> TablesUsed get(
            Year year,
            Function<Year, TablesUsed> own,
            Collection<T> strategies,
            BiFunction<T, Year, TablesUsed> tables) {
        return get(year, y -> strategies.stream().map(s -> tables.apply(s, y)).reduce(own.apply(y), TablesUsed::plus));
    }
}
