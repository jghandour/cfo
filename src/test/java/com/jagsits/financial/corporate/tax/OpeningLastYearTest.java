package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.TaxYear;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.ArrayList;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class OpeningLastYearTest implements WithAssertions {

    /** Last year's start given (T2 line 060), the year before is read from it: a February 28 year end's 366 days. */
    @Test
    void openingReadsLastYearsGivenStart() {
        var opening =
                Opening.builder().taxYearStart(LocalDate.parse("2028-02-29")).build();
        var violations = new ArrayList<String>();

        assertThat(opening.checkYearsBefore(LocalDate.parse("2029-03-01"), (message, path) -> violations.add(message)))
                .isTrue();
        assertThat(violations).isEmpty();
        assertThat(opening.lastYear(LocalDate.parse("2029-03-01")))
                .isEqualTo(TaxYear.endingIn(Year.of(2029), MonthDay.parse("--02-28")));
    }

    /**
     * Without it, a full year back from the day before this one starts, a month's last day its last: February 28, 2029
     * read as February's last day, so from March 1, 2028.
     */
    @Test
    void openingWithoutLastYearsStartInfersAFullYearAMonthsLastDayItsLast() {
        var opening = Opening.builder().build();

        assertThat(opening.lastYear(LocalDate.parse("2029-03-01")))
                .isEqualTo(TaxYear.endingIn(Year.of(2029), MonthDay.parse("--02-29")));
        assertThat(opening.lastYear(LocalDate.parse("2027-07-01")))
                .isEqualTo(TaxYear.endingIn(Year.of(2027), MonthDay.parse("--06-30")));
    }
}
