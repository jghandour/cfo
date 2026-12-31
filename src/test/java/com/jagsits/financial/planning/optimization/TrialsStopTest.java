package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.optimization.DecisionVariable.Variant;
import com.jagsits.financial.planning.projection.*;
import com.jagsits.financial.planning.simulation.StressEngine;
import com.jagsits.financial.planning.stress.PresetCase;
import com.jagsits.financial.planning.stress.StressCase;
import com.jagsits.financial.planning.stress.StressPreset;
import jakarta.validation.Validator;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Function;
import java.util.stream.IntStream;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.core.task.SimpleAsyncTaskExecutor;

/**
 * A search stopped while it evaluates a candidate: the candidate's spending guesses and stress runs not yet started
 * never run, while the plan as given's evaluation always finishes. A scenario can't stop a search mid-candidate. The
 * projections are stubs that say which run they are; the one projecting the candidate on its own stops the search.
 */
@NullMarked
class TrialsStopTest implements WithAssertions {

    private static final Year START = Year.of(2026);
    private static final PersonId ALEX = PersonId.of("p1");
    private static final List<Integer> PLAN = List.of(0);
    private static final List<Integer> CANDIDATE = List.of(1);
    private static final List<StressCase> LONGEVITY = List.of(PresetCase.of(StressPreset.LONGEVITY));
    private static final int STRESS_RUNS = 3;

    private final SearchControl control = new SearchControl(100);
    private final Queue<String> projected = new ConcurrentLinkedQueue<>();

    @Test
    void aStopEndsTheStressRunsOfTheCandidateItCameIn() {
        var trials = trials(Goal.MOST_TO_HEIRS, LONGEVITY);
        trials.run(PLAN);
        assertThat(projected).containsExactlyInAnyOrder("plan", "plan stress", "plan stress", "plan stress");
        projected.clear();

        assertThatThrownBy(() -> trials.run(CANDIDATE)).isInstanceOf(SearchStopped.class);
        assertThat(projected).containsExactly("candidate");
    }

    @Test
    void aStopEndsTheSpendingGuessesOfTheCandidateItCameIn() {
        var trials = trials(Goal.HIGHEST_SPENDING, List.of());
        trials.run(PLAN);
        assertThat(projected).contains("plan", "plan guess");
        projected.clear();

        assertThatThrownBy(() -> trials.run(CANDIDATE)).isInstanceOf(SearchStopped.class);
        assertThat(projected).containsExactly("candidate");
    }

    @Test
    void aStoppedSearchFinishesThePlanAsGiven() {
        control.stop();
        var stressed = trials(Goal.MOST_TO_HEIRS, LONGEVITY).run(PLAN);
        assertThat(stressed.feasible()).isTrue();
        assertThat(projected).containsExactlyInAnyOrder("plan", "plan stress", "plan stress", "plan stress");
        projected.clear();

        var spending = trials(Goal.HIGHEST_SPENDING, LONGEVITY).run(PLAN);
        assertThat(spending.feasible()).isTrue();
        assertThat(spending.extraSpending().isPositive()).isTrue();
        assertThat(projected)
                .contains("plan", "plan guess", "plan stress", "plan guess stress")
                .doesNotContain("candidate");
    }

    @Test
    void aStoppedSearchProjectsNoOtherCandidate() {
        control.stop();
        assertThatThrownBy(() -> trials(Goal.MOST_TO_HEIRS, LONGEVITY).run(CANDIDATE))
                .isInstanceOf(SearchStopped.class);
        assertThat(projected).isEmpty();
    }

