package com.jagsits.financial.common;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Dates step from the start date so month ends don't drift. */
@Getter
@RequiredArgsConstructor
public enum Frequency {
    SINGLE(1),
    /**
     * An employee ordinarily paid by the hour: no dates, payroll's alone ({@link DatedFrequency}). Its pays in a year,
     * 2,000, are those CPP Regulations s. 5(5)(a)(i)'s $1.75 is of the $3,500 basic exemption.
     */
    HOURLY(2000),
    /** By the day, as {@link #HOURLY}: 240 pays, s. 5(5)(a)(ii)'s $14.58 of $3,500 (and CRA's daily pay period's). */
    DAILY(240),
    WEEKLY(52),
    BIWEEKLY(26),
    QUADRI_WEEKLY(13),
    /**
     * An employee ordinarily paid only for 10 months of the year, in 22 payments (CPP Regulations s. 5(5)(b)(i);
     * Income Tax Regulations Schedule I s. 1(h), "22 pay periods per annum"): no dates of a year's, payroll's alone.
     */
    TWENTY_TWO_A_YEAR(22),
    SEMI_MONTHLY(24),
    /** Paid only for 10 months of the year, semi-monthly: 20 pays (s. 5(5)(b)(ii)); as {@link #TWENTY_TWO_A_YEAR}. */
    SEMI_MONTHLY_FOR_TEN_MONTHS(20),
    MONTHLY(12),
    /** Paid only for 10 months of the year, monthly (s. 5(5)(b)(iii); Schedule I s. 1(f), "10 monthly pay periods"). */
    MONTHLY_FOR_TEN_MONTHS(10),
    QUARTERLY(4),
    SEMI_ANNUALLY(2),
    YEARLY(1);

    private final int paymentsPerYear;

    /** Days between pays for one paid by weeks: 7, 14 or 28; else 0. */
    public int getDaysApart() {
        return switch (this) {
            case WEEKLY -> 7;
            case BIWEEKLY -> 14;
            case QUADRI_WEEKLY -> 28;
            case SINGLE,
                    HOURLY,
                    DAILY,
                    TWENTY_TWO_A_YEAR,
                    SEMI_MONTHLY,
                    SEMI_MONTHLY_FOR_TEN_MONTHS,
                    MONTHLY,
                    MONTHLY_FOR_TEN_MONTHS,
                    QUARTERLY,
                    SEMI_ANNUALLY,
                    YEARLY -> 0;
        };
    }

    public boolean isRecurring() {
        return this != SINGLE;
    }

    /**
     * Whether its payments fall on dates it gives: all but an employee's by the hour or the day, and a ten months'
     * employee's, whose months a frequency doesn't say.
     */
    public boolean isDated() {
        return switch (this) {
            case HOURLY, DAILY, TWENTY_TWO_A_YEAR, SEMI_MONTHLY_FOR_TEN_MONTHS, MONTHLY_FOR_TEN_MONTHS -> false;
            case SINGLE, WEEKLY, BIWEEKLY, QUADRI_WEEKLY, SEMI_MONTHLY, MONTHLY, QUARTERLY, SEMI_ANNUALLY, YEARLY ->
                true;
        };
    }

    /** The last date it can pay: a single payment's is its start, a recurring one's the end given. */
    public LocalDate lastDate(LocalDate start, LocalDate end) {
        return isRecurring() ? end : start;
    }

    public Stream<LocalDate> paymentDates(LocalDate start) {
        return switch (this) {
            case SINGLE -> Stream.of(start);
            case HOURLY, DAILY, TWENTY_TWO_A_YEAR, SEMI_MONTHLY_FOR_TEN_MONTHS, MONTHLY_FOR_TEN_MONTHS ->
                throw new IllegalStateException(this + " pay has no dates; DatedFrequency refuses it");
            case WEEKLY -> Stream.iterate(0L, n -> n + 1).map(start::plusWeeks);
            case BIWEEKLY -> Stream.iterate(0L, n -> n + 2).map(start::plusWeeks);
            case QUADRI_WEEKLY -> Stream.iterate(0L, n -> n + 4).map(start::plusWeeks);
            case SEMI_MONTHLY -> Stream.iterate(0L, n -> n + 1).map(n -> semiMonthly(start, n));
            case MONTHLY -> Stream.iterate(0L, n -> n + 1).map(start::plusMonths);
            case QUARTERLY -> Stream.iterate(0L, n -> n + 3).map(start::plusMonths);
            case SEMI_ANNUALLY -> Stream.iterate(0L, n -> n + 6).map(start::plusMonths);
            case YEARLY -> Stream.iterate(0L, n -> n + 1).map(start::plusYears);
        };
    }

