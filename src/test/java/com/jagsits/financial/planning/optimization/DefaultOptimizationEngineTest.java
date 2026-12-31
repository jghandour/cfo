package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.IncomeTargetId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.SearchId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.solver.Convergence;
import com.jagsits.financial.common.solver.Solver;
import com.jagsits.financial.personal.registered.RespRules;
import com.jagsits.financial.personal.registered.RrspRules;
import com.jagsits.financial.personal.registered.WithdrawalLimitsCalculator;
import com.jagsits.financial.personal.tax.PensionSplitting;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.planning.common.NominalAndReal;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.drawdown.IncomeTarget;
import com.jagsits.financial.planning.optimization.DecisionVariable.Variant;
import com.jagsits.financial.planning.optimization.OptimizationEngine.AssumptionSweep;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptimizationRequest;
import com.jagsits.financial.planning.optimization.OptimizationEngine.Sweep.Assumption;
import com.jagsits.financial.planning.optimization.OptimizationEngine.SweepRequest;
import com.jagsits.financial.planning.person.PensionRules;
import com.jagsits.financial.planning.projection.Decisions;
import com.jagsits.financial.planning.projection.FlowAmounts;
import com.jagsits.financial.planning.projection.NetWorth;
import com.jagsits.financial.planning.projection.PreparedPlans;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionEngine.ProjectionResponse;
import com.jagsits.financial.planning.projection.ProjectionOutcome;
import com.jagsits.financial.planning.projection.ProjectionOutcomes;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.projection.RunInputs;
import com.jagsits.financial.planning.projection.RunInputs.EstateObjective;
import com.jagsits.financial.planning.simulation.StressEngine;
import com.jagsits.financial.planning.simulation.StressEngine.CaseOutcomes;
import com.jagsits.financial.planning.simulation.StressEngine.CaseRun;
import com.jagsits.financial.planning.simulation.StressEngine.StressResponse;
import com.jagsits.financial.planning.stress.PresetCase;
import com.jagsits.financial.planning.stress.StressCase;
import com.jagsits.financial.planning.stress.StressPreset;
import jakarta.validation.Validator;
import java.lang.reflect.Proxy;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.IntStream;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.core.task.SimpleAsyncTaskExecutor;

/**
 * Unit tests for {@link DefaultOptimizationEngine}, {@link Trial}, {@link Evaluation}, {@link IncomeFloor}, and
 * {@link IncomeCeiling} invariants using stubbed projections.
 */
class DefaultOptimizationEngineTest implements WithAssertions {

    private static final Year START = Year.of(2026);
    private static final LocalDate START_DATE = LocalDate.parse("2026-01-01");
    private static final PersonId ALEX = PersonId.of("p1");
    private static final IncomeTargetId TARGET = IncomeTargetId.of("meltdown");
    private static final StressCase LONGEVITY = PresetCase.of(StressPreset.LONGEVITY);

    @Test
    void tiedGoalWinnersBothMarkedBestAndNeitherDominatesTheOther() {
        var variable = PensionSplitShare.builder()
                .fromId(ALEX)
                .shares(List.of(Rate.of("0.25"), Rate.of("0.5")))
                .build();
        var engine = engine(
                (request, inputs) -> {
                    Rate share = splitShare(inputs);
                    if (share == null) {
                        return outcome(Money.of(100), Money.of(50));
                    }
                    // Both 0.25 and 0.50 achieve identical estate and tax.
                    return outcome(Money.of(200), Money.of(30));
                },
                noStress(),
                new DefaultRunningSearches());

        var response = engine.optimize(OptimizationRequest.builder()
                .plan(planWithTarget())
                .variables(List.of(variable))
                .goals(List.of(Goal.MOST_TO_ESTATE, Goal.LEAST_TAX))
                .build());

        var comparison = response.goalComparison();
        assertThat(comparison).isNotNull();
        // Plan (dominated) plus both tied winners (neither dominates the other, so 0.50 is not dropped or shadowed).
        var tiedWinners =
                comparison.candidates().stream().filter(r -> !r.asGiven()).toList();
        assertThat(tiedWinners).hasSize(2);
        assertThat(tiedWinners).allSatisfy(row -> {
            assertThat(row.paretoOptimal()).isTrue();
            assertThat(row.bestFor()).containsExactly(Goal.MOST_TO_ESTATE, Goal.LEAST_TAX);
            assertThat(row.scores()).allSatisfy(s -> assertThat(s.best()).isTrue());
        });
    }

