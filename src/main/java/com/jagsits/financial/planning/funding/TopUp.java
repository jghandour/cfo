package com.jagsits.financial.planning.funding;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

/**
 * When an owner's funding sources top its cash-flow account up for what it can't pay: on each payment's day for that
 * day's (DAILY), or on a month's first payment day for the month's (MONTHLY), a day still short drawing for itself.
 */
public enum TopUp {
    DAILY {
        @Override
        public int aheadUntil(List<LocalDate> dates, int i) {
            return i;
        }
    },
    /**
     * What leaves the cash-flow account in the month (its payments, tax and transfers out), less what reaches it and
     * what it holds, drawn ahead and kept in it until it's paid.
     */
    MONTHLY {
        @Override
        public int aheadUntil(List<LocalDate> dates, int i) {
            var month = YearMonth.from(dates.get(i));
            if (i > 0 && YearMonth.from(dates.get(i - 1)).equals(month)) {
                return i;
            }
            int end = i;
            while (end < dates.size() && YearMonth.from(dates.get(end)).equals(month)) {
                end++;
            }
            return end;
        }
    };

    /**
     * The end (exclusive) of the payment days the `i`th of `dates` (in order) draws for ahead, from it: `i` for none.
     */
    public abstract int aheadUntil(List<LocalDate> dates, int i);
}
