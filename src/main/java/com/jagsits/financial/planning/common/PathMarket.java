package com.jagsits.financial.planning.common;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.*;
import java.time.LocalDate;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Builder;

/**
 * A run's own path (a simulation's draw, or a stress case): each year its own inflation, and its own investment
 * return, as an excess over what each investment is expected to earn, compounded with it (−0.25 in a crash year: a fund
 * expected at 5% earns 1.05 × 0.75 − 1 = −21.25%), so a history's excesses, departures from its own average, compound
 * to each investment's expected return played whole. A year the path doesn't give is as the assumptions say. Wages,
 * shelter costs and government indexing keep each its assumed spread over the path's inflation; cash earns its own
 * rate.
 *
 * @param excessReturns each year's return over each investment's expected one, (1 + the return) ÷ (1 + the expected) − 1
 */
@Builder(toBuilder = true)
public record PathMarket(
        InflationIndex prices,
        InflationIndex wages,
        InflationIndex shelter,
        InflationIndex indexation,
        Map<Year, Rate> excessReturns)
        implements Market {

    public PathMarket {
        requireNonNull(prices);
        requireNonNull(wages);
        requireNonNull(shelter);
        requireNonNull(indexation);
        excessReturns = unmodifiableMap(new LinkedHashMap<>(excessReturns));
    }

    public static PathMarket of(
            Assumptions assumptions, Year base, Map<Year, Rate> inflation, Map<Year, Rate> excessReturns) {
        Rate assumedInflation = assumptions.getInflationRate();
        return PathMarket.builder()
                .prices(index(base, inflation, assumedInflation))
                .wages(spread(base, inflation, assumedInflation, assumptions.getWageGrowthRate()))
                .shelter(spread(base, inflation, assumedInflation, assumptions.getShelterRate()))
                .indexation(spread(base, inflation, assumedInflation, assumptions.getIndexationRate()))
                .excessReturns(excessReturns)
                .build();
    }

    private static InflationIndex spread(Year base, Map<Year, Rate> inflation, Rate assumedInflation, Rate assumed) {
        Rate spread = assumed.minus(assumedInflation);
        var rates = new LinkedHashMap<Year, Rate>();
        inflation.forEach((year, rate) -> rates.put(year, rate.plus(spread)));
        return index(base, rates, assumed);
    }

    private static InflationIndex index(Year base, Map<Year, Rate> rates, Rate assumed) {
        return InflationIndex.of(base, assumed, rates);
    }

    /** Each calendar year's part of the span at that year's return, by its days in that year. */
    @Override
    public Factor growth(Rate expected, LocalDate from, LocalDate to) {
        return Market.compounded(from, to, year -> returnIn(year, expected));
    }

    /** Each calendar year's part of the span at that year's return, on what the holding is worth when it starts. */
    @Override
    public WorkingMoney yieldBase(Money value, Rate expected, LocalDate from, LocalDate to) {
        return Market.yieldBase(value, from, to, year -> returnIn(year, expected));
    }

    private Rate returnIn(Year year, Rate expected) {
        Rate excess = excessReturns.getOrDefault(year, Rate.ZERO);
        return expected.plus(excess).plus(expected.times(excess));
    }
}
