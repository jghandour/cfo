package com.jagsits.financial.common;

import static java.util.Objects.requireNonNull;

import java.math.BigDecimal;
import java.time.Year;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

final class ConstantIndex implements InflationIndex {

    private final Year base;
    private final Rate rate;
    private final IndexedTables tables = new IndexedTables();
    /**
     * Its factor over each number of years and of months apart, as asked for: a run asks for the same few again and
     * again. Its own products, kept with it as YearlyIndex keeps its.
     */
    private final Map<Integer, Factor> overYearsCache = new ConcurrentHashMap<>();

    private final Map<Long, Factor> overMonthsCache = new ConcurrentHashMap<>();

    private ConstantIndex(Year base, Rate rate) {
        this.base = requireNonNull(base);
        this.rate = requireNonNull(rate);
    }

    static ConstantIndex of(Year base, Rate rate) {
        return new ConstantIndex(base, rate);
    }

    @Override
    public Year base() {
        return base;
    }

    @Override
    public Rate rate() {
        return rate;
    }

    @Override
    public IndexedTables tables() {
        return tables;
    }

    @Override
    public Map<Year, Rate> rates() {
        return Map.of();
    }

    @Override
    public Optional<Rate> findRate() {
        return Optional.of(rate);
    }

    @Override
    public Factor between(Year from, Year to) {
        return overYearsCache.computeIfAbsent(Years.between(from, to), rate::compound);
    }

    @Override
    public Factor highestBetween(Year from, Year to) {
        // A rising index is highest at the end.
        if (!to.isAfter(from) || !rate.isNegative()) {
            return between(from, to);
        }
        Factor highest = Factor.ONE;
        for (Year y = from.plusYears(1); !y.isAfter(to); y = y.plusYears(1)) {
            highest = highest.max(between(from, y));
        }
        return highest;
    }

    @Override
    public Factor between(YearMonth from, YearMonth to) {
        return overMonthsCache.computeIfAbsent(
                ChronoUnit.MONTHS.between(from, to),
                months -> rate.compound(BigDecimal.valueOf(months).divide(BigDecimal.valueOf(12), Money.MC)));
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ConstantIndex index && base.equals(index.base) && rate.equals(index.rate);
    }

    @Override
    public int hashCode() {
        return Objects.hash(base, rate);
    }

    @Override
    public String toString() {
        return "ConstantIndex[base=" + base + ", rate=" + rate + "]";
    }
}
