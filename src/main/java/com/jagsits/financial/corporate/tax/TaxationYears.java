package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.TaxYear;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * A corporation's taxation years as a request has them, by their last days (the law's "taxation years", s. 111(1)(a)):
 * this one, back 0, and those before it, back 1 its last year (ending on the opening's last day, the day before this one
 * starts), each earlier one ending the day before the next began (s. 249(1)). They are {@code
 * opening.taxationYearEnds} where given; else the opening's last day, each vintage's key (its losses', gifts' and net
 * capital losses', T2 Schedules 4 and 2, Part 6's "Year of origin") and, for each calendar year that holds none of them,
 * a full year before the next; before the earliest of them, full years.
 */
final class TaxationYears {

    /** The ends from last year's back, newest first; extended as an earlier one is asked. */
    private final List<LocalDate> ends = new ArrayList<>();

    /** The ends the request gives before the full years begin: {@code taxationYearEnds}, or the vintages' keys. */
    private final NavigableSet<LocalDate> known;

    private final TaxYear current;

    /** Last year's first day where neither its start nor a year end before it is given: a full year, or the opening's. */
    private final LocalDate lastYearsStart;

    private final boolean given;

    private TaxationYears(TaxYear current, LocalDate lastYearsStart, NavigableSet<LocalDate> known, boolean given) {
        this.current = current;
        this.lastYearsStart = lastYearsStart;
        this.known = known;
        this.given = given;
        ends.add(current.start().minusDays(1));
    }

    /** {@code c}'s taxation years, this one the one ending in {@code year}. */
    static TaxationYears of(CorporateTaxYear c, Year year) {
        var current = c.taxYear(year);
        var opening = c.getOpening();
        LocalDate lastDay = current.start().minusDays(1);
        var given = opening.getTaxationYearEnds();
        var known = new TreeSet<LocalDate>();
        if (given.isEmpty()) {
            Stream.of(opening.getNonCapitalLossesByYear(), opening.getDonations(), opening.getNetCapitalLosses())
                    .map(Map::keySet)
                    .forEach(known::addAll);
        } else {
            known.addAll(given);
        }
        known.removeIf(end -> !end.isBefore(lastDay));
        return new TaxationYears(current, opening.lastYear(current.start()).start(), known, !given.isEmpty());
    }

    /** The first day of its taxation year {@code back} years before this one. */
    LocalDate start(int back) {
        return back == 0 ? current.start() : end(back + 1).plusDays(1);
    }

    /** The last day of its taxation year {@code back} years before this one. */
    LocalDate end(int back) {
        if (back == 0) {
            return current.end();
        }
        while (ends.size() < back) {
            ends.add(endBefore(ends.getLast(), ends.size() == 1));
        }
        return ends.get(back - 1);
    }

    /**
     * How many of its taxation years before this one its year holding {@code day} is (0 this one): for one of its year
     * ends, that year counted back from this one (s. 111(1)(a)'s "taxation years immediately preceding").
     */
    int back(LocalDate day) {
        int back = 0;
        while (day.isBefore(start(back))) {
            back++;
        }
        return back;
    }

    /** The calendar year its taxation year {@code back} years before this one ends in: its preceding year's. */
    Year endsIn(int back) {
        return Year.from(end(back));
    }

    /** The last day of its taxation year holding {@code day}. */
    LocalDate endOfItsYear(LocalDate day) {
        return end(back(day));
    }

    /**
     * The end of the year before the one ending on {@code end}: a known end before it where it is later than a full
     * year back or in the same calendar year ({@code taxationYearEnds}' always), else a full year back, last year's
     * from its start where the opening gives it ({@link Opening#lastYear}).
     */
    private LocalDate endBefore(LocalDate end, boolean lastYear) {
        LocalDate full = lastYear
                ? lastYearsStart.minusDays(1)
                : TaxYear.fullYearBefore(end.plusDays(1)).start().minusDays(1);
        LocalDate before = known.lower(end);
        if (before == null) {
            return full;
        }
        return given || before.isAfter(full) || Year.from(before).equals(Year.from(full)) ? before : full;
    }
}
