package com.jagsits.financial.planning.shareholder;

import com.jagsits.financial.common.DatePeriod;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.ResidenceInCanada;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Whether the plan's people reside in Canada when s. 120.4(1) asks it ("specified individual", "source individual"):
 * a taxpayer as their periods abroad give it; anyone else (a dependant) resident throughout.
 */
@RequiredArgsConstructor
final class Residents {

    private final List<Taxpayer> taxpayers;
    private final LifeEvents events;

    /**
     * Resident in Canada at any time in the year ("source individual" (a), "specified individual" (b)): alive at some
     * time in it (one who died before it is resident at no time in it) and not away all of it, up to the death where
     * they die in it (one abroad from before the year who dies abroad is resident at no time in it).
     */
    boolean atAnyTimeIn(PersonId person, Year year) {
        if (!events.isAlive(person, year)) {
            return false;
        }
        LocalDate last =
                events.isAliveAfter(person, Years.lastDay(year)) ? Years.lastDay(year) : events.getDeath(person);
        return residence(person)
                .map(r -> r.residentAtAnyTimeBetween(year.atDay(1), last))
                .orElse(true);
    }

    /**
     * Resident in Canada at the end of the year or, dying in it ({@code died}), immediately before the death
     * ("specified individual" (a)).
     */
    boolean atEnd(PersonId person, Year year, @Nullable LocalDate died) {
        return residence(person)
                .map(r -> (died != null && Year.from(died).equals(year))
                        ? r.residentImmediatelyBefore(died)
                        : r.residentAtEndOf(year))
                .orElse(true);
    }

    /** "specified individual" (b): the plan names a parent of theirs, and none is resident in Canada in the year. */
    boolean noParentAtAnyTimeIn(PersonId person, Year year) {
        var parents = events.parentsOf(person);
        return !parents.isEmpty() && parents.stream().noneMatch(parent -> atAnyTimeIn(parent, year));
    }

    /**
     * The days of the year they aren't resident in Canada, each period from the day they leave to the day before
     * they're back (to the next January 1 where they aren't back in the year): none for one the plan gives no periods
     * abroad.
     */
    List<DatePeriod> nonResidentPeriodsIn(PersonId person, Year year) {
        return residence(person).map(r -> r.nonResidentPeriodsIn(year)).orElse(List.of());
    }

    private Optional<ResidenceInCanada> residence(PersonId person) {
        return taxpayers.stream()
                .filter(t -> t.getId().equals(person))
                .findFirst()
                .map(ResidenceInCanada::of);
    }
}
