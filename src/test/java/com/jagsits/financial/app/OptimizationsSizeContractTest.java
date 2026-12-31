package com.jagsits.financial.app;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.planning.optimization.OptimizationEngine;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptimizationRequest;
import com.jagsits.financial.planning.optimization.OptimizationEngine.SizeResponse;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import java.math.BigInteger;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * Contract and hand-checked combinatorics for {@code POST /api/v1/optimizations/size}: grid vs coordinate search
 * threshold (256), starts multiplier, capping {@code mostRuns} at {@code combinations}, and strategy starts.
 */
class OptimizationsSizeContractTest implements WithAssertions {

    private static final BigInteger GRID_LIMIT = BigInteger.valueOf(256);

    private final OptimizationEngine optimizer = PlanningTestUtils.optimizationEngine();
    private final JsonMapper json = Json.mapper();

    @Test
    void noVariablesIsOneCombinationInGridMode() {
        var response = size(couplePlanJson(), "[]");

        assertInvariants(response);
        assertThat(response.combinations()).isEqualTo(BigInteger.ONE);
        assertThat(response.everyCombination()).isTrue();
        assertThat(response.mostRuns()).isEqualTo(1L);
    }

    @Test
    void everyCombinationWithinGridLimitTriesAll() {
        // Estate freeze: 3 years + plan's own (none) = 4; freeze payout: CLASSIC + plan's own = 2 -> 4 x 2 = 8 <= 256.
        var response = size(freezePlanJson(), """
                [
                  {
                    "_type": "ESTATE_FREEZE",
                    "corporationId": "holdco",
                    "years": [2028, 2029, 2030],
                    "shareholders": [{ "holderId": "kid", "shares": 100, "adjustedCostBase": 100 }]
                  },
                  {
                    "_type": "FREEZE_PAYOUT",
                    "corporationId": "holdco",
                    "payouts": [{ "_type": "CLASSIC" }]
                  }
                ]
                """);

        assertInvariants(response);
        assertThat(response.combinations()).isEqualTo(BigInteger.valueOf(8));
        assertThat(response.everyCombination()).isTrue();
        assertThat(response.mostRuns()).isEqualTo(8L);
    }

    @Test
    void oneAtATimeOverGridLimitUsesAutoMultiStartBoundWhenOmitted() {
        // Choices (+ plan's own): 5 x 7 x 7 x 3 = 735 > 256. 4 variables with no strategy starts -> auto starts = 3:
        // 3 x (1 + 5 sweeps x (4 + 6 + 6 + 2)) = 273.
        var response = size(couplePlanJson(), fourVariablesJson("[0.5, 1]"));

        assertInvariants(response);
        assertThat(response.combinations()).isEqualTo(BigInteger.valueOf(735));
        assertThat(response.everyCombination()).isFalse();
        assertThat(response.mostRuns()).isEqualTo(273L);
    }

    @Test
    void explicitOneStartUsesSingleCoordinateBound() {
        // Explicit starts = 1: 1 + 5 sweeps x (4 + 6 + 6 + 2) = 91.
        var response = size(couplePlanJson(), fourVariablesJson("[0.5, 1]"), 1);

        assertInvariants(response);
        assertThat(response.combinations()).isEqualTo(BigInteger.valueOf(735));
        assertThat(response.everyCombination()).isFalse();
        assertThat(response.mostRuns()).isEqualTo(91L);
    }

    @Test
    void multipleStartsScaleCoordinateBound() {
        // 3 starts x 91 = 273 <= 735.
        var response = size(couplePlanJson(), fourVariablesJson("[0.5, 1]"), 3);

        assertInvariants(response);
        assertThat(response.combinations()).isEqualTo(BigInteger.valueOf(735));
        assertThat(response.everyCombination()).isFalse();
        assertThat(response.mostRuns()).isEqualTo(273L);
    }

    @Test
    void startsPastCombinationsCapMostRunsAtCombinations() {
        // 5 x 7 x 7 x 2 = 490 > 256. 1 start: 1 + 5 x (4 + 6 + 6 + 1) = 86; 10 starts = 860, capped at 490.
        var response = size(couplePlanJson(), fourVariablesJson("[1]"), 10);

        assertInvariants(response);
        assertThat(response.combinations()).isEqualTo(BigInteger.valueOf(490));
        assertThat(response.everyCombination()).isFalse();
        assertThat(response.mostRuns()).isEqualTo(490L);
    }

