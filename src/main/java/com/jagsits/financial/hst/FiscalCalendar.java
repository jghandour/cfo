package com.jagsits.financial.hst;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import lombok.Builder;

/**
 * A fiscal year's quarters and months (ETA s. 243(1), (2)), which the registrant sets within that section's limits
 * (s. 243(3)): each fiscal month taken as a calendar month's span from the year's first day, the {@code k}th beginning
 * that day {@code k} months on (the month's last day where it has no such day), each quarter three of them, the year
 * twelve (a taxation year of twelve months, s. 123(1) "fiscal year" (c)). {@code k} below 0 is a month of the years
 * before.
 */
@Builder(toBuilder = true)
record FiscalCalendar(LocalDate start) {

    static final int MONTHS_A_QUARTER = 3;
    static final int QUARTERS = 4;

    LocalDate monthStart(int k) {
        return start.plusMonths(k);
    }

    /** Quarter {@code q} of the year: 1 to 4; 0 and below last year's and before. */
    LocalDate quarterStart(int q) {
        return monthStart(MONTHS_A_QUARTER * (q - 1));
    }

    LocalDate quarterEnd(int q) {
        return quarterStart(q + 1).minusDays(1);
    }

    LocalDate end() {
        return quarterEnd(QUARTERS);
    }

    /** The days of quarters {@code first} to {@code last}. */
    long days(int first, int last) {
        return ChronoUnit.DAYS.between(quarterStart(first), quarterStart(last + 1));
    }

    /** The fiscal month of the year, from 0, a day of it is in. */
    int monthOf(LocalDate day) {
        int k = 0;
        while (!day.isBefore(monthStart(k + 1))) {
            k++;
        }
        return k;
    }
}
