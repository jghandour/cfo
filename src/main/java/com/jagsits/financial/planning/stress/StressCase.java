package com.jagsits.financial.planning.stress;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.person.Markets;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The presets are cases of the other kinds, so every case runs the same way (each kind makes its runs, which simulation
 * projects); a plan holds its own (ProjectionRequest.stressCases), which the projection doesn't read.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = PresetCase.class, name = "PRESET"),
    @JsonSubTypes.Type(value = MarketCase.class, name = "MARKET"),
    @JsonSubTypes.Type(value = HistoricalCase.class, name = "HISTORICAL"),
    @JsonSubTypes.Type(value = LongerLifeCase.class, name = "LONGER_LIFE"),
    @JsonSubTypes.Type(value = EarlyDeathCase.class, name = "EARLY_DEATH"),
    @JsonSubTypes.Type(value = TaxRulesCase.class, name = "TAX_RULES")
})
public sealed interface StressCase
        permits PresetCase, MarketCase, HistoricalCase, LongerLifeCase, EarlyDeathCase, TaxRulesCase {

    /** None: every taxpayer, or no one's life. */
    Optional<PersonId> findPersonId();

    /** Its runs of the plan {@code context} gives. */
    List<Run> runs(Context context);

    /** What a case makes its runs from: the plan's taxpayers and start, the presets and the market's history. */
    interface Context {

        List<Taxpayer> taxpayers();

        Year startYear();

        /** The case a preset runs, never a preset itself. */
        StressCase preset(StressPreset preset);

        /** The presets' file. */
        TablesUsed presetsUsed();

        History history();
    }

    /** The market's history (reference/planning/market-history.json), the one instance a path compares by. */
    interface History {

        List<Year> startYears();

        /**
         * The history from {@code start} played from {@code first}, the plan's assumptions around it and after its last
         * year; {@code base} the run's first year.
         */
        Market market(Year start, Year first, Year base, Assumptions assumptions);

        TablesUsed used();
    }

    /**
     * A run of a plan under a case.
     *
     * @param personId         who dies early, when the case makes a run for each taxpayer; none otherwise
     * @param startYear        the year of the market's history it replays from, when the case makes a run for each;
     *                         none otherwise
     * @param market           its market, a value (Markets)
     * @param lifeExpectancies the age at death in place of the plan's, for each taxpayer it moves
     * @param lawChanges       the changes to the law it's taxed under
     * @param tables           the reference tables the case read to make it (a preset's file, the history)
     * @param applies          false when it changes nothing in this plan: the plan as given, run again
     */
    @Builder(toBuilder = true)
    record Run(
            @Nullable PersonId personId,
            @Nullable Year startYear,
            Markets market,
            Map<PersonId, Integer> lifeExpectancies,
            LawChanges lawChanges,
            TablesUsed tables,
            boolean applies) {

        public Run {
            requireNonNull(market);
            lifeExpectancies = unmodifiableMap(new LinkedHashMap<>(lifeExpectancies));
            requireNonNull(lawChanges);
            requireNonNull(tables);
        }

        public static RunBuilder builder() {
            return new RunBuilder()
                    .market(Markets.ASSUMED)
                    .lifeExpectancies(Map.of())
                    .lawChanges(LawChanges.NONE)
                    .tables(TablesUsed.NONE)
                    .applies(true);
        }
    }
}
