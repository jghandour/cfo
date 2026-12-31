package com.jagsits.financial.common.reference;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Year;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class IndexedByYearTest implements WithAssertions {

    private static final ByYear<Amount> PUBLISHED = ByYear.of(Map.of(
            Year.of(2026), Amount.builder().value(new BigDecimal("16452")).build()));

    /**
     * The indexed tables' stale-key guard: kept by the index, then the year, so each index and each year, asked for
     * after the others filled the cache, is indexed as a table set with nothing kept indexes it.
     */
    @Test
    void aYearsTableIsOfItsOwnIndexAndYear() {
        var tables = IndexedByYear.of(PUBLISHED);
        var indexes = List.of(
                InflationIndex.of(Year.of(2026), Rate.of("0.02")),
                InflationIndex.of(Year.of(2026), Rate.of("0.03")),
                InflationIndex.of(Year.of(2025), Rate.of("0.025")));
        var years = List.of(Year.of(2030), Year.of(2031), Year.of(2040), Year.of(2020));
        for (int round = 0; round < 2; round++) {
            for (var index : indexes) {
                for (var year : years) {
                    assertThat(tables.forYear(year, index))
                            .as("%s %s", index, year)
                            .isEqualTo(IndexedByYear.of(PUBLISHED).forYear(year, index));
                }
            }
        }
        var index = indexes.getFirst();
        assertThat(tables.forYear(Year.of(2030), index))
                .isNotEqualTo(tables.forYear(Year.of(2031), index))
                .isNotEqualTo(tables.forYear(Year.of(2030), indexes.get(1)))
                .isNotEqualTo(tables.forYear(Year.of(2030), indexes.get(2)));
    }

    /** One amount, indexed and rounded to the dollar as a reference table's are. */
    @Builder(toBuilder = true)
    private record Amount(BigDecimal value) implements Indexable<Amount> {

        @Override
        public Amount indexed(Factor factor) {
            return toBuilder()
                    .value(value.multiply(factor.value(), Money.MC).setScale(0, RoundingMode.HALF_UP))
                    .build();
        }

        @Override
        public Factor yearlyFactor(Factor ratio) {
            return ratio;
        }
    }
}
