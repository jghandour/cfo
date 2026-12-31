package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class DynamicBorrowingOptimizationTest implements WithAssertions {

    @Test
    void optimizerOffersBorrowingSourceOrdersAndPrimeRateSweep() {
        var optimizer = PlanningTestUtils.optimizationEngine();
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1966-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 61
                    }
                  ],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0,
                    "annualReturnRate": 0.06,
                    "primeRate": 0.055
                  },
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      { "id": "living", "name": "Living", "amount": { "_type": "FIXED", "value": 20000 }, "frequency": "YEARLY" }
                    ]
                  },
                  "accounts": [
                    { "id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 5000 },
                    { "id": "tfsa", "name": "TFSA", "_type": "TFSA", "ownerId": "p1", "holdings": { "_type": "SUMMARY", "balance": 20000, "annualReturnRate": 0.05 } },
                    {
                      "id": "nonreg",
                      "name": "Portfolio",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": { "_type": "SUMMARY", "balance": 100000, "adjustedCostBase": 50000, "annualReturnRate": 0.06 }
                    }
                  ],
                  "debts": [
                    {
                      "id": "loc",
                      "name": "LOC",
                      "type": "LINE_OF_CREDIT",
                      "ownerId": "p1",
                      "balance": 0,
                      "primeSpreadRate": 0.01,
                      "creditLimit": 50000,
                      "capitalizeInterest": true
                    }
                  ],
                  "drawdown": {
                    "sources": [
                      { "_type": "ACCOUNT", "accountId": "chequing" },
                      { "_type": "DEBT", "debtId": "loc" },
                      { "_type": "ACCOUNT", "accountId": "nonreg" },
                      { "_type": "ACCOUNT", "accountId": "tfsa" }
                    ]
                  }
                }
                """, ProjectionRequest.class);

        var options = optimizer.options(
                OptimizationEngine.OptionsRequest.builder().plan(request).build());
        var sourceOrder = options.variables().stream()
                .map(OptimizationEngine.OptionsResponse.Offer::values)
                .filter(SourceOrder.class::isInstance)
                .map(SourceOrder.class::cast)
                .findFirst()
                .orElseThrow();
        assertThat(sourceOrder.getOrders().stream().map(SourceOrder.Order::getRule))
                .contains(SourceOrder.Rule.BORROWING_LAST, SourceOrder.Rule.WITHOUT_BORROWING);
        assertThat(options.sweeps())
                .anyMatch(s -> s instanceof OptimizationEngine.AssumptionSweep a
                        && a.getAssumption() == OptimizationEngine.Sweep.Assumption.PRIME_RATE);
    }
}
