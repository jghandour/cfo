package com.jagsits.financial.planning.shareholder;

import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.attribution.CorporateAttributionRequest;
import com.jagsits.financial.personal.attribution.Designation;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import lombok.Builder;

/**
 * A designated person in respect of an individual (ITA s. 74.5(5)): their spouse or common-law partner, or under
 * {@link com.jagsits.financial.personal.attribution.CorporateAttributionRules#getDesignatedPersonUnderAge()} and not
 * dealing with them at arm's length (the plan's people are one household, so none does).
 */
public final class DesignatedPersons {

    private DesignatedPersons() {}

    /** The birth dates of every person of the plan's, dependants and taxpayers (s. 74.5(5)(b) asks only under age). */
    public static Map<PersonId, LocalDate> birthDates(List<Dependant> dependants, List<Taxpayer> taxpayers) {
        var birthDates = new LinkedHashMap<PersonId, LocalDate>();
        dependants.forEach(d -> birthDates.put(d.getId(), d.getBirthDate()));
        taxpayers.forEach(t -> birthDates.put(t.getId(), t.getBirthDate()));
        return birthDates;
    }

    /**
     * A person's facts for "designated person" in respect of the individual in the year (s. 74.5(5), (4)), as the
     * corporate attribution calculator reads them ({@link Designation}): their birth date, the days they're the
     * individual's spouse or common-law partner and those the individual lives apart from them on a breakdown; the
     * plan's people are one household, none dealing another at arm's length. The person is never their own.
     */
    public static CorporateAttributionRequest.Person facts(
            PersonId person, PersonId individual, Year year, LifeEvents events, LocalDate birthDate) {
        return CorporateAttributionRequest.Person.builder()
                .id(person)
                .birthDate(birthDate)
                .spousePeriods(dates(spousePeriods(person, individual, year, events)))
                .livingApartPeriods(dates(livingApartPeriods(person, individual, year, events)))
                .build();
    }

    /** {@link Designation#designatedOn} the day, of the person's facts in respect of the individual then. */
    public static boolean isDesignatedOn(
            PersonId person,
            PersonId individual,
            LocalDate day,
            LifeEvents events,
            LocalDate birthDate,
            int designatedPersonUnderAge) {
        return !person.equals(individual)
                && Designation.designatedOn(
                        facts(person, individual, Year.from(day), events, birthDate), day, designatedPersonUnderAge);
    }

    /** The spans as the request's dates. */
    public static List<CorporateAttributionRequest.Dates> dates(List<Span> spans) {
        return spans.stream()
                .map(span -> CorporateAttributionRequest.Dates.builder()
                        .startDate(span.first())
                        .endDate(span.last())
                        .build())
                .toList();
    }

    /**
     * The days of the year, in order, on which the person is the individual's spouse or common-law partner, as
     * s. 74.4(2) asks it through s. 74.5(5)(a): living with them in a union, both alive, or apart while still one
     * (a married spouse to the divorce, a common-law partner apart less than 90 days).
     */
    public static List<Span> spousePeriods(PersonId person, PersonId individual, Year year, LifeEvents events) {
        return spans(
                year,
                events,
                day -> livingWith(person, individual, day, events)
                        || apartWhileSpouse(person, individual, day, events));
    }

    /**
     * The days of the year, in order, on which the individual lives separate and apart from the person, their spouse
     * or common-law partner, by reason of a breakdown of their union (the plan's separation): s. 74.5(4).
     */
    public static List<Span> livingApartPeriods(PersonId person, PersonId individual, Year year, LifeEvents events) {
        return spans(
                year,
                events,
                day -> apartWhileSpouse(person, individual, day, events)
                        && !livingWith(person, individual, day, events));
    }

    private static boolean livingWith(PersonId person, PersonId individual, LocalDate day, LifeEvents events) {
        return !person.equals(individual)
                && events.findSpouseOn(individual, day).filter(person::equals).isPresent();
    }

    /**
     * The runs of the year's days on which {@code on} holds, judged on January 1 and each day the year's events may
     * change it: an event's day (a union's, a separation's) and the day after (a death's).
     */
    private static List<Span> spans(Year year, LifeEvents events, Predicate<LocalDate> on) {
        LocalDate first = year.atDay(1);
        LocalDate last = Years.lastDay(year);
        var days = new TreeSet<LocalDate>();
        days.add(first);
        for (LifeEvent event : events.between(first, last)) {
            days.add(event.date());
            if (event.date().isBefore(last)) {
                days.add(event.date().plusDays(1));
            }
        }
        var spans = new ArrayList<Span>();
        LocalDate start = null;
        for (var day : days) {
            boolean holds = on.test(day);
            if (holds && start == null) {
                start = day;
            } else if (!holds && start != null) {
                spans.add(Span.builder().first(start).last(day.minusDays(1)).build());
                start = null;
            }
        }
        if (start != null) {
            spans.add(Span.builder().first(start).last(last).build());
        }
        return spans;
    }

    /** Their spouse living apart on the day, still one (s. 74.5(5)(a), s. 248(1) "common-law partner"). */
    private static boolean apartWhileSpouse(PersonId person, PersonId individual, LocalDate day, LifeEvents events) {
        if (person.equals(individual)) {
            return false;
        }
        if (!events.isAliveAfter(person, day.minusDays(1)) || !events.isAliveAfter(individual, day.minusDays(1))) {
            return false;
        }
        var unions = events.unions().stream()
                .filter(u -> Set.of(u.first(), u.second()).equals(Set.of(person, individual)))
                .toList();
        for (var union : unions) {
            var apart = events.findSeparation(union).filter(separated -> !separated.isAfter(day));
            if (apart.isEmpty() || union.date().isAfter(day)) {
                continue;
            }
            if (!union.commonLaw()) {
                if (events.findDivorce(union)
                        .filter(divorced -> !divorced.isAfter(day))
                        .isEmpty()) {
                    return true;
                }
            } else if (unions.stream()
                    .anyMatch(again -> again.date().isAfter(day)
                            && again.date().isBefore(apart.get().plusDays(90)))) {
                return true;
            }
        }
        return false;
    }

    /** Days from {@code first} to {@code last}, both included. */
    @Builder
    public record Span(LocalDate first, LocalDate last) {

        public boolean includes(LocalDate day) {
            return !day.isBefore(first) && !day.isAfter(last);
        }
    }
}
