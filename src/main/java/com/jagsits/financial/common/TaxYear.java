package com.jagsits.financial.common;

import static java.util.Objects.requireNonNull;

import java.time.LocalDate;
import java.time.Month;
import java.time.MonthDay;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import lombok.Builder;

/**
 * A taxation year, its first and last days (ITA s. 249(1)): a corporation's fiscal period, an individual's and a trust's
 * calendar year ({@link #calendar}), an estate's year from the death's anniversary. The one place a year's dates are
 * worked out, which every reader asks, so a year end changes only how it is built; a taxpayer's years are in the order
 * of their last days.
 *
 * @param start its first day
 * @param end its last day, included
 */
@Builder(toBuilder = true)
public record TaxYear(LocalDate start, LocalDate end) implements Comparable<TaxYear> {

    /** s. 125(5)(b): a year of less than 51 weeks. */
    private static final int FULL_YEAR_DAYS = 51 * 7;

    /** s. 249.1(1)(a): a fiscal period isn't longer than 53 weeks. */
    private static final int LONGEST_DAYS = 53 * 7;

    public TaxYear {
        requireNonNull(start);
        requireNonNull(end);
    }

    /** The calendar year, January 1 to December 31. */
    public static TaxYear calendar(Year year) {
        int y = year.getValue();
        return builder()
                .start(LocalDate.of(y, 1, 1))
                .end(LocalDate.of(y, 12, 31))
                .build();
    }

    /**
     * The full taxation year ending on {@code yearEnd} in {@code year} (s. 249(1), 249.1(1)), its end
     * {@link MonthDay#atYear}: {@code --02-28} is February 28 every year, {@code --02-29} February's last day.
     */
    public static TaxYear endingIn(Year year, MonthDay yearEnd) {
        return builder()
                .start(yearEnd.atYear(year.minusYears(1).getValue()).plusDays(1))
                .end(yearEnd.atYear(year.getValue()))
                .build();
    }

    /**
     * The full taxation year that holds {@code day}, of the years ending on {@code yearEnd} ({@link #endingIn}): the one
     * ending in the day's calendar year, else, the day being after it, the next.
     */
    public static TaxYear containing(LocalDate day, MonthDay yearEnd) {
        var year = Year.from(day);
        var endingInItsYear = endingIn(year, yearEnd);
        return day.isAfter(endingInItsYear.end()) ? endingIn(year.plusYears(1), yearEnd) : endingInItsYear;
    }

    /** Whether a year ending on {@code yearEnd} each year is the calendar year: December's last day. */
    public static boolean isTheCalendarYears(MonthDay yearEnd) {
        return yearEnd.getMonth() == Month.DECEMBER && yearEnd.getDayOfMonth() == Month.DECEMBER.maxLength();
    }

    /** The day of {@code end}'s month and day in the year given: a month's last day stays its last. */
    public static LocalDate sameDayIn(Year year, LocalDate end) {
        int y = year.getValue();
        int m = end.getMonthValue();
        int monthLen = Month.of(m).length(Year.isLeap(y));
        int day = end.getDayOfMonth() == end.lengthOfMonth() ? monthLen : Math.min(end.getDayOfMonth(), monthLen);
        return LocalDate.of(y, m, day);
    }

    /**
     * The day a number of months after its last day: the one with the same calendar number, or the last day of that
     * month where it has none (Interpretation Act s. 28), so June 30 and two months is August 30.
     */
    public LocalDate monthsAfterEnd(int months) {
        return end.plusMonths(months);
    }

    /**
     * The full year ending on {@code yearEnd}'s month and day in the year given ({@link #sameDayIn}): from the day after
     * that day a year before, a fiscal period following the one before it (s. 249(1), 249.1(1)), twelve consecutive
     * months (Interpretation Act s. 37(1)). One ending February 28, 2029 at the end of February runs from March 1, 2028,
     * not from February 29, 2028, the year before's last day. The one place a full year is taken where its start isn't
     * given.
     */
    public static TaxYear fullYearEndingIn(Year year, LocalDate yearEnd) {
        return builder()
                .start(sameDayIn(year.minusYears(1), yearEnd).plusDays(1))
                .end(sameDayIn(year, yearEnd))
                .build();
    }

    /** A full year ending the day before {@code next} starts (s. 249(1)), a month's last day its year end. */
    public static TaxYear fullYearBefore(LocalDate next) {
        LocalDate end = next.minusDays(1);
        return fullYearEndingIn(Year.from(end), end);
    }

    /** The calendar year it ends in: the year itself, an individual's or a trust's. */
    public Year endsIn() {
        return Year.from(end);
    }

    /** Whether it is a calendar year, January 1 to December 31. */
    public boolean isACalendarYear() {
        return start.getMonthValue() == 1
                && start.getDayOfMonth() == 1
                && end.getMonthValue() == 12
                && end.getDayOfMonth() == 31
                && start.getYear() == end.getYear();
    }

    @Override
    public int compareTo(TaxYear other) {
        int byEnd = end.compareTo(other.end);
        return byEnd != 0 ? byEnd : start.compareTo(other.start);
    }

    /** Its days, the first and last included. */
    public long days() {
        return ChronoUnit.DAYS.between(start, end) + 1;
    }

    /** Whether {@code day} falls in it, the first and last days included. */
    public boolean contains(LocalDate day) {
        return !day.isBefore(start) && !day.isAfter(end);
    }

    /** s. 249.1(1)(a): a fiscal period isn't longer than 53 weeks, so a longer one isn't a taxation year. */
    public boolean isLongerThanAFiscalPeriod() {
        return days() > LONGEST_DAYS;
    }

    /** s. 125(5)(b): a year of less than 51 weeks. */
    public boolean isShort() {
        return days() < FULL_YEAR_DAYS;
    }
}
