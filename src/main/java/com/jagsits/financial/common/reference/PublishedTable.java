package com.jagsits.financial.common.reference;

import static java.util.Collections.unmodifiableSet;
import static java.util.Comparator.*;
import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Jurisdiction;
import java.time.Year;
import java.util.*;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One published reference table and its status: codes the page names, never file paths.
 *
 * @param year         the year its file is published for; none for a file without one (tfsa.json, ympe-history.json)
 * @param estimatedFor the years that read it having no table of their own (after the last published, or before the
 *                     first): its amounts carried to them, the indexed ones with plan inflation; empty when only its
 *                     own year read it; in the order given
 */
@Builder(toBuilder = true)
public record PublishedTable(
        ReferenceTable.Type type,
        Jurisdiction jurisdiction,
        @Nullable Year year,
        ReferenceTable.Status status,
        @JsonIgnore Set<Year> estimatedFor) {

    static final Comparator<PublishedTable> ORDER = comparing(PublishedTable::type)
            .thenComparing(PublishedTable::jurisdiction, Jurisdiction.ORDER)
            .thenComparing(PublishedTable::year, nullsFirst(naturalOrder()));

    public PublishedTable {
        requireNonNull(type);
        requireNonNull(jurisdiction);
        requireNonNull(status);
        // TablesUsed hashes an entry (one year at most) on every merge: Set.of's hash doesn't iterate.
        estimatedFor = estimatedFor.size() <= 1
                ? Set.copyOf(estimatedFor)
                : unmodifiableSet(new LinkedHashSet<>(estimatedFor));
    }

    /**
     * The first year that read it having no table of its own, worked out only as a response is written; none when only
     * its own year did. Every such year is after its own: a year before a calculator's first stored table is refused
     * (docs/model/conventions.md).
     */
    @JsonProperty
    public @Nullable Year estimatedFrom() {
        return estimatedFor.stream().min(naturalOrder()).orElse(null);
    }

    public static PublishedTableBuilder builder() {
        return new PublishedTableBuilder().estimatedFor(Set.of());
    }

    PublishedTable estimatedFor(Year read) {
        return toBuilder().estimatedFor(Set.of(read)).build();
    }

    List<PublishedTable> byYearEstimated() {
        return estimatedFor.size() <= 1
                ? List.of(this)
                : estimatedFor.stream().map(this::estimatedFor).toList();
    }

    public static List<PublishedTable> of(
            Map<ReferenceTable, ByYear<? extends ReferenceFile>> tables, Function<ByYear<?>, Set<Year>> years) {
        return tables.entrySet().stream()
                .flatMap(e -> years.apply(e.getValue()).stream()
                        .map(year -> PublishedTable.builder()
                                .type(e.getKey().type())
                                .jurisdiction(e.getKey().jurisdiction())
                                .year(year)
                                .status(e.getValue().forYear(year).getStatus())
                                .build()))
                .sorted(ORDER)
                .toList();
    }
}
