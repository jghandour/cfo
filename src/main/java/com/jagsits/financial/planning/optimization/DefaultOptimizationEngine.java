package com.jagsits.financial.planning.optimization;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Futures;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.SearchId;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.personal.registered.RespRules;
import com.jagsits.financial.personal.registered.RrspRules;
import com.jagsits.financial.personal.registered.WithdrawalLimitsCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.planning.optimization.DecisionVariable.Variant;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptimizationResponse.ComparisonRow;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptimizationResponse.GoalBest;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptimizationResponse.GoalComparison;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptimizationResponse.GoalScore;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptimizationResponse.Sensitivity;
import com.jagsits.financial.planning.optimization.OptimizationEngine.Sweep;
import com.jagsits.financial.planning.person.CppPension;
import com.jagsits.financial.planning.person.Markets;
import com.jagsits.financial.planning.person.OasPension;
import com.jagsits.financial.planning.person.PensionRules;
import com.jagsits.financial.planning.projection.*;
import com.jagsits.financial.planning.projection.ProjectionComparator.ProjectionComparison;
import com.jagsits.financial.planning.projection.ProjectionEngine.PlanCalendar;
import com.jagsits.financial.planning.projection.ProjectionEngine.ProjectionResponse;
import com.jagsits.financial.planning.simulation.StressEngine;
import com.jagsits.financial.planning.stress.PresetCase;
import com.jagsits.financial.planning.stress.StressCase;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.core.task.AsyncTaskExecutor;

@RequiredArgsConstructor
class DefaultOptimizationEngine implements OptimizationEngine {

    private final ProjectionEngine projections;
    private final ProjectionComparator comparator;
    private final StressEngine stress;
    private final PersonalTaxCalculator personalTax;
    private final PersonalTaxRules personalTaxRules;
    private final RrspRules rrspRules;
    private final RespRules respRules;
    private final WithdrawalLimitsCalculator withdrawalLimits;
    private final PensionRules pensionRules;
    private final StrategyPlanner strategies;
    private final RunningSearches searches;
    private final String engineVersion;
    private final AsyncTaskExecutor parallelRuns;

    private static final int MAX_PARETO_EXTRAS = 8;

    @Override
    public OptimizationResponse optimize(OptimizationRequest request) {
        InvalidRequestException.throwIfInvalid(projections.validator(request.getPlan()), request);
        validatePlan("plan.", request.getPlan());
        validateStressCases(
                request.getStressCases(), "stressCases", request.getReportedStressCases(), "reportedStressCases");
        var effectiveGoals = request.effectiveGoals();
        var method = SearchMethod.of(request.getVariables(), request.getStarts(), request.getPlan());
        var control = new SearchControl(method.mostRuns() * effectiveGoals.size());
        request.findSearchId().ifPresent(id -> start(id, control, "searchId"));
        try {
            return optimize(request, effectiveGoals, method, control, true, LawChanges.NONE);
        } finally {
            request.findSearchId().ifPresent(id -> searches.finish(id, control));
        }
    }

