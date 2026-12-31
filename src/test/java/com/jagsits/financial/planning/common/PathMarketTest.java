package com.jagsits.financial.planning.common;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Precision;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A holding's yields accrue at the return it earns on the path, not the one expected: in CRASH_NOW's years (30 and 15
 * per cent below expected, planning/stress-cases.json) a holding expected at 6% earns 1.06 × 0.70 − 1 = −25.8% then
 * 1.06 × 0.85 − 1 = −9.9%.
 */
class PathMarketTest implements WithAssertions {

    private static final Assumptions ASSUMPTIONS = Assumptions.builder()
            .inflationRate(Rate.ZERO)
            .wageGrowthRate(Rate.ZERO)
            .shelterRate(Rate.ZERO)
            .indexationRate(Rate.ZERO)
            .build();
    private static final PathMarket CRASH = PathMarket.of(
            ASSUMPTIONS,
            Year.of(2026),
            Map.of(),
            Map.of(Year.of(2026), Rate.of("-0.30"), Year.of(2027), Rate.of("-0.15")));
    private static final Money VALUE = Money.of(100_000);

    /** A year at −25.8%: (74,200 − 100,000) / −0.258, the value at the start, as a full year at any return. */
    @Test
    void aCrashYearAccruesOnTheValueAtItsStart() {
        assertThat(CRASH.yieldBase(VALUE, Rate.of("0.06"), LocalDate.parse("2026-01-01"), LocalDate.parse("2027-01-01"))
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .isEqualTo(Money.of(100_000));
    }

    /** Both years: 100,000, then (66,854.20 − 74,200) / −0.099 = 74,200 on what the first left. */
    @Test
    void eachYearAccruesOnWhatTheOnesBeforeLeft() {
        assertThat(CRASH.yieldBase(VALUE, Rate.of("0.06"), LocalDate.parse("2026-01-01"), LocalDate.parse("2028-01-01"))
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .isEqualTo(Money.of(174_200));
    }

    /** Expected at 0% it earns −30%: half of 2026 accrues (0.70^(181/365) − 1) / −0.30 of its value, $54,037.57. */
    @Test
    void aHoldingExpectedAtNothingEarnsTheExcess() {
        assertThat(CRASH.yieldBase(VALUE, Rate.ZERO, LocalDate.parse("2026-01-01"), LocalDate.parse("2026-07-01"))
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .isEqualTo(Money.of(new BigDecimal("54037.57")));
    }

    /**
     * Excesses that compound to nothing (1.25 × 0.80 = 1, as a history's departures from its own average do) leave a
     * holding at its expected return over them: 1.06² = 1.1236, where added they'd give 1.31 × 0.86 = 1.1266.
     */
    @Test
    void excessesCompoundingToNothingLeaveTheExpectedReturn() {
        var even = PathMarket.of(
                ASSUMPTIONS,
                Year.of(2026),
                Map.of(),
                Map.of(Year.of(2026), Rate.of("0.25"), Year.of(2027), Rate.of("-0.20")));
        assertThat(even.growth(Rate.of("0.06"), LocalDate.parse("2026-01-01"), LocalDate.parse("2028-01-01"))
                        .value())
                .isEqualByComparingTo("1.1236");
    }
}