    @Test
    void tieBreakersDoNotPreventParetoDominanceOrHideTiedGoalWinners() {
        var variable = PensionSplitShare.builder()
                .fromId(ALEX)
                .shares(List.of(Rate.of("0.5")))
                .build();
        var engine = engine(
                (request, inputs) -> {
                    // Plan (0 changes) ties candidate (1 change) on tax, but candidate strictly beats plan on estate.
                    return splitShare(inputs) == null
                            ? outcome(Money.of(100), Money.of(30))
                            : outcome(Money.of(200), Money.of(30));
                },
                noStress(),
                new DefaultRunningSearches());

        var response = engine.optimize(OptimizationRequest.builder()
                .plan(planWithTarget())
                .variables(List.of(variable))
                .goals(List.of(Goal.MOST_TO_ESTATE, Goal.LEAST_TAX))
                .build());

        var comparison = response.goalComparison();
        assertThat(comparison).isNotNull();
        var planRow = comparison.candidates().stream()
                .filter(r -> r.asGiven())
                .findFirst()
                .orElseThrow();
        var candidateRow = comparison.candidates().stream()
                .filter(r -> !r.asGiven())
                .findFirst()
                .orElseThrow();
        // Candidate strictly beats plan on estate and ties on tax, so candidate dominates plan.
        assertThat(planRow.paretoOptimal()).isFalse();
        assertThat(candidateRow.paretoOptimal()).isTrue();
        // Both tie on LEAST_TAX, so both are marked best for LEAST_TAX.
        assertThat(planRow.bestFor()).containsExactly(Goal.LEAST_TAX);
        assertThat(candidateRow.bestFor()).containsExactly(Goal.MOST_TO_ESTATE, Goal.LEAST_TAX);
    }

    @Test
    void addParetoExtrasExcludesRunnerUpDominatedByGoalWinner() {
        var variable = PensionSplitShare.builder()
                .fromId(ALEX)
                .shares(List.of(Rate.of("0.1"), Rate.of("0.2"), Rate.of("0.3")))
                .build();
        var engine = engine(
                (request, inputs) -> {
                    Rate share = splitShare(inputs);
                    if (share == null) {
                        return outcome(Money.of(100), Money.of(50));
                    }
                    if (share.equals(Rate.of("0.1"))) {
                        // Estate winner: dominates 0.2 on both estate and tax.
                        return outcome(Money.of(300), Money.of(10));
                    }
                    if (share.equals(Rate.of("0.2"))) {
                        // Only runner-up: strictly dominated by finalist 0.1.
                        return outcome(Money.of(250), Money.of(15));
                    }
                    // Tax winner: trades estate for lower tax.
                    return outcome(Money.of(150), Money.of(5));
                },
                noStress(),
                new DefaultRunningSearches());

        var response = engine.optimize(OptimizationRequest.builder()
                .plan(planWithTarget())
                .variables(List.of(variable))
                .goals(List.of(Goal.MOST_TO_ESTATE, Goal.LEAST_TAX))
                .build());

        var comparison = response.goalComparison();
        assertThat(comparison).isNotNull();
        // Only plan, estate winner (0.1), and tax winner (0.3); dominated runner-up (0.2) is excluded.
        assertThat(comparison.candidates()).hasSize(3);
        assertThat(comparison.candidates())
                .extracting(r -> ((PensionSplitShare) r.choices().getFirst()).getShares())
                .containsExactlyInAnyOrder(List.of(), List.of(Rate.of("0.1")), List.of(Rate.of("0.3")));
    }