    /** {@code law}: what every run's law changes start from (a law sweep's point), a stress case's laid over it. */
    private OptimizationResponse optimize(
            OptimizationRequest request,
            List<Goal> effectiveGoals,
            SearchMethod method,
            SearchControl control,
            boolean reported,
            LawChanges law) {
        // What the search's runs of a plan share, for as long as it runs.
        var plans = PreparedPlans.shared();
        var shared = new Trials.SharedRuns();
        var calendar = under(
                "plan.",
                () -> projections.calendar(
                        request.getPlan(), RunInputs.builder().plans(plans).build()));
        var base = Variant.builder()
                .plan(request.getPlan())
                .decisions(Decisions.PLAN)
                .startYear(Year.from(calendar.startDate()))
                .lastYear(calendar.lastYear())
                .build();
        throwIfPast(request.getVariables(), base, calendars(plans));
        markCalendarCuts(plans, request.getVariables(), calendar);

        var trialsByGoal = new LinkedHashMap<Goal, Trials>();
        var asGivenByGoal = new LinkedHashMap<Goal, Trial>();
        boolean stopped = false;
        for (var goal : effectiveGoals) {
            var trials = new Trials(
                    projections,
                    stress,
                    parallelRuns,
                    request.getVariables(),
                    base,
                    goal,
                    request.getStressCases(),
                    request.getExtraSpendingFrom(),
                    request.getMinimumEstate(),
                    request.getMinimumReserve(),
                    control,
                    plans,
                    law,
                    shared);
            trialsByGoal.put(goal, trials);
            Trial asGiven = null;
            if (goal == Goal.HIGHEST_SPENDING) {
                // Seed SpendingSearch's hint from the plan as given before parallel candidates read it.
                asGiven = trials.run(trials.plan());
            }
            if (!stopped) {
                try {
                    method.search(trials);
                } catch (SearchStopped e) {
                    stopped = true;
                }
            }
            if (asGiven == null) {
                asGiven = trials.run(trials.plan());
            }
            asGivenByGoal.put(goal, asGiven);
        }

        // Cross-score multi-goal finalists before snapshotting ranked, best, runnersUp, sensitivity, and byGoal so
        // top-level winners never disagree with goalComparison.
        CrossScored crossScored = null;
        if (reported && !request.getGoals().isEmpty()) {
            crossScored = crossScoreFinalists(effectiveGoals, trialsByGoal, asGivenByGoal, stopped);
            stopped = crossScored.stopped();
        }

        var primaryGoal = effectiveGoals.getFirst();
        var primaryTrials = requireNonNull(trialsByGoal.get(primaryGoal));
        var asGiven = requireNonNull(asGivenByGoal.get(primaryGoal));
        Function<Trial, OptimizationResponse.Result> result = t -> result(request.getVariables(), t, asGiven);
        List<Sensitivity> sensitivity = List.of();
        if (reported && !stopped) {
            try {
                // First: its runs of the stress cases then rank as run.
                sensitivity = sensitivity(
                        request.getVariables(),
                        primaryTrials,
                        primaryTrials.ranked().getFirst(),
                        result);
            } catch (SearchStopped e) {
                stopped = true;
            }
        }

        var ranked = primaryTrials.ranked();
        var asGivenResult = result.apply(asGiven);
        var best = result.apply(ranked.getFirst());
        // Its runs don't check the stop: the best is always reported under the cases.
        var bestUnderStress = reported && !request.getReportedStressCases().isEmpty()
                ? primaryTrials.underStress(ranked.getFirst(), request.getReportedStressCases())
                : null;
        var runnersUp = ranked.stream()
                .skip(1)
                .filter(t -> !t.choices().equals(asGiven.choices()))
                .map(result)
                .toList();

        GoalComparison goalComparison = crossScored == null
                ? null
                : buildGoalComparison(
                        request.getVariables(), effectiveGoals, trialsByGoal, asGivenByGoal, crossScored.candidates());

        var tablesUsed = trialsByGoal.values().stream()
                .flatMap(t -> t.ranked().stream())
                .map(Trial::tables)
                .collect(TablesUsed.summing())
                .plus(bestUnderStress == null ? TablesUsed.NONE : bestUnderStress.tables());
        int totalRuns = effectiveGoals.size() == 1 ? ranked.size() : countUniqueRuns(trialsByGoal, shared);

        return OptimizationResponse.builder()
                .engine(Engine.of(engineVersion, tablesUsed))
                .plan(asGivenResult)
                .best(best)
                .bestUnderStress(bestUnderStress)
                // The plan as given is shown on its own.
                .runnersUp(runnersUp)
                .sensitivity(sensitivity)
                .runs(totalRuns)
                .stopped(stopped)
                .goalComparison(goalComparison)
                .planNearBest(asGivenResult.feasible() == best.feasible()
                        && !best.change()
                                .abs()
                                .toWorking()
                                .isGreaterThan(asGivenResult.amount().abs().times(OptimizationResponse.NEAR_BEST)))
                .retiredDiffers(Stream.concat(Stream.of(asGivenResult, best), runnersUp.stream())
                                .map(r -> r.outcome().retired())
                                .distinct()
                                .count()
                        > 1)
                .build();
    }

    private static int countUniqueRuns(Map<Goal, Trials> trialsByGoal, Trials.SharedRuns shared) {
        int spendingRuns = trialsByGoal.containsKey(Goal.HIGHEST_SPENDING)
                ? requireNonNull(trialsByGoal.get(Goal.HIGHEST_SPENDING))
                        .ranked()
                        .size()
                : 0;
        return shared.alone.size() + spendingRuns;
    }

