package com.jagsits.financial.personal.benefit.oas;

import com.jagsits.financial.common.PeriodAbroad;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

/**
 * The aggregate period resided in Canada after 18 (OAS Act s. 3(1), (2)), and the presence s. 3(1)(b)(iii) counts.
 */
final class Residence {

    private static final int MONTHS = 12;

    private Residence() {}

    /**
     * The aggregate period resided in Canada after 18 and before the day, in months (s. 3(1)(c)(iii), (2)(b)): those
     * at 65, and each whole month of each stay in Canada from 65.
     */
    static int residenceOn(OasResidence residence, LocalDate day) {
        int months = residence.monthsAt65();
        for (var stay : residence.stays()) {
            if (!day.isAfter(stay.getFrom())) {
                break;
            }
            months += wholeMonths(stay.getFrom(), day.isBefore(stay.getTo()) ? day : stay.getTo());
        }
        return months;
    }

    /**
     * The first day from 65 with this many months' residence before it; none if they leave first and don't return.
     */
    static Optional<LocalDate> reaching(OasTables tables, OasResidence residence, int months) {
        int needed = months - residence.monthsAt65();
        if (needed <= 0) {
            return Optional.of(at65(tables, residence));
        }
        for (var stay : residence.stays()) {
            LocalDate day = stay.getFrom().plusMonths(needed);
            if (!day.isAfter(stay.getTo())) {
                return Optional.of(day);
            }
            needed -= wholeMonths(stay.getFrom(), stay.getTo());
        }
        return Optional.empty();
    }

    /**
     * The day the residence given at 65 began, counted back from the day it ends over the stretches resided in, the
     * periods of non-residence before that day (in order) left out: each stretch, latest first, holds its whole months,
     * and the first one with as many as are left begins that many months before its end. The days between are
     * residence, but for the periods of non-residence in them.
     */
    static LocalDate began(int months, LocalDate ends, List<PeriodAbroad> nonResidence) {
        int left = months;
        LocalDate stretchEnds = ends;
        for (var period : nonResidence.reversed()) {
            if (!period.getFrom().isBefore(stretchEnds)) {
                continue;
            }
            LocalDate back = period.until().isAfter(stretchEnds) ? stretchEnds : period.until();
            int held = wholeMonths(back, stretchEnds);
            if (left <= held) {
                return latest(back, stretchEnds.minusMonths(left));
            }
            left -= held;
            stretchEnds = period.getFrom();
        }
        return stretchEnds.minusMonths(left);
    }

    private static LocalDate latest(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }

    /**
     * The whole months from one day to another: a month after a day ends on its number, or on the month's last day
     * where it has none (Interpretation Act s. 28(c)), as plusMonths has it.
     */
    static int wholeMonths(LocalDate from, LocalDate to) {
        long months = ChronoUnit.MONTHS.between(from, to);
        return (int) (from.plusMonths(months + 1).isAfter(to) ? months : months + 1);
    }

    /**
     * The 65th birthday (a February 29 one on February 28 in a common year, docs/model/conventions.md).
     */
    static LocalDate at65(OasTables tables, OasResidence residence) {
        return residence.birthDate().plusYears(tables.getEarliestAge());
    }

    static int fullMonths(OasTables tables) {
        return tables.getFullResidencyYears() * MONTHS;
    }

    /**
     * The days present in Canada after 18 before the day: the months given before residentSince, and from it (or 18)
     * the days not away.
     */
    static long presentBefore(OasTables tables, OasResidence residence, LocalDate day) {
        LocalDate since = residence.residentSince();
        long days = ChronoUnit.DAYS.between(since.minusMonths(residence.presenceBeforeResidenceMonths()), since);
        LocalDate at18 = residence.birthDate().plusYears(tables.getAdultAge());
        LocalDate from = since.isBefore(at18) ? at18 : since;
        if (from.isBefore(day)) {
            days += ChronoUnit.DAYS.between(from, day) - residence.absentDays(from, day);
        }
        return days;
    }
}
