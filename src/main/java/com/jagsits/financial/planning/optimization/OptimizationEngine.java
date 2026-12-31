package com.jagsits.financial.planning.optimization;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.SearchId;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.optimization.validation.KnownDecisionReferences;
import com.jagsits.financial.planning.projection.ProjectionComparator.ProjectionComparison;
import com.jagsits.financial.planning.projection.ProjectionEngine.ProjectionResponse;
import com.jagsits.financial.planning.projection.ProjectionOutcome;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.simulation.KnownCasePeople;
import com.jagsits.financial.planning.simulation.StressEngine.CaseOutcomes;
import com.jagsits.financial.planning.stress.StressCase;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigInteger;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

public interface OptimizationEngine {

    /**
     * The plan as given, the best found and every other plan tried.
     *
     * @throws InvalidRequestException if the request or its plan breaks any constraint, or a variable offers a choice
     *                                 the plan's start has already made
     */
    OptimizationResponse optimize(OptimizationRequest request);

    /**
     * Every decision a search can vary in the plan, each with every value it can take there but the plan's own (which a
     * search always tries): what a page offers.
     *
     * @throws InvalidRequestException if the plan breaks any constraint (its errors under plan)
     */
    OptionsResponse options(OptionsRequest request);

    /**
     * How large the search would be, without running it: what a page shows before it's run.
     *
     * @throws InvalidRequestException if the request breaks any constraint (not checked: its plan, and choices its
     *                                 start has already made)
     */
    SizeResponse size(OptimizationRequest request);

    /**
     * The search run again for each rate of one assumption, the rest of the plan as given: how its best (and the plan
     * as given) fare if the assumption is wrong.
     *
     * @throws InvalidRequestException if the request breaks any constraint (the search's under optimization)
     */
    SweepResponse sweep(SweepRequest request);

    /**
     * One candidate's choices projected in full, returning the same year-by-year response as a baseline projection.
     *
     * @throws InvalidRequestException if the request, its plan, or its choices break any constraint
     */
    ProjectionResponse project(ChoicesRequest request);

    /**
     * Two sets of optimizer choices on a plan compared side by side (empty baselineChoices compares against the plan
     * as given), returning nominal and real deltas across KPIs, estates, and aligned calendar years.
     *
     * @throws InvalidRequestException if the request, its plan, or either choice set breaks any constraint
     */
    ProjectionComparison compare(CompareChoicesRequest request);

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @KnownDecisionReferences
    class ChoicesRequest implements KnownDecisionReferences.Decided {

        @NotNull
        ProjectionRequest plan;

        @Builder.Default
        List<@NotNull @Valid DecisionVariable> choices = List.of();