    private static CrossScored crossScoreFinalists(
            List<Goal> effectiveGoals,
            Map<Goal, Trials> trialsByGoal,
            Map<Goal, Trial> asGivenByGoal,
            boolean stopped) {
        var planChoices =
                requireNonNull(asGivenByGoal.get(effectiveGoals.getFirst())).choices();
        var finalistOrder = new LinkedHashSet<List<Integer>>();
        finalistOrder.add(planChoices);
        for (var goal : effectiveGoals) {
            var trials = requireNonNull(trialsByGoal.get(goal));
            finalistOrder.add(trials.ranked().getFirst().choices());
        }

        // Cross-score initial finalists on cheap goals first so addParetoExtras checks dominance against every
        // feasible finalist (not only runners-up) without extra projections.
        var cheapGoals =
                effectiveGoals.stream().filter(g -> g != Goal.HIGHEST_SPENDING).toList();
        if (!stopped && cheapGoals.size() >= 2) {
            for (var choices : finalistOrder) {
                for (var goal : cheapGoals) {
                    var trials = requireNonNull(trialsByGoal.get(goal));
                    var found = trials.find(choices);
                    if (found.isEmpty() || found.get().stressSkipped()) {
                        try {
                            trials.run(choices);
                        } catch (SearchStopped e) {
                            stopped = true;
                            break;
                        }
                    }
                }
                if (stopped) {
                    break;
                }
            }
        }

        // Add non-dominated runners-up from already-evaluated non-spending trials when multiple goals are compared.
        if (!stopped && effectiveGoals.size() > 1) {
            addParetoExtras(cheapGoals, trialsByGoal, finalistOrder);
        }

        var candidateTrials = new LinkedHashMap<List<Integer>, Map<Goal, Trial>>();
        for (var choices : finalistOrder) {
            var rowTrials = new LinkedHashMap<Goal, Trial>();
            for (var goal : effectiveGoals) {
                var trials = requireNonNull(trialsByGoal.get(goal));
                var found = trials.find(choices);
                Trial trial;
                if (found.isPresent() && !found.get().stressSkipped()) {
                    trial = found.get();
                } else if (!stopped) {
                    try {
                        trial = trials.run(choices);
                    } catch (SearchStopped e) {
                        stopped = true;
                        trial = found.orElse(null);
                    }
                } else {
                    trial = found.orElse(null);
                }
                if (trial != null) {
                    rowTrials.put(goal, trial);
                }
            }
            if (rowTrials.size() == effectiveGoals.size()) {
                candidateTrials.put(choices, Maps.copyOf(rowTrials));
            }
        }

        return CrossScored.builder()
                .candidates(candidateTrials)
                .stopped(stopped)
                .build();
    }

    private GoalComparison buildGoalComparison(
            List<DecisionVariable> variables,
            List<Goal> effectiveGoals,
            Map<Goal, Trials> trialsByGoal,
            Map<Goal, Trial> asGivenByGoal,
            Map<List<Integer>, Map<Goal, Trial>> candidateTrials) {
        var planChoices =
                requireNonNull(asGivenByGoal.get(effectiveGoals.getFirst())).choices();
        var byGoal = new ArrayList<GoalBest>();
        for (var goal : effectiveGoals) {
            var trials = requireNonNull(trialsByGoal.get(goal));
            var asGiven = requireNonNull(asGivenByGoal.get(goal));
            var winner = trials.ranked().getFirst();
            byGoal.add(GoalBest.builder()
                    .goal(goal)
                    .best(result(variables, winner, asGiven))
                    .build());
        }

        // Determine best trial per goal across the table's rows.
        var bestTrialPerGoal = new LinkedHashMap<Goal, Trial>();
        for (var goal : effectiveGoals) {
            candidateTrials.values().stream()
                    .map(m -> requireNonNull(m.get(goal)))
                    .min(Trial.byPerformance(goal))
                    .ifPresent(best -> bestTrialPerGoal.put(goal, best));
        }

        var outcomeGoal = effectiveGoals.stream()
                .filter(g -> g != Goal.HIGHEST_SPENDING)
                .findFirst()
                .orElse(effectiveGoals.getFirst());

        var entries = new ArrayList<>(candidateTrials.entrySet());
        var rows = new ArrayList<ComparisonRow>();
        for (var entry : entries) {
            var choices = entry.getKey();
            var rowTrials = entry.getValue();
            var bestFor = new ArrayList<Goal>();
            var scores = new ArrayList<GoalScore>();
            for (var goal : effectiveGoals) {
                var trial = requireNonNull(rowTrials.get(goal));
                var asGiven = requireNonNull(asGivenByGoal.get(goal));
                var bestForGoal = requireNonNull(bestTrialPerGoal.get(goal));
                boolean isBest = Trial.byPerformance(goal).compare(trial, bestForGoal) == 0;
                if (isBest) {
                    bestFor.add(goal);
                }
                var change = trial.amount().minus(asGiven.amount());
                var changeRate = asGiven.amount().isZero()
                        ? null
                        : change.shareOf(asGiven.amount().abs());
                scores.add(GoalScore.builder()
                        .goal(goal)
                        .amount(trial.amount())
                        .score(trial.score())
                        .change(change)
                        .changeRate(changeRate)
                        .best(isBest)
                        .build());
            }
            var sampleTrial = requireNonNull(rowTrials.get(outcomeGoal));
            boolean paretoOptimal = entries.stream()
                    .noneMatch(other ->
                            !other.getKey().equals(choices) && dominates(effectiveGoals, other.getValue(), rowTrials));
            boolean feasible = rowTrials.values().stream().allMatch(Trial::feasible);
            var choiceDetails = new ArrayList<DecisionVariable>();
            for (int i = 0; i < variables.size(); i++) {
                choiceDetails.add(variables.get(i).chosen(choices.get(i)));
            }
            rows.add(ComparisonRow.builder()
                    .choices(choiceDetails)
                    .outcome(sampleTrial.outcome())
                    .bestFor(bestFor)
                    .asGiven(choices.equals(planChoices))
                    .paretoOptimal(paretoOptimal)
                    .feasible(feasible)
                    .scores(scores)
                    .build());
        }

        // Order: goal winners first (most goals won first), then Pareto-optimal, then plan as given.
        rows.sort(Comparator.comparingInt((ComparisonRow r) -> -r.bestFor().size())
                .thenComparing(r -> !r.paretoOptimal())
                .thenComparing(r -> !r.feasible())
                .thenComparing(r -> !r.asGiven()));

        return GoalComparison.builder()
                .goals(effectiveGoals)
                .byGoal(byGoal)
                .candidates(rows)
                .build();
    }

