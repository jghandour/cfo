package com.jagsits.financial.planning.simulation;

import static java.util.Comparator.comparing;
import static java.util.Comparator.reverseOrder;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Futures;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.planning.common.NominalAndReal;
import com.jagsits.financial.planning.projection.*;
import com.jagsits.financial.planning.projection.ProjectionComparator.ProjectionComparison;
import com.jagsits.financial.planning.projection.ProjectionEngine.ProjectionResponse;
import com.jagsits.financial.planning.stress.HistoricalCase;
import com.jagsits.financial.planning.stress.PresetCase;
import com.jagsits.financial.planning.stress.StressCase;
import com.jagsits.financial.planning.stress.StressPreset;
import jakarta.validation.Validator;
import java.time.Year;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Semaphore;
import java.util.function.Function;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.core.task.AsyncTaskExecutor;

@RequiredArgsConstructor
class DefaultStressEngine implements StressEngine {

    private final Validator validator;
    private final ProjectionEngine projections;
    private final ProjectionComparator comparator;
    private final CaseRuns.References references;
    private final String engineVersion;
    private final AsyncTaskExecutor parallelRuns;

    /**
     * The runs projecting at once, across requests: one a core. Each holds its year's books, lots and calculator answers
     * while it projects, so started all at once (the executor's virtual threads are unbounded) a plan's hundreds of runs
     * held them together and filled the heap. A run waits for a permit before it projects, not while it holds one, so
     * the runs a projection starts itself (on the same executor) never wait on it.
     */
    private final Semaphore projecting = new Semaphore(Runtime.getRuntime().availableProcessors());

    @Override
    public StressResponse stress(StressRequest request) {
        InvalidRequestException.throwIfInvalid(validator, request);
        var plan = request.getPlan();
        try {
            projections.validate(plan);
        } catch (InvalidRequestException e) {
            throw e.under("plan.");
        }
        // The cases' runs of the plan share its normalizing (all but a death's) and preparing (a case of the law's).
        var plans = PreparedPlans.shared();
        var startYear = Year.from(planCalendar(plan, plans).startDate());
        var cases = request.getCases().isEmpty()
                ? Arrays.stream(StressPreset.values())
                        .<StressCase>map(PresetCase::of)
                        .toList()
                : request.getCases();
        throwIfInvalidCases(cases, "cases");
        var asGivenFuture = parallelRuns.submitCompletable(() -> oneAtATimeACore(() -> planOutcome(plan, plans)));
        var submitted = cases.stream()
                .distinct()
                .map(c -> CaseRuns.of(c, references, plan.getTaxpayers(), startYear).stream()
                        .map(run -> parallelRuns.submitCompletable(() -> Projected.builder()
                                .run(run)
                                .outcome(oneAtATimeACore(() -> projections.outcome(
                                        plan,
                                        run.inputs().toBuilder().plans(plans).build())))
                                .build()))
                        .toList())
                .toList();
        var asGiven = Futures.join(asGivenFuture);
        var byCase = submitted.stream().map(Futures::joinAll).toList();
        var rows = byCase.stream()
                .flatMap(caseRuns -> rows(caseRuns, asGiven).stream())
                .toList();
        var tables = byCase.stream()
                .flatMap(List::stream)
                .map(r -> r.run().run().tables().plus(r.outcome().tables()))
                .collect(TablesUsed.summing());
        return StressResponse.builder()
                .engine(Engine.of(engineVersion, tables.plus(asGiven.tables())))
                .plan(outcome(asGiven, null))
                .cases(rows)
                .summary(StressResponse.Summary.of(rows))
                .build();
    }

    @Override
    public ProjectionResponse project(ProjectRequest request) {
        var plans = PreparedPlans.shared();
        var selected = selectRun(request, plans);
        return projections.project(
                request.getPlan(), selected.inputs().toBuilder().plans(plans).build(), false);
    }

    @Override
    public ProjectionComparison compare(ProjectRequest request) {
        var plans = PreparedPlans.shared();
        var selected = selectRun(request, plans);
        var plan = request.getPlan();
        var baselineFuture = parallelRuns.submitCompletable(() -> oneAtATimeACore(
                () -> projections.project(plan, RunInputs.builder().plans(plans).build(), false)));
        var stressedFuture = parallelRuns.submitCompletable(() -> oneAtATimeACore(() -> projections.project(
                plan, selected.inputs().toBuilder().plans(plans).build(), false)));
        try {
            return comparator.compare(Futures.join(baselineFuture), Futures.join(stressedFuture));
        } catch (RuntimeException e) {
            baselineFuture.cancel(true);
            stressedFuture.cancel(true);
            throw e;
        }
    }

