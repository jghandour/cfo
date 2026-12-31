package com.jagsits.financial.app;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.ExpenseId;
import com.jagsits.financial.planning.budget.Expense;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.household.drawdown.RrifConversionRule;
import com.jagsits.financial.planning.optimization.CppStartAge;
import com.jagsits.financial.planning.optimization.DecisionVariable;
import com.jagsits.financial.planning.optimization.OasStartAge;
import com.jagsits.financial.planning.optimization.OptimizationEngine;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptimizationRequest;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptimizationResponse.Result;
import com.jagsits.financial.planning.optimization.RrifConversion;
import com.jagsits.financial.planning.optimization.SourceOrder;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionOutcome;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.projection.RunInputs;
import com.jagsits.financial.planning.projection.RunInputs.EstateObjective;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.json.JsonMapper;

/**
 * Verifies that applying optimization choices to {@code ProjectionRequest} and projecting fresh reproduces the
 * optimizer's outcomes and goal amounts across {@code changesPlan() == false} and {@code changesPlan() == true}
 * variables, {@code HIGHEST_SPENDING}, non-default {@code EstateObjective}, and multi-goal {@code goals}.
 */
@SpringBootTest(classes = CfoApplication.class)
class OptimizerEquivalenceTest implements WithAssertions {

    private static final String RETIRING_PLAN_JSON = """
            {
              "startDate": "2026-01-01",
              "people": [
                {
                  "_type": "TAXPAYER",
                  "id": "p1",
                  "name": "Alex",
                  "birthDate": "1961-01-01",
                  "retirementDate": "2026-01-01",
                  "lifeExpectancy": 75,
                  "cpp": {
                    "_type": "ESTIMATE",
                    "annualAt65": 15000,
                    "starts": { "_type": "AGE", "personId": "p1", "age": 65 }
                  },
                  "oas": {
                    "starts": { "_type": "AGE", "personId": "p1", "age": 65 }
                  }
                }
              ],
              "assumptions": {
                "inflationRate": 0,
                "annualReturnRate": 0.04
              },
              "accounts": [
                { "_type": "CHEQUING", "id": "cash", "ownerId": "p1", "balance": 50000 },
                {
                  "_type": "RRSP",
                  "id": "rrsp",
                  "ownerId": "p1",
                  "holdings": {
                    "_type": "SUMMARY",
                    "balance": 400000
                  }
                }
              ],
              "budget": {
                "ageBasisPersonId": "p1",
                "expenses": [
                  { "id": "living", "name": "Living", "amount": { "_type": "FIXED", "value": 40000 } }
                ]
              }
            }
            """;

    private final JsonMapper json = Json.mapper();

    @Autowired
    OptimizationEngine optimizer;

    @Autowired
    ProjectionEngine projections;

    @Test
    void bestChoicesReproduceOutcomeForLeastTaxAndNonPlanChangingVariables() {
        var request = json.readValue("""
                        {
                          "plan": %s,
                          "goal": "LEAST_TAX",
                          "variables": [
                            { "_type": "CPP_START_AGE", "personId": "p1", "ages": [65, 70] },
                            { "_type": "OAS_START_AGE", "personId": "p1", "ages": [65, 70] }
                          ]
                        }
                        """.formatted(RETIRING_PLAN_JSON), OptimizationRequest.class);

        var best = optimizer.optimize(request).best();
        assertReproducesGoalResult(request.getPlan(), "LEAST_TAX", best);
    }

    @Test
    void bestChoicesReproduceOutcomeForHighestSpending() {
        var request = json.readValue("""
                        {
                          "plan": %s,
                          "goal": "HIGHEST_SPENDING",
                          "variables": [
                            { "_type": "CPP_START_AGE", "personId": "p1", "ages": [65, 70] }
                          ]
                        }
                        """.formatted(RETIRING_PLAN_JSON), OptimizationRequest.class);

        var best = optimizer.optimize(request).best();
        assertThat(best.amount().isPositive()).isTrue();
        assertReproducesGoalResult(request.getPlan(), "HIGHEST_SPENDING", best);
    }