    private static void addParetoExtras(
            List<Goal> cheapGoals, Map<Goal, Trials> trialsByGoal, Set<List<Integer>> finalistOrder) {
        if (cheapGoals.size() < 2) {
            return;
        }
        var pool = new LinkedHashMap<List<Integer>, Map<Goal, Trial>>();
        for (var goal : cheapGoals) {
            var trials = requireNonNull(trialsByGoal.get(goal));
            for (var trial : trials.ranked()) {
                if (!trial.feasible()) {
                    continue;
                }
                pool.computeIfAbsent(trial.choices(), _ -> new LinkedHashMap<>())
                        .put(goal, trial);
            }
        }
        var complete = pool.entrySet().stream()
                .filter(e -> e.getValue().size() == cheapGoals.size())
                .toList();
        int added = 0;
        for (var entry : complete) {
            if (finalistOrder.contains(entry.getKey())) {
                continue;
            }
            if (added >= MAX_PARETO_EXTRAS) {
                break;
            }
            boolean dominated = complete.stream()
                    .anyMatch(other -> !other.getKey().equals(entry.getKey())
                            && dominates(cheapGoals, other.getValue(), entry.getValue()));
            if (!dominated) {
                finalistOrder.add(entry.getKey());
                added++;
            }
        }
    }

    private static boolean dominates(List<Goal> goals, Map<Goal, Trial> a, Map<Goal, Trial> b) {
        boolean strictlyBetter = false;
        for (var goal : goals) {
            int cmp = Trial.byPerformance(goal).compare(requireNonNull(a.get(goal)), requireNonNull(b.get(goal)));
            if (cmp > 0) {
                return false;
            }
            if (cmp < 0) {
                strictlyBetter = true;
            }
        }
        return strictlyBetter;
    }

    @Builder(toBuilder = true)
    private record CrossScored(Map<List<Integer>, Map<Goal, Trial>> candidates, boolean stopped) {

        private CrossScored {
            candidates = Maps.copyOf(candidates);
        }
    }

    @Override
    public ProjectionResponse project(ChoicesRequest request) {
        var applied = applyChoices(request);
        return projections.project(
                applied.variant().plan(),
                RunInputs.builder()
                        .decisions(applied.variant().decisions())
                        .plans(applied.plans())
                        .build(),
                false);
    }

