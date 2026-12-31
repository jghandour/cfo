package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptimizationRequest;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import java.util.List;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The stepped search's floor against every multiple of its step in the listed range, each listed, searched one at a
 * time (a single variable: each tried): the same best, in fewer runs than the size it reports.
 */
class SteppedSearchTest implements WithAssertions {

    private static final String REQUEST_JSON = """
            {
              "plan": {
                "startDate": "2026-01-01",
                "people": [
                  {
                    "_type": "TAXPAYER",
                    "id": "p1",
                    "name": "Alex",
                    "birthDate": "1961-01-01",
                    "retirementDate": "2026-01-01",
                    "lifeExpectancy": 67
                  }
                ],
                "assumptions": {
                  "inflationRate": 0,
                  "wageGrowthRate": 0,
                  "shelterRate": 0,
                  "annualReturnRate": 0
                },
                "budget": {
                  "ageBasisPersonId": "p1",
                  "expenses": [
                    {
                      "id": "living",
                      "name": "Living",
                      "amount": { "_type": "FIXED", "value": 20000 },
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
                    "holdings": { "_type": "SUMMARY", "balance": 150000 }
                  }
                ],
                "drawdown": {
                  "incomeTargets": [
                    {
                      "id": "meltdown",
                      "personId": "p1",
                      "floor": { "_type": "FIXED", "value": 31212 }
                    }
                  ]
                }
              },
              "variables": [
                {
                  "_type": "INCOME_FLOOR",
                  "targetId": "meltdown",
                  "floors": [0, 58523],
                  "step": 100
                }
              ],
              "goal": "LEAST_TAX"
            }
            """;

    private final OptimizationEngine optimizer = PlanningTestUtils.optimizationEngine();

    @Test
    void theFloorFoundIsTheBestOfEveryStep() {
        var request = Json.mapper().readValue(REQUEST_JSON, OptimizationRequest.class);
        var floor = (IncomeFloor) request.getVariables().getFirst();
        var step = floor.findStep().orElseThrow();
        var stepped = optimizer.optimize(request);

        var highest = floor.getFloors().stream().max(Money::compareTo).orElseThrow();
        var everyStep = Stream.iterate(Money.ZERO, m -> !m.isGreaterThan(highest), m -> m.plus(Money.of(step)))
                .toList();
        var bruteForce = optimizer.optimize(request.withVariables(List.of(floor.withStep(null)
                .withFloors(Stream.concat(everyStep.stream(), floor.getFloors().stream())
                        .distinct()
                        .toList()))));

        assertThat(stepped.best().choices()).isEqualTo(bruteForce.best().choices());
        assertThat(stepped.best().amount()).isEqualTo(bruteForce.best().amount());
        assertThat((long) stepped.runs())
                .isLessThan(bruteForce.runs())
                .isLessThanOrEqualTo(optimizer.size(request).mostRuns());
    }
}