    private CaseRun selectRun(ProjectRequest request, PreparedPlans plans) {
        InvalidRequestException.throwIfInvalid(validator, request);
        var plan = request.getPlan();
        try {
            projections.validate(plan);
        } catch (InvalidRequestException e) {
            throw e.under("plan.");
        }
        var startYear = Year.from(planCalendar(plan, plans).startDate());
        var errors = caseErrors(List.of(request.getStressCase()), "stressCase");
        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors.stream()
                    .map(err -> err.withField(err.field().replace("stressCase[0]", "stressCase")))
                    .toList());
        }
        var runs = CaseRuns.of(request.getStressCase(), references, plan.getTaxpayers(), startYear);
        var matched = runs.stream()
                .filter(r ->
                        request.getPersonId() == null || Objects.equals(r.run().personId(), request.getPersonId()))
                .filter(r ->
                        request.getStartYear() == null || Objects.equals(r.run().startYear(), request.getStartYear()))
                .toList();
        if (matched.isEmpty()) {
            String field = request.getStartYear() != null
                    ? "startYear"
                    : request.getPersonId() != null ? "personId" : "stressCase";
            throw new InvalidRequestException(List.of(ValidationError.of(field, "no matching stress run")));
        }
        return matched.getFirst();
    }

    @Override
    public CaseOutcomes outcomes(
            ProjectionRequest plan,
            Year startYear,
            List<StressCase> cases,
            ProjectionOutcome against,
            Function<RunInputs, ProjectionOutcome> project) {
        throwIfInvalidCases(cases, "cases");
        var submitted = cases.stream()
                .distinct()
                .map(c -> CaseRuns.of(c, references, plan.getTaxpayers(), startYear).stream()
                        .map(run -> parallelRuns.submitCompletable(() -> Projected.builder()
                                .run(run)
                                .outcome(oneAtATimeACore(() -> project.apply(run.inputs())))
                                .build()))
                        .toList())
                .toList();
        var byCase = submitted.stream().map(runs -> Futures.joinAll(runs)).toList();
        var rows = byCase.stream()
                .flatMap(caseRuns -> rows(caseRuns, against).stream())
                .toList();
        return CaseOutcomes.builder()
                .cases(rows)
                .summary(StressResponse.Summary.of(rows))
                .tables(byCase.stream()
                        .flatMap(List::stream)
                        .map(r -> r.run().run().tables().plus(r.outcome().tables()))
                        .collect(TablesUsed.summing()))
                .build();
    }

    private <T> T oneAtATimeACore(java.util.function.Supplier<T> projection) {
        projecting.acquireUninterruptibly();
        try {
            return projection.get();
        } finally {
            projecting.release();
        }
    }

    @Builder(toBuilder = true)
    private record Projected(CaseRun run, ProjectionOutcome outcome) {
        Projected {
            requireNonNull(run);
            requireNonNull(outcome);
        }

        Optional<Year> findStartYear() {
            return Optional.ofNullable(run.run().startYear());
        }

        Year getStartYear() {
            return findStartYear().orElseThrow(() -> new IllegalStateException("Not a run of the market's history"));
        }
    }

    private static List<StressResponse.Case> rows(List<Projected> runs, ProjectionOutcome plan) {
        if (runs.isEmpty() || runs.getFirst().findStartYear().isEmpty()) {
            return runs.stream()
                    .map(r -> StressResponse.Case.builder()
                            .stressCase(r.run().stressCase())
                            .personId(r.run().run().personId())
                            .applies(r.run().run().applies())
                            .outcome(outcome(r.outcome(), plan))
                            .build())
                    .toList();
        }
        var shortRuns = runs.stream()
                .filter(r -> r.outcome().findFirstFailureYear().isPresent())
                .toList();
        var worst = shortRuns.isEmpty()
                ? runs.stream()
                        .min(comparing(
                                (Projected r) -> toHeirs(r.outcome().end().real())))
                        .orElseThrow()
                : shortRuns.stream()
                        .max(comparing((Projected r) ->
                                        r.outcome().totals().real().shortfall())
                                .thenComparing(
                                        (Projected r) ->
                                                toHeirs(r.outcome().end().real()),
                                        reverseOrder()))
                        .orElseThrow();
        return List.of(StressResponse.Case.builder()
                .stressCase(worst.run().stressCase())
                .applies(true)
                .outcome(outcome(worst.outcome(), plan))
                .history(StressResponse.History.builder()
                        .startYears(runs.size())
                        .shortStarts(shortRuns.stream()
                                .map(r -> StressResponse.ShortStart.builder()
                                        .startYear(r.getStartYear())
                                        .firstShortfallYear(r.outcome()
                                                .findFirstFailureYear()
                                                .orElseThrow())
                                        .build())
                                .toList())
                        .worstStartYear(worst.getStartYear())
                        .build())
                .build());
    }

    @Override
    public List<ValidationError> caseErrors(List<StressCase> cases, String field) {
        var validYears = references.history().startYears();
        var errors = new ArrayList<ValidationError>();
        for (int i = 0; i < cases.size(); i++) {
            if (cases.get(i) instanceof HistoricalCase h
                    && h.getStartYear() != null
                    && !validYears.contains(h.getStartYear())) {
                errors.add(ValidationError.of(field + "[" + i + "].startYear", "is not in the market history"));
            }
        }
        return errors;
    }

    private void throwIfInvalidCases(List<StressCase> cases, String field) {
        var errors = caseErrors(cases, field);
        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors);
        }
    }

    @Override
    public List<CaseRun> runs(ProjectionRequest plan, Year startYear, List<StressCase> cases) {
        throwIfInvalidCases(cases, "cases");
        return cases.stream()
                .distinct()
                .flatMap(c -> CaseRuns.of(c, references, plan.getTaxpayers(), startYear).stream())
                .toList();
    }

    @Override
    public PresetsResponse presets() {
        return PresetsResponse.builder()
                .presets(Arrays.stream(StressPreset.values())
                        .map(preset -> Preset.builder()
                                .preset(preset)
                                .stressCase(references.presets().file().get(preset))
                                .build())
                        .toList())
                .build();
    }

    private ProjectionEngine.PlanCalendar planCalendar(ProjectionRequest plan, PreparedPlans plans) {
        try {
            return projections.calendar(plan, RunInputs.builder().plans(plans).build());
        } catch (InvalidRequestException e) {
            throw e.under("plan.");
        }
    }

    private ProjectionOutcome planOutcome(ProjectionRequest plan, PreparedPlans plans) {
        try {
            return projections.outcome(plan, RunInputs.builder().plans(plans).build());
        } catch (InvalidRequestException e) {
            throw e.under("plan.");
        }
    }

    private static StressOutcome outcome(ProjectionOutcome run, @Nullable ProjectionOutcome plan) {
        Year firstFailure = run.findFirstFailureYear().orElse(null);
        return StressOutcome.builder()
                .firstShortfallYear(firstFailure)
                .firstHouseholdShortfallYear(run.firstShortfallYear())
                .firstCorporateShortfallYear(run.firstCorporateShortfallYear())
                .unsettled(run.unsettled())
                .lastYear(run.lastYear())
                .funded(firstFailure == null)
                .lowestReserve(run.lowestReserve())
                .amounts(NominalAndReal.<StressOutcome.Amounts>builder()
                        .nominal(amounts(
                                run.totals().nominal(),
                                run.end().nominal(),
                                plan == null ? null : plan.end().nominal()))
                        .real(amounts(
                                run.totals().real(),
                                run.end().real(),
                                plan == null ? null : plan.end().real()))
                        .build())
                .build();
    }

    private static StressOutcome.Amounts amounts(FlowAmounts totals, NetWorth end, @Nullable NetWorth plan) {
        Money toHeirs = toHeirs(end);
        return StressOutcome.Amounts.builder()
                .shortfall(totals.shortfall())
                .toHeirs(toHeirs)
                .toHeirsChange(plan == null ? Money.ZERO : toHeirs.minus(toHeirs(plan)))
                .build();
    }

    private static Money toHeirs(NetWorth end) {
        return requireNonNull(end.toHeirs(), "the end of the plan has one");
    }
}