    @Test
    void choicesReproduceOutcomeForPlanChangingAndNonPlanChangingVariables() {
        var request = json.readValue("""
                        {
                          "plan": %s,
                          "goal": "LEAST_TAX",
                          "variables": [
                            {
                              "_type": "RRIF_CONVERSION",
                              "accountId": "rrsp",
                              "converts": [{ "_type": "AGE", "personId": "p1", "age": 65 }]
                            },
                            { "_type": "CPP_START_AGE", "personId": "p1", "ages": [70] }
                          ]
                        }
                        """.formatted(RETIRING_PLAN_JSON), OptimizationRequest.class);

        assertThat(request.getVariables().get(0).changesPlan()).isTrue();
        assertThat(request.getVariables().get(1).changesPlan()).isFalse();

        var response = optimizer.optimize(request);
        var tried = new ArrayList<Result>();
        tried.add(response.plan());
        tried.add(response.best());
        tried.addAll(response.runnersUp());

        assertThat(tried)
                .as("at least one evaluated plan exercises a non-default changesPlan() == true choice")
                .anySatisfy(r -> assertThat(r.choices())
                        .anySatisfy(c -> assertThat(c)
                                .isInstanceOfSatisfying(
                                        RrifConversion.class,
                                        rrif -> assertThat(rrif.getConverts()).isNotEmpty())));

        for (var result : tried) {
            assertReproducesGoalResult(request.getPlan(), "LEAST_TAX", result);
        }
    }

    @Test
    void multiGoalChoicesReproduceOutcomesAcrossGoalsAndCandidates() {
        var request = json.readValue("""
                        {
                          "plan": %s,
                          "goals": ["MOST_TO_ESTATE", "LEAST_TAX", "HIGHEST_SPENDING"],
                          "variables": [
                            {
                              "_type": "RRIF_CONVERSION",
                              "accountId": "rrsp",
                              "converts": [{ "_type": "AGE", "personId": "p1", "age": 65 }]
                            },
                            { "_type": "CPP_START_AGE", "personId": "p1", "ages": [70] }
                          ]
                        }
                        """.formatted(RETIRING_PLAN_JSON), OptimizationRequest.class);

        var response = optimizer.optimize(request);
        var comparison = requireNonNull(response.goalComparison());

        assertThat(comparison.byGoal()).hasSize(3);
        assertThat(comparison.candidates()).isNotEmpty();
        assertThat(response.best()).isEqualTo(comparison.byGoal().getFirst().best());

        for (var goalBest : comparison.byGoal()) {
            String goalName = json.valueToTree(goalBest).path("goal").asString();
            assertReproducesGoalResult(request.getPlan(), goalName, goalBest.best());
        }

        for (var candidate : comparison.candidates()) {
            var applied = applyChoices(request.getPlan(), candidate.choices());
            var primaryFresh = projectForGoal(applied, "MOST_TO_ESTATE", Money.ZERO);
            assertThat(primaryFresh.end()).isEqualTo(candidate.outcome().end());
            assertThat(primaryFresh.totals()).isEqualTo(candidate.outcome().totals());

            for (var score : candidate.scores()) {
                String goalName = json.valueToTree(score).path("goal").asString();
                var fresh = projectForGoal(applied, goalName, score.amount());
                if ("HIGHEST_SPENDING".equals(goalName)) {
                    if (candidate.feasible()) {
                        assertThat(fresh.firstShortfallYear()).isNull();
                    }
                } else {
                    assertThat(measuredAmount(goalName, fresh)).isEqualTo(score.amount());
                }
            }
        }
    }

    private void assertReproducesGoalResult(ProjectionRequest basePlan, String goalName, Result result) {
        var applied = applyChoices(basePlan, result.choices());
        var fresh = projectForGoal(applied, goalName, result.amount());

        assertThat(fresh.firstShortfallYear()).isEqualTo(result.outcome().firstShortfallYear());
        assertThat(fresh.end()).isEqualTo(result.outcome().end());
        if ("HIGHEST_SPENDING".equals(goalName)) {
            assertThat(fresh.totals().real().spending())
                    .isEqualTo(result.outcome().totals().real().spending());
        } else {
            assertThat(measuredAmount(goalName, fresh)).isEqualTo(result.amount());
            assertThat(fresh.totals().real())
                    .isEqualTo(result.outcome().totals().real());
        }
    }

