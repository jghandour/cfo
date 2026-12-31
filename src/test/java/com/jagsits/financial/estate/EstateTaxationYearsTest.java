package com.jagsits.financial.estate;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.MonthDay;
import org.junit.jupiter.api.Test;

/** s. 249(1)(b), (5): a graduated rate estate's years, twelve months from the death or ending on a given day. */
class EstateTaxationYearsTest {

    private static final LocalDate DEATH = LocalDate.parse("2025-06-15");

    @Test
    void twelveMonthsFromTheDeathEndTheDayBeforeEachAnniversary() {
        var years = EstateTaxationYears.from(DEATH);
        assertThat(years.firstEnds()).isEqualTo("2026-06-14");
        assertThat(years.thirdEnds()).isEqualTo("2028-06-14");
        assertThat(years.holding(LocalDate.parse("2027-06-14"))).isEqualTo("2027-06-14");
        assertThat(years.holding(LocalDate.parse("2027-06-15"))).isEqualTo("2028-06-14");
    }

    @Test
    void aGivenDayEndsTheFirstOnItsFirstOccurrenceOnOrAfterTheDeath() {
        assertThat(EstateTaxationYears.endingOn(DEATH, MonthDay.parse("--12-31"))
                        .thirdEnds())
                .isEqualTo("2027-12-31");
        assertThat(EstateTaxationYears.endingOn(DEATH, MonthDay.parse("--05-31"))
                        .firstEnds())
                .isEqualTo("2026-05-31");
        // The death's own day: a year of the day alone, so the 36 months' last day is the fourth's.
        assertThat(EstateTaxationYears.endingOn(DEATH, MonthDay.parse("--06-15"))
                        .firstEnds())
                .isEqualTo(DEATH);
        assertThat(EstateTaxationYears.endingOn(DEATH, MonthDay.parse("--06-15"))
                        .thirdEnds())
                .isEqualTo("2027-06-15");
    }

    @Test
    void theLastDayOfFebruaryInLeapYears() {
        var years = EstateTaxationYears.endingOn(LocalDate.parse("2026-03-01"), MonthDay.parse("--02-29"));
        assertThat(years.firstEnds()).isEqualTo("2027-02-28");
        assertThat(years.ends(2)).isEqualTo("2028-02-29");
        assertThat(EstateTaxationYears.from(LocalDate.parse("2024-02-29")).ends(4))
                .isEqualTo("2028-02-28");
    }
}
