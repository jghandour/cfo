package com.jagsits.financial.common.reference;

import com.jagsits.financial.common.Province;
import java.time.Year;
import java.util.Collection;
import java.util.List;
import java.util.TreeMap;

public interface Calculator {

    /** How many years past this one a calculator offers, estimated: a planning horizon, not a rule's. */
    int YEARS_AHEAD = 10;

    TablesUsed tablesUsed(Year year);

    /**
     * The years it computes from published tables alone, among {@code published}; then each from {@code current} to
     * {@link #YEARS_AHEAD} past it that isn't one of them, estimated: from the latest tables, grown with the request's
     * inflation where they're indexed (this year's too when its tables are published later than it starts).
     */
    default List<CalculatorYear> years(Collection<Year> published, Year current) {
        var years = new TreeMap<Year, CalculatorYear>();
        published.stream()
                .filter(year -> tablesUsed(year).read().stream()
                        .allMatch(t -> t.estimatedFor().isEmpty()))
                .forEach(year -> years.put(
                        year,
                        CalculatorYear.builder()
                                .year(year)
                                .provinces(provincesIn(year))
                                .build()));
        for (int ahead = 0; ahead <= YEARS_AHEAD; ahead++) {
            Year year = current.plusYears(ahead);
            years.putIfAbsent(
                    year,
                    CalculatorYear.builder()
                            .year(year)
                            .estimated(true)
                            .provinces(provincesIn(year))
                            .build());
        }
        return List.copyOf(years.values());
    }

    default List<CalculatorYear.ProvinceYear> provincesIn(Year year) {
        var estimated = new TreeMap<Province, Boolean>();
        tablesUsed(year)
                .read()
                .forEach(t -> t.jurisdiction()
                        .findProvince()
                        .ifPresent(p -> estimated.merge(p, !t.estimatedFor().isEmpty(), Boolean::logicalOr)));
        return estimated.entrySet().stream()
                .map(e -> CalculatorYear.ProvinceYear.builder()
                        .province(e.getKey())
                        .estimated(e.getValue())
                        .build())
                .toList();
    }
}
