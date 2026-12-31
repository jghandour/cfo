package com.jagsits.financial.common;

import com.jagsits.financial.common.reference.ByYear;
import com.jagsits.financial.common.reference.Indexable;
import com.jagsits.financial.common.reference.IndexedByYear;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Year;
import java.util.HashMap;
import java.util.Map;
import lombok.Builder;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;

/**
 * A simulation's path index against the plan's constant one: the same rate every year gives the same factors and the
 * same indexed tables (the years' factors on the published amounts, as the statutes index them), and a fall then a rise never takes an
 * amount that can't fall below where it was. The tables a path indexes are its run's own, not the shared cache's.
 */
@NullMarked
class YearlyIndexTest implements WithAssertions {

    private static final Year BASE = Year.of(2026);
    private static final Rate RATE = Rate.of("0.0234");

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

    @Test
    void theSameRateEveryYearIndexesAsTheConstantIndexDoes() {
        var path = YearlyIndex.of(BASE, Map.of(), RATE);
        var constant = InflationIndex.of(BASE, RATE);
        assertThat(path.between(BASE, Year.of(2030)).value())
                .isCloseTo(constant.between(BASE, Year.of(2030)).value(), within(new BigDecimal("1E-12")));
        assertThat(path.between(Year.of(2030), BASE).value())
                .isCloseTo(constant.between(Year.of(2030), BASE).value(), within(new BigDecimal("1E-12")));
        var tables = IndexedByYear.of(ByYear.of(
                Map.of(BASE, Amount.builder().value(new BigDecimal("16452")).build())));
        for (int year = 2027; year <= 2060; year++) {
            assertThat(tables.forYear(Year.of(year), path)).isEqualTo(tables.forYear(Year.of(year), constant));
        }
    }

    @Test
    void anAmountThatNeverFallsTakesTheHighestReached() {
        var path = YearlyIndex.of(
                BASE, Map.of(Year.of(2027), Rate.of("-0.02"), Year.of(2028), Rate.of("0.01")), Rate.ZERO);
        assertThat(path.between(BASE, Year.of(2028)).value()).isEqualByComparingTo("0.9898");
        assertThat(path.highestBetween(BASE, Year.of(2028))).isEqualTo(Factor.ONE);
    }

    @Test
    void theSameIndexIsMadeOnce() {
        var rates = Map.of(Year.of(2027), Rate.of("-0.02"));
        assertThat(InflationIndex.of(BASE, RATE)).isSameAs(InflationIndex.of(BASE, RATE));
        assertThat(InflationIndex.of(BASE, RATE, rates)).isSameAs(InflationIndex.of(BASE, RATE, new HashMap<>(rates)));
        assertThat(InflationIndex.of(BASE, RATE, rates)).isNotSameAs(InflationIndex.of(BASE, RATE));
    }
}
