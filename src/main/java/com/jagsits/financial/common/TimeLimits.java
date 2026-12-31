package com.jagsits.financial.common;

import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import lombok.Builder;

/**
 * When a time limit set by a jurisdiction's law expires: a day that is one of its holidays runs to the next day that
 * isn't (federal law: Interpretation Act s. 26; a province's, its own rule). Every calculator dates its time limits
 * here, by the jurisdiction whose Act sets them.
 */
public interface TimeLimits {

    /** The day a time limit the jurisdiction's law sets for {@code due} expires on. */
    LocalDate dueOn(LocalDate due, Jurisdiction jurisdiction);

    /** {@code due} and the day the jurisdiction's law runs a time limit falling on it to. */
    default DueDay dueDay(LocalDate due, Jurisdiction jurisdiction) {
        return DueDay.builder()
                .dueDate(due)
                .paymentDate(dueOn(due, jurisdiction))
                .build();
    }

    /**
     * The day a time limit for doing something at a place closed on {@code closed} days of the week expires on, where
     * the jurisdiction's law runs such a limit to the next day the place is open: past its holidays and those days.
     */
    LocalDate dueOn(LocalDate due, Jurisdiction jurisdiction, List<DayOfWeek> closed);

    /** {@code due} and the day a time limit falling on it runs to at a place closed on {@code closed} days. */
    default DueDay dueDay(LocalDate due, Jurisdiction jurisdiction, List<DayOfWeek> closed) {
        return DueDay.builder()
                .dueDate(due)
                .paymentDate(dueOn(due, jurisdiction, closed))
                .build();
    }

    Holidays holidays(Jurisdiction jurisdiction);

    TablesUsed tablesUsed(Jurisdiction jurisdiction);

    /** A province's holidays, past which its own time limits run: a bean of the province's own config. */
    @Builder
    record ProvincialHolidays(Province province, Undated<Holidays> holidays) {}
}