    @Override
    public ProjectionComparison compare(CompareChoicesRequest request) {
        InvalidRequestException.throwIfInvalid(projections.validator(request.getPlan()), request);
        var plan = request.getPlan();
        validatePlan("plan.", plan);
        var sizeErrors = new ArrayList<ValidationError>();
        collectChoiceSizeErrors(request.getBaselineChoices(), "baselineChoices", sizeErrors);
        collectChoiceSizeErrors(request.getComparisonChoices(), "comparisonChoices", sizeErrors);
        if (!sizeErrors.isEmpty()) {
            throw new InvalidRequestException(sizeErrors);
        }
        var plans = PreparedPlans.shared();
        var calendar = under(
                "plan.",
                () -> projections.calendar(
                        plan, RunInputs.builder().plans(plans).build()));
        var base = Variant.builder()
                .plan(plan)
                .decisions(Decisions.PLAN)
                .startYear(Year.from(calendar.startDate()))
                .lastYear(calendar.lastYear())
                .build();
        var pastErrors = new ArrayList<ValidationError>();
        collectClosedChoices(request.getBaselineChoices(), base, calendars(plans), "baselineChoices", pastErrors);
        collectClosedChoices(request.getComparisonChoices(), base, calendars(plans), "comparisonChoices", pastErrors);
        if (!pastErrors.isEmpty()) {
            throw new InvalidRequestException(pastErrors);
        }
        var baseVariant = applyToVariant(base, request.getBaselineChoices());
        var cmpVariant = applyToVariant(base, request.getComparisonChoices());
        var baseFuture = parallelRuns.submitCompletable(() -> projections.project(
                baseVariant.plan(),
                RunInputs.builder()
                        .decisions(baseVariant.decisions())
                        .plans(plans)
                        .build(),
                false));
        var cmpFuture = parallelRuns.submitCompletable(() -> projections.project(
                cmpVariant.plan(),
                RunInputs.builder()
                        .decisions(cmpVariant.decisions())
                        .plans(plans)
                        .build(),
                false));
        try {
            return comparator.compare(Futures.join(baseFuture), Futures.join(cmpFuture));
        } catch (RuntimeException e) {
            baseFuture.cancel(true);
            cmpFuture.cancel(true);
            throw e;
        }
    }

    private static void collectChoiceSizeErrors(
            List<DecisionVariable> choices, String field, List<ValidationError> errors) {
        for (int i = 0; i < choices.size(); i++) {
            if (choices.get(i).size() != 1) {
                errors.add(ValidationError.of(field + "[" + i + "]", "must choose a single value"));
            }
        }
    }

    private AppliedChoices applyChoices(ChoicesRequest request) {
        InvalidRequestException.throwIfInvalid(projections.validator(request.getPlan()), request);
        var plan = request.getPlan();
        validatePlan("plan.", plan);
        var choices = request.getChoices();
        var sizeErrors = new ArrayList<ValidationError>();
        collectChoiceSizeErrors(choices, "choices", sizeErrors);
        if (!sizeErrors.isEmpty()) {
            throw new InvalidRequestException(sizeErrors);
        }
        var plans = PreparedPlans.shared();
        var calendar = under(
                "plan.",
                () -> projections.calendar(
                        plan, RunInputs.builder().plans(plans).build()));
        var base = Variant.builder()
                .plan(plan)
                .decisions(Decisions.PLAN)
                .startYear(Year.from(calendar.startDate()))
                .lastYear(calendar.lastYear())
                .build();
        throwIfPast(choices, base, calendars(plans), "choices");
        return AppliedChoices.builder()
                .variant(applyToVariant(base, choices))
                .plans(plans)
                .build();
    }

    private static Variant applyToVariant(Variant base, List<DecisionVariable> choices) {
        var variant = base;
        for (var choice : choices) {
            if (choice.changesPlan()) {
                variant = choice.apply(variant, 1);
            }
        }
        for (var choice : choices) {
            if (!choice.changesPlan()) {
                variant = choice.apply(variant, 1);
            }
        }
        return variant;
    }

    @Builder(toBuilder = true)
    private record AppliedChoices(Variant variant, PreparedPlans plans) {
        private AppliedChoices {
            requireNonNull(variant);
            requireNonNull(plans);
        }
    }

    @Override
    public SizeResponse size(OptimizationRequest request) {
        InvalidRequestException.throwIfInvalid(projections.validator(request.getPlan()), request);
        var method = SearchMethod.of(request.getVariables(), request.getStarts(), request.getPlan());
        return SizeResponse.builder()
                .combinations(GridSearch.size(request.getVariables()))
                .everyCombination(method.everyCombination())
                .mostRuns(method.mostRuns())
                .build();
    }

