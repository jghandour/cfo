package com.jagsits.financial.common;

import static java.util.stream.Collectors.toUnmodifiableSet;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReferenceArray;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import lombok.Value;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Federal law's: Interpretation Act s. 35(1) "holiday"; a time limit expiring on one runs to the next day that isn't
 * (s. 26, and a province's own rule).
 */
@Value
@Builder
public class Holidays implements ReferenceFile {
    ReferenceTable.Status status;
    List<Source> sources;
    JsonNode notes;
    List<DayOfWeek> weekly;
    List<Holiday> days;

    /** Each year's holiday dates, worked out once a year is first asked for (projections ask for every due day). */
    @JsonIgnore
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    AtomicReferenceArray<@Nullable Set<LocalDate>> byYear = new AtomicReferenceArray<>(KEPT_YEARS);

    private static final int FIRST_KEPT_YEAR = 1900;
    private static final int KEPT_YEARS = 400;

    public boolean isHoliday(LocalDate date) {
        return weekly.contains(date.getDayOfWeek()) || datesIn(date.getYear()).contains(date);
    }

    /** The year's holidays by its rules, kept for the years 1900 to 2299 (the rest worked out each time). */
    private Set<LocalDate> datesIn(int year) {
        int index = year - FIRST_KEPT_YEAR;
        if (index < 0 || index >= KEPT_YEARS) {
            return dates(Year.of(year));
        }
        var kept = byYear.get(index);
        if (kept == null) {
            kept = dates(Year.of(year));
            byYear.set(index, kept);
        }
        return kept;
    }

    private Set<LocalDate> dates(Year year) {
        return days.stream().flatMap(h -> h.getRule().in(year).stream()).collect(toUnmodifiableSet());
    }

    public LocalDate dueOn(LocalDate due) {
        return dueOn(due, List.of());
    }

    /** Past the holidays and the days of the week the place for doing the thing is closed on, to the next it's open. */
    public LocalDate dueOn(LocalDate due, List<DayOfWeek> closed) {
        LocalDate day = due;
        while (isHoliday(day) || closed.contains(day.getDayOfWeek())) {
            day = day.plusDays(1);
        }
        return day;
    }

    @Value
    @Builder
    public static class Holiday {
        String name;
        Rule rule;
    }

    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
    @JsonSubTypes({
        @JsonSubTypes.Type(value = Rule.Fixed.class, name = "FIXED"),
        @JsonSubTypes.Type(value = Rule.NthWeekday.class, name = "NTH_WEEKDAY"),
        @JsonSubTypes.Type(value = Rule.WeekdayBefore.class, name = "WEEKDAY_BEFORE"),
        @JsonSubTypes.Type(value = Rule.FromEaster.class, name = "FROM_EASTER"),
        @JsonSubTypes.Type(value = Rule.AfterWeekend.class, name = "AFTER_WEEKEND")
    })
    public sealed interface Rule
            permits Rule.Fixed, Rule.NthWeekday, Rule.WeekdayBefore, Rule.FromEaster, Rule.AfterWeekend {

        Optional<LocalDate> in(Year year);

        /**
         * A day of the year; when it's a Sunday and {@code sundayMovesToMonday}, the Monday after (the Holidays Act's
         * Canada Day).
         */
        @Value
        @Builder
        class Fixed implements Rule {
            MonthDay day;
            boolean sundayMovesToMonday;

            @Override
            public Optional<LocalDate> in(Year year) {
                LocalDate date = day.atYear(year.getValue());
                return Optional.of(
                        sundayMovesToMonday && date.getDayOfWeek() == DayOfWeek.SUNDAY ? date.plusDays(1) : date);
            }
        }

        @Value
        @Builder
        class NthWeekday implements Rule {
            int month;
            DayOfWeek weekday;
            int nth;

            @Override
            public Optional<LocalDate> in(Year year) {
                return Optional.of(year.atMonth(month).atDay(1).with(TemporalAdjusters.dayOfWeekInMonth(nth, weekday)));
            }
        }

        @Value
        @Builder
        class WeekdayBefore implements Rule {
            MonthDay day;
            DayOfWeek weekday;

            @Override
            public Optional<LocalDate> in(Year year) {
                return Optional.of(day.atYear(year.getValue()).with(TemporalAdjusters.previous(weekday)));
            }
        }

        /** Days from Easter Sunday (Good Friday −2, Easter Monday 1), Easter by the Gregorian computus. */
        @Value
        @Builder
        class FromEaster implements Rule {
            int days;

            @Override
            public Optional<LocalDate> in(Year year) {
                int y = year.getValue();
                int a = y % 19;
                int b = y / 100;
                int c = y % 100;
                int d = b / 4;
                int e = b % 4;
                int f = (b + 8) / 25;
                int g = (b - f + 1) / 3;
                int h = (19 * a + b - d - g + 15) % 30;
                int i = c / 4;
                int k = c % 4;
                int l = (32 + 2 * e + 2 * i - h - k) % 7;
                int m = (a + 11 * h + 22 * l) / 451;
                int dayOfSpring = h + l - 7 * m + 114;
                int month = dayOfSpring / 31;
                int day = dayOfSpring % 31 + 1;
                return Optional.of(LocalDate.of(y, month, day).plusDays(days));
            }
        }

        /**
         * A day {@code days} after another when that one falls on a Saturday or a Sunday (a province's: Christmas on a
         * weekend making December 27 a holiday too).
         */
        @Value
        @Builder
        class AfterWeekend implements Rule {
            MonthDay day;
            int days;

            @Override
            public Optional<LocalDate> in(Year year) {
                LocalDate date = day.atYear(year.getValue());
                var weekday = date.getDayOfWeek();
                return weekday == DayOfWeek.SATURDAY || weekday == DayOfWeek.SUNDAY
                        ? Optional.of(date.plusDays(days))
                        : Optional.empty();
            }
        }
    }
}