    @Test
    void strategyStartsAddOneStartPerNamedStrategy() {
        // 735 x 3 = 2,205 combinations. Each start: 1 + 5 x (4 + 6 + 6 + 2 + 2) = 101; 3 starts (plan + 2 presets) =
        // 303.
        var response = size(couplePlanJson(), """
                [
                  { "_type": "PENSION_SPLIT_SHARE", "fromId": "p1", "shares": [0.25, 0.5, 0.75, 1] },
                  { "_type": "OAS_START_AGE", "personId": "p2", "ages": [65, 66, 67, 68, 69, 70] },
                  { "_type": "OAS_START_AGE", "personId": "p1", "ages": [65, 66, 67, 68, 69, 70] },
                  { "_type": "PENSION_SPLIT_SHARE", "fromId": "p2", "shares": [0.5, 1] },
                  {
                    "_type": "STRATEGY",
                    "presets": [
                      { "strategy": "BALANCED", "split": "EQUALIZE" },
                      { "strategy": "PROPORTIONAL", "split": "PROPORTIONAL" }
                    ]
                  }
                ]
                """);

        assertInvariants(response);
        assertThat(response.combinations()).isEqualTo(BigInteger.valueOf(2_205));
        assertThat(response.everyCombination()).isFalse();
        assertThat(response.mostRuns()).isEqualTo(303L);
    }

    private SizeResponse size(String planJson, String variablesJson) {
        var request = json.readValue("""
                { "plan": %s, "variables": %s }
                """.formatted(planJson, variablesJson), OptimizationRequest.class);
        return optimizer.size(request);
    }

    private SizeResponse size(String planJson, String variablesJson, int starts) {
        var request = json.readValue("""
                { "plan": %s, "variables": %s, "starts": %d }
                """.formatted(planJson, variablesJson, starts), OptimizationRequest.class);
        return optimizer.size(request);
    }

    private void assertInvariants(SizeResponse response) {
        assertThat(response.combinations()).isGreaterThanOrEqualTo(BigInteger.ONE);
        assertThat(response.everyCombination())
                .isEqualTo(response.combinations().compareTo(GRID_LIMIT) <= 0);
        assertThat(response.mostRuns()).isGreaterThanOrEqualTo(1L);
        assertThat(BigInteger.valueOf(response.mostRuns())).isLessThanOrEqualTo(response.combinations());
    }

    private static String fourVariablesJson(String p2Shares) {
        return """
                [
                  { "_type": "PENSION_SPLIT_SHARE", "fromId": "p1", "shares": [0.25, 0.5, 0.75, 1] },
                  { "_type": "OAS_START_AGE", "personId": "p2", "ages": [65, 66, 67, 68, 69, 70] },
                  { "_type": "OAS_START_AGE", "personId": "p1", "ages": [65, 66, 67, 68, 69, 70] },
                  { "_type": "PENSION_SPLIT_SHARE", "fromId": "p2", "shares": %s }
                ]
                """.formatted(p2Shares);
    }

    private static String couplePlanJson() {
        return """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1961-07-01",
                      "retirementDate": "2020-06-30",
                      "lifeExpectancy": 73,
                      "oas": {}
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1963-07-01",
                      "retirementDate": "2020-06-30",
                      "lifeExpectancy": 74,
                      "oas": {}
                    }
                  ],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0,
                    "annualReturnRate": 0
                  },
                  "budget": { "ageBasisPersonId": "p1" },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 50000,
                      "annualReturnRate": 0
                    }
                  ]
                }
                """;
    }

    private static String freezePlanJson() {
        return """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1966-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 64
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Kid",
                      "birthDate": "2009-03-01"
                    }
                  ],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0,
                    "annualReturnRate": 0
                  },
                  "budget": { "ageBasisPersonId": "p1" },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 0,
                      "annualReturnRate": 0
                    }
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "shareClasses": [
                        { "id": "common", "_type": "COMMON", "paidUpCapital": 100 }
                      ],
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "holdings": [{ "shareClassId": "common", "shares": 100, "adjustedCostBase": 100 }]
                        }
                      ],
                      "accounts": [
                        {
                          "id": "holdco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 0,
                          "annualReturnRate": 0
                        }
                      ]
                    }
                  ]
                }
                """;
    }
}
