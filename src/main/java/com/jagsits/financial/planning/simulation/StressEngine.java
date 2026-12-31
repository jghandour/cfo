package com.jagsits.financial.planning.simulation;

import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.planning.common.NominalAndReal;
import com.jagsits.financial.planning.projection.ProjectionComparator.ProjectionComparison;
import com.jagsits.financial.planning.projection.ProjectionEngine.ProjectionResponse;
import com.jagsits.financial.planning.projection.ProjectionOutcome;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.projection.RunInputs;
import com.jagsits.financial.planning.stress.StressCase;
import com.jagsits.financial.planning.stress.StressPreset;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.IntStream;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

public interface StressEngine {

    /**
     * The plan as given and each case's runs of it.
     *
     * @throws InvalidRequestException if the request or its plan breaks any constraint
     */
    StressResponse stress(StressRequest request);

    /**
     * One stress run projected in full, so a caller can inspect its year-by-year books.
     *
     * @throws InvalidRequestException if the request, its plan, or its case selection breaks any constraint
     */
    ProjectionResponse project(ProjectRequest request);

    /**
     * One stress run compared side by side against the baseline plan, with nominal and real deltas across KPIs,
     * estates, and aligned calendar years.
     *
     * @throws InvalidRequestException if the request, its plan, or its case selection breaks any constraint
     */
    ProjectionComparison compare(ProjectRequest request);

    /**
     * Checks any stress case constraints that depend on reference tables (e.g. a historical case's {@code startYear}
     * against the market history), returning validation errors under {@code field}.
     */
    List<com.jagsits.financial.common.validation.ValidationError> caseErrors(List<StressCase> cases, String field);

    /**
     * The runs cases make of a plan, for another engine to project with its own decisions (a search's candidates). The
     * plan is valid, and starts in {@code startYear}.
     */
    List<CaseRun> runs(ProjectionRequest plan, Year startYear, List<StressCase> cases);

    /**
     * Each case's outcomes, each run projected by {@code project} (another engine's decisions laid over the run's) and
     * set against {@code against}: the stress response's cases and summary, for another engine's plan (a search's
     * best). The plan is valid, and starts in {@code startYear}.
     */
    CaseOutcomes outcomes(
            ProjectionRequest plan,
            Year startYear,
            List<StressCase> cases,
            ProjectionOutcome against,
            Function<RunInputs, ProjectionOutcome> project);

    /**
     * Each case's outcomes and their summary, as the stress response has them.
     *
     * @param tables the reference tables the runs read
     */
    @Builder(toBuilder = true)
    record CaseOutcomes(
            List<StressResponse.Case> cases,
            StressResponse.Summary summary,
            @JsonIgnore TablesUsed tables) {

        public CaseOutcomes {
            cases = List.copyOf(cases);
            requireNonNull(summary);
            requireNonNull(tables);
        }
    }

    PresetsResponse presets();

    @Builder(toBuilder = true)
    record PresetsResponse(List<Preset> presets) {

        public PresetsResponse {
            presets = List.copyOf(presets);
        }
    }

    @Builder(toBuilder = true)
    record Preset(StressPreset preset, StressCase stressCase) {

        public Preset {
            requireNonNull(preset);
            requireNonNull(stressCase);
        }
    }

    @Builder(toBuilder = true)
    record CaseRun(StressCase stressCase, StressCase.Run run) {

        public CaseRun {
            requireNonNull(stressCase);
            requireNonNull(run);
        }