    @Test
    void stopDuringCrossScoringPropagatesStoppedWithoutThrowing() {
        var searches = new DefaultRunningSearches();
        var searchId = SearchId.of("stop-cross-score");
        var variable = PensionSplitShare.builder()
                .fromId(ALEX)
                .shares(List.of(Rate.of("0.25"), Rate.of("0.5"), Rate.of("0.75")))
                .build();
        var engine = engine(
                (request, inputs) -> {
                    Rate share = splitShare(inputs);
                    boolean stressed = !inputs.lifeExpectancies().isEmpty();
                    // Each choice wins one goal and skips stress on the others. During cross-scoring, running
                    // MOST_TO_ESTATE's winner (0.25) under MOST_TO_HEIRS triggers stop so the very next sequential
                    // cross-scoring call (0.25 under LEAST_TAX) throws SearchStopped inside crossScoreFinalists.
                    if (stressed
                            && inputs.estateObjective() == EstateObjective.MOST_TO_HEIRS
                            && Rate.of("0.25").equals(share)) {
                        searches.stop(searchId);
                    }
                    if (share == null) {
                        return outcome(Money.of(100), Money.of(100), Money.of(50));
                    }
                    if (share.equals(Rate.of("0.25"))) {
                        return outcome(Money.of(400), Money.of(150), Money.of(40));
                    }
                    if (share.equals(Rate.of("0.5"))) {
                        return outcome(Money.of(200), Money.of(500), Money.of(30));
                    }
                    return outcome(Money.of(150), Money.of(200), Money.of(10));
                },
                singleStressRun(),
                searches);

        var response = engine.optimize(OptimizationRequest.builder()
                .plan(planWithTarget())
                .variables(List.of(variable))
                .goals(List.of(Goal.MOST_TO_ESTATE, Goal.MOST_TO_HEIRS, Goal.LEAST_TAX))
                .stressCases(List.of(LONGEVITY))
                .searchId(searchId)
                .build());

        assertThat(response.stopped()).isTrue();
        assertThat(response.goalComparison()).isNotNull();
        assertThat(response.goalComparison().candidates()).anyMatch(r -> r.asGiven());
    }

    @Test
    void crossScoringUpdatesTopLevelBestRunnersUpBestUnderStressAndByGoal() {
        // 17 x 17 = 289 > GRID_LIMIT (256), selecting CoordinateSearch with 1 start from (0, 0).
        var splitVar = sixteenShares();
        var floorVar = sixteenFloors();
        var reportedBestSplit = new AtomicReference<@Nullable Rate>();
        var reportedBestFloor = new AtomicReference<@Nullable Money>();

        var stressStub = new StressEngine() {
            @Override
            public List<com.jagsits.financial.common.validation.ValidationError> caseErrors(
                    List<StressCase> cases, String field) {
                return List.of();
            }

            @Override
            public List<CaseRun> runs(ProjectionRequest plan, Year startYear, List<StressCase> cases) {
                return List.of();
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
                // Capture which plan bestUnderStress ran on.
                reportedBestFloor.set(floorValue(plan));
                var _ = project.apply(RunInputs.PLAN);
                return CaseOutcomes.builder()
                        .cases(List.of())
                        .summary(StressResponse.Summary.builder()
                                .funded(0)
                                .shortRuns(List.of())
                                .build())
                        .tables(TablesUsed.NONE)
                        .build();
            }

            @Override
            public PresetsResponse presets() {
                throw new UnsupportedOperationException();
            }
        };

        var engine = engine(
                (request, inputs) -> {
                    Rate share = splitShare(inputs);
                    Money floor = floorValue(request);
                    if (inputs.estateObjective() == EstateObjective.MOST_TO_ESTATE
                            && Rate.of("0.25").equals(share)
                            && Money.of(5_000).equals(floor)) {
                        reportedBestSplit.set(share);
                    }
                    // MOST_TO_ESTATE coordinate search from (0, 0) climbs to (0.05, 0) with estate=200 and stops.
                    if (Rate.of("0.05").equals(share) && Money.ZERO.equals(floor)) {
                        return outcome(Money.of(200), Money.of(100));
                    }
                    // LEAST_TAX coordinate search climbs to (0.25, 0) (tax=20), then (0.25, 5000) (tax=10, estate=500).
                    if (Rate.of("0.25").equals(share) && Money.ZERO.equals(floor)) {
                        return outcome(Money.of(50), Money.of(20));
                    }
                    if (Rate.of("0.25").equals(share) && Money.of(5_000).equals(floor)) {
                        return outcome(Money.of(500), Money.of(10));
                    }
                    return outcome(Money.of(100), Money.of(100));
                },
                stressStub,
                new DefaultRunningSearches());

        var response = engine.optimize(OptimizationRequest.builder()
                .plan(planWithTarget())
                .variables(List.of(splitVar, floorVar))
                .goals(List.of(Goal.MOST_TO_ESTATE, Goal.LEAST_TAX))
                .starts(1)
                .reportedStressCases(List.of(LONGEVITY))
                .build());

        assertThat(response.best().amount()).isEqualTo(Money.of(500));
        assertThat(((PensionSplitShare) response.best().choices().get(0)).getShares())
                .containsExactly(Rate.of("0.25"));
        assertThat(((IncomeFloor) response.best().choices().get(1)).getFloors()).containsExactly(Money.of(5_000));
        assertThat(reportedBestFloor.get()).isEqualTo(Money.of(5_000));
        assertThat(reportedBestSplit.get()).isEqualTo(Rate.of("0.25"));
        assertThat(response.runnersUp())
                .extracting(r -> r.amount())
                .doesNotContain(Money.of(500))
                .contains(Money.of(200));

        var comparison = response.goalComparison();
        assertThat(comparison).isNotNull();
        assertThat(comparison.byGoal().getFirst().goal()).isEqualTo(Goal.MOST_TO_ESTATE);
        assertThat(comparison.byGoal().getFirst().best().amount()).isEqualTo(Money.of(500));
        assertThat(comparison.candidates().getFirst().bestFor()).containsExactly(Goal.MOST_TO_ESTATE, Goal.LEAST_TAX);
    }