    @Override
    public SweepResponse sweep(SweepRequest request) {
        InvalidRequestException.throwIfInvalid(projections.validator(sweptPlan(request)), request);
        var optimization = request.getOptimization();
        var plan = optimization.getPlan();
        validatePlan("optimization.plan.", plan);
        validateStressCases(
                optimization.getStressCases(),
                "optimization.stressCases",
                optimization.getReportedStressCases(),
                "optimization.reportedStressCases");
        if (request.getSweep() instanceof LawSweep lawSweep) {
            var lawErrors = stress.caseErrors(lawSweep.getCases(), "sweep.cases");
            if (!lawErrors.isEmpty()) {
                throw new InvalidRequestException(lawErrors);
            }
        }
        var swept = swept(request.getSweep(), optimization);
        var points = new ArrayList<SweepResponse.Point>();
        var tables = TablesUsed.NONE;
        // A rate or a law changes no variable: one method for every point's search.
        var method = SearchMethod.of(optimization.getVariables(), optimization.getStarts(), plan);
        var control = new SearchControl(method.mostRuns() * swept.size());
        optimization.findSearchId().ifPresent(id -> start(id, control, "optimization.searchId"));
        try {
            for (var point : swept) {
                // Stopped: the points done so far.
                if (control.isStopped()) {
                    break;
                }
                var response = under(
                        "optimization.",
                        () -> optimize(
                                point.optimization(),
                                List.of(point.optimization().effectiveGoals().getFirst()),
                                method,
                                control,
                                false,
                                point.law()));
                tables = tables.plus(response.engine().tablesUsed()).plus(point.tables());
                points.add(SweepResponse.Point.builder()
                        .rate(point.rate())
                        .lawChange(point.lawChange())
                        .asGiven(point.asGiven())
                        .plan(response.plan())
                        .best(response.best())
                        .runs(response.runs())
                        .build());
            }
        } finally {
            optimization.findSearchId().ifPresent(id -> searches.finish(id, control));
        }
        return SweepResponse.builder()
                .engine(Engine.of(engineVersion, tables))
                .sweep(request.getSweep())
                .points(points)
                .stopped(control.isStopped())
                .build();
    }

    /** Each point's search: the plan at each rate, or the plan under the law as written, then each change asked. */
    private List<Swept> swept(Sweep sweep, OptimizationRequest optimization) {
        var plan = optimization.getPlan();
        return switch (sweep) {
            case AssumptionSweep assumption -> {
                var own = assumption.getAssumption().of(plan.getAssumptions());
                yield assumption.getRates().stream()
                        .map(rate -> Swept.builder()
                                .optimization(optimization.withPlan(plan.withAssumptions(
                                        assumption.getAssumption().with(plan.getAssumptions(), rate))))
                                .rate(rate)
                                .asGiven(own != null && own.compareTo(rate) == 0)
                                .build())
                        .toList();
            }
            case LawSweep law -> {
                var startYear = Year.from(under("optimization.plan.", () -> projections.calendar(plan, RunInputs.PLAN))
                        .startDate());
                var points = new ArrayList<Swept>();
                points.add(
                        Swept.builder().optimization(optimization).asGiven(true).build());
                for (int i = 0; i < law.getCases().size(); i++) {
                    var lawChange = law.getCases().get(i);
                    var run = lawAlone(plan, startYear, lawChange, "sweep.cases[" + i + "]");
                    points.add(Swept.builder()
                            .optimization(optimization)
                            .law(run.lawChanges())
                            .tables(run.tables())
                            .lawChange(lawChange)
                            .build());
                }
                yield points;
            }
        };
    }

    /** The case's one run, which changes the law alone (its market and lives the plan's). */
    private StressCase.Run lawAlone(ProjectionRequest plan, Year startYear, StressCase lawChange, String field) {
        return findLawAlone(plan, startYear, lawChange)
                .orElseThrow(() -> new InvalidRequestException(
                        List.of(ValidationError.of(field, "must change the tax rules alone"))));
    }

    private Optional<StressCase.Run> findLawAlone(ProjectionRequest plan, Year startYear, StressCase lawChange) {
        var runs = stress.runs(plan, startYear, List.of(lawChange));
        return runs.size() == 1 && changesTheLawAlone(runs.getFirst().run())
                ? Optional.of(runs.getFirst().run())
                : Optional.empty();
    }

    /** The cases a law sweep offers: the presets, then the plan's own, that change the tax rules alone. */
    private List<StressCase> lawChanges(ProjectionRequest plan, Year startYear) {
        return Stream.<StressCase>concat(
                        stress.presets().presets().stream().map(p -> PresetCase.of(p.preset())),
                        plan.getStressCases().stream())
                .filter(c -> findLawAlone(plan, startYear, c).isPresent())
                .toList();
    }

