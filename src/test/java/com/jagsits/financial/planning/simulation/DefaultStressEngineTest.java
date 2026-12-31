package com.jagsits.financial.planning.simulation;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.common.solver.Convergence;
import com.jagsits.financial.common.solver.Solver;
import com.jagsits.financial.planning.common.PathMarket;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionEngine.ProjectionResponse;
import com.jagsits.financial.planning.projection.ProjectionOutcome;
import com.jagsits.financial.planning.projection.ProjectionOutcomes;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.projection.RunInputs;
import com.jagsits.financial.planning.simulation.StressEngine.StressRequest;
import com.jagsits.financial.planning.stress.HistoricalCase;
import com.jagsits.financial.planning.stress.LongerLifeCase;
import com.jagsits.financial.planning.stress.MarketCase;
import jakarta.validation.Validator;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.core.task.SimpleAsyncTaskExecutor;

/**
 * Unit tests for {@link DefaultStressEngine} stress feasibility: corporate shortfalls and approximate-books solver
 * warnings count as unfunded, matching base feasibility, while target-missed warnings stay funded.
 */
class DefaultStressEngineTest implements WithAssertions {

    private static final Year START = Year.of(2026);
    private static final LocalDate START_DATE = LocalDate.parse("2026-01-01");

    @Test
    void corporateShortfallUnderStressMarksCaseUnfundedAndReportsYear() {
        var engine = engine(inputs -> inputs.lifeExpectancies().isEmpty()
                ? ProjectionOutcomes.funded(START, 2, Money.of(100_000))
                : ProjectionOutcomes.funded(START, 2, Money.of(80_000)).toBuilder()
                        .firstCorporateShortfallYear(Year.of(2027))
                        .build());

        var response = engine.stress(StressRequest.builder()
                .plan(plan())
                .cases(List.of(LongerLifeCase.builder().age(100).build()))
                .build());

        assertThat(response.plan().funded()).isTrue();
        assertThat(response.plan().firstShortfallYear()).isNull();
        assertThat(response.cases()).singleElement().satisfies(c -> {
            assertThat(c.outcome().funded()).isFalse();
            assertThat(c.outcome().firstShortfallYear()).isEqualTo(Year.of(2027));
        });
        assertThat(response.summary().funded()).isZero();
        assertThat(response.summary().shortRuns()).containsExactly(0);
    }

    @Test
    void approximateBooksUnderStressMarksCaseUnfundedWhileMissedTargetStaysFunded() {
        var approxWarning = Solver.CORPORATE_TAX.notSettled(
                Year.of(2027),
                List.of(),
                Convergence.builder()
                        .measure(Convergence.Measure.LAST_CHANGE)
                        .steps(10)
                        .limit(10)
                        .missed(Money.of(10))
                        .build());
        var fillWarning = Solver.FILL.notSettled(
                Year.of(2027),
                List.of(),
                Convergence.builder()
                        .measure(Convergence.Measure.OFF_TARGET)
                        .steps(10)
                        .limit(10)
                        .missed(Money.of(10))
                        .build());
        var engine = engine(inputs -> {
            if (inputs.lifeExpectancies().isEmpty()) {
                return ProjectionOutcomes.funded(START, 2, Money.of(100_000));
            }
            int age = inputs.lifeExpectancies().values().iterator().next();
            return age == 95
                    ? ProjectionOutcomes.funded(START, 2, Money.of(90_000)).toBuilder()
                            .unsettled(List.of(approxWarning))
                            .build()
                    : ProjectionOutcomes.funded(START, 2, Money.of(90_000)).toBuilder()
                            .unsettled(List.of(fillWarning))
                            .build();
        });

        var response = engine.stress(StressRequest.builder()
                .plan(plan())
                .cases(List.of(
                        LongerLifeCase.builder().age(95).build(),
                        LongerLifeCase.builder().age(100).build()))
                .build());

        assertThat(response.cases()).hasSize(2);
        assertThat(response.cases().get(0).outcome().funded()).isFalse();
        assertThat(response.cases().get(0).outcome().firstShortfallYear()).isEqualTo(Year.of(2027));
        assertThat(response.cases().get(1).outcome().funded()).isTrue();
        assertThat(response.cases().get(1).outcome().firstShortfallYear()).isNull();
        assertThat(response.summary().funded()).isEqualTo(1);
        assertThat(response.summary().shortRuns()).containsExactly(0);
    }

