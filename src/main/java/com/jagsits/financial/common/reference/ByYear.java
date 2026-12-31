package com.jagsits.financial.common.reference;

import static java.util.Collections.unmodifiableNavigableMap;
import static java.util.Objects.requireNonNull;

import java.time.Year;
import java.util.*;
import java.util.function.Function;

/**
 * A reference table by the year it was published for (e.g. tax/personal/2026/federal.json). A projection year uses its
 * own year's table when there is one, otherwise the latest earlier one (which the caller indexes forward); a year
 * before the first published one uses the first.
 */
public final class ByYear<T> {

    private final NavigableMap<Year, T> tables;
    /** Which published table each year's is (two for a zip); none for tables not read from reference files. */
    private final Map<Year, TablesUsed> used;
    /** {@link #used} for a year without its own table, asked for on every calculation; one per year a plan spans. */
    private final TablesByYear estimated = new TablesByYear();
    /** Flat sorted lookup arrays so yearFor/forYear/used avoid TreeMap traversal on every calculation. */
    private final int[] sortedYears;

    private final Year[] yearKeys;
    private final Object[] values;
    private final TablesUsed[] usedValues;
    private final int firstKey;
    private final int lastKey;

    private ByYear(NavigableMap<Year, T> tables, Map<Year, TablesUsed> used) {
        if (tables.isEmpty()) {
            throw new IllegalArgumentException("No published years");
        }
        this.tables = unmodifiableNavigableMap(tables);
        this.used = Map.copyOf(used);
        int size = tables.size();
        this.sortedYears = new int[size];
        this.yearKeys = new Year[size];
        this.values = new Object[size];
        this.usedValues = new TablesUsed[size];
        int i = 0;
        for (var entry : tables.entrySet()) {
            Year y = entry.getKey();
            sortedYears[i] = y.getValue();
            yearKeys[i] = y;
            values[i] = requireNonNull(entry.getValue());
            usedValues[i] = this.used.getOrDefault(y, TablesUsed.NONE);
            i++;
        }
        this.firstKey = sortedYears[0];
        this.lastKey = sortedYears[size - 1];
    }

    public static <T> ByYear<T> of(Map<Year, T> tables) {
        return new ByYear<>(new TreeMap<>(tables), Map.of());
    }

    static <T extends ReferenceFile> ByYear<T> published(ReferenceTable table, Map<Year, T> tables) {
        var used = new HashMap<Year, TablesUsed>();
        tables.forEach((year, file) -> used.put(
                year,
                TablesUsed.of(PublishedTable.builder()
                        .type(table.type())
                        .jurisdiction(table.jurisdiction())
                        .year(year)
                        .status(file.getStatus())
                        .build())));
        return new ByYear<>(new TreeMap<>(tables), used);
    }

    private int indexFor(Year year) {
        int y = year.getValue();
        int last = sortedYears.length - 1;
        if (y >= lastKey) {
            return last;
        }
        if (y <= firstKey) {
            return 0;
        }
        int idx = Arrays.binarySearch(sortedYears, y);
        return idx >= 0 ? idx : -idx - 2;
    }

    /** The published year a projection year uses: itself if published, else the latest before it (or the first). */
    public Year yearFor(Year year) {
        return yearKeys[indexFor(year)];
    }

    @SuppressWarnings("unchecked")
    public T forYear(Year year) {
        return (T) values[indexFor(year)];
    }

    public TablesUsed used(Year year) {
        int idx = indexFor(year);
        var own = usedValues[idx];
        return year.getValue() == sortedYears[idx] || own.isEmpty() ? own : estimated.get(year, own::estimatedFor);
    }

    public Year latestYear() {
        return yearKeys[yearKeys.length - 1];
    }

    @SuppressWarnings("unchecked")
    public T latest() {
        return (T) values[values.length - 1];
    }

    public Set<Year> years() {
        return tables.keySet();
    }

    /**
     * Files published together (e.g. a year's federal and provincial tax) must have the same years: a year folder with
     * only some of them is incomplete, and the app refuses to start rather than half-use it.
     */
    public static void requireSameYears(String what, ByYear<?>... tables) {
        for (var table : tables) {
            if (!table.years().equals(tables[0].years())) {
                throw new IllegalStateException("Incomplete reference years for " + what + ": "
                        + java.util.Arrays.stream(tables)
                                .map(t -> t.years().toString())
                                .toList());
            }
        }
    }

    <U, R> ByYear<R> zip(ByYear<U> other, java.util.function.BiFunction<T, U, R> combine) {
        requireSameYears("zip", this, other);
        var combined = new TreeMap<Year, R>();
        var used = new HashMap<Year, TablesUsed>();
        tables.forEach((year, table) -> {
            combined.put(year, combine.apply(table, other.tables.get(year)));
            used.put(year, used(year).plus(other.used(year)));
        });
        return new ByYear<>(combined, used);
    }

    public ByYear<T> alongside(TablesUsed always) {
        var withAlways = new HashMap<Year, TablesUsed>();
        tables.keySet().forEach(year -> withAlways.put(year, used(year).plus(always)));
        return new ByYear<>(new TreeMap<>(tables), withAlways);
    }

    public <R> ByYear<R> map(Function<T, R> mapper) {
        var mapped = new TreeMap<Year, R>();
        tables.forEach((year, table) -> mapped.put(year, mapper.apply(table)));
        return new ByYear<>(mapped, used);
    }
}
