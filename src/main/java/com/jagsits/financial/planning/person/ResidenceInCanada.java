package com.jagsits.financial.planning.person;

import com.jagsits.financial.common.DatePeriod;
import com.jagsits.financial.common.PeriodAbroad;
import com.jagsits.financial.common.Years;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * When a person resides in Canada (ITA s. 250, OAS Act s. 9(3)): the plan's periods in which they ceased to reside, in
 * order, at any age. Each question has the boundary its reader's provision draws.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class ResidenceInCanada {

    private final List<PeriodAbroad> ceased;

    public static ResidenceInCanada of(Taxpayer person) {
        return new ResidenceInCanada(person.periodsCeasedToReside());
    }

    /** From a person's periods abroad of either type. */
    public static ResidenceInCanada of(List<PeriodAbroad> periodsAbroad) {
        return new ResidenceInCanada(periodsAbroad.stream()
                .filter(p -> p.getType() == PeriodAbroad.Type.CEASED_TO_RESIDE)
                .toList());
    }

    /**
     * Resident immediately before the day: in no period of having ceased to reside begun on or before it that they're
     * back from only on the day or later (one back before it is over).
     */
    public boolean residentImmediatelyBefore(LocalDate day) {
        return ceasedOnOrBefore(day).isEmpty();
    }

    /**
     * Resident at the end of the year: no period of having ceased to reside covers its last day, one back on it
     * resident that day.
     */
    public boolean residentAtEndOf(Year year) {
        LocalDate last = Years.lastDay(year);
        return ceased.stream()
                .noneMatch(p -> !p.getFrom().isAfter(last) && p.until().isAfter(last));
    }

    /** Resident at any time in the year: no period of having ceased to reside covers all of it. */
    public boolean residentAtAnyTimeIn(Year year) {
        return residentAtAnyTimeBetween(year.atDay(1), Years.lastDay(year));
    }

    /** Resident at any time from the first day to the last: no period of having ceased to reside covers them all. */
    public boolean residentAtAnyTimeBetween(LocalDate first, LocalDate last) {
        return ceased.stream()
                .noneMatch(p -> !p.getFrom().isAfter(first) && p.until().isAfter(last));
    }

    /**
     * The first period of having ceased to reside that leaves them a non-resident at the beginning (first instant) of
     * one of the months, matching {@code ChildBenefitCalculator}'s {@code isResidentAtTheBeginningOf} (ITA s. 122.61(1),
     * docs/model/child-benefits.md): one leaving during a month's first day is still resident at its first instant, and
     * one returning during its first day is not yet back (returning the day before is).
     */
    public Optional<PeriodAbroad> firstNonResidentAtStartOfAny(List<YearMonth> months) {
        return ceased.stream()
                .filter(p -> months.stream()
                        .map(month -> month.atDay(1))
                        .anyMatch(day -> p.getFrom().isBefore(day) && !p.until().isBefore(day)))
                .findFirst();
    }

    /** The first period of having ceased to reside from which they are not back by the end of the year. */
    public Optional<PeriodAbroad> firstNotBackByEndOf(Year year) {
        return ceased.stream()
                .filter(p -> p.until().isAfter(Years.lastDay(year)))
                .findFirst();
    }

    /** The day the first period covering the day began: they left on or before it and are not back before it. */
    public Optional<LocalDate> ceasedOnOrBefore(LocalDate day) {
        return ceased.stream()
                .filter(p -> !p.getFrom().isAfter(day)
                        && p.findTo().filter(day::isAfter).isEmpty())
                .map(PeriodAbroad::getFrom)
                .findFirst();
    }

    /** The periods that touch the year, clipped to its end: one not back by then is taken to the next January 1. */
    public List<DatePeriod> nonResidentPeriodsIn(Year year) {
        LocalDate first = year.atDay(1);
        LocalDate next = year.plusYears(1).atDay(1);
        return ceased.stream()
                .filter(p -> p.getFrom().isBefore(next) && p.until().isAfter(first))
                .map(p -> DatePeriod.builder()
                        .from(p.getFrom())
                        .to(p.until().isAfter(next) ? next : p.until())
                        .build())
                .toList();
    }
}
