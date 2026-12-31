package com.jagsits.financial.common;

import static java.util.Collections.unmodifiableList;
import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import java.math.BigDecimal;
import java.time.Year;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;

/**
 * Its factors are multiplied out here, not through {@link Rate#compound}'s shared cache, which random rates would fill.
 */
final class YearlyIndex implements InflationIndex {

    private static final List<Factor> ONE_ONLY = List.of(Factor.ONE);

    private final Year base;
    private final Map<Year, Rate> rates;
    private final Rate otherwise;
    /**
     * From a year (or month) → its factor to each one after it, kept: a run asks for the same spans again and again.
     * Caches that never go stale: an index never changes. A search's runs share a prepared plan's index
     * across threads: a list is never changed, only replaced by a longer one, and two threads extending it work out the
     * same factors.
     */
    private final Map<Year, List<Factor>> factorsFromYearCache = new ConcurrentHashMap<>();

    private final Map<YearMonth, List<Factor>> factorsFromMonthCache = new ConcurrentHashMap<>();
    private final Map<Year, List<Factor>> monthlyGrowthCache = new ConcurrentHashMap<>();
    private final IndexedTables tables = new IndexedTables();

    private YearlyIndex(Year base, Map<Year, Rate> rates, Rate otherwise) {
        this.base = requireNonNull(base);
        this.rates = unmodifiableMap(new LinkedHashMap<>(rates));
        this.otherwise = requireNonNull(otherwise);
    }

    static YearlyIndex of(Year base, Map<Year, Rate> rates, Rate otherwise) {
        return new YearlyIndex(base, rates, otherwise);
    }

    @Override
    public Year base() {
        return base;
    }

    @Override
    public Rate rate() {
        return otherwise;
    }

    @Override
    public Map<Year, Rate> rates() {
        return rates;
    }

    @Override
    public IndexedTables tables() {
        return tables;
    }

    @Override
    public Factor between(Year from, Year to) {
        if (to.isBefore(from)) {
            return Factor.ONE.dividedBy(between(to, from));
        }
        int years = Years.between(from, to);
        return reach(factorsFromYearCache, from, years, (before, i) -> before.times(growthIn(from.plusYears(i))))
                .get(years);
    }

    @Override
    public Factor highestBetween(Year from, Year to) {
        if (!to.isAfter(from)) {
            return between(from, to);
        }
        Factor reached = Factor.ONE;
        Factor highest = Factor.ONE;
        for (Year y = from.plusYears(1); !y.isAfter(to); y = y.plusYears(1)) {
            reached = reached.times(growthIn(y));
            highest = highest.max(reached);
        }
        return highest;
    }

    /**
     * Each month at its year's rate: the year's growth spread evenly over its months, a whole year's the year's growth
     * exactly (twelve twelfth roots multiplied out fall a hair short, which a CPI rounded to one decimal can turn into
     * a tenth: 170.0 × 1.005 = 170.85).
     */
    @Override
    public Factor between(YearMonth from, YearMonth to) {
        if (to.isBefore(from)) {
            return Factor.ONE.dividedBy(between(to, from));
        }
        int months = (int) ChronoUnit.MONTHS.between(from, to);
        return reach(factorsFromMonthCache, from, months, (_, i) -> spanned(from, from.plusMonths(i)))
                .get(months);
    }

    private Factor spanned(YearMonth from, YearMonth to) {
        Year first = Year.from(from);
        Year last = Year.from(to);
        if (first.equals(last)) {
            return monthsOf(first, to.getMonthValue() - from.getMonthValue());
        }
        return monthsOf(first, 12 - from.getMonthValue())
                .times(between(first, last.minusYears(1)))
                .times(monthsOf(last, to.getMonthValue()));
    }

    private Factor monthsOf(Year year, int months) {
        if (months == 12) {
            return growthIn(year);
        }
        return monthlyGrowthCache.computeIfAbsent(year, this::monthsInto).get(months);
    }

    private List<Factor> monthsInto(Year year) {
        Factor root = growthIn(year).root(12);
        var factors = new ArrayList<>(List.of(Factor.ONE));
        while (factors.size() < 12) {
            factors.add(factors.getLast().times(root));
        }
        return unmodifiableList(factors);
    }

    /**
     * The factors from {@code from} to at least {@code steps} steps on, each {@code next} of the one before and its
     * step, extended by at least as many as it holds so a run's growing spans copy it seldom.
     */
    private static <K> List<Factor> reach(
            Map<K, List<Factor>> kept, K from, int steps, BiFunction<Factor, Integer, Factor> next) {
        var factors = kept.getOrDefault(from, ONE_ONLY);
        if (factors.size() > steps) {
            return factors;
        }
        var longer = new ArrayList<>(factors);
        int size = Math.max(steps + 1, 2 * factors.size());
        while (longer.size() < size) {
            longer.add(next.apply(longer.getLast(), longer.size()));
        }
        return kept.merge(from, unmodifiableList(longer), (a, b) -> a.size() >= b.size() ? a : b);
    }

    private Factor growthIn(Year year) {
        return Factor.of(BigDecimal.ONE.add(rates.getOrDefault(year, otherwise).value()));
    }
}
