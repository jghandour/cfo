package com.jagsits.financial.planning.projection;

import static org.assertj.core.api.Assertions.assertThat;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class PersonalPolicyOwnerDiesFirstTest {

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();
    private final PlanNormalizer normalizer = PlanningTestUtils.planNormalizer();
    private final JsonMapper json = Json.mapper();

    @Test
    void unmarriedOwnerDiesFirstIncludesPolicyGainAndPassesPolicyToEstate() {
        var result = project(policyOwnerDiesFirstJson(false));
        var p1 = PersonId.of("p1");
        var chequing = AccountId.of("chequing");

        // 2026: Alex (owner) dies at end of 2026 while Sam (insured) lives to 2028.
        // No spouse -> s. 148(9)(d), s. 148(7), s. 148(1): CSV ($25,000) - ACB ($10,000) = $15,000 on Alex's return.
        var y2026 = result.years().get(0).household();
        assertThat(y2026.taxes().get(p1).nominal().income().interestAndInvestmentIncome())
                .isEqualTo(Money.of(15_000));

        // 2027: Alex's estate owns the policy, so the household does NOT pay the $1,000 premium.
        var y2027 = result.years().get(1).household();
        assertThat(y2027.lifeInsurance()).isEmpty();

        // 2028: Sam dies; the $100,000 death benefit goes to Alex's estate (not into the household chequing).
        var y2028 = result.years().get(2).household();
        assertThat(y2028.accounts().get(chequing).nominal().closing()).isLessThan(Money.of(100_000));
    }

    @Test
    void marriedOwnerDiesFirstRollsPolicyToSpouseTaxFreeUnder148_8_2() {
        var result = project(policyOwnerDiesFirstJson(true));
        var p1 = PersonId.of("p1");
        var chequing = AccountId.of("chequing");

        // 2026: Alex (owner) dies with surviving Canadian-resident spouse Sam -> s. 148(8.2) rollover at ACB -> $0
        // gain.
        var y2026 = result.years().get(0).household();
        assertThat(y2026.taxes().get(p1).nominal().income().interestAndInvestmentIncome())
                .isEqualTo(Money.ZERO);

        // 2027: Sam (surviving spouse) now owns the policy and pays the $1,000 premium from household cash.
        var y2027 = result.years().get(1).household();
        assertThat(y2027.lifeInsurance()).isNotEmpty();

        // 2028: Sam dies; benefit ($100,000) reverts to Sam (the policyholder, since Alex predeceased) into household.
        var y2028 = result.years().get(2).household();
        assertThat(y2028.accounts().get(chequing).nominal().closing()).isGreaterThanOrEqualTo(Money.of(100_000));
    }

    private ProjectionEngine.ProjectionResponse project(String requestJson) {
        return engine.project(
                normalizer
                        .normalize(json.readValue(requestJson, ProjectionRequest.class))
                        .value(),
                false);
    }

    private static String policyOwnerDiesFirstJson(boolean married) {
        String relationships = married ? """
                  "relationships": [
                    {"_type": "UNION", "type": "MARRIED", "personIds": ["p1", "p2"]}
                  ],
                  "supporterIds": [],
                  """ : """
                  "relationships": [
                    {
                      "_type": "UNION",
                      "type": "MARRIED",
                      "personIds": ["p1", "p2"],
                      "endDate": "2026-03-01",
                      "affairsSettledDate": "2026-03-01"
                    }
                  ],
                  "supporterIds": [],
                  """;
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
                      "lifeExpectancy": 66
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
                  %s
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
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p2", "balance": 20000}
                  ],
                  "lifeInsurance": [
                    {
                      "id": "whole-on-sam",
                      "name": "Whole life on Sam",
                      "_type": "WHOLE_LIFE",
                      "insuredId": "p2",
                      "ownerId": "p1",
                      "beneficiaryId": "p1",
                      "deathBenefit": 100000,
                      "premium": 1000,
                      "startDate": "2020-01-01",
                      "adjustedCostBase": 10000,
                      "values": [
                        {"yearsInForce": 6, "cashSurrenderValue": 25000, "adjustedCostBase": 10000}
                      ]
                    }
                  ]
                }
                """.formatted(relationships);
    }
}
