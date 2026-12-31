package com.jagsits.financial.personal.benefit.cpp;

import java.time.Year;
import java.time.YearMonth;
import java.util.Collections;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

/**
 * A benefit in pay by month, as every {@code inPay} of the response gives it (an assignment's too): each entry what's
 * payable for its month and for each month after until the next entry. The first entry is the first month it covers,
 * then one each January, and one in each month the amount changes in (s. 55.2(9): the month after a division).
 */
public final class CppInPay {

    private CppInPay() {}

    /** The amount payable for the month: the last entry at or before it. */
    public static <T> T at(NavigableMap<YearMonth, T> inPay, YearMonth month) {
        var entry = inPay.floorEntry(month);
        if (entry == null) {
            throw new IllegalArgumentException("Nothing in pay for " + month);
        }
        return entry.getValue();
    }

    /** An empty one, or the one given, ordered by month and unmodifiable. */
    static <T> NavigableMap<YearMonth, T> copyOf(Map<YearMonth, T> inPay) {
        return Collections.unmodifiableNavigableMap(new TreeMap<>(inPay));
    }

    /** What's payable from {@code from} on: its entry then, and those after. */
    static <T> NavigableMap<YearMonth, T> from(NavigableMap<YearMonth, T> inPay, YearMonth from) {
        if (inPay.isEmpty() || !from.isAfter(inPay.firstKey())) {
            return inPay;
        }
        var payable = new TreeMap<YearMonth, T>();
        var at = inPay.floorEntry(from);
        if (at != null) {
            payable.put(from, at.getValue());
        }
        payable.putAll(inPay.tailMap(from, false));
        return Collections.unmodifiableNavigableMap(payable);
    }

    /**
     * {@code before}'s entries to {@code from}, {@code after}'s from it on (s. 55.2(9): a benefit worked afresh from
     * the month after a division); where {@code from} isn't after {@code before}'s first entry, {@code after}'s alone.
     */
    static <T> NavigableMap<YearMonth, T> changedFrom(
            NavigableMap<YearMonth, T> before, YearMonth from, NavigableMap<YearMonth, T> after) {
        if (before.isEmpty() || !from.isAfter(before.firstKey())) {
            return after;
        }
        var changed = new TreeMap<>(before.headMap(from, false));
        var at = after.floorEntry(from);
        if (at != null) {
            changed.put(from, at.getValue());
        }
        changed.putAll(after.tailMap(from, false));
        return Collections.unmodifiableNavigableMap(changed);
    }

    /**
     * Each year's amount from the first month it's payable in: {@code first} in its own year, January in each later
     * year.
     */
    static <T> NavigableMap<YearMonth, T> byMonth(YearMonth first, Map<Year, T> byYear) {
        var byMonth = new TreeMap<YearMonth, T>();
        byYear.forEach((year, amount) -> byMonth.put(year.equals(Year.from(first)) ? first : year.atMonth(1), amount));
        return Collections.unmodifiableNavigableMap(byMonth);
    }
}