    @Test
    void incomeFloorAndCeilingOpenReturnEmptyWhenNoOtherCandidateFitsBounds() {
        var fillTo = List.of(Money.of(50_000), Money.of(100_000));

        // Floor = 0 (equals Money.ZERO), ceiling = 10_000 (below every fillTo target): no other floor fits.
        var tightFloor = IncomeTarget.builder()
                .id(TARGET)
                .floor(PlanAmount.Fixed.builder().value(Money.ZERO).build())
                .ceiling(PlanAmount.Fixed.builder().value(Money.of(10_000)).build())
                .build();
        assertThat(IncomeFloor.open(tightFloor, fillTo)).isEmpty();

        // Floor = 100_000, ceiling = 100_000: only fillTo >= floor is 100_000, which equals own.
        var pinnedCeiling = IncomeTarget.builder()
                .id(TARGET)
                .floor(PlanAmount.Fixed.builder().value(Money.of(100_000)).build())
                .ceiling(PlanAmount.Fixed.builder().value(Money.of(100_000)).build())
                .build();
        assertThat(IncomeCeiling.open(pinnedCeiling, fillTo)).isEmpty();

        // Floor = 200_000 (above all fillTo targets), ceiling = 250_000: no fillTo >= floor.
        var highCeiling = IncomeTarget.builder()
                .id(TARGET)
                .floor(PlanAmount.Fixed.builder().value(Money.of(200_000)).build())
                .ceiling(PlanAmount.Fixed.builder().value(Money.of(250_000)).build())
                .build();
        assertThat(IncomeCeiling.open(highCeiling, fillTo)).isEmpty();
    }

    @Test
    void highestSpendingEvaluatesPlanBeforeParallelCandidates() {
        var variable = PensionSplitShare.builder()
                .fromId(ALEX)
                .shares(List.of(Rate.of("0.25"), Rate.of("0.5")))
                .build();
        var nonPlanSeen = new AtomicBoolean(false);
        var planRanAfterNonPlan = new AtomicBoolean(false);
        Queue<Money> candidateGuesses = new ConcurrentLinkedQueue<>();

        var engine = engine(
                (request, inputs) -> {
                    boolean isPlan = splitShare(inputs) == null;
                    Money added = addedSpending(inputs);
                    if (isPlan) {
                        if (nonPlanSeen.get()) {
                            planRanAfterNonPlan.set(true);
                        }
                    } else {
                        nonPlanSeen.set(true);
                        if (added.isPositive()) {
                            candidateGuesses.add(added);
                        }
                    }
                    // Plan sustains $100,000; candidates sustain $105,000.
                    Money limit = isPlan ? Money.of(100_000) : Money.of(105_000);
                    return added.isGreaterThan(limit)
                            ? outcome(Money.ZERO, Money.ZERO).toBuilder()
                                    .firstShortfallYear(START)
                                    .build()
                            : outcome(Money.of(100), Money.ZERO);
                },
                noStress(),
                new DefaultRunningSearches());

        var response = engine.optimize(OptimizationRequest.builder()
                .plan(planWithTarget())
                .variables(List.of(variable))
                .goal(Goal.HIGHEST_SPENDING)
                .extraSpendingFrom(ExtraSpending.From.START)
                .build());

        assertThat(planRanAfterNonPlan.get()).isFalse();
        assertThat(response.plan().amount()).isEqualTo(Money.of(100_000));
        assertThat(response.best().amount()).isEqualTo(Money.of(105_000));
        // With hint seeded from plan ($100,000), galloping probes from $100,000 and never doubles from FIRST_GUESS.
        assertThat(candidateGuesses).contains(Money.of(100_000)).doesNotContain(Money.of(ExtraSpending.FIRST_GUESS));
    }

