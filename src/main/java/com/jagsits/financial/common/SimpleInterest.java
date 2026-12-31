package com.jagsits.financial.common;

import com.jagsits.financial.common.form.Precision;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.temporal.ChronoUnit;

/**
 * Simple daily interest and calendar-year pro-rata accrual across the engine (actual/actual by calendar year: each
 * calendar year's days divided by that year's length, 365 or 366).
 */
public final class SimpleInterest {

    private SimpleInterest() {}

    /**
     * Weighted day-rate product {@code principal * rate * days} from {@code from} (inclusive) to {@code toExclusive}
     * (exclusive). Call {@link #forYear(WorkingMoney, Year)} once all segments of a calendar year are summed.
     */
    public static WorkingMoney accrueDays(Money principal, Rate rate, LocalDate from, LocalDate toExclusive) {
        if (!toExclusive.isAfter(from) || !principal.isPositive()) {
            return WorkingMoney.ZERO;
        }
        long days = ChronoUnit.DAYS.between(from, toExclusive);
        return principal.times(rate).times(days);
    }

    /**
     * Weighted day-rate product {@code principal * rate * days} for a {@link WorkingMoney} principal from {@code from}
     * (inclusive) to {@code toExclusive} (exclusive).
     */
    public static WorkingMoney accrueDays(WorkingMoney principal, Rate rate, LocalDate from, LocalDate toExclusive) {
        if (!toExclusive.isAfter(from) || !principal.isPositive()) {
            return WorkingMoney.ZERO;
        }
        long days = ChronoUnit.DAYS.between(from, toExclusive);
        return principal.times(rate).times(days);
    }

    /**
     * Converts a calendar year's summed weighted day-rate products into whole cents (half-up) by dividing by
     * {@code year.length()}.
     */
    public static Money forYear(WorkingMoney dayRateSum, Year year) {
        if (!dayRateSum.isPositive()) {
            return Money.ZERO;
        }
        return dayRateSum.dividedBy(BigDecimal.valueOf(year.length())).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /**
     * Simple interest in {@code year} on a constant {@code principal} at {@code rate} from {@code from} (inclusive) to
     * {@code toExclusive} (exclusive), rounded half-up to the cent.
     */
    public static Money inCalendarYear(Money principal, Rate rate, LocalDate from, LocalDate toExclusive, Year year) {
        return forYear(accrueDays(principal, rate, from, toExclusive), year);
    }

    /**
     * The part of {@code year}'s {@code annualAmount} earned between {@code from} (inclusive) and {@code toExclusive}
     * (exclusive, capped at the end of {@code year}), keeping full {@link WorkingMoney} precision for multi-year sums.
     */
    public static WorkingMoney proRataInCalendarYear(
            Money annualAmount, LocalDate from, LocalDate toExclusive, Year year) {
        LocalDate next = year.plusYears(1).atDay(1);
        LocalDate cappedEnd = toExclusive.isAfter(next) ? next : toExclusive;
        if (!cappedEnd.isAfter(from)) {
            return WorkingMoney.ZERO;
        }
        return annualAmount
                .times(ChronoUnit.DAYS.between(from, cappedEnd))
                .dividedBy(BigDecimal.valueOf(year.length()));
    }
}