    private ProjectionOutcome projectForGoal(ProjectionRequest plan, String goalName, Money goalAmount) {
        return switch (goalName) {
            case "MOST_TO_ESTATE" ->
                projections.outcome(
                        plan,
                        RunInputs.builder()
                                .estateObjective(EstateObjective.MOST_TO_ESTATE)
                                .build());
            case "LEAST_TAX" ->
                projections.outcome(
                        plan,
                        RunInputs.builder()
                                .estateObjective(EstateObjective.LEAST_TAX)
                                .build());
            case "HIGHEST_SPENDING" ->
                projections.outcome(withExtraRetirementSpending(plan, goalAmount), RunInputs.PLAN);
            default -> throw new AssertionError("Unhandled goal: " + goalName);
        };
    }

    private static Money measuredAmount(String goalName, ProjectionOutcome outcome) {
        return switch (goalName) {
            case "MOST_TO_ESTATE" -> requireNonNull(outcome.end().real().afterTaxEstate());
            case "LEAST_TAX" -> outcome.totals().real().totalTax();
            default -> throw new AssertionError("No direct outcome amount for goal: " + goalName);
        };
    }

    private static ProjectionRequest applyChoices(ProjectionRequest plan, List<DecisionVariable> choices) {
        var updated = plan;
        for (var choice : choices) {
            if (choice instanceof CppStartAge cpp) {
                if (!cpp.getAges().isEmpty()) {
                    int age = cpp.getAges().getFirst();
                    updated = updated.withPeople(updated.getPeople().stream()
                            .map(p -> p instanceof Taxpayer t && t.getId().equals(cpp.getPersonId())
                                    ? t.withCpp(t.findCpp().orElseThrow().toBuilder()
                                            .starts(PlanDate.Age.builder()
                                                    .personId(t.getId())
                                                    .age(age)
                                                    .build())
                                            .build())
                                    : p)
                            .toList());
                }
            } else if (choice instanceof OasStartAge oas) {
                if (!oas.getAges().isEmpty()) {
                    int age = oas.getAges().getFirst();
                    updated = updated.withPeople(updated.getPeople().stream()
                            .map(p -> p instanceof Taxpayer t && t.getId().equals(oas.getPersonId())
                                    ? t.withOas(t.findOas()
                                            .orElseThrow()
                                            .withStarts(PlanDate.Age.builder()
                                                    .personId(t.getId())
                                                    .age(age)
                                                    .build()))
                                    : p)
                            .toList());
                }
            } else if (choice instanceof RrifConversion rrif) {
                if (!rrif.getConverts().isEmpty()) {
                    var date = rrif.getConverts().getFirst();
                    var drawdown = updated.getDrawdown();
                    var rules = drawdown.getConversions();
                    var changed = rules.stream().anyMatch(r -> r.getAccountId().equals(rrif.getAccountId()))
                            ? rules.stream()
                                    .map(r -> r.getAccountId().equals(rrif.getAccountId()) ? r.withConverts(date) : r)
                                    .toList()
                            : Stream.concat(
                                            rules.stream(),
                                            Stream.of(RrifConversionRule.builder()
                                                    .accountId(rrif.getAccountId())
                                                    .converts(date)
                                                    .build()))
                                    .toList();
                    updated = updated.withDrawdown(drawdown.withConversions(changed));
                }
            } else if (choice instanceof SourceOrder order) {
                if (!order.getOrders().isEmpty()) {
                    updated = updated.withDrawdown(updated.getDrawdown()
                            .withSources(order.getOrders().getFirst().getSources()));
                }
            } else {
                throw new AssertionError("Unhandled decision variable: " + choice);
            }
        }
        return updated;
    }

    private static ProjectionRequest withExtraRetirementSpending(ProjectionRequest plan, Money extra) {
        if (extra.isZero()) {
            return plan;
        }
        var retirement = plan.getTaxpayers().getFirst().getRetirementDate();
        var expenses = new ArrayList<>(plan.getBudget().getExpenses());
        expenses.add(Expense.builder()
                .id(ExpenseId.of("extra-spending"))
                .name("Extra spending")
                .amount(PlanAmount.Fixed.builder().value(extra).build())
                .starts(PlanDate.Date.builder().date(retirement).build())
                .build());
        return plan.withBudget(plan.getBudget().toBuilder().expenses(expenses).build());
    }
}
