package com.jagsits.financial.common.reference;

import java.time.Year;
import java.util.*;
import java.util.stream.Collector;
import lombok.Builder;

/**
 * The published reference tables a result read, each the year its table was published for (a later year reads the
 * latest earlier one, indexed, and says so in {@link PublishedTable#estimatedFor()}). A result made from others'
 * results adds theirs ({@link #plus}). Kept as read, one entry per table and year it was estimated for, unordered:
 * grouped by table only for the response ({@link #tables}).
 */
@Builder(toBuilder = true)
public record TablesUsed(Set<PublishedTable> read) {

    public static final TablesUsed NONE = TablesUsed.builder().read(Set.of()).build();

    public TablesUsed {
        read = Set.copyOf(read);
    }

    public static TablesUsed of(Collection<PublishedTable> tables) {
        if (tables.isEmpty()) {
            return NONE;
        }
        if (tables.size() == 1) {
            return of(tables.iterator().next());
        }
        var read = HashSet.<PublishedTable>newHashSet(tables.size());
        for (var table : tables) {
            if (table.estimatedFor().size() <= 1) {
                read.add(table);
            } else {
                read.addAll(table.byYearEstimated());
            }
        }
        return TablesUsed.builder().read(read).build();
    }

    static TablesUsed of(PublishedTable table) {
        if (table.estimatedFor().size() <= 1) {
            return TablesUsed.builder().read(Set.of(table)).build();
        }
        return of(List.of(table));
    }

    /**
     * The tables in {@link PublishedTable#ORDER}, the same table read for more years as one entry with the years of
     * each, in order. Sorted here, once a response is written, not as tables are added.
     */
    List<PublishedTable> tables() {
        var years = new HashMap<PublishedTable, SortedSet<Year>>();
        read.forEach(table -> years.computeIfAbsent(
                        table.toBuilder().estimatedFor(Set.of()).build(), _ -> new TreeSet<>())
                .addAll(table.estimatedFor()));
        return years.entrySet().stream()
                .map(e -> e.getKey().toBuilder().estimatedFor(e.getValue()).build())
                .sorted(PublishedTable.ORDER)
                .toList();
    }

    public boolean isEmpty() {
        return read.isEmpty();
    }

    // ReferenceEquality: fast-path identical instance or backing set before comparing contents.
    @SuppressWarnings("ReferenceEquality")
    public TablesUsed plus(TablesUsed other) {
        if (this == other || other.read.isEmpty() || read == other.read) {
            return this;
        }
        if (read.isEmpty()) {
            return other;
        }
        if (read.size() >= other.read.size()) {
            return mergeIntoLarger(this, other);
        }
        return mergeIntoLarger(other, this);
    }

    private static TablesUsed mergeIntoLarger(TablesUsed larger, TablesUsed smaller) {
        var base = larger.read;
        var extra = smaller.read;
        List<PublishedTable> missing = null;
        for (var t : extra) {
            if (!base.contains(t)) {
                if (missing == null) {
                    missing = new ArrayList<>(extra.size());
                }
                missing.add(t);
            }
        }
        if (missing == null) {
            return larger;
        }
        var combined = new PublishedTable[base.size() + missing.size()];
        int i = 0;
        for (var t : base) {
            combined[i++] = t;
        }
        for (int j = 0; j < missing.size(); j++) {
            combined[i++] = missing.get(j);
        }
        return TablesUsed.builder().read(Set.of(combined)).build();
    }

    TablesUsed estimatedFor(Year read) {
        return of(this.read.stream().map(t -> t.estimatedFor(read)).toList());
    }

    /** Gathers into one set rather than adding pairwise: a projection sums the tables of every flow it booked. */
    public static Collector<TablesUsed, ?, TablesUsed> summing() {
        return Collector.of(
                HashSet<PublishedTable>::new,
                (read, used) -> read.addAll(used.read),
                (left, right) -> {
                    left.addAll(right);
                    return left;
                },
                read -> TablesUsed.builder().read(read).build());
    }
}