    @Test
    void sweepHonoursEffectiveGoalsFirstAndSkipsGoalComparison() {
        var variable = PensionSplitShare.builder()
                .fromId(ALEX)
                .shares(List.of(Rate.of("0.5")))
                .build();
        Queue<EstateObjective> objectivesSeen = new ConcurrentLinkedQueue<>();
        var engine = engine(
                (request, inputs) -> {
                    objectivesSeen.add(inputs.estateObjective());
                    // Candidate 0.5 has lower tax (10 vs 50) but lower estate (50 vs 100).
                    return splitShare(inputs) == null
                            ? outcome(Money.of(100), Money.of(50))
                            : outcome(Money.of(50), Money.of(10));
                },
                noStress(),
                new DefaultRunningSearches());

        var response = engine.sweep(SweepRequest.builder()
                .optimization(OptimizationRequest.builder()
                        .plan(planWithTarget())
                        .variables(List.of(variable))
                        // Default goal is MOST_TO_ESTATE, but goals puts LEAST_TAX first.
                        .goals(List.of(Goal.LEAST_TAX, Goal.MOST_TO_ESTATE))
                        .build())
                .sweep(AssumptionSweep.builder()
                        .assumption(Assumption.ANNUAL_RETURN_RATE)
                        .rates(List.of(Rate.ZERO, Rate.of("0.05")))
                        .build())
                .build());

        assertThat(response.points()).hasSize(2);
        assertThat(response.points()).allSatisfy(point -> {
            assertThat(point.plan().amount()).isEqualTo(Money.of(50));
            assertThat(point.best().amount()).isEqualTo(Money.of(10));
        });
        // Neither MOST_TO_ESTATE nor goalComparison ran during the sweep.
        assertThat(objectivesSeen).containsOnly(EstateObjective.LEAST_TAX);
    }

    @Test
    void goalComparisonRowOutcomePrefersNonSpendingGoalRegardlessOfOrder() {
        var variable = PensionSplitShare.builder()
                .fromId(ALEX)
                .shares(List.of(Rate.of("0.5")))
                .build();
        var engine = engine(
                (request, inputs) -> {
                    Money added = addedSpending(inputs);
                    if (added.isGreaterThan(Money.of(10_000))) {
                        return outcome(Money.ZERO, Money.ZERO).toBuilder()
                                .firstShortfallYear(START)
                                .build();
                    }
                    // Base estate is $500k; extra spending reduces estate to $1k.
                    Money estate = added.isPositive() ? Money.of(1_000) : Money.of(500_000);
                    return outcome(estate, Money.of(20_000));
                },
                noStress(),
                new DefaultRunningSearches());

        var spendingFirst = engine.optimize(OptimizationRequest.builder()
                .plan(planWithTarget())
                .variables(List.of(variable))
                .goals(List.of(Goal.HIGHEST_SPENDING, Goal.MOST_TO_ESTATE))
                .extraSpendingFrom(ExtraSpending.From.START)
                .build());
        var estateFirst = engine.optimize(OptimizationRequest.builder()
                .plan(planWithTarget())
                .variables(List.of(variable))
                .goals(List.of(Goal.MOST_TO_ESTATE, Goal.HIGHEST_SPENDING))
                .extraSpendingFrom(ExtraSpending.From.START)
                .build());

        assertThat(spendingFirst.goalComparison()).isNotNull();
        assertThat(estateFirst.goalComparison()).isNotNull();
        assertThat(spendingFirst.goalComparison().candidates())
                .allSatisfy(row ->
                        assertThat(row.outcome().end().real().afterTaxEstate()).isEqualTo(Money.of(500_000)));
        assertThat(estateFirst.goalComparison().candidates())
                .allSatisfy(row ->
                        assertThat(row.outcome().end().real().afterTaxEstate()).isEqualTo(Money.of(500_000)));
    }

