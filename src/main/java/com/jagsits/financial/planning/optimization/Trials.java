package com.jagsits.financial.planning.optimization;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Futures;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.ReadsTheAmount;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.planning.optimization.DecisionVariable.Variant;
import com.jagsits.financial.planning.projection.PreparedPlans;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.RunInputs.EstateObjective;
import com.jagsits.financial.planning.simulation.StressEngine;
import com.jagsits.financial.planning.stress.StressCase;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntSupplier;
import java.util.stream.IntStream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;
import org.springframework.core.task.AsyncTaskExecutor;

/**
 * A search's runs: each set of choices run once, as its goal runs a candidate (Goal.runs), those asked for together in
 * parallel; a feasible one then under each stress case, unless one that passed them ranks above it.
 */
final class Trials {

    private static final int CORES = Runtime.getRuntime().availableProcessors();

    private final AsyncTaskExecutor parallelRuns;
    private final List<DecisionVariable> variables;
    private final Variant base;
    private final Goal goal;
    private final ExtraSpending.From spendingFrom;
    private final SearchControl control;

    private final Evaluation evaluation;
    private final CandidateRun candidates;
    private final SharedRuns shared;
    private final Map<List<Integer>, Trial> runs = new ConcurrentHashMap<>();

    /**
     * Cache shared across goals in a single optimization request: runs with the same {@code (choices, estateObjective)}
     * reuse the exact same projection (and stressed) outcome, while different estate objectives still share prepared
     * plans.
     */
    static final class SharedRuns {
        final Map<RunKey, Evaluation.Run> alone = new ConcurrentHashMap<>();
        final Map<RunKey, Evaluation.Run> stressed = new ConcurrentHashMap<>();
        final Map<List<Integer>, Variant> plansCache = new ConcurrentHashMap<>();
    }

    @Builder(toBuilder = true)
    record RunKey(List<Integer> choices, EstateObjective estateObjective) {

        RunKey {
            choices = List.copyOf(choices);
            requireNonNull(estateObjective);
        }
    }

    /**
     * {@code minimumEstate}: the least after-tax estate (real) a feasible plan leaves, none: any;
     * {@code minimumReserve}: the least the household keeps where it can draw it without tax, every year end (real),
     * none: any; {@code prepared}: what its runs of a plan share, so a variant's runs with other decisions prepare it
     * once; {@code law}: what every run's law changes start from (a law sweep's point).
     */
    Trials(
            ProjectionEngine projections,
            StressEngine stress,
            AsyncTaskExecutor parallelRuns,
            List<DecisionVariable> variables,
            Variant base,
            Goal goal,
            List<StressCase> stressCases,
            ExtraSpending.From spendingFrom,
            @Nullable Money minimumEstate,
            @Nullable Money minimumReserve,
            SearchControl control,
            PreparedPlans prepared,
            LawChanges law,
            SharedRuns shared) {
        this.parallelRuns = parallelRuns;
        this.variables = variables;
        this.base = base;
        this.goal = goal;
        this.spendingFrom = spendingFrom;
        this.control = control;
        this.shared = shared;
        if (variables.stream().anyMatch(v -> v instanceof PensionSplitShare)) {
            prepared.markPensionSplitVaried();
        }
        this.evaluation = new Evaluation(
                projections,
                stress,
                parallelRuns,
                stressCases,
                minimumEstate,
                minimumReserve,
                control,
                plan(),
                prepared,
                law,
                goal.estateObjective());
        this.candidates = goal.runs(evaluation, spendingFrom);
    }

    List<Integer> plan() {
        return variables.stream().map(_ -> 0).toList();
    }

    Optional<Trial> find(List<Integer> choices) {
        return Optional.ofNullable(runs.get(effective(choices)));
    }

    Trial run(List<Integer> choices) {
        var trial = projected(effective(choices), () -> CORES);
        var result = trial.stressSkipped() ? stressed(trial) : trial;
        candidates.observed(result);
        return result;
    }

    /**
     * The best of them (Trial.bestFirst): each projected in parallel, then run under the stress cases best first
     * until one passes. Stress cases never change a score, only whether a plan is feasible, and a feasible plan ranks
     * above every other, so those ranked below it can't be the best and skip them.
     */
    Trial best(Collection<List<Integer>> candidates) {
        var distinct = candidates.stream().map(this::effective).distinct().toList();
        var cached = new ArrayList<Trial>(distinct.size());
        var uncached = new ArrayList<List<Integer>>(distinct.size());
        for (var c : distinct) {
            var known = runs.get(c);
            if (known != null) {
                cached.add(known);
            } else {
                uncached.add(c);
            }
        }
        var projected = new ArrayList<Trial>(distinct.size());
        projected.addAll(cached);
        if (!uncached.isEmpty()) {
            var remaining = new AtomicInteger(uncached.size());
            IntSupplier lanes = () -> Math.max(1, CORES / Math.max(1, remaining.get()));
            projected.addAll(Futures.joinAll(uncached.stream()
                    .map(c -> parallelRuns.submitCompletable(() -> {
                        try {
                            return projected(c, lanes);
                        } finally {
                            remaining.decrementAndGet();
                        }
                    }))
                    .toList()));
        }
        var best = firstPassing(projected).orElseThrow();
        this.candidates.observed(best);
        return best;
    }

