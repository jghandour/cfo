package com.jagsits.financial.common.reference;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.SharedMutable;
import java.time.Year;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * A year's own table, or the latest earlier one indexed as the statutes do: its amounts before rounding × each year's
 * factor since ({@link Indexable#yearlyFactor}), as if no year's were rounded, made money once for the year
 * ({@link Indexable#indexed}), beside the year before's as used where a rule holds an amount to it. A year before the
 * first published one uses the first, indexed back in one step.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class IndexedByYear<T extends Indexable<T>> {

    private final ByYear<T> tables;

    public static <T extends Indexable<T>> IndexedByYear<T> of(ByYear<T> tables) {
        return new IndexedByYear<>(tables);
    }

    /**
     * The tables, once each year's amounts before rounding are checked to round to its published ones: otherwise the
     * next year would be indexed from others, and the app refuses to start.
     */
    public static <T extends Indexable<T>> ByYear<T> requireRoundsToPublished(String files, ByYear<T> tables) {
        for (var year : tables.years()) {
            T published = tables.forYear(year);
            if (!published.indexed(Factor.ONE).equals(published)) {
                throw new IllegalStateException(files + "/" + year + ": its unrounded amounts don't round to its own");
            }
        }
        return tables;
    }

    public ByYear<T> published() {
        return tables;
    }

    public TablesUsed used(Year year) {
        return tables.used(year);
    }

    public T forYear(Year year, InflationIndex index) {
        Year published = tables.yearFor(year);
        T table = tables.forYear(year);
        if (year.equals(published)) {
            return table;
        }
        if (year.isBefore(published)) {
            return table.indexed(index.between(published, year));
        }
        var cache = cache(index);
        T known = cache.rounded().get(year);
        if (known != null) {
            return known;
        }
        // Worked out before, not inside, the map's update: the year before's comes from the same map.
        T yearBefore = forYear(year.minusYears(1), index);
        T rounded = table.indexed(factor(table, year, published, index, cache), yearBefore);
        cache.rounded().putIfAbsent(year, rounded);
        return rounded;
    }

    /**
     * A year's table is asked for many times per projection (every tax calculation in a search), so each index's are
     * kept with it.
     */
    private Cache<T> cache(InflationIndex index) {
        return index.tables().of(this, Cache::empty);
    }

    /** The product of the yearly factors from the published year to {@code year}. */
    private Factor factor(T table, Year year, Year published, InflationIndex index, Cache<T> cache) {
        Year at = published;
        Factor factor = Factor.ONE;
        for (Year y = year; y.isAfter(published); y = y.minusYears(1)) {
            Factor known = cache.factors().get(y);
            if (known != null) {
                at = y;
                factor = known;
                break;
            }
        }
        while (at.isBefore(year)) {
            Year next = at.plusYears(1);
            factor = factor.times(table.yearlyFactor(index.between(at, next)));
            cache.factors().put(next, factor);
            at = next;
        }
        return factor;
    }

    @Builder(toBuilder = true)
    private record Cache<T>(
            @SharedMutable("concurrent per-index year cache populated on lookup")
            Map<Year, T> rounded,

            @SharedMutable("concurrent per-index year cache populated on lookup")
            Map<Year, Factor> factors) {

        static <T> Cache<T> empty() {
            return Cache.<T>builder()
                    .rounded(new ConcurrentHashMap<>())
                    .factors(new ConcurrentHashMap<>())
                    .build();
        }
    }
}
