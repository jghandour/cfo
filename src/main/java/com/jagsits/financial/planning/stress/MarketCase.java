package com.jagsits.financial.planning.stress;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.PathMarket;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.person.Markets;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.stress.validation.CalendarStart;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/** From the start, the first retirement (the start for a plan already retired) or a date or an event (PathStart). */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@CalendarStart
public class MarketCase implements StressCase, PathStart, Markets {

    @Size(max = 100)
    @Nullable
    String name;

    public enum From {
        START,
        RETIREMENT,
        AT;

        /** The start's year, the first retirement's (the start's for a plan already retired), or {@code at}'s. */
        public Year first(Timeline timeline, @Nullable PlanDate at) {
            return switch (this) {
                case START -> timeline.getStartYear();
                case RETIREMENT -> Year.from(timeline.getRetirementStartDate());
                case AT ->
                    Year.from(requireNonNull(at, "A path from AT has a date or an event")
                            .findFirstDay(timeline.calendar())
                            .orElseThrow(() -> new IllegalStateException(at + " has no day in the calendar")));
            };
        }
    }

    @NotNull
    From from;

    /** The date or event when from is AT (PathStart). */
    @Valid
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    PlanDate at;

    @NotEmpty
    @Builder.Default
    List<@NotNull @Valid Stretch> path = List.of();

    @Override
    public Optional<PersonId> findPersonId() {
        return PathStart.personAt(at);
    }

    @Override
    public Optional<PlanDate> findAt() {
        return Optional.ofNullable(at);
    }

    @Override
    public List<Run> runs(Context context) {
        return List.of(Run.builder().market(this).build());
    }

    @Override
    public Market of(Assumptions assumptions, Timeline timeline) {
        Year first = from.first(timeline, at);
        return PathMarket.of(
                assumptions,
                timeline.getStartYear(),
                byYear(first, Stretch::findInflationRate),
                byYear(first, Stretch::findExcessReturnRate));
    }

    @Override
    public @Nullable Year divergesFromAssumedAt(Timeline timeline) {
        return from == From.START ? null : from.first(timeline, at);
    }

    @Override
    public Object inflationKey() {
        boolean hasInflation = path.stream().anyMatch(s -> s.findInflationRate().isPresent());
        if (!hasInflation) {
            return Markets.ASSUMED;
        }
        return InflationKey.builder()
                .from(from)
                .at(at)
                .stretches(path.stream()
                        .map(s -> InflationStretch.builder()
                                .years(s.getYears())
                                .inflationRate(s.findInflationRate().orElse(null))
                                .build())
                        .toList())
                .build();
    }

    @Builder(toBuilder = true)
    private record InflationKey(From from, @Nullable PlanDate at, List<InflationStretch> stretches) {
        InflationKey {
            requireNonNull(from);
            stretches = List.copyOf(stretches);
        }
    }

    @Builder(toBuilder = true)
    private record InflationStretch(int years, @Nullable Rate inflationRate) {}

    private Map<Year, Rate> byYear(Year first, Function<Stretch, Optional<Rate>> rate) {
        var byYear = new LinkedHashMap<Year, Rate>();
        Year year = first;
        for (var stretch : path) {
            for (int i = 0; i < stretch.getYears(); i++) {
                Year inYear = year;
                rate.apply(stretch).ifPresent(r -> byYear.put(inYear, r));
                year = year.plusYears(1);
            }
        }
        return byYear;
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Stretch {

        @NotNull
        @Min(1)
        @Builder.Default
        Integer years = 1;

        @DecimalMin("-0.5")
        @DecimalMax("1")
        @Nullable
        @Given
        Rate inflationRate;

        /** Over each investment's expected return: −0.30 takes a fund expected at 6% to −25.8%. */
        @DecimalMin(value = "-1", inclusive = false)
        @DecimalMax("1")
        @Nullable
        @Given
        Rate excessReturnRate;

        public Optional<Rate> findInflationRate() {
            return Optional.ofNullable(inflationRate);
        }

        public Optional<Rate> findExcessReturnRate() {
            return Optional.ofNullable(excessReturnRate);
        }
    }
}