        public RunInputs inputs() {
            return CaseRuns.inputs(run);
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @KnownCasePeople
    class StressRequest implements KnownCasePeople.Stressed {

        /** The projection validates it (its errors under plan). */
        @NotNull
        ProjectionRequest plan;

        /** At most 20: each historical case is about a hundred runs, so this bounds a request's time. */
        @Size(max = 20)
        @Builder.Default
        List<@NotNull @Valid StressCase> cases = List.of();

        @Override
        public Map<String, List<StressCase>> stressCasesByField() {
            return Map.of("cases", cases);
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @KnownCasePeople
    class ProjectRequest implements KnownCasePeople.Stressed {

        /** The projection validates it (its errors under plan). */
        @NotNull
        ProjectionRequest plan;

        @NotNull
        @Valid
        StressCase stressCase;

        /** Which taxpayer's run, when the case runs once per taxpayer (e.g. early death). */
        @Nullable
        PersonId personId;

        /** Which historical start year to project, when the case is historical. */
        @Nullable
        Year startYear;

        @Override
        public Map<String, List<StressCase>> stressCasesByField() {
            return stressCase == null ? Map.of() : Map.of("stressCase", List.of(stressCase));
        }
    }

    /**
     * The plan as given, each case's outcomes beside it, and their summary.
     *
     * @param engine the reference tables every run read, and the presets' file
     */
    @Builder(toBuilder = true)
    record StressResponse(Engine engine, StressOutcome plan, List<Case> cases, Summary summary, List<Warning> warnings)
            implements Warned<StressResponse> {

        @Override
        public StressResponse withAmountsTaken(List<Warning> taken) {
            return toBuilder().warnings(Warned.plus(warnings, taken)).build();
        }

        public static StressResponseBuilder builder() {
            return new StressResponseBuilder().warnings(List.of());
        }

        public StressResponse {
            warnings = List.copyOf(warnings);
            requireNonNull(engine);
            requireNonNull(plan);
            cases = List.copyOf(cases);
            requireNonNull(summary);
        }

        /**
         * How the runs fared together.
         *
         * @param funded    how many paid everything every year
         * @param shortRuns the runs that ran short, by their place in cases, in its order
         * @param worst     the run that leaves the least to heirs, in each year's dollars and in real ones (the two can
         *                  differ: inflation cases end with more nominal dollars), by its place in cases; none
         *                  without a case
         */
        @Builder(toBuilder = true)
        public record Summary(
                int funded,
                List<Integer> shortRuns,
                @Nullable NominalAndReal<Integer> worst) {

            public Summary {
                shortRuns = List.copyOf(shortRuns);
            }

            static Summary of(List<Case> cases) {
                var nominal = least(cases, a -> a.nominal().toHeirs());
                var real = least(cases, a -> a.real().toHeirs());
                return Summary.builder()
                        .funded((int)
                                cases.stream().filter(c -> c.outcome().funded()).count())
                        .shortRuns(IntStream.range(0, cases.size())
                                .filter(i -> !cases.get(i).outcome().funded())
                                .boxed()
                                .toList())
                        .worst(
                                nominal.isPresent() && real.isPresent()
                                        ? NominalAndReal.<Integer>builder()
                                                .nominal(nominal.get())
                                                .real(real.get())
                                                .build()
                                        : null)
                        .build();
            }

            private static Optional<Integer> least(
                    List<Case> cases, Function<NominalAndReal<StressOutcome.Amounts>, Money> toHeirs) {
                return IntStream.range(0, cases.size())
                        .boxed()
                        .min(comparing(i -> toHeirs.apply(cases.get(i).outcome().amounts())));
            }
        }

        /**
         * A historical case's runs (one per start year) in one, with its worst start year's outcome.
         *
         * @param personId who dies early, when the case makes a run for each taxpayer; none otherwise
         * @param applies  false when the case changes nothing in this plan (a longer life no one is planned to die
         *                 before, an early death no earlier than planned): its outcome is the plan's
         * @param history  a historical case's start years at a glance; none for other cases
         */
        @Builder(toBuilder = true)
        public record Case(
                StressCase stressCase,
                @Nullable PersonId personId,
                boolean applies,
                StressOutcome outcome,
                @Nullable History history) {

            public Case {
                requireNonNull(stressCase);
                requireNonNull(outcome);
            }
        }

        /**
         * A historical case's start years.
         *
         * @param startYears     how many it ran
         * @param shortStarts    those that ran short, in order
         * @param worstStartYear the one the case's outcome is: the one that ran short by the most, or with none short
         *                       the one leaving the least to heirs; in real dollars, since start years run under
         *                       different inflation
         */
        @Builder(toBuilder = true)
        public record History(int startYears, List<ShortStart> shortStarts, Year worstStartYear) {

            public History {
                shortStarts = List.copyOf(shortStarts);
                requireNonNull(worstStartYear);
            }
        }

        @Builder(toBuilder = true)
        public record ShortStart(Year startYear, Year firstShortfallYear) {

            public ShortStart {
                requireNonNull(startYear);
                requireNonNull(firstShortfallYear);
            }
        }
    }
}
