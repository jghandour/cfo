package com.jagsits.financial.common;

import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class SimpleInterestTest implements WithAssertions {

    @Test
    void fullAndPartialCalendarYearSimpleInterest() {
        Rate fivePercent = Rate.of("0.05");
        // Full 365-day year: $10,000 * 5% = $500.00
        assertThat(SimpleInterest.inCalendarYear(
                        Money.of(10_000),
                        fivePercent,
                        LocalDate.parse("2026-01-01"),
                        LocalDate.parse("2027-01-01"),
                        Year.of(2026)))
                .isEqualTo(Money.of(500));

        // Full 366-day leap year: $10,000 * 5% * 366 / 366 = $500.00
        assertThat(SimpleInterest.inCalendarYear(
                        Money.of(10_000),
                        fivePercent,
                        LocalDate.parse("2028-01-01"),
                        LocalDate.parse("2029-01-01"),
                        Year.of(2028)))
                .isEqualTo(Money.of(500));

        // Partial year (73 days of 365 = 1/5): $10,000 * 5% * 73 / 365 = $100.00
        assertThat(SimpleInterest.inCalendarYear(
                        Money.of(10_000),
                        fivePercent,
                        LocalDate.parse("2026-01-01"),
                        LocalDate.parse("2026-03-15"),
                        Year.of(2026)))
                .isEqualTo(Money.of(100));

        // Empty or reversed range, or zero principal -> zero
        assertThat(SimpleInterest.inCalendarYear(
                        Money.of(10_000),
                        fivePercent,
                        LocalDate.parse("2026-05-01"),
                        LocalDate.parse("2026-05-01"),
                        Year.of(2026)))
                .isEqualTo(Money.ZERO);
        assertThat(SimpleInterest.inCalendarYear(
                        Money.ZERO,
                        fivePercent,
                        LocalDate.parse("2026-01-01"),
                        LocalDate.parse("2027-01-01"),
                        Year.of(2026)))
                .isEqualTo(Money.ZERO);
    }

    @Test
    void multiSegmentAccrualAndProRataCapAtYearEnd() {
        Rate rate = Rate.of("0.04");
        WorkingMoney seg1 = SimpleInterest.accrueDays(
                Money.of(10_000).toWorking(), rate, LocalDate.parse("2026-01-01"), LocalDate.parse("2026-07-01"));
        WorkingMoney seg2 = SimpleInterest.accrueDays(
                Money.of(20_000).toWorking(), rate, LocalDate.parse("2026-07-01"), LocalDate.parse("2027-01-01"));
        // 181 days @ $10,000 + 184 days @ $20,000 = (181*400 + 184*800) / 365 = 219600 / 365 = $601.6438... -> $601.64
        assertThat(SimpleInterest.forYear(seg1.plus(seg2), Year.of(2026))).isEqualTo(Money.of("601.64"));

        // proRataInCalendarYear caps toExclusive at Jan 1 of next year
        WorkingMoney proRata = SimpleInterest.proRataInCalendarYear(
                Money.of(36_500), LocalDate.parse("2026-12-01"), LocalDate.parse("2027-03-01"), Year.of(2026));
        assertThat(proRata.toMoney(Precision.CENTS, RoundingMode.HALF_UP)).isEqualTo(Money.of(3_100));
    }
}
