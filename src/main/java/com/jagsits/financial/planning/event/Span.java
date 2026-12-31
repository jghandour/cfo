package com.jagsits.financial.planning.event;

import com.jagsits.financial.common.Years;
import java.time.LocalDate;
import java.time.Year;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

@Builder(toBuilder = true)
public record Span(@Nullable PlanDate starts, @Nullable PlanDate ends) {

    public static final Span OPEN = Span.builder().build();

    public Optional<PlanDate> findStarts() {
        return Optional.ofNullable(starts);
    }

    public Optional<PlanDate> findEnds() {
        return Optional.ofNullable(ends);
    }

    /** Empty when it's open or the plan doesn't reach the start. */
    public Optional<LocalDate> findFirstDay(LifeEvents events) {
        return findStarts().flatMap(s -> s.findFirstDay(events));
    }

    /** Empty when it's open or the plan doesn't reach the end. */
    public Optional<LocalDate> findLastDay(LifeEvents events) {
        return findEnds().flatMap(e -> e.findLastDay(events));
    }

    /** A start the plan doesn't reach never comes; an end it doesn't reach is open. */
    public boolean covers(Year year, LifeEvents events) {
        return covers(
                Years.lastDay(year),
                findFirstDay(events).orElse(null),
                findLastDay(events).orElse(null));
    }

    public boolean covers(Year year) {
        return covers(Years.lastDay(year));
    }

    public boolean covers(LocalDate day) {
        return covers(day, starts == null ? null : starts.getDate(), ends == null ? null : ends.getDate());
    }

    /**
     * @param firstDay null: a start the plan doesn't reach, when it has one
     * @param lastDay  null: open
     */
    private boolean covers(LocalDate day, @Nullable LocalDate firstDay, @Nullable LocalDate lastDay) {
        return (starts == null || (firstDay != null && !firstDay.isAfter(day)))
                && (lastDay == null || !lastDay.isBefore(day));
    }

    /** A start the plan doesn't reach the day after it ends, an end it doesn't reach open. */
    public Span dated(LifeEvents events, LocalDate planEnd) {
        return Span.builder()
                .starts(
                        starts == null
                                ? null
                                : PlanDate.of(starts.findFirstDay(events).orElse(planEnd.plusDays(1))))
                .ends(findLastDay(events).map(PlanDate::of).orElse(null))
                .build();
    }
}
