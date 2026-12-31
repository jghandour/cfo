package com.jagsits.financial.common;

import java.math.BigDecimal;
import java.time.Year;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The shared cache's stale-key guard: an index is kept by its base, its rate and its path's rates, so changing any one
 * of them, after the others were asked for, gives that one's own factors.
 */
class InflationIndexesTest implements WithAssertions {

    private static final Year BASE = Year.of(2026);
    private static final Year LATER = Year.of(2028);
    private static final Rate RATE = Rate.of("0.02");
    private static final Map<Year, Rate> PATH = Map.of(Year.of(2027), Rate.of("0.10"));

    @Test
    void eachFieldOfTheKeyGivesItsOwnIndex() {
        for (int round = 0; round < 2; round++) {
            assertThat(factor(BASE, RATE, Map.of())).isEqualByComparingTo("1.0404");
            assertThat(factor(Year.of(2027), RATE, Map.of())).isEqualByComparingTo("1.02");
            assertThat(factor(BASE, Rate.of("0.03"), Map.of())).isEqualByComparingTo("1.0609");
            assertThat(factor(BASE, RATE, PATH)).isEqualByComparingTo("1.122");
            assertThat(factor(BASE, RATE, Map.of(Year.of(2027), Rate.of("0.05"))))
                    .isEqualByComparingTo("1.071");
        }
    }

    private static BigDecimal factor(Year base, Rate rate, Map<Year, Rate> rates) {
        return InflationIndexes.of(base, rate, rates).at(LATER).value();
    }
}
