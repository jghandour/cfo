package com.jagsits.financial.planning.person;

import static java.util.Comparator.naturalOrder;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import java.time.LocalDate;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.With;

/** The year of startDate through the last year anyone is alive; the first year is partial. */
@With
@Builder(toBuilder = true)
public record Timeline(LocalDate startDate, List<Taxpayer> people) {

    public Timeline {
        requireNonNull(startDate);
        people = List.copyOf(people);
    }

    public static Timeline of(LocalDate startDate, List<Taxpayer> people) {
        return Timeline.builder().startDate(startDate).people(people).build();
    }

    /** A death is at the end of their last year. */
    public List<LifeEvent> peopleEvents() {
        return people.stream().flatMap(person -> person.ownEvents().stream()).toList();
    }

    /**
     * What a date that follows a retirement, an age or a death reads before the plan's other events are worked out (a
     * stress path's start).
     */
    public LifeEvents calendar() {
        return LifeEvents.of(peopleEvents());
    }

    public Year getStartYear() {
        return Year.from(startDate);
    }

    /** Not before startDate. Default start for expenses. */
    public LocalDate getRetirementStartDate() {
        var first = people.stream()
                .map(Taxpayer::getRetirementDate)
                .min(naturalOrder())
                .orElseThrow();
        return first.isAfter(startDate) ? first : startDate;
    }

    /** Not before startDate. */
    public LocalDate getRetiredDate() {
        var last = people.stream()
                .map(Taxpayer::getRetirementDate)
                .max(naturalOrder())
                .orElseThrow();
        return last.isAfter(startDate) ? last : startDate;
    }

    public long daysToRetirement() {
        return people.stream()
                .mapToLong(p -> Math.max(0, ChronoUnit.DAYS.between(startDate, p.getRetirementDate())))
                .sum();
    }

    public Year getLastYear() {
        return Taxpayer.lastYearOfAny(people);
    }

    public Stream<Year> years() {
        Year last = getLastYear();
        return Stream.iterate(getStartYear(), year -> !year.isAfter(last), year -> year.plusYears(1));
    }

    /** Partial in the first year, otherwise 1. */
    public Factor yearFactor(Year year) {
        return fractionFrom(startDate, year);
    }

    public Optional<Taxpayer> findPerson(PersonId id) {
        for (var person : people) {
            if (person.getId().equals(id)) {
                return Optional.of(person);
            }
        }
        return Optional.empty();
    }

    public Taxpayer getPerson(PersonId id) {
        return findPerson(id).orElseThrow(() -> new NoSuchElementException("No person with id " + id));
    }

    private static Factor fractionFrom(LocalDate from, Year year) {
        if (Year.from(from).isBefore(year)) {
            return Factor.ONE;
        }
        if (Year.from(from).isAfter(year)) {
            return Factor.ZERO;
        }
        return Factor.of(Years.fractionBetween(from, year.plusYears(1).atDay(1)));
    }
}
