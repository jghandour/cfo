package com.jagsits.financial.common;

import java.time.LocalDate;
import java.time.Month;
import java.time.MonthDay;
import java.time.Year;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class TaxYearTest implements WithAssertions {

    /**
     * Every month and day, as a year end in a leap year and in the common years either side: {@code --02-29} ends on
     * February's last day, every other on its own day, the year starting the day after the one before ends, and a year
     * holding a February 29 has 366 days.
     */
    @ParameterizedTest
    @MethodSource("everyYearEnd")
    void endingInEndsOnTheMonthDayEveryYear(MonthDay yearEnd, Year year) {
        var taxYear = TaxYear.endingIn(year, yearEnd);

        LocalDate end = endIn(year, yearEnd);
        LocalDate start = endIn(year.minusYears(1), yearEnd).plusDays(1);
        assertThat(taxYear.end()).isEqualTo(end);
        assertThat(taxYear.start()).isEqualTo(start);
        assertThat(taxYear.days()).isEqualTo(holdsAFebruary29(start, end) ? 366 : 365);
        assertThat(taxYear.isShort()).isFalse();
        assertThat(taxYear.isLongerThanAFiscalPeriod()).isFalse();
        assertThat(TaxYear.endingIn(year.plusYears(1), yearEnd).start()).isEqualTo(end.plusDays(1));
    }

    static Stream<Arguments> everyYearEnd() {
        var leap = Year.of(2028);
        return Stream.of(leap.minusYears(1), leap, leap.plusYears(1))
                .flatMap(year -> IntStream.rangeClosed(1, leap.length())
                        .mapToObj(day -> MonthDay.from(leap.atDay(day)))
                        .map(yearEnd -> Arguments.of(yearEnd, year)));
    }

    private static LocalDate endIn(Year year, MonthDay yearEnd) {
        return yearEnd.isValidYear(year.getValue())
                ? yearEnd.atYear(year.getValue())
                : year.atMonth(Month.FEBRUARY).atEndOfMonth();
    }

    private static boolean holdsAFebruary29(LocalDate start, LocalDate end) {
        return start.datesUntil(end.plusDays(1))
                .anyMatch(day -> day.getMonth() == Month.FEBRUARY && day.getDayOfMonth() == 29);
    }

    /**
     * Every month and day, as a year end, for every day of a leap year and the common years either side: the year
     * holding the day is one of its years ending in the day's calendar year or the next.
     */
    @ParameterizedTest
    @MethodSource("everyYearEnd")
    void containingHoldsTheDayEveryYear(MonthDay yearEnd, Year year) {
        year.atDay(1).datesUntil(year.plusYears(1).atDay(1)).forEach(day -> {
            var taxYear = TaxYear.containing(day, yearEnd);

            assertThat(taxYear.contains(day)).as("%s holds %s", taxYear, day).isTrue();
            assertThat(taxYear).isIn(TaxYear.endingIn(year, yearEnd), TaxYear.endingIn(year.plusYears(1), yearEnd));
        });
    }

    @Test
    void containingTellsFebruary28FromFebruarysLastDay() {
        assertThat(TaxYear.containing(LocalDate.parse("2028-02-29"), MonthDay.parse("--02-28")))
                .isEqualTo(TaxYear.builder()
                        .start(LocalDate.parse("2028-02-29"))
                        .end(LocalDate.parse("2029-02-28"))
                        .build());
        assertThat(TaxYear.containing(LocalDate.parse("2028-02-29"), MonthDay.parse("--02-29")))
                .isEqualTo(TaxYear.builder()
                        .start(LocalDate.parse("2027-03-01"))
                        .end(LocalDate.parse("2028-02-29"))
                        .build());
        assertThat(TaxYear.containing(LocalDate.parse("2027-02-28"), MonthDay.parse("--02-29")))
                .isEqualTo(TaxYear.builder()
                        .start(LocalDate.parse("2026-03-01"))
                        .end(LocalDate.parse("2027-02-28"))
                        .build());
        assertThat(TaxYear.containing(LocalDate.parse("2027-03-01"), MonthDay.parse("--02-29")))
                .isEqualTo(TaxYear.builder()
                        .start(LocalDate.parse("2027-03-01"))
                        .end(LocalDate.parse("2028-02-29"))
                        .build());
    }

    /**
     * The year after one can't be told from its dates: a year ending February 28, 2027 is the same whether it ends on
     * February 28 or February's last day, the next not.
     */
    @Test
    void theYearAfterNeedsTheMonthAndDay() {
        var february28 = MonthDay.parse("--02-28");
        var februarysLast = MonthDay.parse("--02-29");

        assertThat(TaxYear.endingIn(Year.of(2027), february28))
                .isEqualTo(TaxYear.endingIn(Year.of(2027), februarysLast));
        assertThat(TaxYear.endingIn(Year.of(2028), february28).end()).isEqualTo(LocalDate.parse("2028-02-28"));
        assertThat(TaxYear.endingIn(Year.of(2028), februarysLast).end()).isEqualTo(LocalDate.parse("2028-02-29"));
    }

    @Test
    void endingInTellsFebruary28FromFebruarysLastDay() {
        assertThat(TaxYear.endingIn(Year.of(2029), MonthDay.parse("--02-28")))
                .isEqualTo(TaxYear.builder()
                        .start(LocalDate.parse("2028-02-29"))
                        .end(LocalDate.parse("2029-02-28"))
                        .build());
        assertThat(TaxYear.endingIn(Year.of(2029), MonthDay.parse("--02-29")))
                .isEqualTo(TaxYear.builder()
                        .start(LocalDate.parse("2028-03-01"))
                        .end(LocalDate.parse("2029-02-28"))
                        .build());
        assertThat(TaxYear.endingIn(Year.of(2028), MonthDay.parse("--02-28")))
                .isEqualTo(TaxYear.builder()
                        .start(LocalDate.parse("2027-03-01"))
                        .end(LocalDate.parse("2028-02-28"))
                        .build());
        assertThat(TaxYear.endingIn(Year.of(2028), MonthDay.parse("--02-29")))
                .isEqualTo(TaxYear.builder()
                        .start(LocalDate.parse("2027-03-01"))
                        .end(LocalDate.parse("2028-02-29"))
                        .build());
    }

    /**
     * A taxpayer's years are in the order of their last days, a short closing year after the full one ending earlier
     * in the calendar year; only January 1 to December 31 is a calendar year, and each names the calendar year it ends
     * in.
     */
    @Test
    void yearsAreOrderedByTheirLastDaysAndKnowTheirCalendarYear() {
        var june = TaxYear.endingIn(Year.of(2027), MonthDay.parse("--06-30"));
        var closing = TaxYear.builder()
                .start(LocalDate.parse("2027-07-01"))
                .end(LocalDate.parse("2027-09-30"))
                .build();
        var calendar = TaxYear.calendar(Year.of(2027));

        assertThat(Stream.of(calendar, closing, june).sorted()).containsExactly(june, closing, calendar);
        assertThat(calendar.isACalendarYear()).isTrue();
        assertThat(june.isACalendarYear()).isFalse();
        assertThat(closing.isACalendarYear()).isFalse();
        assertThat(Stream.of(june, closing, calendar).map(TaxYear::endsIn)).containsOnly(Year.of(2027));
        assertThat(calendar.compareTo(TaxYear.calendar(Year.of(2027)))).isZero();
    }
}