    /**
     * Dates of {@link #paymentDates(LocalDate)} falling in {@code [from, through]}, jumping straight to the first
     * period reaching {@code from} instead of stepping from {@code start}.
     */
    public List<LocalDate> paymentDates(LocalDate start, LocalDate from, LocalDate through) {
        if (through.isBefore(from) || through.isBefore(start)) {
            if (!isDated()) {
                throw new IllegalStateException(this + " pay has no dates; DatedFrequency refuses it");
            }
            return List.of();
        }
        if (this == SINGLE) {
            return !start.isBefore(from) && !start.isAfter(through) ? List.of(start) : List.of();
        }
        if (!isDated()) {
            throw new IllegalStateException(this + " pay has no dates; DatedFrequency refuses it");
        }
        var dates = new ArrayList<LocalDate>();
        long n = firstStepAtOrBefore(start, from);
        for (; ; n++) {
            LocalDate d = dateAt(start, n);
            if (d.isAfter(through)) {
                break;
            }
            if (!d.isBefore(from)) {
                dates.add(d);
            }
        }
        return dates;
    }

    private long firstStepAtOrBefore(LocalDate start, LocalDate from) {
        if (!from.isAfter(start)) {
            return 0L;
        }
        return switch (this) {
            case WEEKLY -> ChronoUnit.DAYS.between(start, from) / 7;
            case BIWEEKLY -> ChronoUnit.DAYS.between(start, from) / 14;
            case QUADRI_WEEKLY -> ChronoUnit.DAYS.between(start, from) / 28;
            case SEMI_MONTHLY -> Math.max(0L, (monthsApart(start, from) - 1) * 2);
            case MONTHLY -> Math.max(0L, monthsApart(start, from) - 1);
            case QUARTERLY -> Math.max(0L, monthsApart(start, from) / 3 - 1);
            case SEMI_ANNUALLY -> Math.max(0L, monthsApart(start, from) / 6 - 1);
            case YEARLY -> Math.max(0L, (long) from.getYear() - start.getYear() - 1);
            default -> 0L;
        };
    }

    private static long monthsApart(LocalDate start, LocalDate from) {
        return (from.getYear() - start.getYear()) * 12L + (from.getMonthValue() - start.getMonthValue());
    }

    private LocalDate dateAt(LocalDate start, long n) {
        return switch (this) {
            case WEEKLY -> start.plusWeeks(n);
            case BIWEEKLY -> start.plusWeeks(n * 2);
            case QUADRI_WEEKLY -> start.plusWeeks(n * 4);
            case SEMI_MONTHLY -> semiMonthly(start, n);
            case MONTHLY -> start.plusMonths(n);
            case QUARTERLY -> start.plusMonths(n * 3);
            case SEMI_ANNUALLY -> start.plusMonths(n * 6);
            case YEARLY -> start.plusYears(n);
            default -> throw new IllegalStateException(this + " pay has no dates; DatedFrequency refuses it");
        };
    }

    /**
     * Twice a month, 15 days apart: on the start's day and 15 days after it (capped at the month's end), or, from a
     * start after the 15th, on its day and 15 days before it in the next month (start the 31st: the 16th and the end).
     */
    private static LocalDate semiMonthly(LocalDate start, long n) {
        LocalDate onDay = start.plusMonths(n / 2);
        if (n % 2 == 0) {
            return onDay;
        }
        if (start.getDayOfMonth() <= 15) {
            return onDay.withDayOfMonth(Math.min(start.getDayOfMonth() + 15, onDay.lengthOfMonth()));
        }
        return start.plusMonths(n / 2 + 1).withDayOfMonth(start.getDayOfMonth() - 15);
    }
}
