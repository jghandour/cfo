package com.jagsits.financial.common.reference;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import java.math.BigDecimal;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class IndexedByQuarterTest implements WithAssertions {

    private static final ByYear<Amount> PUBLISHED = ByYear.of(Map.of(
            Year.of(2026), Amount.builder().value(new BigDecimal("16452")).build()));

    /**
     * The quarters' stale-key guard: kept by the index, then the quarter, so each index and each quarter, asked for
     * after the others filled the cache, is indexed as a table set with nothing kept indexes it.
     */
    @Test
    void aMonthsTableIsOfItsOwnIndexAndQuarter() {
        var tables = quarterly();
        var indexes = List.of(
                InflationIndex.of(Year.of(2026), Rate.of("0.02")), InflationIndex.of(Year.of(2026), Rate.of("0.03")));
        var months = List.of(
                YearMonth.parse("2030-01"),
                YearMonth.parse("2030-03"),
                YearMonth.parse("2030-04"),
                YearMonth.parse("2031-01"),
                YearMonth.parse("2025-07"));
        for (int round = 0; round < 2; round++) {
            for (var index : indexes) {
                for (var month : months) {
                    assertThat(tables.forMonth(month, index))
                            .as("%s %s", index, month)
                            .isEqualTo(quarterly().forMonth(month, index));
                }
            }
        }
        var index = indexes.getFirst();
        assertThat(tables.forMonth(YearMonth.parse("2030-01"), index))
                .isEqualTo(tables.forMonth(YearMonth.parse("2030-03"), index))
                .isNotEqualTo(tables.forMonth(YearMonth.parse("2030-04"), index))
                .isNotEqualTo(tables.forMonth(YearMonth.parse("2030-01"), indexes.get(1)));
    }

    private static IndexedByQuarter<Amount> quarterly() {
        return IndexedByQuarter.of(PUBLISHED, _ -> YearMonth.parse("2026-01"));
    }

    /** One amount, indexed as a quarter's table is (not rounded). */
    @Builder(toBuilder = true)
    private record Amount(BigDecimal value) implements Indexable<Amount> {

        @Override
        public Amount indexed(Factor factor) {
            return toBuilder().value(value.multiply(factor.value(), Money.MC)).build();
        }

        @Override
        public Factor yearlyFactor(Factor ratio) {
            return ratio;
        }
    }
}