    @Test
    void historicalShortStartsIncludeCorporateShortfallAndApproximateBooks() {
        var plan = plan();
        var engine = engine(inputs -> {
            var market = inputs.market().of(plan.getAssumptions(), Timeline.of(START_DATE, plan.getTaxpayers()));
            if (!(market instanceof PathMarket path)) {
                return ProjectionOutcomes.funded(START, 2, Money.of(100_000));
            }
            // Start year 2001 has 2 excess-return years (corporate shortfall, $70k toHeirs);
            // start year 2002 has 1 (approximate books, $60k toHeirs -> worse on tie-breaker).
            if (path.excessReturns().size() == 2) {
                return ProjectionOutcomes.funded(START, 2, Money.of(70_000)).toBuilder()
                        .firstCorporateShortfallYear(Year.of(2027))
                        .build();
            }
            var approx = Solver.CORPORATE_TAX.notSettled(
                    Year.of(2026),
                    List.of(),
                    Convergence.builder()
                            .measure(Convergence.Measure.LAST_CHANGE)
                            .steps(10)
                            .limit(10)
                            .missed(Money.of(10))
                            .build());
            return ProjectionOutcomes.funded(START, 2, Money.of(60_000)).toBuilder()
                    .unsettled(List.of(approx))
                    .build();
        });

        var response = engine.stress(StressRequest.builder()
                .plan(plan)
                .cases(List.of(
                        HistoricalCase.builder().from(MarketCase.From.START).build()))
                .build());

        assertThat(response.cases()).singleElement().satisfies(c -> {
            assertThat(c.outcome().funded()).isFalse();
            assertThat(c.outcome().firstShortfallYear()).isEqualTo(Year.of(2026));
            assertThat(c.history()).isNotNull();
            assertThat(c.history().startYears()).isEqualTo(2);
            // Both start years have zero household shortfall; worst breaks ties by lowest real toHeirs ($60k < $70k).
            assertThat(c.history().worstStartYear()).isEqualTo(Year.of(2002));
            assertThat(c.history().shortStarts())
                    .containsExactly(
                            StressEngine.StressResponse.ShortStart.builder()
                                    .startYear(Year.of(2001))
                                    .firstShortfallYear(Year.of(2027))
                                    .build(),
                            StressEngine.StressResponse.ShortStart.builder()
                                    .startYear(Year.of(2002))
                                    .firstShortfallYear(Year.of(2026))
                                    .build());
        });
        assertThat(response.summary().funded()).isZero();
        assertThat(response.summary().shortRuns()).containsExactly(0);
    }

    @Test
    void historicalCaseWithStartYearRunsOnlyThatYear() {
        var plan = plan();
        var engine = engine(inputs -> {
            var market = inputs.market().of(plan.getAssumptions(), Timeline.of(START_DATE, plan.getTaxpayers()));
            if (!(market instanceof PathMarket path)) {
                return ProjectionOutcomes.funded(START, 2, Money.of(100_000));
            }
            return ProjectionOutcomes.funded(
                    START, 2, Money.of(path.excessReturns().size() == 1 ? 60_000 : 70_000));
        });

        var response = engine.stress(StressRequest.builder()
                .plan(plan)
                .cases(List.of(HistoricalCase.builder()
                        .from(MarketCase.From.START)
                        .startYear(Year.of(2002))
                        .build()))
                .build());

        assertThat(response.cases()).singleElement().satisfies(c -> {
            assertThat(c.history()).isNotNull();
            assertThat(c.history().startYears()).isEqualTo(1);
            assertThat(c.history().worstStartYear()).isEqualTo(Year.of(2002));
            assertThat(c.outcome().amounts().real().toHeirs()).isEqualTo(Money.of(60_000));
        });
    }

    @Test
    void historicalCaseRejectsStartYearOutsideHistory() {
        var plan = plan();
        var engine = engine(_ -> ProjectionOutcomes.funded(START, 2, Money.of(70_000)));

        assertThatThrownBy(() -> engine.stress(StressRequest.builder()
                        .plan(plan)
                        .cases(List.of(HistoricalCase.builder()
                                .from(MarketCase.From.START)
                                .startYear(Year.of(1800))
                                .build()))
                        .build()))
                .isInstanceOf(com.jagsits.financial.common.validation.InvalidRequestException.class);
    }

    private static DefaultStressEngine engine(Function<RunInputs, ProjectionOutcome> project) {
        var projections = projections(project);
        var comparator = new com.jagsits.financial.planning.projection.ProjectionComparator() {
            @Override
            public ProjectionComparison compare(CompareRequest request) {
                throw new UnsupportedOperationException();
            }

            @Override
            public ProjectionComparison compare(
                    ProjectionEngine.ProjectionResponse baseline, ProjectionEngine.ProjectionResponse comparison) {
                throw new UnsupportedOperationException();
            }
        };
        return new DefaultStressEngine(
                noOpValidator(), projections, comparator, references(), "test", new SimpleAsyncTaskExecutor("stress-"));
    }

    private static ProjectionEngine projections(Function<RunInputs, ProjectionOutcome> project) {
        return new ProjectionEngine() {
            @Override
            public void validate(ProjectionRequest plan) {}

            @Override
            public Validator validator(@Nullable ProjectionRequest plan) {
                return noOpValidator();
            }

            @Override
            public ProjectionOutcome outcome(ProjectionRequest request, RunInputs inputs) {
                return project.apply(inputs);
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

    private static CaseRuns.References references() {
        return CaseRuns.References.builder()
                .presets(Undated.<StressPresets>builder()
                        .file(StressPresets.builder().presets(Map.of()).build())
                        .used(TablesUsed.NONE)
                        .build())
                .history(MarketHistory.of(Undated.<MarketHistory.Reference>builder()
                        .file(MarketHistory.Reference.builder()
                                .years(List.of(
                                        entry(Year.of(2000), "100", null),
                                        entry(Year.of(2001), "121", "0.44"),
                                        entry(Year.of(2002), "121", "0")))
                                .build())
                        .used(TablesUsed.NONE)
                        .build()))
                .build();
    }

    private static MarketHistory.Entry entry(Year year, String prices, @Nullable String stockReturn) {
        return MarketHistory.Entry.builder()
                .year(year)
                .consumerPriceIndexFactor(Factor.of(new BigDecimal(prices)))
                .stockReturnRate(stockReturn == null ? null : Rate.of(stockReturn))
                .build();
    }

    private static ProjectionRequest plan() {
        return Json.mapper().readValue("""
                {"startDate": "2026-01-01",
                 "people": [{"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1980-01-01",
                             "retirementDate": "2020-01-01", "lifeExpectancy": 47}],
                 "assumptions": {"inflationRate": 0.02, "wageGrowthRate": 0.03,
                                 "shelterRate": 0.02, "indexationRate": 0.02},
                 "budget": {"expenses": []}}""", ProjectionRequest.class);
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
}
