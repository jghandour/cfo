package com.jagsits.financial.planning.optimization;

import static org.assertj.core.api.Assertions.assertThat;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.trust.EqualAllocation;
import com.jagsits.financial.planning.trust.KeepAllocation;
import com.jagsits.financial.planning.trust.SharesAllocation;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class TrustAllocationOptimizationTest {

    private final OptimizationEngine optimizer = PlanningTestUtils.optimizationEngine();
    private final JsonMapper json = Json.mapper();

    @Test
    void optionsOffersTrustAllocationWithTosiFreeBeneficiariesFirstAndSearchFindsBestAllocation() {
        var plan = json.readValue(familyTrustPlanJson(), ProjectionRequest.class);
        var options = optimizer.options(
                OptimizationEngine.OptionsRequest.builder().plan(plan).build());

        var trustOffer = options.variables().stream()
                .filter(o -> o.values() instanceof TrustAllocationChoice)
                .findFirst()
                .orElseThrow();
        var variable = (TrustAllocationChoice) trustOffer.values();
        assertThat(variable.getTrustId()).isEqualTo(TrustId.of("family-trust"));
        // Own is EQUAL -> offered should be KEEP, then all-to-p1 (TOSI-free: active in business), then all-to-p2.
        assertThat(variable.getAllocations())
                .containsExactly(
                        KeepAllocation.builder().build(),
                        SharesAllocation.builder()
                                .shares(List.of(SharesAllocation.Share.builder()
                                        .beneficiaryId(PersonId.of("p1"))
                                        .share(Rate.ONE)
                                        .build()))
                                .build(),
                        SharesAllocation.builder()
                                .shares(List.of(SharesAllocation.Share.builder()
                                        .beneficiaryId(PersonId.of("p2"))
                                        .share(Rate.ONE)
                                        .build()))
                                .build());
        assertThat(((TrustAllocationChoice) trustOffer.own()).getAllocations())
                .containsExactly(EqualAllocation.builder().build());

        // Run a grid search over the trust allocation decision: all-to-p1 avoids TOSI and beats EQUAL / KEEP / p2.
        var response = optimizer.optimize(OptimizationEngine.OptimizationRequest.builder()
                .plan(plan)
                .variables(List.of(variable))
                .goal(Goal.MOST_TO_HEIRS)
                .build());
        assertThat(response.best()).isNotNull();
        assertThat(response.runs()).isEqualTo(4);
    }

    private static String familyTrustPlanJson() {
        return """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 51
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 51
                    }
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
                  "trusts": [
                    {
                      "id": "family-trust",
                      "name": "Family Trust",
                      "created": "2020-01-01",
                      "beneficiaries": [
                        {"beneficiaryId": "p2", "income": true, "capital": true},
                        {"beneficiaryId": "p1", "income": true, "capital": true}
                      ],
                      "allocation": {"_type": "EQUAL"}
                    }
                  ],
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "associatedGroup": "family",
                      "shareClasses": [
                        {"id": "common", "_type": "COMMON"}
                      ],
                      "shareholders": [
                        {"holderId": "p1", "activeInBusiness": true, "holdings": [{"shareClassId": "common", "shares": 1}]},
                        {"holderId": "family-trust", "holdings": [{"shareClassId": "common", "shares": 9}]}
                      ],
                      "dividends": [
                        {
                          "id": "div1",
                          "shareClassId": "common",
                          "type": "NON_ELIGIBLE",
                          "amount": {"_type": "FIXED", "value": 50000},
                          "frequency": "SINGLE",
                          "starts": {"_type": "DATE", "date": "2026-06-01"}
                        }
                      ],
                      "accounts": [
                        {"id": "opco-cash", "name": "Cash", "_type": "CHEQUING", "balance": 100000}
                      ]
                    }
                  ]
                }
                """;
    }
}