    @Test
    void stressFeasibilityChecksCorporateShortfallAndApproximateBooks() {
        var plan = planWithTarget();
        var base = Variant.builder()
                .plan(plan)
                .decisions(Decisions.PLAN)
                .startYear(START)
                .lastYear(START.plusYears(1))
                .build();

        // 1. Corporate shortfall under stress (no personal shortfall) marks run infeasible.
        var corpEval = evaluation(
                (request, inputs) -> inputs.lifeExpectancies().isEmpty()
                        ? outcome(Money.of(100), Money.ZERO)
                        : outcome(Money.of(100), Money.ZERO).toBuilder()
                                .firstCorporateShortfallYear(Year.of(2027))
                                .build(),
                singleStressRun());
        var corpRun = corpEval.underStress(List.of(), base);
        assertThat(corpRun.feasible()).isFalse();
        assertThat(corpRun.shortfalls())
                .singleElement()
                .satisfies(s -> assertThat(s.firstShortfallYear()).isEqualTo(Year.of(2027)));

        // 2. Approximate-books solver warning under stress marks run infeasible.
        var approxWarning = Solver.TAX.notSettled(
                Year.of(2027),
                List.of(),
                Convergence.builder()
                        .measure(Convergence.Measure.LAST_CHANGE)
                        .steps(10)
                        .limit(10)
                        .missed(Money.of(5))
                        .build());
        var approxEval = evaluation(
                (request, inputs) -> inputs.lifeExpectancies().isEmpty()
                        ? outcome(Money.of(100), Money.ZERO)
                        : outcome(Money.of(100), Money.ZERO).toBuilder()
                                .unsettled(List.of(approxWarning))
                                .build(),
                singleStressRun());
        var approxRun = approxEval.underStress(List.of(), base);
        assertThat(approxRun.feasible()).isFalse();
        assertThat(approxRun.shortfalls())
                .singleElement()
                .satisfies(s -> assertThat(s.firstShortfallYear()).isEqualTo(Year.of(2027)));

        // 3. Target-missed warning (books still exact) stays feasible under stress.
        var fillWarning = Solver.FILL.notSettled(
                Year.of(2027),
                List.of(),
                Convergence.builder()
                        .measure(Convergence.Measure.OFF_TARGET)
                        .steps(10)
                        .limit(10)
                        .missed(Money.of(5))
                        .build());
        var fillEval = evaluation(
                (request, inputs) -> inputs.lifeExpectancies().isEmpty()
                        ? outcome(Money.of(100), Money.ZERO)
                        : outcome(Money.of(100), Money.ZERO).toBuilder()
                                .unsettled(List.of(fillWarning))
                                .build(),
                singleStressRun());
        var fillRun = fillEval.underStress(List.of(), base);
        assertThat(fillRun.feasible()).isTrue();
        assertThat(fillRun.shortfalls()).isEmpty();

        // 4. Earlier of household and corporate shortfall is reported.
        var bothEval = evaluation(
                (request, inputs) -> inputs.lifeExpectancies().isEmpty()
                        ? outcome(Money.of(100), Money.ZERO)
                        : outcome(Money.of(100), Money.ZERO).toBuilder()
                                .firstShortfallYear(Year.of(2029))
                                .firstCorporateShortfallYear(Year.of(2027))
                                .build(),
                singleStressRun());
        var bothRun = bothEval.underStress(List.of(), base);
        assertThat(bothRun.feasible()).isFalse();
        assertThat(bothRun.shortfalls())
                .singleElement()
                .satisfies(s -> assertThat(s.firstShortfallYear()).isEqualTo(Year.of(2027)));
    }

