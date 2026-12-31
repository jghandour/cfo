package com.jagsits.financial.planning.household.funding;

import static java.util.Collections.unmodifiableMap;

import com.jagsits.financial.common.id.PersonId;
import java.time.LocalDate;
import java.time.Year;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Who is free of TOSI on a corporation's dividends: by year, as the year's last day's facts have it, and in a year whose
 * holders change (a rollout's), each part of it before the last on its own facts.
 *
 * @param from    personId → the first year they're free, and every year after; absent: never
 * @param years   personId → other years they're free
 * @param parts   the last day of each part of a year before its last part (the holders change the day after) → who
 *                is free on a dividend received in it; the year's last part is the year's own
 * @param decided year → who is free that year, decided in the year (a frozen corporation's, whose holdings and values
 *                the run gives): it takes the place of the others for its years. One projection's own ({@link
 *                #forProjection}), as rounds replay the years ({@link #clearDecided})
 * @param decidedParts in a decided year whose holders change, the last day of each part before its last → who is free
 *                on a dividend received in it, as {@code parts} for the others
 */
@Builder(toBuilder = true)
public record TosiFree(
        Map<PersonId, Year> from,
        Map<PersonId, Set<Year>> years,
        Map<LocalDate, Set<PersonId>> parts,
        @Nullable Map<Year, Set<PersonId>> decided,
        @Nullable Map<LocalDate, Set<PersonId>> decidedParts) {

    public static TosiFreeBuilder builder() {
        return new TosiFreeBuilder().from(Map.of()).years(Map.of()).parts(Map.of());
    }

    static final TosiFree NONE = TosiFree.builder().build();

    public TosiFree {
        from = unmodifiableMap(new LinkedHashMap<>(from));
        var copy = new LinkedHashMap<PersonId, Set<Year>>();
        years.forEach((person, free) -> copy.put(person, Set.copyOf(free)));
        years = unmodifiableMap(copy);
        var byDay = new TreeMap<LocalDate, Set<PersonId>>();
        parts.forEach((day, free) -> byDay.put(day, Set.copyOf(free)));
        parts = Collections.unmodifiableNavigableMap(byDay);
        decided = decided == null ? null : new ConcurrentHashMap<>(decided);
        decidedParts = decidedParts == null ? null : new ConcurrentHashMap<>(decidedParts);
    }

    /** Whether who is free of TOSI can change within the year (any earlier part recorded for it). */
    public boolean hasPartsIn(Year year) {
        var active = decided != null && decided.containsKey(year)
                ? (decidedParts == null ? Map.<LocalDate, Set<PersonId>>of() : decidedParts)
                : parts;
        if (active.isEmpty()) {
            return false;
        }
        for (var day : active.keySet()) {
            if (Year.from(day).equals(year)) {
                return true;
            }
        }
        return false;
    }

    /** On a dividend received on the day: its part of the year's facts, where its holders change in the year. */
    public boolean isFree(PersonId personId, LocalDate day) {
        Year year = Year.from(day);
        if (decided != null && decided.containsKey(year)) {
            return firstPartFrom(decidedParts == null ? Map.of() : decidedParts, day)
                    .map(free -> free.contains(personId))
                    .orElseGet(() -> isFree(personId, year));
        }
        return firstPartFrom(parts, day).map(free -> free.contains(personId)).orElseGet(() -> isFree(personId, year));
    }

    /** Of parts by their last day, the first ending on or after the day in its year: the part it falls in. */
    private static Optional<Set<PersonId>> firstPartFrom(Map<LocalDate, Set<PersonId>> parts, LocalDate day) {
        Year year = Year.from(day);
        return parts.entrySet().stream()
                .filter(part ->
                        !part.getKey().isBefore(day) && Year.from(part.getKey()).equals(year))
                .min(Map.Entry.comparingByKey())
                .map(Map.Entry::getValue);
    }

    public boolean isFree(PersonId personId, Year year) {
        if (decided != null) {
            var inYear = decided.get(year);
            if (inYear != null) {
                return inYear.contains(personId);
            }
        }
        return Optional.ofNullable(from.get(personId))
                        .filter(first -> !year.isBefore(first))
                        .isPresent()
                || years.getOrDefault(personId, Set.of()).contains(year);
    }

    /** These, each with its own decided years, for one projection. */
    public static <K> Map<K, TosiFree> forProjection(Map<K, TosiFree> free) {
        var copies = new LinkedHashMap<K, TosiFree>();
        free.forEach((id, f) -> copies.put(
                id,
                f.toBuilder()
                        .decided(new ConcurrentHashMap<>())
                        .decidedParts(new ConcurrentHashMap<>())
                        .build()));
        return unmodifiableMap(copies);
    }

    /**
     * Who is free in the year, as the year decides it: on its last part, and on each part before it (by its last day)
     * in a year whose holders change.
     */
    public void decide(Year year, Set<PersonId> free, Map<LocalDate, Set<PersonId>> partsBefore) {
        if (decided == null || decidedParts == null) {
            throw new IllegalStateException("A projection's own TosiFree decides years (forProjection)");
        }
        decidedParts.keySet().removeIf(day -> Year.from(day).equals(year));
        partsBefore.forEach((day, inPart) -> decidedParts.put(day, Set.copyOf(inPart)));
        decided.put(year, Set.copyOf(free));
    }

    public void clearDecided() {
        if (decided != null) {
            decided.clear();
        }
        if (decidedParts != null) {
            decidedParts.clear();
        }
    }

    public Snapshot snapshot() {
        return new Snapshot(
                decided == null ? null : Map.copyOf(decided), decidedParts == null ? null : Map.copyOf(decidedParts));
    }

    public void restore(Snapshot snapshot) {
        if (decided != null) {
            decided.clear();
            if (snapshot.decided != null) {
                decided.putAll(snapshot.decided);
            }
        }
        if (decidedParts != null) {
            decidedParts.clear();
            if (snapshot.decidedParts != null) {
                decidedParts.putAll(snapshot.decidedParts);
            }
        }
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    public static final class Snapshot {
        private final @Nullable Map<Year, Set<PersonId>> decided;
        private final @Nullable Map<LocalDate, Set<PersonId>> decidedParts;
    }
}
