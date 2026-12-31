package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.CarryForward;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.NonCapitalLossPeriod;
import com.jagsits.financial.common.TrustTaxationYears;
import com.jagsits.financial.common.Years;
import java.time.LocalDate;
import java.time.Year;
import java.util.Collections;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * A taxpayer's non-capital losses of other years, one balance a loss year, as CRA keeps them, and what a year may claim
 * of them (s. 111(1)(a), (3)). An individual's taxation year is the calendar year (s. 249(1)(c)), so a person's loss
 * years count as calendar years; a trust's are named by their last days and counted along its own taxation years
 * ({@link TrustTaxationYears}), two of which may end in one calendar year.
 */
final class NonCapitalLosses {

    private NonCapitalLosses() {}

    /**
     * Whether a loss of {@code lossYear} has expired before {@code year}: older than
     * {@link NonCapitalLossPeriod#YEARS}, or before {@link NonCapitalLossPeriod#TWENTY_YEARS_FROM}.
     */
    static boolean expiredBefore(Year year, Year lossYear) {
        return NonCapitalLossPeriod.expired(lossYear, Years.between(lossYear, year));
    }

    /** Of {@code balances}, those {@code year} may claim, oldest first, none at nil: none expired before it. */
    static SortedMap<Year, Money> claimable(Year year, Map<Year, Money> balances) {
        if (balances.isEmpty()) {
            return Collections.emptySortedMap();
        }
        var claimable = new TreeMap<Year, Money>();
        balances.forEach((lossYear, balance) -> {
            if (balance.isPositive() && !expiredBefore(year, lossYear)) {
                claimable.put(lossYear, balance);
            }
        });
        return claimable.isEmpty() ? Collections.emptySortedMap() : Collections.unmodifiableSortedMap(claimable);
    }

    /** Of {@code balances}, what had expired before {@code year}. */
    static Money expiredBefore(Year year, Map<Year, Money> balances) {
        if (balances.isEmpty()) {
            return Money.ZERO;
        }
        Money expired = Money.ZERO;
        for (var entry : balances.entrySet()) {
            if (entry.getValue().isPositive() && expiredBefore(year, entry.getKey())) {
                expired = expired.plus(entry.getValue());
            }
        }
        return expired;
    }

    /**
     * The balances {@code year} may claim once {@code claimed} is taken off them, the oldest first (s. 111(3)(a)(i),
     * (b)(i)): what's left of one {@link NonCapitalLossPeriod#YEARS} old expires at the year's end.
     */
    static CarryForward<Year> afterClaim(Year year, Map<Year, Money> balances, Money claimed) {
        return CarryForward.after(claimable(year, balances), claimed, year, NonCapitalLossPeriod.YEARS);
    }

    /**
     * Whether a trust's loss of the taxation year ending on {@code lossYear} has expired before the return's: more than
     * {@link NonCapitalLossPeriod#YEARS} of its taxation years before it, or before
     * {@link NonCapitalLossPeriod#TWENTY_YEARS_FROM}. One of a following year,
     * carried back, has not.
     */
    static boolean expiredBefore(TrustTaxationYears years, LocalDate lossYear) {
        return NonCapitalLossPeriod.expired(lossYear, taxationYearsBefore(years, lossYear));
    }

    /** How many of the trust's taxation years before the return's {@code lossYear} is; none for a following year. */
    private static int taxationYearsBefore(TrustTaxationYears years, LocalDate lossYear) {
        return lossYear.isAfter(years.ends()) ? 0 : years.getYearsBefore(lossYear);
    }

    /** Of a trust's {@code balances}, those the return's year may claim, oldest first, none at nil. */
    static SortedMap<LocalDate, Money> claimable(TrustTaxationYears years, Map<LocalDate, Money> balances) {
        if (balances.isEmpty()) {
            return Collections.emptySortedMap();
        }
        var claimable = new TreeMap<LocalDate, Money>();
        balances.forEach((lossYear, balance) -> {
            if (balance.isPositive() && !expiredBefore(years, lossYear)) {
                claimable.put(lossYear, balance);
            }
        });
        return claimable.isEmpty() ? Collections.emptySortedMap() : Collections.unmodifiableSortedMap(claimable);
    }

    /** Of a trust's {@code balances}, what had expired before the return's year. */
    static Money expiredBefore(TrustTaxationYears years, Map<LocalDate, Money> balances) {
        if (balances.isEmpty()) {
            return Money.ZERO;
        }
        Money expired = Money.ZERO;
        for (var entry : balances.entrySet()) {
            if (entry.getValue().isPositive() && expiredBefore(years, entry.getKey())) {
                expired = expired.plus(entry.getValue());
            }
        }
        return expired;
    }

    /**
     * A trust's balances the return's year may claim once {@code claimed} is taken off them, the oldest first (s.
     * 111(3)(a)(i), (b)(i)): what's left of one {@link NonCapitalLossPeriod#YEARS} of its taxation years old expires at
     * the year's end.
     */
    static CarryForward<LocalDate> afterClaim(TrustTaxationYears years, Map<LocalDate, Money> balances, Money claimed) {
        return CarryForward.after(
                claimable(years, balances),
                claimed,
                lossYear -> taxationYearsBefore(years, lossYear),
                NonCapitalLossPeriod.YEARS);
    }

    /** {@code balances} with {@code loss} added to {@code lossYear}'s, none at nil, oldest first. */
    static <K extends Comparable<? super K>> SortedMap<K, Money> plus(Map<K, Money> balances, K lossYear, Money loss) {
        if (balances.isEmpty() && !loss.isPositive()) {
            return Collections.emptySortedMap();
        }
        var more = new TreeMap<>(balances);
        more.merge(lossYear, loss, Money::plus);
        more.values().removeIf(balance -> !balance.isPositive());
        return more.isEmpty() ? Collections.emptySortedMap() : Collections.unmodifiableSortedMap(more);
    }
}
