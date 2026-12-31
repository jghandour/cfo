package com.jagsits.financial.planning.projection;

import static org.assertj.core.api.Assertions.assertThat;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class GroupShareTest {

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();
    private final PlanNormalizer normalizer = PlanningTestUtils.planNormalizer();
    private final JsonMapper json = Json.mapper();

    @Test
    void groupShareAppliesToMatchingExpensesInSpanAndRespectsRowOverride() {
        var result = project(planJson());
        var year2026 = result.years().get(0);
        var year2027 = result.years().get(1);

        // In 2026 (within groupShare span 2026-01-01 to 2026-12-31):
        // - internet ($1,200, group "Office", no paidBy) → 50% ($600) paid by OpCo via groupShares
        // - phone ($1,000, group "Office", own paidBy 80%) → $800 paid by OpCo (row paidBy overrides groupShare)
        // - groceries ($2,000, group "Living", no paidBy) → $0 paid by OpCo
        // Total OpCo-paid in 2026: $600 + $800 = $1,400.
        assertThat(year2026.nominal().spendingPaidByCorporations()).isEqualTo(Money.of(1_400));
        assertThat(year2026.household()
                        .corporatePaidByGroup()
                        .nominal()
                        .groups()
                        .get("Office"))
                .isEqualTo(Money.of(1_400));
        assertThat(year2026.corporations()
                        .get(CorporationId.of("opco"))
                        .nominal()
                        .householdExpenses()
                        .total())
                .isEqualTo(Money.of(1_400));

        // In 2027 (after groupShare ends on 2026-12-31):
        // - internet reverts to 100% household
        // - phone still has its own paidBy 80% ($800)
        assertThat(year2027.nominal().spendingPaidByCorporations()).isEqualTo(Money.of(800));
        assertThat(year2027.household()
                        .corporatePaidByGroup()
                        .nominal()
                        .groups()
                        .get("Office"))
                .isEqualTo(Money.of(800));
    }

    private ProjectionEngine.ProjectionResponse project(String requestJson) {
        return engine.project(
                normalizer
                        .normalize(json.readValue(requestJson, ProjectionRequest.class))
                        .value(),
                false);
    }

    private static String planJson() {
        return """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2027-01-01",
                      "lifeExpectancy": 51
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
                        "id": "internet",
                        "name": "Internet",
                        "group": "Office",
                        "amount": {"_type": "FIXED", "value": 1200},
                        "frequency": "YEARLY",
                        "starts": {"_type": "DATE", "date": "2026-01-01"}
                      },
                      {
                        "id": "phone",
                        "name": "Phone",
                        "group": "Office",
                        "amount": {"_type": "FIXED", "value": 1000},
                        "frequency": "YEARLY",
                        "starts": {"_type": "DATE", "date": "2026-01-01"},
                        "paidBy": {"corporationId": "opco", "share": 0.8}
                      },
                      {
                        "id": "groceries",
                        "name": "Groceries",
                        "group": "Living",
                        "amount": {"_type": "FIXED", "value": 2000},
                        "frequency": "YEARLY",
                        "starts": {"_type": "DATE", "date": "2026-01-01"}
                      }
                    ],
                    "groupShares": [
                      {
                        "group": "Office",
                        "starts": {"_type": "DATE", "date": "2026-01-01"},
                        "ends": {"_type": "DATE", "date": "2026-12-31"},
                        "paidBy": {"corporationId": "opco", "share": 0.5}
                      }
                    ]
                  },
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 50000}
                  ],
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "shareClasses": [{"id": "common", "_type": "COMMON"}],
                      "shareholders": [
                        {"holderId": "p1", "holdings": [{"shareClassId": "common", "shares": 10}]}
                      ],
                      "accounts": [
                        {"id": "opco-cash", "name": "OpCo Cash", "_type": "CHEQUING", "balance": 50000}
                      ]
                    }
                  ]
                }
                """;
    }
}
