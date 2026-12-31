package com.jagsits.financial.app;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.planning.optimization.OptimizationEngine;
import com.jagsits.financial.planning.optimization.OptimizationEngine.SweepRequest;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * Contract and invariants for {@code POST /api/v1/optimizations/sweeps}: assumption sweeps match calling
 * {@code optimize} with each rate substituted in order, mark the plan's own rate {@code asGiven}, and show higher
 * sustainable spending at higher return or wage-growth rates. Law sweeps are further cross-checked against
 * {@code StressEngine} in {@code LawSweepTest}.
 */
class OptimizationsSweepsContractTest implements WithAssertions {

    private final OptimizationEngine optimizer = PlanningTestUtils.optimizationEngine();
    private final JsonMapper json = Json.mapper();

    @Test
    void annualReturnRateSweepMatchesDirectOptimizationsAndImprovesWithHigherReturn() {
        var request = json.readValue("""
                {
                  "optimization": {
                    "plan": %s,
                    "goal": "HIGHEST_SPENDING"
                  },
                  "sweep": {
                    "_type": "ASSUMPTION",
                    "assumption": "ANNUAL_RETURN_RATE",
                    "rates": [0, 0.02]
                  }
                }
                """.formatted(spendingPlanJson(false)), SweepRequest.class);

        var response = optimizer.sweep(request);

        assertThat(response.stopped()).isFalse();
        assertThat(response.points()).hasSize(2);

        var atZero = response.points().getFirst();
        var atTwo = response.points().get(1);
        assertThat(atZero.rate()).isEqualTo(Rate.ZERO);
        assertThat(atZero.asGiven()).isTrue();
        assertThat(atZero.lawChange()).isNull();
        assertThat(atTwo.rate()).isEqualTo(Rate.of("0.02"));
        assertThat(atTwo.asGiven()).isFalse();
        assertThat(atTwo.lawChange()).isNull();

        var directZero = optimizer.optimize(request.getOptimization());
        var planAtTwo = request.getOptimization()
                .getPlan()
                .withAssumptions(
                        request.getOptimization().getPlan().getAssumptions().withAnnualReturnRate(Rate.of("0.02")));
        var directTwo = optimizer.optimize(request.getOptimization().withPlan(planAtTwo));

        assertThat(atZero.plan().amount()).isEqualTo(directZero.plan().amount());
        assertThat(atZero.best().amount()).isEqualTo(directZero.best().amount());
        assertThat(atTwo.plan().amount()).isEqualTo(directTwo.plan().amount());
        assertThat(atTwo.best().amount()).isEqualTo(directTwo.best().amount());
        assertThat(atTwo.best().amount()).isGreaterThan(atZero.best().amount());
    }

    @Test
    void wageGrowthSweepMatchesDirectOptimizationsAndImprovesWithHigherWageGrowth() {
        // Hand-checked scenario wage-growth: salary grows with wages to retirement (2030-06-30), so 3% wage growth
        // earns and saves more than 0% and sustains higher spending.
        var request = json.readValue("""
                {
                  "optimization": {
                    "plan": %s,
                    "goal": "HIGHEST_SPENDING"
                  },
                  "sweep": {
                    "_type": "ASSUMPTION",
                    "assumption": "WAGE_GROWTH_RATE",
                    "rates": [0, 0.03]
                  }
                }
                """.formatted(spendingPlanJson(true)), SweepRequest.class);

        var response = optimizer.sweep(request);

        assertThat(response.stopped()).isFalse();
        assertThat(response.points()).hasSize(2);

        var atZero = response.points().getFirst();
        var atThree = response.points().get(1);
        assertThat(atZero.rate()).isEqualTo(Rate.ZERO);
        assertThat(atZero.asGiven()).isTrue();
        assertThat(atThree.rate()).isEqualTo(Rate.of("0.03"));
        assertThat(atThree.asGiven()).isFalse();

        var directZero = optimizer.optimize(request.getOptimization());
        var planAtThree = request.getOptimization()
                .getPlan()
                .withAssumptions(
                        request.getOptimization().getPlan().getAssumptions().withWageGrowthRate(Rate.of("0.03")));
        var directThree = optimizer.optimize(request.getOptimization().withPlan(planAtThree));

        assertThat(atZero.plan().amount()).isEqualTo(directZero.plan().amount());
        assertThat(atZero.best().amount()).isEqualTo(directZero.best().amount());
        assertThat(atThree.plan().amount()).isEqualTo(directThree.plan().amount());
        assertThat(atThree.best().amount()).isEqualTo(directThree.best().amount());
        assertThat(atThree.best().amount()).isGreaterThan(atZero.best().amount());
    }

    @Test
    void refusesInvalidAssumptionSweepAndNonTaxRuleLawSweep() {
        var invalidSweep = json.readValue("""
                {
                  "optimization": {
                    "plan": %s,
                    "goal": "HIGHEST_SPENDING",
                    "variables": [
                      { "_type": "CPP_START_AGE", "personId": "nobody", "ages": [70] }
                    ]
                  },
                  "sweep": {
                    "_type": "ASSUMPTION",
                    "rates": [0.6, null]
                  }
                }
                """.formatted(spendingPlanJson(false)), SweepRequest.class);

        assertThatThrownBy(() -> optimizer.sweep(invalidSweep))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .containsExactlyInAnyOrder(
                                        ValidationError.of("sweep.rates[0]", "must be less than or equal to 0.5"),
                                        ValidationError.of("sweep.assumption", "must not be null"),
                                        ValidationError.of("sweep.rates[1]", "must not be null"),
                                        ValidationError.of(
                                                "optimization.variables[0].personId",
                                                "must name a taxpayer with a CPP pension in the plan")));

        var invalidLaw = json.readValue("""
                {
                  "optimization": {
                    "plan": %s,
                    "goal": "MOST_TO_HEIRS"
                  },
                  "sweep": {
                    "_type": "LAW",
                    "cases": [
                      { "_type": "PRESET", "preset": "CRASH_NOW" }
                    ]
                  }
                }
                """.formatted(spendingPlanJson(false)), SweepRequest.class);

        assertThatThrownBy(() -> optimizer.sweep(invalidLaw))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .containsExactly(
                                        ValidationError.of("sweep.cases[0]", "must change the tax rules alone")));
    }

    private static String spendingPlanJson(boolean wageGrowth) {
        String growth = wageGrowth ? ", \"growth\": { \"_type\": \"WAGES\" }" : "";
        return """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1966-07-01",
                      "retirementDate": "2030-06-30",
                      "lifeExpectancy": 85,
                      "cpp": { "_type": "ESTIMATE", "annualAt65": 12000 },
                      "oas": {}
                    }
                  ],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0,
                    "annualReturnRate": 0
                  },
                  "incomes": [
                    {
                      "id": "job",
                      "name": "Job",
                      "personId": "p1",
                      "_type": "SALARY",
                      "amount": { "_type": "FIXED", "value": 80000%s },
                      "frequency": "YEARLY",
                      "ends": { "_type": "RETIREMENT", "personId": "p1" }
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      {
                        "id": "living",
                        "name": "Living",
                        "amount": { "_type": "FIXED", "value": 35000 },
                        "frequency": "YEARLY",
                        "starts": { "_type": "DATE", "date": "2026-01-01" }
                      }
                    ]
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 0,
                      "annualReturnRate": 0
                    },
                    {
                      "id": "rrsp",
                      "name": "RRSP",
                      "_type": "RRSP",
                      "ownerId": "p1",
                      "holdings": { "_type": "SUMMARY", "balance": 600000 }
                    }
                  ]
                }
                """.formatted(growth);
    }
}