    private Trials trials(Goal goal, List<StressCase> stressCases) {
        // What a spending guess reads: the budget its expense is added to. The stubs read nothing else.
        var plan = Json.mapper().readValue("""
                {"startDate": "2026-01-01",
                 "people": [{"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1980-01-01",
                             "retirementDate": "2020-01-01", "lifeExpectancy": 47}],
                 "budget": {"expenses": []}}""", ProjectionRequest.class);
        var base = Variant.builder()
                .plan(plan)
                .decisions(Decisions.PLAN)
                .startYear(START)
                .lastYear(START.plusYears(1))
                .build();
        var variable = PensionSplitShare.builder()
                .fromId(ALEX)
                .shares(List.of(Rate.of("0.5")))
                .build();
        return new Trials(
                projections(),
                stress(),
                new SimpleAsyncTaskExecutor("trial-"),
                List.of(variable),
                base,
                goal,
                stressCases,
                ExtraSpending.From.START,
                null,
                null,
                control,
                PreparedPlans.shared(),
                LawChanges.NONE,
                new Trials.SharedRuns());
    }

    /**
     * Every run funded, each named for whose it is (the candidate splits pension income, the plan doesn't) and what
     * (a stress case's sets a life expectancy, a spending guess adds an expense); the candidate's own stops the search.
     */
    private ProjectionEngine projections() {
        Function<RunInputs, ProjectionOutcome> outcome = inputs -> {
            boolean candidate = !inputs.decisions().pensionSplits().isEmpty();
            String run = (candidate ? "candidate" : "plan")
                    + (inputs.decisions().addedExpenses().isEmpty() ? "" : " guess")
                    + (inputs.lifeExpectancies().isEmpty() ? "" : " stress");
            projected.add(run);
            if (run.equals("candidate")) {
                control.stop();
            }
            return ProjectionOutcomes.funded(START, 2, Money.of(100));
        };
        return new ProjectionEngine() {
            // The test's plan is taken as valid: only the trials' stopping is tested.
            @Override
            public void validate(ProjectionRequest plan) {}

            @Override
            public Validator validator(@Nullable ProjectionRequest plan) {
                throw new UnsupportedOperationException("the trials don't validate");
            }

            @Override
            public ProjectionOutcome outcome(ProjectionRequest request, RunInputs inputs) {
                return outcome.apply(inputs);
            }

            @Override
            public ProjectionResponse project(ProjectionRequest request, RunInputs inputs, boolean explain) {
                throw new UnsupportedOperationException();
            }

            @Override
            public PlanCalendar calendar(ProjectionRequest request, RunInputs inputs) {
                throw new UnsupportedOperationException();
            }
        };
    }

    private static StressEngine stress() {
        return new StressEngine() {
            @Override
            public List<com.jagsits.financial.common.validation.ValidationError> caseErrors(
                    List<StressCase> cases, String field) {
                return List.of();
            }

            @Override
            public List<CaseRun> runs(ProjectionRequest plan, Year startYear, List<StressCase> cases) {
                return cases.stream()
                        .flatMap(c -> IntStream.range(0, STRESS_RUNS)
                                .mapToObj(i -> CaseRun.builder()
                                        .stressCase(c)
                                        .run(StressCase.Run.builder()
                                                .lifeExpectancies(Map.of(ALEX, 90 + i))
                                                .build())
                                        .build()))
                        .toList();
            }

            @Override
            public StressResponse stress(StressRequest request) {
                throw new UnsupportedOperationException();
            }

            @Override
            public ProjectionEngine.ProjectionResponse project(ProjectRequest request) {
                throw new UnsupportedOperationException();
            }

            @Override
            public com.jagsits.financial.planning.projection.ProjectionComparator.ProjectionComparison compare(
                    ProjectRequest request) {
                throw new UnsupportedOperationException();
            }

            @Override
            public CaseOutcomes outcomes(
                    ProjectionRequest plan,
                    Year startYear,
                    List<StressCase> cases,
                    ProjectionOutcome against,
                    Function<RunInputs, ProjectionOutcome> project) {
                throw new UnsupportedOperationException();
            }

            @Override
            public PresetsResponse presets() {
                throw new UnsupportedOperationException();
            }
        };
    }
}
