package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.corporate.association.AssociationCalculator;
import com.jagsits.financial.estate.SharesAtDeathPolicy;
import com.jagsits.financial.planning.corporation.model.Associations;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * First-death s. 70(6.2) share elections on frozen shares pass own and carried (pre-freeze) dividends separately with
 * {@code oldShareAdjustedCostBase} so ITA s. 112(7)(b) caps the pre-freeze dividends' loss reduction.
 */
class SharesAtFirstDeathTest implements WithAssertions {

    /**
     * Alex holds 100 common shares of HoldCo (ACB $10,000, $80,000 pre-freeze capital dividends received before the
     * plan), frozen on 2026-01-01 at $5,000 (kid takes 100 growth shares; HoldCo holds $7,000 cash and $2,000 opening
     * CDA, paying $2,000 capital dividend on the frozen shares on 2026-06-30). Alex dies 2026-12-31 electing all 100
     * frozen shares out of the spousal rollover (s. 70(6.2)). SharesAtFirstDeath sends own capital dividends ($2,000)
     * separately from carried pre-freeze capital dividends ($80,000) alongside {@code oldShareAdjustedCostBase}
     * ($10,000) — never folding carried dividends into {@code capitalDividendsReceived}.
     */
    @Test
    void firstDeathElectionOnFrozenSharesPassesCarriedDividendsAndOldCostSeparately() {
        var plan = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1961-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 65
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1964-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 66
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Kid",
                      "birthDate": "2000-01-01"
                    }
                  ],
                  "relationships": [
                    { "_type": "UNION", "personIds": ["p1", "p2"], "startDate": "2000-01-01" }
                  ],
                  "supporterIds": ["p1", "p2"],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0,
                    "annualReturnRate": 0
                  },
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": []
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "coOwnerId": "p2",
                      "balance": 0,
                      "annualReturnRate": 0
                    }
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "opening": {
                        "notional": {
                          "cda": 2000
                        }
                      },
                      "shareClasses": [
                        {
                          "id": "common",
                          "name": "Common",
                          "_type": "COMMON",
                          "paidUpCapital": 1000
                        }
                      ],
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "tosiExcluded": true,
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100,
                              "adjustedCostBase": 10000,
                              "capitalDividendsReceivedBefore": 80000,
                              "sharesElectedOutOfSpousalRollover": 100
                            }
                          ]
                        }
                      ],
                      "freeze": {
                        "freezes": { "_type": "DATE", "date": "2026-01-01" },
                        "value": 5000,
                        "shareholders": [
                          { "holderId": "kid", "shares": 100, "adjustedCostBase": 100 }
                        ]
                      },
                      "freezePayouts": { "_type": "CLASSIC" },
                      "dividends": [
                        {
                          "id": "cap-div",
                          "name": "Capital dividend",
                          "shareClassId": "common",
                          "amount": { "_type": "FIXED", "value": 2000 },
                          "type": "CAPITAL",
                          "frequency": "SINGLE",
                          "starts": { "_type": "DATE", "date": "2026-06-30" }
                        }
                      ],
                      "accounts": [
                        {
                          "id": "holdco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 7000,
                          "annualReturnRate": 0
                        }
                      ]
                    }
                  ]
                }
                """, ProjectionRequest.class);

        var normalized = PlanningTestUtils.planNormalizer().normalize(plan).value();
        var projected = PlanningTestUtils.bean(PlanProjection.class).projected(normalized, RunInputs.PLAN);
        var associations = Associations.of(
                PlanningTestUtils.bean(AssociationCalculator.class),
                projected.plan().request().getCorporations(),
                projected.plan().events());
        var firstDeaths = PlanningTestUtils.bean(PlanEstates.class)
                .firstDeaths(
                        PlanEstates.RunContext.builder()
                                .plan(projected.plan())
                                .run(projected.run())
                                .householdTax(projected.householdTax())
                                .associations(associations)
                                .lifeInsurance(projected.lifeInsurance())
                                .lawChanges(LawChanges.NONE)
                                .sharesAtDeathPolicy(SharesAtDeathPolicy.DEFAULT)
                                .build(),
                        Map.of(),
                        Map.of());
        var sharesAtDeath = requireNonNull(firstDeaths.get(PersonId.of("p1"))).request();

        assertThat(sharesAtDeath.getHoldings()).singleElement().satisfies(holding -> {
            assertThat(holding.getCapitalDividendsReceived()).isEqualTo(Money.of(2_000));
            assertThat(holding.getTaxableDividendsReceived()).isEqualTo(Money.ZERO);
            assertThat(holding.getOldShareCapitalDividendsReceived()).isEqualTo(Money.of(80_000));
            assertThat(holding.getOldShareTaxableDividendsReceived()).isEqualTo(Money.ZERO);
            assertThat(holding.findOldShareAdjustedCostBase()).contains(Money.of(10_000));
        });
    }
}