    private static boolean changesTheLawAlone(StressCase.Run run) {
        return !run.lawChanges().equals(LawChanges.NONE)
                && run.market().equals(Markets.ASSUMED)
                && run.lifeExpectancies().isEmpty()
                && run.personId() == null
                && run.startYear() == null;
    }

    /**
     * A sweep's point: the search it runs and the law its runs are under.
     *
     * @param tables    what making its law read (a preset's file)
     * @param rate      an assumption sweep's
     * @param lawChange a law sweep's; none for the law as written
     */
    @Builder(toBuilder = true)
    private record Swept(
            OptimizationRequest optimization,
            LawChanges law,
            TablesUsed tables,
            @Nullable Rate rate,
            @Nullable StressCase lawChange,
            boolean asGiven) {

        private Swept {
            requireNonNull(optimization);
            requireNonNull(law);
            requireNonNull(tables);
        }

        static SweptBuilder builder() {
            return new SweptBuilder().law(LawChanges.NONE).tables(TablesUsed.NONE);
        }
    }

    @Override
    public OptionsResponse options(OptionsRequest request) {
        InvalidRequestException.throwIfInvalid(projections.validator(request.getPlan()), request);
        var plan = request.getPlan();
        validatePlan("plan.", plan);
        var plans = PreparedPlans.shared();
        var calendar = under(
                "plan.",
                () -> projections.calendar(
                        plan, RunInputs.builder().plans(plans).build()));
        var base = Variant.builder()
                .plan(plan)
                .decisions(Decisions.PLAN)
                .startYear(Year.from(calendar.startDate()))
                .lastYear(calendar.lastYear())
                .build();
        var ages = OptionAges.of(base.startYear(), personalTaxRules, pensionRules, rrspRules);
        var variables = Stream.of(
                        PeopleOptions.offers(base, calendar, calendars(plans), pensionRules),
                        DrawdownOptions.offers(plan, base, calendar, strategies, personalTax),
                        AccountOptions.offers(base, calendar, ages, rrspRules, withdrawalLimits),
                        PensionSplitShare.offers(calendar),
                        CorporationOptions.offers(calendar, ages),
                        TrustAllocationChoice.offers(calendar),
                        IncomeOptions.offers(plan, calendar),
                        GainsOptions.offers(plan, calendar, ages),
                        LifeInsuranceOptions.offers(calendar),
                        DependantOptions.offers(plan, base, calendar, respRules))
                .flatMap(List::stream)
                .toList();
        return OptionsResponse.builder()
                .startDate(calendar.startDate())
                .variables(variables)
                // As sent: the plan's own rate is each sweep's own, which normalizing the assumptions would change.
                .sweeps(SweepOptions.offers(plan.getAssumptions(), lawChanges(plan, base.startYear())))
                .build();
    }