    @Test
    void spendingSearchGallopsFromSettledBestEvenWhenPlanAsGivenIsInfeasible() {
        // 17 x 17 = 289 > GRID_LIMIT (256), selecting CoordinateSearch.
        var splitVar = sixteenShares();
        var floorVar = sixteenFloors();
        var probedForWinner = new ConcurrentLinkedQueue<Money>();

        var engine = engine(
                (request, inputs) -> {
                    Rate share = splitShare(inputs);
                    Money floor = floorValue(request);
                    Money extra = addedSpending(inputs);
                    // Plan as given (share == null, floor == 0) is infeasible even at $0 extra spending.
                    if (share == null) {
                        return outcome(Money.of(100), Money.ZERO).toBuilder()
                                .firstShortfallYear(START)
                                .build();
                    }
                    Money maxExtra;
                    if (Rate.of("0.05").equals(share) && Money.of(5_000).equals(floor)) {
                        probedForWinner.add(extra);
                        maxExtra = Money.of(65_000);
                    } else if (Rate.of("0.05").equals(share)) {
                        maxExtra = Money.of(64_000);
                    } else {
                        maxExtra = Money.of(10_000);
                    }
                    if (extra.isGreaterThan(maxExtra)) {
                        return outcome(Money.of(100), Money.ZERO).toBuilder()
                                .firstShortfallYear(START)
                                .build();
                    }
                    return outcome(Money.of(100), Money.ZERO);
                },
                noStress(),
                new DefaultRunningSearches());

        var response = engine.optimize(OptimizationRequest.builder()
                .plan(planWithTarget())
                .variables(List.of(splitVar, floorVar))
                .goal(Goal.HIGHEST_SPENDING)
                .starts(1)
                .build());

        assertThat(response.best().amount()).isEqualTo(Money.of(65_000));
        // Variable 0 settles at (0.05, 0) = $64,000, updating SpendingSearch's hint; variable 1's winner (0.05, 5_000)
        // gallops directly from $64,000 instead of doubling from FIRST_GUESS ($16,000).
        assertThat(probedForWinner).contains(Money.of(64_000)).doesNotContain(Money.of(ExtraSpending.FIRST_GUESS));
    }

    private static PensionSplitShare sixteenShares() {
        var shares = IntStream.rangeClosed(1, 16)
                .mapToObj(i -> Rate.of(String.format("0.%02d", i * 5)))
                .toList();
        return PensionSplitShare.builder().fromId(ALEX).shares(shares).build();
    }

    private static IncomeFloor sixteenFloors() {
        var floors =
                IntStream.rangeClosed(1, 16).mapToObj(i -> Money.of(i * 1_000L)).toList();
        return IncomeFloor.builder().targetId(TARGET).floors(floors).build();
    }

    private Evaluation evaluation(
            BiFunction<ProjectionRequest, RunInputs, ProjectionOutcome> project, StressEngine stress) {
        return new Evaluation(
                projections(project),
                stress,
                new SimpleAsyncTaskExecutor("eval-"),
                List.of(LONGEVITY),
                null,
                null,
                new SearchControl(100),
                List.of(),
                PreparedPlans.shared(),
                LawChanges.NONE,
                EstateObjective.MOST_TO_HEIRS);
    }

    private DefaultOptimizationEngine engine(
            BiFunction<ProjectionRequest, RunInputs, ProjectionOutcome> project,
            StressEngine stress,
            RunningSearches searches) {
        return new DefaultOptimizationEngine(
                projections(project),
                unused(com.jagsits.financial.planning.projection.ProjectionComparator.class),
                stress,
                unused(PersonalTaxCalculator.class),
                unused(PersonalTaxRules.class),
                unused(RrspRules.class),
                unused(RespRules.class),
                unused(WithdrawalLimitsCalculator.class),
                unused(PensionRules.class),
                unused(StrategyPlanner.class),
                searches,
                "test",
                new SimpleAsyncTaskExecutor("opt-"));
    }

