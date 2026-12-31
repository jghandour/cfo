package com.jagsits.financial.personal.benefit.oas;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.ByYear;
import com.jagsits.financial.common.reference.IndexedByQuarter;
import java.math.BigDecimal;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The quarters after the table's: the stale-key guard, and the second adjustment quarter s. 7(4)(b) deems after a fall.
 * Wired directly without Spring.
 */
class QuarterlyPensionTest implements WithAssertions {

    private static final IndexedByQuarter<OasTables> OAS_TABLES = OasTestUtils.TABLES;

    /**
     * Each index and each month, asked for after the others filled the cache, has the step a pension with nothing kept
     * works out: steps are kept by the index, then the published and the target quarter.
     */
    @Test
    void eachIndexAndMonthHasItsOwnStep() {
        var kept = new QuarterlyPension(OAS_TABLES.published());
        var indexes = List.of(
                InflationIndex.of(Year.of(2026), Rate.of("0.02")), InflationIndex.of(Year.of(2026), Rate.of("0.04")));
        var months = List.of(
                YearMonth.parse("2032-01"),
                YearMonth.parse("2032-04"),
                YearMonth.parse("2045-10"),
                YearMonth.parse("2031-07"));
        for (int round = 0; round < 2; round++) {
            for (var index : indexes) {
                for (var month : months) {
                    assertThat(kept.findLater(month, index))
                            .as("%s %s", index, month)
                            .isEqualTo(new QuarterlyPension(OAS_TABLES.published()).findLater(month, index));
                }
            }
        }
        var index = indexes.getFirst();
        assertThat(kept.findLater(YearMonth.parse("2032-01"), index))
                .isPresent()
                .get()
                .isNotEqualTo(kept.findLater(YearMonth.parse("2032-04"), index).orElseThrow())
                .isNotEqualTo(kept.findLater(YearMonth.parse("2032-01"), indexes.get(1))
                        .orElseThrow());
    }

    /**
     * OAS Act s. 7(4): had the index fallen for the table's quarter (May to July 2026 at 166.0, under February to
     * April's 167.1), October 2026 is paid at July's $751.97, and January 2027 (August to October, 169.9 at no
     * inflation) is adjusted against the deemed second adjustment quarter, February to April's 167.1, not May to July's
     * 166.0: 169.9 / 167.1 = 1.017 to three decimals, $751.97 × 1.017 = $764.75349, $764.75 (against 166.0, 1.023:
     * $769.27).
     */
    @Test
    void afterAFallTheSecondAdjustmentQuarterIsTheHighestBefore() {
        var published = OAS_TABLES.published().forYear(Year.of(2026));
        var cpi = published.getConsumerPriceIndex().stream()
                .map(c -> List.of(YearMonth.parse("2026-05"), YearMonth.parse("2026-06"), YearMonth.parse("2026-07"))
                                .contains(c.getMonth())
                        ? OasTables.ConsumerPriceIndex.builder()
                                .month(c.getMonth())
                                .indexFactor(Factor.of(new BigDecimal("166.0")))
                                .build()
                        : c)
                .toList();
        var fell = published.withConsumerPriceIndex(cpi).withMaximumMonthly(Money.of("751.97"));
        var pension = new QuarterlyPension(ByYear.of(Map.of(Year.of(2026), fell)));
        var flat = InflationIndex.of(Year.of(2026), Rate.ZERO);
        assertThat(pension.findLater(YearMonth.parse("2027-01"), flat))
                .get()
                .extracting(QuarterlyPension.Step::amount)
                .isEqualTo(Money.of("764.75"));
        assertThat(pension.publishedProduct(fell, YearMonth.parse("2026-10")))
                .isEqualTo(Money.of("751.97").toWorking());
    }
}
