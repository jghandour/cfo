package com.jagsits.financial.payroll;

import java.time.LocalDate;
import java.time.YearMonth;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Form CPT30's months, worked by hand: from the one "the day after you turned 65" is in to the one the day before the
 * 70th birthday is in ("under 70").
 */
class StopElectionMonthsTest implements WithAssertions {

    @Test
    void midMonthBirthdaysGiveTheirOwnMonths() {
        LocalDate born = LocalDate.parse("1961-03-15");
        assertThat(ContributionTables.firstStopElectionMonth(born, 65)).isEqualTo(YearMonth.parse("2026-03"));
        assertThat(ContributionTables.lastStopElectionMonth(born, 70)).isEqualTo(YearMonth.parse("2031-03"));
    }

    @Test
    void aMonthsLastDayStartsTheNextMonth() {
        assertThat(ContributionTables.firstStopElectionMonth(LocalDate.parse("1961-03-31"), 65))
                .isEqualTo(YearMonth.parse("2026-04"));
        assertThat(ContributionTables.lastStopElectionMonth(LocalDate.parse("1961-03-31"), 70))
                .isEqualTo(YearMonth.parse("2031-03"));
    }

    @Test
    void aFirstEndsTheMonthBefore() {
        assertThat(ContributionTables.firstStopElectionMonth(LocalDate.parse("1961-06-01"), 65))
                .isEqualTo(YearMonth.parse("2026-06"));
        assertThat(ContributionTables.lastStopElectionMonth(LocalDate.parse("1961-06-01"), 70))
                .isEqualTo(YearMonth.parse("2031-05"));
    }

    /** Household survey seed 14006074's: 70 on December 18, 2025, so December 2025 is the last. */
    @Test
    void aDecember70thEndsInItsDecember() {
        assertThat(ContributionTables.lastStopElectionMonth(LocalDate.parse("1955-12-18"), 70))
                .isEqualTo(YearMonth.parse("2025-12"));
    }
}