    private static ProjectionEngine projections(BiFunction<ProjectionRequest, RunInputs, ProjectionOutcome> project) {
        var validator = noOpValidator();
        return new ProjectionEngine() {
            @Override
            public void validate(ProjectionRequest plan) {}

            @Override
            public Validator validator(@Nullable ProjectionRequest plan) {
                return validator;
            }

            @Override
            public ProjectionOutcome outcome(ProjectionRequest request, RunInputs inputs) {
                return project.apply(request, inputs);
            }

            @Override
            public ProjectionResponse project(ProjectionRequest request, RunInputs inputs, boolean explain) {
                throw new UnsupportedOperationException();
            }

            @Override
            public PlanCalendar calendar(ProjectionRequest request, RunInputs inputs) {
                return PlanCalendar.builder()
                        .startDate(START_DATE)
                        .lastYear(START.plusYears(1))
                        .events(LifeEvents.of(List.of()))
                        .normalized(request)
                        .build();
            }
        };
    }

    private static StressEngine noStress() {
        return new StressEngine() {
            @Override
            public List<com.jagsits.financial.common.validation.ValidationError> caseErrors(
                    List<StressCase> cases, String field) {
                return List.of();
            }

            @Override
            public List<CaseRun> runs(ProjectionRequest plan, Year startYear, List<StressCase> cases) {
                return List.of();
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

    private static StressEngine singleStressRun() {
        return new StressEngine() {
            @Override
            public List<com.jagsits.financial.common.validation.ValidationError> caseErrors(
                    List<StressCase> cases, String field) {
                return List.of();
            }

            @Override
            public List<CaseRun> runs(ProjectionRequest plan, Year startYear, List<StressCase> cases) {
                return cases.stream()
                        .map(c -> CaseRun.builder()
                                .stressCase(c)
                                .run(StressCase.Run.builder()
                                        .lifeExpectancies(Map.of(ALEX, 100))
                                        .build())
                                .build())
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

    private static ProjectionRequest planWithTarget() {
        return Json.mapper().readValue("""
                {"startDate": "2026-01-01",
                 "people": [{"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1980-01-01",
                             "retirementDate": "2020-01-01", "lifeExpectancy": 47}],
                 "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                 "budget": {"expenses": []},
                 "drawdown": {"incomeTargets": [{"id": "meltdown", "personId": "p1",
                                                 "floor": {"_type": "FIXED", "value": 0}}]}}""", ProjectionRequest.class);
    }

    private static ProjectionOutcome outcome(Money estate, Money tax) {
        return outcome(estate, estate, tax);
    }

    private static ProjectionOutcome outcome(Money estate, Money toHeirs, Money tax) {
        var base = ProjectionOutcomes.funded(START, 2, estate);
        var end = base.end().real().toBuilder().toHeirs(toHeirs).build();
        var flows = base.totals().real().toBuilder().personalTax(tax).build();
        return base.toBuilder()
                .end(NominalAndReal.<NetWorth>builder().nominal(end).real(end).build())
                .totals(NominalAndReal.<FlowAmounts>builder()
                        .nominal(flows)
                        .real(flows)
                        .build())
                .build();
    }

    private static @Nullable Rate splitShare(RunInputs inputs) {
        var split = inputs.decisions().pensionSplits().get(START);
        return split instanceof PensionSplitting.ShareOfTheMaximum share ? share.getShare() : null;
    }

    private static Money floorValue(ProjectionRequest request) {
        return request.getDrawdown().getIncomeTargets().stream()
                .filter(t -> t.getId().equals(TARGET))
                .findFirst()
                .flatMap(IncomeTarget::findFloorValue)
                .orElse(Money.ZERO);
    }

    private static Money addedSpending(RunInputs inputs) {
        return inputs.decisions().addedExpenses().stream()
                .findFirst()
                .flatMap(e -> e.getAmount().findValue())
                .orElse(Money.ZERO);
    }

    private static Validator noOpValidator() {
        return (Validator) Proxy.newProxyInstance(
                Validator.class.getClassLoader(), new Class<?>[] {Validator.class}, (proxy, method, args) -> {
                    if ("validate".equals(method.getName())) {
                        return Set.of();
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
    }

    // Proxy.newProxyInstance returns Object; guaranteed to implement type.
    @SuppressWarnings("unchecked")
    private static <T> T unused(Class<T> type) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            throw new UnsupportedOperationException(type.getSimpleName() + "." + method.getName());
        });
    }
}
