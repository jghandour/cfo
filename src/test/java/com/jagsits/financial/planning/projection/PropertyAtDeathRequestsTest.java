package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.estate.PropertyAtDeathCalculator;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.PropertyAtDeathRequest;
import com.jagsits.financial.estate.PropertyAtDeathRules;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class PropertyAtDeathRequestsTest implements WithAssertions {

    private final PlanProjection planProjection = PlanningTestUtils.bean(PlanProjection.class);
    private final PropertyAtDeathCalculator calculator = PlanningTestUtils.propertyAtDeathCalculator();

    @Test
    void wiresResidentInCanadaInAcquisitionYearOnPrincipalResidence() {
        var nonResidentAcq = pageRequest("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 50,
                      "oas": {
                        "periodsAbroad": [
                          {"type": "CEASED_TO_RESIDE", "from": "2024-01-01", "to": "2026-01-01"}
                        ]
                      }
                    }
                  ],
                  "assumptions": {"inflationRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 10000}
                  ],
                  "properties": [
                    {
                      "id": "home",
                      "name": "Home",
                      "type": "HOME",
                      "principalResidence": true,
                      "ownerId": "alex",
                      "value": 600000,
                      "adjustedCostBase": 400000,
                      "acquired": {"_type": "DATE", "date": "2025-01-01"}
                    }
                  ]
                }
                """);

        var home = nonResidentAcq.getProperties().getFirst();
        assertThat(home.findResidentInCanadaInAcquisitionYear()).contains(false);
        assertThat(home.findYearsOwned()).contains(2);
        // Non-resident throughout 2025: B = 1 (no +1), C = 2 -> $100,000 gain instead of $0.
        var result = calculator.calculate(nonResidentAcq);
        assertThat(result.finalReturn().totalCapitalGains()).isEqualTo(Money.of(100_000));

        var residentAcq = pageRequest("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 50
                    }
                  ],
                  "assumptions": {"inflationRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 10000}
                  ],
                  "properties": [
                    {
                      "id": "home",
                      "name": "Home",
                      "type": "HOME",
                      "principalResidence": true,
                      "ownerId": "alex",
                      "value": 600000,
                      "adjustedCostBase": 400000,
                      "acquired": {"_type": "DATE", "date": "2025-01-01"}
                    }
                  ]
                }
                """);

        assertThat(residentAcq.getProperties().getFirst().findResidentInCanadaInAcquisitionYear())
                .contains(true);
    }

    @Test
    void wiresIncomeUseShareAndBuildingFairMarketValueForPartialIncomeResidence() {
        var req = pageRequest("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 50
                    }
                  ],
                  "assumptions": {"inflationRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 10000}
                  ],
                  "properties": [
                    {
                      "id": "home",
                      "name": "Home",
                      "type": "HOME",
                      "principalResidence": true,
                      "ownerId": "alex",
                      "value": 1000000,
                      "adjustedCostBase": 500000,
                      "acquired": {"_type": "DATE", "date": "2020-01-01"},
                      "building": {
                        "capitalCost": 300000,
                        "classNumber": 1,
                        "undepreciatedCapitalCost": 60000
                      },
                      "rental": {
                        "incomeUseShare": 0.25
                      }
                    }
                  ]
                }
                """);

        assertThat(req.getProperties()).hasSize(1);
        var home = req.getProperties().getFirst();
        assertThat(home.getType()).isEqualTo(PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE);
        assertThat(home.findIncomeUseShare()).contains(Rate.of("0.25"));
        assertThat(home.findCapitalCost()).contains(Money.of(300_000));
        assertThat(home.findBuildingFairMarketValue()).contains(Money.of(600_000));
        assertThat(home.findClassId()).contains("rental-class-1");
        assertThat(req.getDepreciableClasses()).hasSize(1);
        assertThat(req.getDepreciableClasses().getFirst().getUndepreciatedCapitalCost())
                .isEqualTo(Money.of(60_000));

        // Validated and calculated through PropertyAtDeathCalculator (ss. 13(7)(c), 45(1)(b)).
        var result = calculator.calculate(req);
        assertThat(result.finalReturn().totalCapitalGains()).isEqualTo(Money.of(125_000));
        assertThat(result.finalReturn().rentalIncome()).isEqualTo(Money.of(15_000));
    }

    @Test
    void skipsCashHoldingsInNonRegisteredAccountCapitalProperty() {
        var wholeElected = pageRequest("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 50
                    },
                    {
                      "id": "sam",
                      "_type": "TAXPAYER",
                      "name": "Sam",
                      "birthDate": "1978-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 80
                    }
                  ],
                  "relationships": [
                    {"_type": "UNION", "personIds": ["alex", "sam"], "startDate": "2010-01-01"}
                  ],
                  "supporterIds": [],
                  "assumptions": {"inflationRate": 0, "annualReturnRate": 0.05},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 10000},
                    {
                      "id": "nonreg",
                      "_type": "NON_REGISTERED",
                      "name": "Brokerage",
                      "ownerId": "alex",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {
                            "id": "eq",
                            "balance": 100000,
                            "adjustedCostBase": 50000,
                            "electedOutOfSpousalRolloverShare": 1
                          },
                          {
                            "id": "inv-cash",
                            "type": "CASH",
                            "balance": 10000
                          }
                        ]
                      }
                    }
                  ]
                }
                """);

        // CASH skipped: whole non-cash holding elected out -> one property (not split into rolled-over + /elected).
        assertThat(wholeElected.getProperties()).hasSize(1);
        var prop = wholeElected.getProperties().getFirst();
        assertThat(prop.getId()).isEqualTo("nonreg");
        assertThat(prop.getFairMarketValue()).isEqualTo(Money.of(100_000));
        assertThat(prop.getAdjustedCostBase()).isEqualTo(Money.of(50_000));
        assertThat(prop.isSubsection70_5Elected()).isTrue();
        calculator.calculate(wholeElected);

        var cashOnly = pageRequest("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 50
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "annualReturnRate": 0.05},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 10000},
                    {
                      "id": "nonreg-cash",
                      "_type": "NON_REGISTERED",
                      "name": "Cash Brokerage",
                      "ownerId": "alex",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {"id": "inv-cash", "type": "CASH", "balance": 25000}
                        ]
                      }
                    }
                  ]
                }
                """);

        assertThat(cashOnly.getProperties()).isEmpty();
    }

    @Test
    void pageRequestPreservesFullResidenceWhenPartialRentalStartsAfterDeathAndPoolsNonPrincipalClasses() {
        var futureRental = pageRequest("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 50
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "annualReturnRate": 0.05},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 10000}
                  ],
                  "properties": [
                    {
                      "id": "home",
                      "name": "Home",
                      "type": "HOME",
                      "principalResidence": true,
                      "ownerId": "alex",
                      "value": 800000,
                      "adjustedCostBase": 400000,
                      "acquired": {"_type": "DATE", "date": "2020-01-01"},
                      "building": {
                        "capitalCost": 300000,
                        "classNumber": 1,
                        "undepreciatedCapitalCost": 250000
                      },
                      "rental": {
                        "incomeUseShare": 0.25,
                        "rentedFrom": {"_type": "DATE", "date": "2028-01-01"}
                      }
                    }
                  ]
                }
                """);

        assertThat(futureRental.getProperties()).singleElement().satisfies(p -> {
            assertThat(p.getType()).isEqualTo(PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE);
            assertThat(p.findIncomeUseShare()).isEmpty();
        });
        assertThat(futureRental.getDepreciableClasses()).isEmpty();
        assertThat(calculator.calculate(futureRental).properties())
                .singleElement()
                .satisfies(d -> assertThat(d.capitalGain()).isEqualTo(Money.ZERO));

        var twoPartialResidences = pageRequest("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 50
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "annualReturnRate": 0.05},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 10000}
                  ],
                  "properties": [
                    {
                      "id": "home",
                      "name": "Home",
                      "type": "HOME",
                      "principalResidence": true,
                      "ownerId": "alex",
                      "value": 1000000,
                      "adjustedCostBase": 500000,
                      "acquired": {"_type": "DATE", "date": "2020-01-01"},
                      "building": {
                        "capitalCost": 300000,
                        "classNumber": 1,
                        "undepreciatedCapitalCost": 60000
                      },
                      "rental": { "incomeUseShare": 0.25 }
                    },
                    {
                      "id": "cottage",
                      "name": "Cottage",
                      "type": "COTTAGE",
                      "ownerId": "alex",
                      "value": 500000,
                      "adjustedCostBase": 250000,
                      "acquired": {"_type": "DATE", "date": "2020-01-01"},
                      "building": {
                        "capitalCost": 200000,
                        "classNumber": 1,
                        "undepreciatedCapitalCost": 40000
                      },
                      "rental": { "incomeUseShare": 0.40 }
                    }
                  ]
                }
                """);

        assertThat(twoPartialResidences.getDepreciableClasses()).singleElement().satisfies(cls -> {
            assertThat(cls.getClassNumber()).isEqualTo("1");
            assertThat(cls.getUndepreciatedCapitalCost()).isEqualTo(Money.of(100_000));
        });
        assertThat(calculator.calculate(twoPartialResidences).depreciableClasses())
                .hasSize(1);
    }

    private PropertyAtDeathRequest pageRequest(String json) {
        var request = Json.mapper().readValue(json, ProjectionRequest.class);
        var dated = planProjection.dated(request, RunInputs.PLAN);
        return PropertyAtDeathRequests.pageRequest(
                dated.request().getTaxpayers().getFirst(),
                dated,
                PlanningTestUtils.bean(PropertyAtDeathRules.class).separateClassCost());
    }
}
