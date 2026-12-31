package com.jagsits.financial.planning.projection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class PolicyAtClosingTest {

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();
    private final PlanNormalizer normalizer = PlanningTestUtils.planNormalizer();
    private final JsonMapper json = Json.mapper();

    @Test
    void closingSubsidiaryPassesInForcePolicyToParentWhoPaysPremiumsAndReceivesBenefitWithCda() {
        var result = project(subsidiaryClosingWithPolicyJson());
        var year2026 = result.years().get(0);
        var year2027 = result.years().get(1);
        var year2028 = result.years().get(2);

        // 2026: OpCo closes on 2026-12-31 into HoldCo (100% parent) under s. 88(1)(a)(iii).
        // Zero s. 148(1) policy income on OpCo's closing return despite CSV ($20,000) > ACB ($5,000).
        var opco2026 = year2026.corporations().get(CorporationId.of("opco")).nominal();
        assertThat(opco2026.closed()).isFalse();
        assertThat(opco2026.cash()).isEqualTo(Money.ZERO);
        assertThat(opco2026.investmentIncome()).isEqualTo(Money.ZERO);

        // 2027: OpCo is closed; HoldCo now owns the policy and pays its $1,000 premium.
        assertThat(year2027.corporations()
                        .get(CorporationId.of("opco"))
                        .nominal()
                        .closed())
                .isTrue();
        var holdco2027 = year2027.corporations().get(CorporationId.of("holdco")).nominal();
        assertThat(holdco2027.cash())
                .isLessThan(year2026.corporations()
                        .get(CorporationId.of("holdco"))
                        .nominal()
                        .cash());

        // 2028: Sam (insured) dies at end of 2028; HoldCo receives the $100,000 death benefit and credits CDA
        // with $100,000 - $5,000 (carried-over ACB under s. 88(1)(c)) = $95,000.
        var holdco2028 = year2028.corporations().get(CorporationId.of("holdco")).nominal();
        assertThat(holdco2028.insuranceProceeds()).isEqualTo(Money.of(100_000));
        assertThat(holdco2028.nextOpening().getNotional().cda()).isEqualTo(Money.of(95_000));
    }

    @Test
    void closingWithoutSoleCorporateHolderStillRefusesInForcePolicy() {
        assertThatThrownBy(() -> project(twoHoldersClosingWithPolicyJson()))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("sole corporate holder");
    }

    private ProjectionEngine.ProjectionResponse project(String requestJson) {
        return engine.project(
                normalizer
                        .normalize(json.readValue(requestJson, ProjectionRequest.class))
                        .value(),
                false);
    }

    private static String subsidiaryClosingWithPolicyJson() {
        return """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1960-01-01",
                      "retirementDate": "2025-01-01",
                      "lifeExpectancy": 69
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1960-01-01",
                      "retirementDate": "2025-01-01",
                      "lifeExpectancy": 68
                    }
                  ],
                  "relationships": [
                    {"_type": "UNION", "personIds": ["p1", "p2"], "type": "MARRIED", "startDate": "1990-01-01"}
                  ],
                  "supporterIds": [],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0,
                    "annualReturnRate": 0
                  },
                  "budget": {
                    "ageBasisPersonId": "p1"
                  },
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 10000}
                  ],
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "associatedGroup": "family",
                      "shareholders": [{"holderId": "holdco"}],
                      "closes": {"_type": "DATE", "date": "2026-12-31"},
                      "accounts": [
                        {"id": "opco-cash", "name": "Cash", "_type": "CHEQUING", "balance": 50000}
                      ]
                    },
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "associatedGroup": "family",
                      "shareholders": [{"holderId": "p1"}],
                      "accounts": [
                        {"id": "holdco-cash", "name": "Cash", "_type": "CHEQUING", "balance": 50000}
                      ]
                    }
                  ],
                  "lifeInsurance": [
                    {
                      "id": "whole-on-sam",
                      "name": "Whole life on Sam",
                      "_type": "WHOLE_LIFE",
                      "insuredId": "p2",
                      "ownerId": "opco",
                      "deathBenefit": 100000,
                      "premium": 1000,
                      "startDate": "2020-01-01",
                      "adjustedCostBase": 5000,
                      "values": [
                        {"yearsInForce": 6, "cashSurrenderValue": 20000, "adjustedCostBase": 5000}
                      ]
                    }
                  ]
                }
                """;
    }

    private static String twoHoldersClosingWithPolicyJson() {
        return """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1960-01-01",
                      "retirementDate": "2025-01-01",
                      "lifeExpectancy": 68
                    }
                  ],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0,
                    "annualReturnRate": 0
                  },
                  "budget": {
                    "ageBasisPersonId": "p1"
                  },
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 10000}
                  ],
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "associatedGroup": "family",
                      "shareClasses": [{"id": "common", "_type": "COMMON"}],
                      "shareholders": [
                        {"holderId": "holdco1", "holdings": [{"shareClassId": "common", "shares": 5}]},
                        {"holderId": "holdco2", "holdings": [{"shareClassId": "common", "shares": 5}]}
                      ],
                      "closes": {"_type": "DATE", "date": "2026-12-31"},
                      "accounts": [
                        {"id": "opco-cash", "name": "Cash", "_type": "CHEQUING", "balance": 50000}
                      ]
                    },
                    {
                      "id": "holdco1",
                      "name": "HoldCo 1",
                      "associatedGroup": "family",
                      "shareholders": [{"holderId": "p1"}],
                      "accounts": [
                        {"id": "h1-cash", "name": "Cash", "_type": "CHEQUING", "balance": 10000}
                      ]
                    },
                    {
                      "id": "holdco2",
                      "name": "HoldCo 2",
                      "associatedGroup": "family",
                      "shareholders": [{"holderId": "p1"}],
                      "accounts": [
                        {"id": "h2-cash", "name": "Cash", "_type": "CHEQUING", "balance": 10000}
                      ]
                    }
                  ],
                  "lifeInsurance": [
                    {
                      "id": "whole-on-alex",
                      "name": "Whole life on Alex",
                      "_type": "WHOLE_LIFE",
                      "insuredId": "p1",
                      "ownerId": "opco",
                      "deathBenefit": 100000,
                      "startDate": "2020-01-01"
                    }
                  ]
                }
                """;
    }
}