        @Override
        public Map<String, List<DecisionVariable>> decisionVariablesByField() {
            return Map.of("choices", choices);
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @KnownDecisionReferences
    class CompareChoicesRequest implements KnownDecisionReferences.Decided {

        @NotNull
        ProjectionRequest plan;

        /** Choices for Plan A (empty uses the plan as given). */
        @Builder.Default
        List<@NotNull @Valid DecisionVariable> baselineChoices = List.of();

        /** Choices for Plan B (empty uses the plan as given). */
        @Builder.Default
        List<@NotNull @Valid DecisionVariable> comparisonChoices = List.of();

        @Override
        public Map<String, List<DecisionVariable>> decisionVariablesByField() {
            return Map.of("baselineChoices", baselineChoices, "comparisonChoices", comparisonChoices);
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class OptionsRequest {

        @NotNull
        ProjectionRequest plan;
    }

    /**
     * What a search can vary in the plan, and the rates a sweep offers.
     *
     * @param startDate the plan's (today when it leaves it out): a retirement date on it is retiring now
     * @param variables each taxpayer's retirement date and CPP and OAS start ages (those the plan's start leaves open;
     *                  none once retired or in pay), the drawdown's split (two taxpayers or more), each spouse's
     *                  pension split shares, each corporation's funding dividend types and estate freeze, each
     *                  dividend income from a corporation in the plan's amount and end, and each life insurance
     *                  policy (without it)
     * @param sweeps    the rates a sweep offers for each assumption, the plan's own among them, and the changes of the
     *                  tax rules a law sweep offers (the presets' and the plan's own)
     */
    @Builder(toBuilder = true)
    record OptionsResponse(LocalDate startDate, List<Offer> variables, List<Sweep> sweeps, List<Warning> warnings)
            implements Warned<OptionsResponse> {

        @Override
        public OptionsResponse withAmountsTaken(List<Warning> taken) {
            return toBuilder().warnings(Warned.plus(warnings, taken)).build();
        }

        public static OptionsResponseBuilder builder() {
            return new OptionsResponseBuilder().warnings(List.of());
        }

        public OptionsResponse {
            warnings = List.copyOf(warnings);
            requireNonNull(startDate);
            variables = List.copyOf(variables);
            sweeps = List.copyOf(sweeps);
        }

        /**
         * A decision the plan offers.
         *
         * @param values what a search can try in the plan's place
         * @param own    the plan's own, as a result reports a choice (each list its one value); empty where the plan
         *               leaves it to a rule (a pension split's share), has none (no freeze), or dates it by an event
         *               (a freeze at a retirement)
         * @param ownAt  where the plan's own goes among values that have an order (ages, dates, amounts): how many
         *               come before it; none for values without one, or without the plan's own
         */
        @Builder(toBuilder = true)
        record Offer(
                DecisionVariable values,
                DecisionVariable own,
                @Nullable Integer ownAt) {

            public Offer {
                requireNonNull(values);
                requireNonNull(own);
            }

            static <T extends Comparable<? super T>> int place(List<T> values, T own) {
                return (int) values.stream()
                        .filter(value -> value.compareTo(own) < 0)
                        .count();
            }
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @KnownDecisionReferences
    @KnownCasePeople
    class OptimizationRequest implements KnownCasePeople.Stressed, KnownDecisionReferences.Decided {

        @NotNull
        ProjectionRequest plan;

        /**
         * None: the plan as given, judged by the goal (the most it can spend, say).
         */
        @Builder.Default
        List<@NotNull @Valid DecisionVariable> variables = List.of();

        @Override
        public Map<String, List<DecisionVariable>> decisionVariablesByField() {
            return Map.of("variables", variables);
        }

        @NotNull
        @Builder.Default
        Goal goal = Goal.MOST_TO_ESTATE;

        /**
         * Goals to optimize together (one or more). When empty, goal alone is used.
         */
        @Builder.Default
        List<@NotNull Goal> goals = List.of();

        /**
         * Distinct goals this request searches for: goals when given, otherwise goal alone.
         */
        public List<Goal> effectiveGoals() {
            return goals.isEmpty() ? List.of(goal) : goals.stream().distinct().toList();
        }

        /**
         * A plan is feasible only if it's also funded to the end under each: presets, or cases of its own.
         */
        @Builder.Default
        List<@NotNull @Valid StressCase> stressCases = List.of();

        /**
         * The best plan is also run under each, held to them or not (bestUnderStress): what it comes to there.
         */
        @Builder.Default
        List<@NotNull @Valid StressCase> reportedStressCases = List.of();

        @Override
        public Map<String, List<StressCase>> stressCasesByField() {
            return Map.of("stressCases", stressCases, "reportedStressCases", reportedStressCases);
        }

        /**
         * Where a search too large for every combination starts: the plan as given, and this many less one random
         * choices (the same each time); more finds a better plan where the variables interact, at that many times the
         * runs. Empty: chosen automatically (1 when named strategy starts are present or fewer than 4 variables, else
         * 3).
         */
        @Min(1)
        @Max(10)
        @Nullable
        Integer starts;

        /**
         * HIGHEST_SPENDING: when the extra spending starts.
         */
        @NotNull
        @Builder.Default
        ExtraSpending.From extraSpendingFrom = ExtraSpending.From.RETIREMENT;

        /**
         * A plan is feasible only if it also leaves at least this after-tax estate, in real (startDate) dollars; empty:
         * any.
         */
        @PositiveOrZero
        @Nullable
        @Given
        Money minimumEstate;

        /**
         * A plan is feasible only if it also keeps at least this, in real (startDate) dollars, at every year end in the
         * household's accounts it can draw without tax (cash, TFSAs, non-registered): a reserve; empty: none.
         */
        @PositiveOrZero
        @Nullable
        @Given
        Money minimumReserve;

        /**
         * Names the search so its caller can ask how far it's got and stop it (…/searches/{id}); empty: neither.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        SearchId searchId;

        public Optional<SearchId> findSearchId() {
            return Optional.ofNullable(searchId);
        }
    }

    /**
     * How many plans a search projects.
     *
     * @param combinations     every combination of the variables' choices, each one's own among them
     * @param everyCombination whether the search tries each (few enough), else it changes one variable at a time
     * @param mostRuns         the most plans it projects, which a search one variable at a time rarely nears; their
     *                         runs under the stress cases and the highest spending's guesses aren't counted
     */
    @Builder(toBuilder = true)
    record SizeResponse(BigInteger combinations, boolean everyCombination, long mostRuns, List<Warning> warnings)
            implements Warned<SizeResponse> {

        @Override
        public SizeResponse withAmountsTaken(List<Warning> taken) {
            return toBuilder().warnings(Warned.plus(warnings, taken)).build();
        }

        public static SizeResponseBuilder builder() {
            return new SizeResponseBuilder().warnings(List.of());
        }

        public SizeResponse {
            warnings = List.copyOf(warnings);
            requireNonNull(combinations);
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class SweepRequest {

        @NotNull
        @Valid
        OptimizationRequest optimization;

        @NotNull
        @Valid
        Sweep sweep;
    }

    /** What a sweep varies: an assumption's rate, or the law. */
    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
    @JsonSubTypes({
        @JsonSubTypes.Type(value = AssumptionSweep.class, name = "ASSUMPTION"),
        @JsonSubTypes.Type(value = LawSweep.class, name = "LAW")
    })
    sealed interface Sweep permits AssumptionSweep, LawSweep {

        enum Assumption {

            /**
             * Investment accounts' and corporations' investments without a return of their own.
             */
            ANNUAL_RETURN_RATE {
                @Override
                @Nullable
                Rate of(Assumptions assumptions) {
                    return assumptions.getAnnualReturnRate();
                }

                @Override
                Assumptions with(Assumptions assumptions, Rate rate) {
                    return assumptions.withAnnualReturnRate(rate);
                }

                @Override
                String min() {
                    return "-0.5";
                }

                @Override
                String max() {
                    return "0.5";
                }
            },

            /**
             * And what follows it when the plan leaves it empty: wage growth, shelter costs and indexation.
             */
            INFLATION_RATE {
                @Override
                Rate of(Assumptions assumptions) {
                    return assumptions.getInflationRate();
                }

                @Override
                Assumptions with(Assumptions assumptions, Rate rate) {
                    return assumptions.withInflationRate(rate);
                }

                @Override
                String min() {
                    return "-0.1";
                }

                @Override
                String max() {
                    return "0.2";
                }
            },

            /**
             * What the YMPE, the RRSP dollar limit and amounts growing with wages follow; the plan's own only when it
             * sets one (left empty, it's inflation plus the guidelines' spread).
             */
            WAGE_GROWTH_RATE {
                @Override
                @Nullable
                Rate of(Assumptions assumptions) {
                    return assumptions.findWageGrowthRate().orElse(null);
                }

                @Override
                Assumptions with(Assumptions assumptions, Rate rate) {
                    return assumptions.withWageGrowthRate(rate);
                }

                @Override
                String min() {
                    return "-0.1";
                }

                @Override
                String max() {
                    return "0.2";
                }
            },

            /** Bank prime lending rate, governing debts configured with a primeSpreadRate. */
            PRIME_RATE {
                @Override
                @Nullable
                Rate of(Assumptions assumptions) {
                    return assumptions.findPrimeRate().orElse(null);
                }

                @Override
                Assumptions with(Assumptions assumptions, Rate rate) {
                    return assumptions.withPrimeRate(rate);
                }

                @Override
                String min() {
                    return "0";
                }

                @Override
                String max() {
                    return "0.5";
                }
            };

            abstract @Nullable Rate of(Assumptions assumptions);

            abstract Assumptions with(Assumptions assumptions, Rate rate);

            abstract String min();

            abstract String max();
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @ValidSweepRates
    class AssumptionSweep implements Sweep {

        @NotNull
        Assumption assumption;

        @NotEmpty
        @Builder.Default
        @Given
        List<@NotNull @DecimalMin("-0.5") @DecimalMax("0.5") Rate> rates = List.of();
    }

    /**
     * The search under each change of the tax rules, and under the law as written (always the first point): its
     * {@code cases} each a stress case that changes the tax rules alone (TAX_RULES, or a preset that does).
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class LawSweep implements Sweep {

        @NotEmpty
        @Builder.Default
        List<@NotNull @Valid StressCase> cases = List.of();
    }

    /**
     * Each rate's search, in the order asked for.
     *
     * @param engine  the reference tables every run read
     * @param sweep   as asked for
     * @param stopped its caller stopped it: the points searched by then, the last one's best so far
     */
    @Builder(toBuilder = true)
    record SweepResponse(Engine engine, Sweep sweep, List<Point> points, boolean stopped, List<Warning> warnings)
            implements Warned<SweepResponse> {

        @Override
        public SweepResponse withAmountsTaken(List<Warning> taken) {
            return toBuilder().warnings(Warned.plus(warnings, taken)).build();
        }

        public static SweepResponseBuilder builder() {
            return new SweepResponseBuilder().warnings(List.of());
        }

        public SweepResponse {
            warnings = List.copyOf(warnings);
            requireNonNull(engine);
            requireNonNull(sweep);
            points = List.copyOf(points);
        }

        /**
         * One point's search.
         *
         * @param rate      an assumption sweep's
         * @param lawChange a law sweep's, as asked for; none for the law as written
         * @param asGiven   the plan's own rate, or the law as written
         */
        @Builder(toBuilder = true)
        public record Point(
                @Planner @Nullable Rate rate,
                @Nullable StressCase lawChange,
                boolean asGiven,
                OptimizationResponse.Result plan,
                OptimizationResponse.Result best,
                int runs) {

            public Point {
                requireNonNull(plan);
                requireNonNull(best);
            }
        }
    }

    /**
     * The plan as given, the best plan found and the rest tried, each with its outcome.
     *
     * @param engine    the reference tables every run read
     * @param bestUnderStress the best plan under each of the request's reportedStressCases, against its own outcome;
     *                        none without them
     * @param runnersUp every other plan the search tried, best first (as the best was chosen); not the plan as given
     * @param sensitivity each decision of the best plan changed alone, in the request's order: one the search tried no
     *                    other plan of is left out, and all of them when it was stopped or is a sweep's point
     * @param runs      how many plans the search projected
     * @param planNearBest   the plan as given is funded as the best is and within NEAR_BEST of its amount (or the
     *                       best's change is negligible): the choices searched hardly matter
     * @param retiredDiffers the plans don't all have the household fully retired on the same day
     * @param stopped        its caller stopped it (…/searches/{id}): the best of the plans projected by then
     * @param goalComparison per-goal winners and cross-scored finalist rows when goals are searched together; none
     *                       for a single-goal request without {@code goals}
     */
    @Builder(toBuilder = true)
    record OptimizationResponse(
            Engine engine,
            Result plan,
            Result best,
            @Nullable CaseOutcomes bestUnderStress,
            List<Result> runnersUp,
            List<Sensitivity> sensitivity,
            int runs,
            boolean planNearBest,
            boolean retiredDiffers,
            boolean stopped,
            @Nullable GoalComparison goalComparison,
            List<Warning> warnings)
            implements Warned<OptimizationResponse> {

        @Override
        public OptimizationResponse withAmountsTaken(List<Warning> taken) {
            return toBuilder().warnings(Warned.plus(warnings, taken)).build();
        }

        /**
         * How close to the best the plan as given counts as there (0.1%): a planner's tolerance, below the
         * projection's own uncertainty many times over.
         */
        static final Rate NEAR_BEST = Rate.of("0.001");

        public static OptimizationResponseBuilder builder() {
            return new OptimizationResponseBuilder().warnings(List.of());
        }

        public OptimizationResponse {
            warnings = List.copyOf(warnings);
            requireNonNull(engine);
            requireNonNull(plan);
            requireNonNull(best);
            runnersUp = List.copyOf(runnersUp);
            sensitivity = List.copyOf(sensitivity);
        }

        /**
         * A decision of the best plan changed alone: the best of the plans the search tried with another value of it,
         * the rest as the best has them.
         *
         * @param choice   the best plan's value of it, as a result's choices give it (none: the plan's own)
         * @param next     the other value
         * @param result   the plan with it (its change against the plan as given)
         * @param change   its amount less the best's
         * @param nearBest within NEAR_BEST of the best's amount (or the change negligible): the decision hardly
         *                 matters there
         */
        @Builder(toBuilder = true)
        public record Sensitivity(
                DecisionVariable choice,
                DecisionVariable next,
                Result result,
                @Planner Money change,
                boolean nearBest) {

            public Sensitivity {
                requireNonNull(choice);
                requireNonNull(next);
                requireNonNull(result);
                requireNonNull(change);
            }
        }

        /**
         * One plan tried.
         *
         * @param choices          each variable with the value chosen (none: the plan's own)
         * @param score            the goal's: higher is better (lifetime tax is negative)
         * @param amount           what the goal measures, in real dollars: the estate, or the lifetime tax
         * @param change           the amount less the plan as given's
         * @param changeRate       the change as a share of the plan as given's amount; none when that's nothing (the
         *                         highest spending of a plan that can't spend more)
         * @param feasible         paid everything every year, its books settled (a fill or split short of its target
         *                         still is), and funded under every stress case; an infeasible plan ranks below every
         *                         feasible one
         * @param stressShortfalls the stress cases' runs that ran short (run only when the plan itself is feasible)
         * @param belowMinimumEstate left less after-tax estate than the request's minimumEstate
         * @param belowMinimumReserve kept less than the request's minimumReserve some year end
         * @param stressSkipped    feasible on its own but not run under the stress cases: a plan that passed them
         *                         ranked above it, so it can't be the best whether it passes or not; it ranks below
         *                         every feasible plan and above every infeasible one
         */
        @Builder(toBuilder = true)
        public record Result(
                List<DecisionVariable> choices,
                ProjectionOutcome outcome,
                @Planner Money score,
                @Planner Money amount,
                @Planner Money change,
                @Planner @Nullable Rate changeRate,
                boolean feasible,
                boolean stressSkipped,
                boolean belowMinimumEstate,
                boolean belowMinimumReserve,
                List<StressShortfall> stressShortfalls) {

            public Result {
                choices = List.copyOf(choices);
                requireNonNull(outcome);
                requireNonNull(score);
                requireNonNull(amount);
                requireNonNull(change);
                stressShortfalls = List.copyOf(stressShortfalls);
            }
        }

        /**
         * Multi-goal comparison across the requested goals: each goal's best plan, and distinct finalists (winners,
         * the plan as given, and non-dominated Pareto runners-up) cross-scored across every requested goal.
         */
        @Builder(toBuilder = true)
        public record GoalComparison(List<Goal> goals, List<GoalBest> byGoal, List<ComparisonRow> candidates) {

            public GoalComparison {
                goals = List.copyOf(goals);
                byGoal = List.copyOf(byGoal);
                candidates = List.copyOf(candidates);
            }
        }

        /** One goal's winning result. */
        @Builder(toBuilder = true)
        public record GoalBest(Goal goal, Result best) {

            public GoalBest {
                requireNonNull(goal);
                requireNonNull(best);
            }
        }

        /**
         * One distinct strategy in the multi-goal comparison table.
         *
         * @param bestFor       the goals this strategy won
         * @param asGiven       whether this is the plan as given
         * @param paretoOptimal no other candidate in the table ranks strictly better on some goal and at least as well
         *                      on every other goal
         * @param scores        one entry per goal in {@link GoalComparison#goals()}
         */
        @Builder(toBuilder = true)
        public record ComparisonRow(
                List<DecisionVariable> choices,
                ProjectionOutcome outcome,
                List<Goal> bestFor,
                boolean asGiven,
                boolean paretoOptimal,
                boolean feasible,
                List<GoalScore> scores) {

            public ComparisonRow {
                choices = List.copyOf(choices);
                requireNonNull(outcome);
                bestFor = List.copyOf(bestFor);
                scores = List.copyOf(scores);
            }
        }

        /**
         * One candidate's standing for one goal.
         *
         * @param best whether this candidate achieved the best standing among the table's rows for this goal
         */
        @Builder(toBuilder = true)
        public record GoalScore(
                Goal goal,
                @Planner Money amount,
                @Planner Money score,
                @Planner Money change,
                @Planner @Nullable Rate changeRate,
                boolean best) {

            public GoalScore {
                requireNonNull(goal);
                requireNonNull(amount);
                requireNonNull(score);
                requireNonNull(change);
            }
        }

        /**
         * A stress case's run that ran short (household or corporate) or left its books approximate.
         *
         * @param stressCase the case, as asked for
         * @param personId   who dies early, when the case makes a run for each taxpayer; none otherwise
         * @param startYear  the year of the market's history it replayed from, for a history's runs; none otherwise
         */
        @Builder(toBuilder = true)
        public record StressShortfall(
                StressCase stressCase,
                @Nullable PersonId personId,
                @Nullable Year startYear,
                Year firstShortfallYear) {

            public StressShortfall {
                requireNonNull(stressCase);
                requireNonNull(firstShortfallYear);
            }
        }
    }
}
