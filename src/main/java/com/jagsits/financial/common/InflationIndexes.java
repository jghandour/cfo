package com.jagsits.financial.common;

import static java.util.Objects.requireNonNull;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.time.Year;
import java.util.Map;
import lombok.Builder;

/**
 * Every index made, one for each base, rate and path, so callers making the same one share its factors and tables. Kept
 * for a while after it's made, not after its last use: timing each use made a search's threads queue on the cache's
 * read buffers (3-4% on the searches). One asked for again after that is made again; the same rates give the same
 * factors. Bounded too, since each holds its tables: a historical stress case makes four for each start year.
 */
final class InflationIndexes {

    private static final Duration KEPT = Duration.ofMinutes(2);

    /** Indexes kept: a stress request's every path, each of its four, many times over. */
    private static final int LIMIT = 4_096;

    private static final Cache<Key, InflationIndex> CACHE =
            Caffeine.newBuilder().maximumSize(LIMIT).expireAfterWrite(KEPT).build();

    private InflationIndexes() {}

    static InflationIndex of(Year base, Rate rate, Map<Year, Rate> rates) {
        var asked = Key.builder().base(base).rate(rate).rates(rates).build();
        var made = CACHE.getIfPresent(asked);
        if (made != null) {
            return made;
        }
        var key = asked.toBuilder().rates(Map.copyOf(rates)).build();
        return CACHE.get(
                key,
                k -> k.rates().isEmpty()
                        ? ConstantIndex.of(k.base(), k.rate())
                        : YearlyIndex.of(k.base(), k.rates(), k.rate()));
    }

    /**
     * An index asked for; its rates are the caller's until it's kept, then a copy: copying a path's every time it's
     * asked for (each calculator call) would cost more than the lookup.
     */
    @Builder(toBuilder = true)
    private record Key(
            Year base,
            Rate rate,

            @SharedMutable("transient lookup key borrows caller's map without copying; cached key copies it")
            Map<Year, Rate> rates) {

        Key {
            requireNonNull(base);
            requireNonNull(rate);
            requireNonNull(rates);
        }
    }
}