    private void validateStressCases(
            List<StressCase> stressCases, String stressField, List<StressCase> reportedCases, String reportedField) {
        var errors = new ArrayList<ValidationError>();
        errors.addAll(stress.caseErrors(stressCases, stressField));
        errors.addAll(stress.caseErrors(reportedCases, reportedField));
        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors);
        }
    }

    private static void throwIfPast(
            List<DecisionVariable> variables, Variant base, Function<Variant, PlanCalendar> calendars) {
        throwIfPast(variables, base, calendars, "variables");
    }

    private static void throwIfPast(
            List<DecisionVariable> variables, Variant base, Function<Variant, PlanCalendar> calendars, String field) {
        var errors = new ArrayList<ValidationError>();
        collectClosedChoices(variables, base, calendars, field, errors);
        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors);
        }
    }

    private static void collectClosedChoices(
            List<DecisionVariable> variables,
            Variant base,
            Function<Variant, PlanCalendar> calendars,
            String field,
            List<ValidationError> errors) {
        for (int i = 0; i < variables.size(); i++) {
            String prefix = field + "[" + i + "].";
            variables.get(i).closedChoices(base, calendars).forEach(e -> errors.add(e.withField(prefix + e.field())));
        }
    }

    private Function<Variant, PlanCalendar> calendars(PreparedPlans plans) {
        return variant -> projections.calendar(
                variant.plan(),
                RunInputs.builder().decisions(variant.decisions()).plans(plans).build());
    }

    @SuppressWarnings("ConstantValue")
    private static @Nullable ProjectionRequest sweptPlan(SweepRequest request) {
        return request.getOptimization() == null
                ? null
                : request.getOptimization().getPlan();
    }

    /** The request's plan, checked once where it comes in: its errors under its place in the request. */
    private void validatePlan(String prefix, ProjectionRequest plan) {
        try {
            projections.validate(plan);
        } catch (InvalidRequestException e) {
            throw e.under(prefix);
        }
    }

    private void start(SearchId id, SearchControl control, String field) {
        if (!searches.start(id, control)) {
            throw new InvalidRequestException(List.of(ValidationError.of(field, "is already running")));
        }
    }

    private static <T> T under(String prefix, Supplier<T> work) {
        try {
            return work.get();
        } catch (InvalidRequestException e) {
            throw e.under(prefix);
        }
    }

    /**
     * Each variable of the best changed alone, from the runs the search made: a run of the stress cases is all it
     * adds, and it can't change the best (a plan skipped them because one that passed ranked above it).
     */
    private static List<Sensitivity> sensitivity(
            List<DecisionVariable> variables,
            Trials trials,
            Trial best,
            Function<Trial, OptimizationResponse.Result> result) {
        var sensitivity = new ArrayList<Sensitivity>();
        for (int i = 0; i < variables.size(); i++) {
            var variable = variables.get(i);
            int at = i;
            trials.bestAlone(best, i).ifPresent(next -> {
                var change = next.amount().minus(best.amount());
                sensitivity.add(Sensitivity.builder()
                        .choice(variable.chosen(best.choices().get(at)))
                        .next(variable.chosen(next.choices().get(at)))
                        .result(result.apply(next))
                        .change(change)
                        .nearBest(!change.abs()
                                .toWorking()
                                .isGreaterThan(best.amount().abs().times(OptimizationResponse.NEAR_BEST)))
                        .build());
            });
        }
        return sensitivity;
    }

    private static OptimizationResponse.Result result(List<DecisionVariable> variables, Trial trial, Trial asGiven) {
        var choices = new ArrayList<DecisionVariable>();
        for (int i = 0; i < variables.size(); i++) {
            choices.add(variables.get(i).chosen(trial.choices().get(i)));
        }
        return OptimizationResponse.Result.builder()
                .choices(choices)
                .outcome(trial.outcome())
                .score(trial.score())
                .amount(trial.amount())
                .change(trial.amount().minus(asGiven.amount()))
                .changeRate(
                        asGiven.amount().isZero()
                                ? null
                                : trial.amount()
                                        .minus(asGiven.amount())
                                        .shareOf(asGiven.amount().abs()))
                .feasible(trial.feasible())
                .stressSkipped(trial.stressSkipped())
                .belowMinimumEstate(trial.belowMinimumEstate())
                .belowMinimumReserve(trial.belowMinimumReserve())
                .stressShortfalls(trial.stressShortfalls())
                .build();
    }

    private static void markCalendarCuts(
            PreparedPlans prepared, List<DecisionVariable> variables, PlanCalendar calendar) {
        var plan = calendar.normalized();
        var events = calendar.events();
        for (var variable : variables) {
            switch (variable) {
                case CppStartAge cpp -> {
                    var person = plan.getTaxpayer(cpp.getPersonId());
                    var baseStart = person.findCpp()
                            .flatMap(CppPension::findStarts)
                            .flatMap(d -> d.findDay(events))
                            .orElse(null);
                    markPensionCut(prepared, person.getBirthDate(), cpp.getAges(), baseStart);
                }
                case OasStartAge oas -> {
                    var person = plan.getTaxpayer(oas.getPersonId());
                    var baseStart = person.findOas()
                            .flatMap(OasPension::findStarts)
                            .flatMap(d -> d.findDay(events))
                            .orElse(null);
                    markPensionCut(prepared, person.getBirthDate(), oas.getAges(), baseStart);
                }
                case RetirementDate retirement -> {
                    var person = plan.getTaxpayer(retirement.getPersonId());
                    prepared.markRetirementCalendarCut(
                            Year.from(person.getRetirementDate().minusDays(1)));
                    for (var date : retirement.getDates()) {
                        prepared.markRetirementCalendarCut(Year.from(date.minusDays(1)));
                    }
                }
                default -> {}
            }
        }
    }

    private static void markPensionCut(
            PreparedPlans prepared, LocalDate birthDate, List<Integer> ages, @Nullable LocalDate baseStart) {
        for (int age : ages) {
            prepared.markPensionCalendarCut(Year.from(birthDate.plusYears(age).minusDays(1)));
        }
        if (baseStart != null) {
            prepared.markPensionCalendarCut(Year.from(baseStart.minusDays(1)));
        }
    }
}
