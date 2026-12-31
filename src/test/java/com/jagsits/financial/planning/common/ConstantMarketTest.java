package com.jagsits.financial.planning.common;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Years;
import java.time.LocalDate;
import java.time.Year;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class ConstantMarketTest implements WithAssertions {

    private static final InflationIndex INDEX = InflationIndex.of(Year.of(2026), Rate.of("0.02"));
    private static final Market MARKET = ConstantMarket.builder()
            .prices(INDEX)
            .wages(INDEX)
            .shelter(INDEX)
            .indexation(INDEX)
            .build();

    /**
     * The growth cache's stale-key guard: its key is the rate, the days and the first year's length, so each of them
     * changed, after the others filled the cache, gives its own growth, as worked without the cache.
     */
    @Test
    void growthAnswersForItsOwnRateDaysAndYearLength() {
        var rate = Rate.of("0.05");
        var other = Rate.of("0.07");
        var from = LocalDate.parse("2027-01-01");
        var leap = LocalDate.parse("2028-01-01");
        for (int round = 0; round < 2; round++) {
            assertThat(MARKET.growth(rate, from, from.plusDays(182)))
                    .isEqualTo(expected(rate, from, from.plusDays(182)));
            assertThat(MARKET.growth(other, from, from.plusDays(182)))
                    .isEqualTo(expected(other, from, from.plusDays(182)));
            assertThat(MARKET.growth(rate, from, from.plusDays(90))).isEqualTo(expected(rate, from, from.plusDays(90)));
            assertThat(MARKET.growth(rate, leap, leap.plusDays(182)))
                    .isEqualTo(expected(rate, leap, leap.plusDays(182)));
        }
        assertThat(MARKET.growth(rate, from, from.plusDays(182)))
                .isNotEqualTo(MARKET.growth(other, from, from.plusDays(182)))
                .isNotEqualTo(MARKET.growth(rate, from, from.plusDays(90)))
                .isNotEqualTo(MARKET.growth(rate, leap, leap.plusDays(182)));
    }

    private static Factor expected(Rate rate, LocalDate from, LocalDate to) {
        return rate.compound(Years.fractionBetween(from, to));
    }
}