    /** Whether {@code choices} rank above {@code than}, as {@link #best} ranks them: not where they make one plan. */
    boolean ranksAbove(List<Integer> choices, List<Integer> than) {
        var own = effective(choices);
        return !own.equals(effective(than))
                && best(List.of(choices, than)).choices().equals(own);
    }

    /**
     * The best of the runs so far that make another plan by variable {@code i} alone, the others as {@code best} has
     * them, run under the stress cases best first until one passes, as {@link #best} does; none when the search made
     * none.
     */
    Optional<Trial> bestAlone(Trial best, int i) {
        return firstPassing(runs.values().stream()
                .filter(t -> !t.choices().get(i).equals(best.choices().get(i))
                        && IntStream.range(0, variables.size())
                                .allMatch(j -> j == i
                                        || t.choices()
                                                .get(j)
                                                .equals(best.choices().get(j))))
                .toList());
    }

    List<Trial> ranked() {
        return runs.values().stream().sorted(Trial.bestFirst(goal)).toList();
    }

    @ReadsTheAmount("a search variable: the trial's extra spending, as the variant takes it")
    StressEngine.CaseOutcomes underStress(Trial trial, List<StressCase> cases) {
        var variant = ExtraSpending.added(
                variant(trial.choices()), trial.extraSpending().amount(), spendingFrom);
        return evaluation.outcomes(variant, trial.outcome(), cases);
    }

    /**
     * The best of these runs: each run under the stress cases best first (Trial.stressFirst) until one passes; when
     * none does, each was, and the best as they ran.
     */
    private Optional<Trial> firstPassing(List<Trial> trials) {
        for (var trial : trials.stream().sorted(Trial.stressFirst(goal)).toList()) {
            var run = trial.stressSkipped() ? stressed(trial) : trial;
            if (run.feasible()) {
                return Optional.of(run);
            }
        }
        return trials.stream().map(t -> getRequired(runs, t.choices())).min(Trial.bestFirst(goal));
    }

    /**
     * The choices as they act (DecisionVariable.effective): one that changes nothing in the variant is the plan's own,
     * so choices that make the same plan share a run.
     */
    List<Integer> effective(List<Integer> choices) {
        var variant = variant(choices);
        var effective = new ArrayList<Integer>(choices.size());
        for (int i = 0; i < variables.size(); i++) {
            effective.add(variables.get(i).effective(variant, choices.get(i)));
        }
        return List.copyOf(effective);
    }

    private Trial projected(List<Integer> choices, IntSupplier lanes) {
        var key = List.copyOf(choices);
        var known = runs.get(key);
        if (known != null) {
            return known;
        }
        evaluation.checkStopped(key);
        Trial trial;
        boolean newlyProjected = true;
        if (goal != Goal.HIGHEST_SPENDING) {
            var runKey = RunKey.builder()
                    .choices(key)
                    .estateObjective(goal.estateObjective())
                    .build();
            var cachedRun = shared.alone.get(runKey);
            if (cachedRun != null) {
                trial = cachedRun.trial(goal, key, Money.ZERO, TablesUsed.NONE);
                newlyProjected = false;
            } else {
                var freshRun = evaluation.alone(variant(key));
                var racedRun = shared.alone.putIfAbsent(runKey, freshRun);
                var used = racedRun == null ? freshRun : racedRun;
                newlyProjected = racedRun == null;
                trial = used.trial(goal, key, Money.ZERO, TablesUsed.NONE);
            }
        } else {
            // Not computeIfAbsent, which holds its bin's lock while it projects: a batch's choices differ, so none is
            // projected twice.
            trial = candidates.run(key, variant(key), lanes);
        }
        var raced = runs.putIfAbsent(key, trial);
        if (raced == null && newlyProjected) {
            control.counted();
        }
        return raced == null ? trial : raced;
    }

    private Trial stressed(Trial trial) {
        Trial completed;
        if (goal != Goal.HIGHEST_SPENDING) {
            var runKey = RunKey.builder()
                    .choices(trial.choices())
                    .estateObjective(goal.estateObjective())
                    .build();
            var cached = shared.stressed.get(runKey);
            if (cached != null) {
                completed = cached.trial(goal, trial.choices(), Money.ZERO, TablesUsed.NONE);
            } else {
                var fresh = evaluation.underStress(trial.choices(), variant(trial.choices()), trial.outcome());
                var raced = shared.stressed.putIfAbsent(runKey, fresh);
                completed = (raced == null ? fresh : raced).trial(goal, trial.choices(), Money.ZERO, TablesUsed.NONE);
            }
        } else {
            completed = evaluation
                    .underStress(trial.choices(), variant(trial.choices()), trial.outcome())
                    .trial(goal, trial.choices(), Money.ZERO, TablesUsed.NONE);
        }
        runs.put(completed.choices(), completed);
        return completed;
    }

    private Variant variant(List<Integer> choices) {
        var planChoices = new ArrayList<Integer>(choices.size());
        for (int i = 0; i < variables.size(); i++) {
            planChoices.add(variables.get(i).changesPlan() ? choices.get(i) : 0);
        }
        var variant = shared.plansCache.computeIfAbsent(planChoices, c -> {
            var changed = base;
            for (int i = 0; i < variables.size(); i++) {
                changed = variables.get(i).apply(changed, c.get(i));
            }
            return changed;
        });
        for (int i = 0; i < variables.size(); i++) {
            if (!variables.get(i).changesPlan()) {
                variant = variables.get(i).apply(variant, choices.get(i));
            }
        }
        return variant;
    }
}
