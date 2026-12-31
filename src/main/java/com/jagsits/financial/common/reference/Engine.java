package com.jagsits.financial.common.reference;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import lombok.Builder;

/**
 * A year uses its own year's table, or the latest earlier one grown with inflation: a listed table names the years it
 * stood in for ({@link PublishedTable#estimatedFor()}).
 */
@Builder(toBuilder = true)
public record Engine(String version, @JsonIgnore TablesUsed tablesUsed) {

    public Engine {
        requireNonNull(version);
        requireNonNull(tablesUsed);
    }

    /**
     * Grouped by table, each with the years it stood in for in order: only as the result is written, as calculators
     * inside a projection make thousands of results it only sums the tables of.
     */
    @JsonProperty
    public List<PublishedTable> tables() {
        return tablesUsed.tables();
    }

    public static Engine of(String version, TablesUsed used) {
        return Engine.builder().version(version).tablesUsed(used).build();
    }
}
