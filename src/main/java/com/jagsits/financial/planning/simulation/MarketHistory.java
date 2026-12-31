package com.jagsits.financial.planning.simulation;

import static com.jagsits.financial.common.Maps.getRequired;
import static com.jagsits.financial.common.Money.MC;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.PathMarket;
import com.jagsits.financial.planning.stress.StressCase;
import java.math.BigDecimal;
import java.time.Year;
import java.util.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Each year's market as it was (reference/planning/market-history.json), as departures from the history's own
 * geometric average, so that played whole it compounds to the plan's own rates: a year's inflation is (1 + the plan's)
 * × (1 + the year's) ÷ (1 + the history's average) − 1, and its excess return (1 + the year's stock return) ÷ (1 + the
 * average) − 1 over each investment's expected return.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class MarketHistory implements StressCase.History {

    private final NavigableMap<Year, Factor> inflation;

    private final Map<Year, Rate> excessReturns;
    private final TablesUsed used;

    static MarketHistory of(Undated<Reference> read) {
        var prices = new TreeMap<Year, BigDecimal>();
        var returns = new TreeMap<Year, BigDecimal>();
        read.file().getYears().forEach(entry -> {
            prices.put(entry.getYear(), entry.getConsumerPriceIndexFactor().value());
            if (entry.getStockReturnRate() != null) {
                returns.put(
                        entry.getYear(),
                        BigDecimal.ONE.add(entry.getStockReturnRate().value()));
            }
        });
        int years = returns.size();
        // The index telescopes: the product of every year's ratio is the last year's over the one before the first.
        BigDecimal averageInflation = Factor.of(getRequired(prices, returns.lastKey())
                        .divide(getRequired(prices, returns.firstKey().minusYears(1)), MC))
                .root(years)
                .value();
        BigDecimal averageReturn = Factor.of(returns.values().stream().reduce(BigDecimal.ONE, BigDecimal::multiply))
                .root(years)
                .value();
        var inflation = new TreeMap<Year, Factor>();
        var excessReturns = new LinkedHashMap<Year, Rate>();
        returns.forEach((year, growth) -> {
            BigDecimal ratio = getRequired(prices, year).divide(getRequired(prices, year.minusYears(1)), MC);
            inflation.put(year, Factor.of(ratio.divide(averageInflation, MC)));
            excessReturns.put(year, Rate.of(growth.divide(averageReturn, MC).subtract(BigDecimal.ONE)));
        });
        return new MarketHistory(inflation, excessReturns, read.used());
    }

    @Override
    public List<Year> startYears() {
        return List.copyOf(inflation.keySet());
    }

    @Override
    public TablesUsed used() {
        return used;
    }

    @Override
    public Market market(Year start, Year first, Year base, Assumptions assumptions) {
        BigDecimal planInflation =
                BigDecimal.ONE.add(assumptions.getInflationRate().value());
        var prices = new LinkedHashMap<Year, Rate>();
        var returns = new LinkedHashMap<Year, Rate>();
        inflation.tailMap(start).forEach((year, ratio) -> {
            Year at = first.plusYears(year.getValue() - start.getValue());
            prices.put(at, Rate.of(planInflation.multiply(ratio.value(), MC).subtract(BigDecimal.ONE)));
            returns.put(at, getRequired(excessReturns, year));
        });
        return PathMarket.of(assumptions, base, prices, returns);
    }

    @SuppressWarnings("ClassCanBeRecord")
    @Value
    @Builder
    static class Reference implements ReferenceFile {
        ReferenceTable.Status status;
        List<Source> sources;
        JsonNode notes;
        List<Entry> years;
    }

    /**
     * A year as published: Statistics Canada's annual average CPI (2002=100) and the S&P 500's total return, none
     * before its first.
     */
    @SuppressWarnings("ClassCanBeRecord")
    @Value
    @Builder
    static class Entry {
        Year year;
        Factor consumerPriceIndexFactor;

        @Nullable
        Rate stockReturnRate;
    }
}
