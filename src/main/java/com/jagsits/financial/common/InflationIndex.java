package com.jagsits.financial.common;

import java.time.Year;
import java.time.YearMonth;
import java.util.Map;
import java.util.Optional;

/**
 * An index of prices or wages as the engine reads it. {@link InflationIndexRequest} is its JSON form in a calculator's
 * request; {@code InflationIndex.of} hands every caller of the same base, rate and path the one index.
 */
public interface InflationIndex {

    static InflationIndex of(Year base, Rate rate) {
        return of(base, rate, Map.of());
    }

    static InflationIndex of(Year base, Rate rate, Map<Year, Rate> rates) {
        return InflationIndexes.of(base, rate, rates);
    }

    /** Its growth in a year {@link #rates} doesn't name. */
    Rate rate();

    Map<Year, Rate> rates();

    Year base();

    /** Its rate, when it's the same every year (a plan's; a simulation's path has none). */
    default Optional<Rate> findRate() {
        return Optional.empty();
    }

    default Factor at(Year year) {
        return between(base(), year);
    }

    /** The factor from {@code from}'s dollars to {@code to}'s (below 1 when {@code to} is earlier). */
    Factor between(Year from, Year to);

    /**
     * The factor from {@code from} to {@code to} for an amount that never falls: the highest the index reached since
     * {@code from} (1 if it only fell), as CPP pensions in pay follow the Pension Index (CPP s. 43(2)).
     */
    Factor highestBetween(Year from, Year to);

    /** The factor from one month's dollars to another's (prices quarter by quarter: OAS and GIS). */
    Factor between(YearMonth from, YearMonth to);

    IndexedTables tables();
}
