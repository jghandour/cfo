package com.jagsits.financial.common;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import java.time.Year;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.SortedMap;
import java.util.function.ToIntFunction;
import lombok.Builder;

/**
 * What a pool carries to the next year and what of it expired, by when each amount arose ({@code K}): a person's by
 * calendar year, an estate's or a trust's by its taxation year's last day.
 */
@Builder(toBuilder = true)
public record CarryForward<K>(Map<K, Money> carried, Money expired) {

    private static final CarryForward<?> NONE =
            CarryForward.builder().carried(Map.of()).expired(Money.ZERO).build();

    /** An empty carry-forward with nothing carried and nothing expired. */
    @SuppressWarnings("unchecked")
    public static <K> CarryForward<K> none() {
        return (CarryForward<K>) NONE;
    }

    public CarryForward {
        carried = carried.isEmpty() ? Map.of() : unmodifiableMap(new LinkedHashMap<>(carried));
        requireNonNull(expired);
    }

    /**
     * What's left of {@code pool} (by when each amount arose, in order) once {@code used} is taken from it, oldest first,
     * none expiring; an amount used up is left out.
     */
    public static <K> Map<K, Money> oldestFirst(SortedMap<K, Money> pool, Money used) {
        if (pool.isEmpty()) {
            return Map.of();
        }
        var left = new LinkedHashMap<K, Money>();
        Money toUse = used;
        for (var entry : pool.entrySet()) {
            Money take = entry.getValue().min(toUse);
            toUse = toUse.minus(take);
            Money rest = entry.getValue().minus(take);
            if (rest.isGreaterThan(Money.ZERO)) {
                left.put(entry.getKey(), rest);
            }
        }
        return left;
    }

    /**
     * {@code pool} (by the year each amount arose) once {@code used} is taken from it, oldest first; what's left of an
     * amount {@code years} old at the end of {@code year} expires. What's left carries or expires however small: a
     * gift's whole eligible amount is deductible within its years (s. 110.1(1)(a), s. 118.1(1) "total charitable
     * gifts"), and so are a year's additional tax (s. 120.2(1)(a)) and a loss.
     */
    @SuppressWarnings("unchecked")
    public static CarryForward<Year> after(SortedMap<Year, Money> pool, Money used, Year year, int years) {
        if (pool.isEmpty()) {
            return (CarryForward<Year>) NONE;
        }
        return after(pool, used, arose -> Years.between(arose, year), years);
    }

    /**
     * As {@link #after(SortedMap, Money, Year, int)}, each amount's age the taxpayer's own count of taxation years
     * ({@code yearsOld}: 0 for the year's own, 1 for the year before's).
     */
    @SuppressWarnings("unchecked")
    public static <K> CarryForward<K> after(
            SortedMap<K, Money> pool, Money used, ToIntFunction<? super K> yearsOld, int years) {
        if (pool.isEmpty()) {
            return (CarryForward<K>) NONE;
        }
        var carried = new LinkedHashMap<K, Money>();
        Money expired = Money.ZERO;
        Money toUse = used;
        for (var entry : pool.entrySet()) {
            Money take = entry.getValue().min(toUse);
            toUse = toUse.minus(take);
            Money left = entry.getValue().minus(take);
            if (!left.isGreaterThan(Money.ZERO)) {
                continue;
            }
            if (yearsOld.applyAsInt(entry.getKey()) >= years) {
                expired = expired.plus(left);
            } else {
                carried.put(entry.getKey(), left);
            }
        }
        if (carried.isEmpty() && expired.isZero()) {
            return (CarryForward<K>) NONE;
        }
        return CarryForward.<K>builder().carried(carried).expired(expired).build();
    }
}
