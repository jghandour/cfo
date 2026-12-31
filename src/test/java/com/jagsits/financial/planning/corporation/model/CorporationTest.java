package com.jagsits.financial.planning.corporation.model;

import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** A plan corporation's taxation years, each from the one month and day it reads (findTaxYearEnd). */
class CorporationTest implements WithAssertions {

    private final Corporation holdco =
            Corporation.builder().id(CorporationId.of("holdco")).build();

    @Test
    void withNoYearEndItsYearsAreCalendarYears() {
        assertThat(holdco.taxYearEndingIn(Year.of(2027))).isEqualTo(TaxYear.calendar(Year.of(2027)));
        assertThat(holdco.taxYearContaining(LocalDate.parse("2027-09-01"))).isEqualTo(TaxYear.calendar(Year.of(2027)));
        assertThat(holdco.taxYearContaining(LocalDate.parse("2027-01-01"))).isEqualTo(TaxYear.calendar(Year.of(2027)));
        assertThat(holdco.taxYearContaining(LocalDate.parse("2027-12-31"))).isEqualTo(TaxYear.calendar(Year.of(2027)));
    }

    @Test
    void theYearAfterStartsTheDayAfterItsLastEnds() {
        var first = holdco.taxYearContaining(LocalDate.parse("2027-09-01"));

        var next = holdco.taxYearAfter(first);

        assertThat(next).isEqualTo(TaxYear.calendar(Year.of(2028)));
        assertThat(next.start()).isEqualTo(first.end().plusDays(1));
        assertThat(holdco.taxYearAfter(next)).isEqualTo(holdco.taxYearEndingIn(Year.of(2029)));
    }

    @Test
    void december31GivenReadsAsNoYearEnd() {
        var given = holdco.withTaxYearEnd(MonthDay.parse("--12-31"));

        assertThat(given.findTaxYearEnd()).isEmpty();
        assertThat(given.taxYearEndingIn(Year.of(2027))).isEqualTo(TaxYear.calendar(Year.of(2027)));
    }

    @Test
    void anotherYearEndIsRead() {
        var june = holdco.withTaxYearEnd(MonthDay.parse("--06-30"));

        assertThat(june.findTaxYearEnd()).contains(MonthDay.parse("--06-30"));
        assertThat(june.taxYearEndingIn(Year.of(2027)).start()).isEqualTo(LocalDate.parse("2026-07-01"));
    }
}
