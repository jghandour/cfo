package com.jagsits.financial.common.specification.corporate;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The corporation's taxation years before this one, by their last days: the windows of s. 111(1)(a) ("the 20 taxation
 * years immediately preceding and the 3 taxation years immediately following the year"), (b), s. 110.1(1)(a) ("the
 * five preceding taxation years") and s. 186(1)(d)(i) count them, whatever calendar years they end in (a taxation year
 * is a fiscal period, s. 249(1)(a)). A vintage {@code yearsBefore} k (CorporateTaxCase.ByYear) arose in the k-th: the
 * one ending on the opening's last day (the day before this year starts) is the first.
 *
 * <p>Sources (read 2026-12-11, src/test/resources/law): ITA s. 110.1(1)(a), 111(1)(a), (b), 186(1)(d), 249(1)(a),
 * 249.1(1)(a); Schedule 4 lines 901 to 953 and Part 6, Schedule 2 Part 6 (src/test/resources/forms).
 */
public final class TaxationYears {

    /** Where the year ends are given ({@code opening.taxationYearEnds[k]}). */
    public static final String YEAR_ENDS = "opening.taxationYearEnds";

    /**
     * s. 249.1(1)(a): "no fiscal period may end ... more than 53 weeks after the period began". Reading: a period begins
     * at the start of its first day and ends at the end of its last, so it holds at most 371 days, and its last day is
     * at most 371 days after the end before it (a period ending on the 372nd day ends 53 weeks and a day after it
     * began).
     */
    static final long MOST_DAYS = 53 * 7;

    private TaxationYears() {}

    /**
     * Its year ends before this year, the newest first, {@code count} of them: those the case gives, where it gives
     * them (only those up to the opening's last day; fewer where they run out); else the opening's last day, last year's
     * start's day before (PaymentsModel.lastYearStart) and, before it, one in each calendar year, full years a year
     * at a time.
     */
    public static List<LocalDate> ends(CorporateTaxCase c, int count) {
        LocalDate last = c.taxYearStart().minusDays(1);
        var given = c.payments().taxationYearEnds();
        var ends = new ArrayList<LocalDate>();
        if (!given.isEmpty()) {
            for (int i = given.size() - 1; i >= 0 && ends.size() < count; i--) {
                if (!given.get(i).isAfter(last)) {
                    ends.add(given.get(i));
                }
            }
            return ends;
        }
        if (count < 1) {
            return ends;
        }
        ends.add(last);
        LocalDate start = PaymentsModel.lastYearStart(c);
        while (ends.size() < count) {
            ends.add(start.minusDays(1));
            start = PaymentsModel.fullYearBefore(start);
        }
        return ends;
    }

    /** The last day of its k-th taxation year before this one (k ≥ 1); none where the given year ends hold none. */
    public static @Nullable LocalDate end(CorporateTaxCase c, int k) {
        var ends = ends(c, k);
        return ends.size() < k ? null : ends.get(k - 1);
    }

    /**
     * The design's count: a vintage whose year of origin ends on {@code yearOfOrigin} is in the k-th preceding
     * taxation year, k the number of its year ends from that day to the opening's last day; none where the day isn't
     * one of its year ends, or is after the opening's last day.
     */
    public static @Nullable Integer yearsBefore(CorporateTaxCase c, LocalDate yearOfOrigin) {
        LocalDate last = c.taxYearStart().minusDays(1);
        if (yearOfOrigin.isAfter(last)) {
            return null;
        }
        int k = 0;
        for (LocalDate end = last; !end.isBefore(yearOfOrigin); ) {
            k++;
            if (end.equals(yearOfOrigin)) {
                return k;
            }
            LocalDate next = end(c, k + 1);
            if (next == null) {
                return null;
            }
            end = next;
        }
        return null;
    }

    /**
     * The last day of its next taxation year, a fact the case can't express: a full year, twelve months on (a month's
     * last day staying its last, as PaymentsModel.lastYearStart reads a full year).
     */
    public static LocalDate nextEnd(CorporateTaxCase c) {
        LocalDate end = c.taxYearEnd();
        LocalDate next = end.plusYears(1);
        return end.getDayOfMonth() == end.lengthOfMonth() ? next.withDayOfMonth(next.lengthOfMonth()) : next;
    }

    /**
     * Its taxation year that includes {@code day}: 0 this one, −1 one after it, k ≥ 1 the k-th before, with that year's
     * first day; the years before the given year ends full years a year at a time (none given beyond them).
     */
    public record Including(int index, LocalDate start) {}

    public static Including including(CorporateTaxCase c, LocalDate day) {
        if (day.isAfter(c.taxYearEnd())) {
            return new Including(-1, c.taxYearEnd().plusDays(1));
        }
        int k = 0;
        LocalDate start = c.taxYearStart();
        while (day.isBefore(start)) {
            k++;
            start = start(c, k);
        }
        return new Including(k, start);
    }

    /** The first day of the k-th year before this one: the day after the (k+1)-th's end, else a full year. */
    static LocalDate start(CorporateTaxCase c, int k) {
        if (k == 0) {
            return c.taxYearStart();
        }
        LocalDate before = end(c, k + 1);
        return before != null ? before.plusDays(1) : PaymentsModel.fullYearBefore(start(c, k - 1));
    }

    /**
     * The year ends given, refused at {@code opening.taxationYearEnds[k]} where one isn't strictly after the one
     * before, or ends more than 53 weeks after the end before it (s. 249.1(1)(a)), and at the list where it doesn't hold
     * the opening's last day; a vintage of a year it doesn't hold, at {@code where}.
     */
    public static List<String> refusals(CorporateTaxCase c) {
        var given = c.payments().taxationYearEnds();
        var refused = new ArrayList<String>();
        if (given.isEmpty()) {
            return refused;
        }
        for (int k = 1; k < given.size(); k++) {
            LocalDate before = given.get(k - 1);
            LocalDate end = given.get(k);
            if (!end.isAfter(before) || ChronoUnit.DAYS.between(before, end) > MOST_DAYS) {
                refused.add(YEAR_ENDS + "[" + k + "]");
            }
        }
        if (!given.contains(c.taxYearStart().minusDays(1))) {
            refused.add(YEAR_ENDS);
        }
        int held = ends(c, Integer.MAX_VALUE).size();
        for (var v : c.losses().nonCapitalLosses()) {
            if (v.amount().signum() != 0 && v.yearsBefore() > held) {
                refused.add("opening.nonCapitalLossesByYear");
            }
        }
        for (var v : c.gifts().carriedForward()) {
            if (v.amount().signum() != 0 && v.yearsBefore() > held) {
                refused.add("opening.donations");
            }
        }
        return refused.stream().distinct().toList();
    }
}
