package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptimizationRequest;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsRequest;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import java.math.BigDecimal;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class SharesRolloverElectionOptimizationTest implements WithAssertions {

    private final OptimizationEngine optimizer = PlanningTestUtils.optimizationEngine();

    @Test
    void offersOnlyForFirstDyingSpouseAndFindsInteriorOptimumWithSteppedSearch() {
        var plan = Json.mapper().readValue(coupleWithHoldcoJson(), ProjectionRequest.class);
        var options = optimizer.options(OptionsRequest.builder().plan(plan).build());

        var offers = options.variables().stream()
                .filter(o -> o.values() instanceof SharesRolloverElection)
                .toList();
        assertThat(offers).hasSize(1);
        var offer = offers.getFirst();
        var variable = (SharesRolloverElection) offer.values();
        assertThat(variable.getCorporationId()).isEqualTo(CorporationId.of("holdco"));
        assertThat(variable.getPersonId()).isEqualTo(PersonId.of("p1"));
        assertThat(variable.findShareClassId()).contains(ShareClassId.of("common"));
        assertThat(variable.getElectedShares())
                .containsExactly(
                        BigDecimal.valueOf(25),
                        BigDecimal.valueOf(50),
                        BigDecimal.valueOf(75),
                        BigDecimal.valueOf(100));
        assertThat(variable.findStep()).contains(BigDecimal.ONE);
        assertThat(((SharesRolloverElection) offer.own()).getElectedShares()).containsExactly(BigDecimal.ZERO);
        assertThat(offer.ownAt()).isEqualTo(0);

        var request = OptimizationRequest.builder()
                .plan(plan)
                .variables(List.of(variable))
                .goal(Goal.MOST_TO_HEIRS)
                .build();
        var response = optimizer.optimize(request);

        var chosen = (SharesRolloverElection) response.best().choices().getFirst();
        assertThat(chosen.getElectedShares()).hasSize(1);
        BigDecimal bestShares = chosen.getElectedShares().getFirst();
        // Interior optimum: uses Alex's lower brackets at first death without pushing all gain into top bracket.
        assertThat(bestShares).isGreaterThan(BigDecimal.ZERO).isLessThan(BigDecimal.valueOf(100));
        assertThat(response.best().amount()).isGreaterThan(response.plan().amount());
        assertThat((long) response.runs())
                .isLessThanOrEqualTo(optimizer.size(request).mostRuns());
    }

    @Test
    void offersAndSearchesFreezeNewSharesWhenFreezeTakesEffectBeforeFirstDeath() {
        var plan = Json.mapper().readValue(freezeNewSharesPlanJson(), ProjectionRequest.class);
        var options = optimizer.options(OptionsRequest.builder().plan(plan).build());

        var freezeOffers = options.variables().stream()
                .filter(o -> o.values() instanceof SharesRolloverElection e
                        && e.findShareClassId().isEmpty())
                .toList();
        assertThat(freezeOffers).hasSize(1);
        var variable = (SharesRolloverElection) freezeOffers.getFirst().values();
        assertThat(variable.getPersonId()).isEqualTo(PersonId.of("p2"));
        assertThat(variable.getElectedShares())
                .containsExactly(
                        BigDecimal.valueOf(25),
                        BigDecimal.valueOf(50),
                        BigDecimal.valueOf(75),
                        BigDecimal.valueOf(100));

        var response = optimizer.optimize(OptimizationRequest.builder()
                .plan(plan)
                .variables(List.of(variable.withStep(null)))
                .goal(Goal.MOST_TO_HEIRS)
                .build());
        assertThat(response.runs()).isEqualTo(5);
    }

    @Test
    void rejectsInvalidReferencesAndClosedChoices() {
        var plan = Json.mapper().readValue(coupleWithHoldcoJson(), ProjectionRequest.class);

        // Second-dying spouse holds shares of their own, but has no surviving spouse to roll over to.
        var bothHoldPlan = Json.mapper().readValue(coupleBothHoldJson(), ProjectionRequest.class);
        var secondDeath = SharesRolloverElection.builder()
                .corporationId(CorporationId.of("holdco"))
                .personId(PersonId.of("p2"))
                .shareClassId(ShareClassId.of("common"))
                .electedShares(List.of(BigDecimal.TEN))
                .build();
        assertThatThrownBy(() -> optimizer.optimize(OptimizationRequest.builder()
                        .plan(bothHoldPlan)
                        .variables(List.of(secondDeath))
                        .build()))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("variables[0].personId");

        // Share class not held by the taxpayer.
        var notHeld = SharesRolloverElection.builder()
                .corporationId(CorporationId.of("holdco"))
                .personId(PersonId.of("p2"))
                .shareClassId(ShareClassId.of("common"))
                .electedShares(List.of(BigDecimal.TEN))
                .build();
        assertThatThrownBy(() -> optimizer.optimize(OptimizationRequest.builder()
                        .plan(plan)
                        .variables(List.of(notHeld))
                        .build()))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("variables[0].shareClassId");

        // Elected count past held shares and fractional partial count.
        var badCounts = SharesRolloverElection.builder()
                .corporationId(CorporationId.of("holdco"))
                .personId(PersonId.of("p1"))
                .shareClassId(ShareClassId.of("common"))
                .electedShares(List.of(BigDecimal.valueOf(101), new BigDecimal("12.5")))
                .build();
        assertThatThrownBy(() -> optimizer.optimize(OptimizationRequest.builder()
                        .plan(plan)
                        .variables(List.of(badCounts))
                        .build()))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("variables[0].electedShares[0]")
                .hasMessageContaining("variables[0].electedShares[1]");
    }

    private static String coupleWithHoldcoJson() {
        return """
                {
                  "startDate": "2026-01-01",
                  "pipeline": {"distributedOnWindingUp": false},
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1970-01-01",
                      "retirementDate": "2020-01-01",
                      "lifeExpectancy": 56
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1970-01-01",
                      "retirementDate": "2020-01-01",
                      "lifeExpectancy": 57
                    }
                  ],
                  "supporterIds": ["p1", "p2"],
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
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p2", "balance": 200000}
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "shareClasses": [
                        {"id": "common", "_type": "COMMON"}
                      ],
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "activeInBusiness": true,
                          "holdings": [
                            {"shareClassId": "common", "shares": 100, "adjustedCostBase": 100}
                          ]
                        }
                      ],
                      "accounts": [
                        {"id": "holdco-cash", "name": "Cash", "_type": "CHEQUING", "balance": 1000000}
                      ]
                    }
                  ]
                }
                """;
    }

    private static String coupleBothHoldJson() {
        return """
                {
                  "startDate": "2026-01-01",
                  "pipeline": {"distributedOnWindingUp": false},
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1970-01-01",
                      "retirementDate": "2020-01-01",
                      "lifeExpectancy": 56
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1970-01-01",
                      "retirementDate": "2020-01-01",
                      "lifeExpectancy": 57
                    }
                  ],
                  "supporterIds": ["p1", "p2"],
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
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p2", "balance": 200000}
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "shareClasses": [
                        {"id": "common", "_type": "COMMON"}
                      ],
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "activeInBusiness": true,
                          "holdings": [
                            {"shareClassId": "common", "shares": 50, "adjustedCostBase": 50}
                          ]
                        },
                        {
                          "holderId": "p2",
                          "activeInBusiness": true,
                          "holdings": [
                            {"shareClassId": "common", "shares": 50, "adjustedCostBase": 50}
                          ]
                        }
                      ],
                      "accounts": [
                        {"id": "holdco-cash", "name": "Cash", "_type": "CHEQUING", "balance": 1000000}
                      ]
                    }
                  ]
                }
                """;
    }

    private static String freezeNewSharesPlanJson() {
        return """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1970-01-01",
                      "retirementDate": "2020-01-01",
                      "lifeExpectancy": 59
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1970-01-01",
                      "retirementDate": "2020-01-01",
                      "lifeExpectancy": 58
                    }
                  ],
                  "supporterIds": ["p1", "p2"],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0,
                    "annualReturnRate": 0.05
                  },
                  "budget": {
                    "ageBasisPersonId": "p1"
                  },
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 100000}
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "shareClasses": [
                        {"id": "common", "_type": "COMMON"}
                      ],
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "activeInBusiness": true,
                          "holdings": [
                            {"shareClassId": "common", "shares": 100, "adjustedCostBase": 100}
                          ]
                        }
                      ],
                      "freeze": {
                        "freezes": {"_type": "DATE", "date": "2027-01-01"},
                        "shareholders": [
                          {"holderId": "p2", "shares": 100, "adjustedCostBase": 100}
                        ]
                      },
                      "accounts": [
                        {"id": "holdco-cash", "name": "Cash", "_type": "CHEQUING", "balance": 200000}
                      ]
                    }
                  ]
                }
                """;
    }
}
