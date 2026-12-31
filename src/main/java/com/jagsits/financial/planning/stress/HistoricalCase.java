package com.jagsits.financial.planning.stress;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.person.Markets;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.stress.validation.CalendarStart;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Year;
import java.util.List;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * The market as it was from each start year of its history (reference/planning/market-history.json), each in a run of
 * its own, the assumptions again after the history's last year.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@CalendarStart
public class HistoricalCase implements StressCase, PathStart {

    @Size(max = 100)
    @Nullable
    String name;

    @NotNull
    MarketCase.From from;

    /** The date or event when from is AT (PathStart). */
    @Valid
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    PlanDate at;

    /** Single historical start year to replay; empty runs every start year in the market history. */
    @Nullable
    Year startYear;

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
        var history = context.history();
        if (startYear != null) {
            if (!history.startYears().contains(startYear)) {
                throw new IllegalStateException("Historical start year " + startYear + " is not in the market history");
            }
            return List.of(runFor(history, startYear));
        }
        return history.startYears().stream()
                .map(start -> runFor(history, start))
                .toList();
    }

    private Run runFor(History history, Year start) {
        return Run.builder()
                .startYear(start)
                .market(HistoryMarket.builder()
                        .history(history)
                        .start(start)
                        .historical(this)
                        .build())
                .tables(history.used())
                .build();
    }

    @Builder(toBuilder = true)
    private record HistoryMarket(History history, Year start, HistoricalCase historical) implements Markets {

        private HistoryMarket {
            requireNonNull(history);
            requireNonNull(start);
            requireNonNull(historical);
        }

        @Override
        public @Nullable Year divergesFromAssumedAt(Timeline timeline) {
            return historical.getFrom() == MarketCase.From.START
                    ? null
                    : historical.getFrom().first(timeline, historical.findAt().orElse(null));
        }

        @Override
        public Market of(Assumptions assumptions, Timeline timeline) {
            return history.market(
                    start,
                    historical.getFrom().first(timeline, historical.findAt().orElse(null)),
                    timeline.getStartYear(),
                    assumptions);
        }
    }
}
