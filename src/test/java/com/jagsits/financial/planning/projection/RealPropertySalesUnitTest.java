package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.estate.PropertyAtDeathRules;
import com.jagsits.financial.realty.LandTransferTaxCalculator;
import com.jagsits.financial.realty.RealPropertyCalculator;
import java.time.LocalDate;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class RealPropertySalesUnitTest implements WithAssertions {

    private final PlanProjection planProjection = PlanningTestUtils.bean(PlanProjection.class);
    private final RealPropertyCalculator realPropertyCalculator = PlanningTestUtils.bean(RealPropertyCalculator.class);
    private final LandTransferTaxCalculator landTransferTaxCalculator =
            PlanningTestUtils.bean(LandTransferTaxCalculator.class);

    @Test
    void nonHolderSpouseOpeningHomeOwnedSinceDisqualifiesFirstTimeHomeBuyer() {
        var result = project("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1990-01-01",
                      "retirementDate": "2030-01-01",
                      "lifeExpectancy": 40
                    },
                    {
                      "id": "sam",
                      "_type": "TAXPAYER",
                      "name": "Sam",
                      "birthDate": "1990-01-01",
                      "retirementDate": "2030-01-01",
                      "lifeExpectancy": 40,
                      "opening": {"homeOwnedSince": 2024}
                    }
                  ],
                  "relationships": [
                    {"_type": "UNION", "personIds": ["alex", "sam"], "startDate": "2020-01-01"}
                  ],
                  "supporterIds": [],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 200000}
                  ],
                  "properties": [
                    {
                      "id": "new-home",
                      "name": "New Home",
                      "type": "HOME",
                      "ownerId": "alex",
                      "value": 500000,
                      "growth": {"_type": "NONE"},
                      "acquired": {"_type": "DATE", "date": "2026-06-01"},
                      "purchase": {"fromAccountId": "cash"}
                    }
                  ]
                }
                """);

        assertThat(result.homeBuyersAmountByYear()).isEmpty();
    }

    @Test
    void nonHolderSpousePlanHomeDisqualifiesFirstTimeHomeBuyer() {
        var result = project("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1990-01-01",
                      "retirementDate": "2030-01-01",
                      "lifeExpectancy": 40
                    },
                    {
                      "id": "sam",
                      "_type": "TAXPAYER",
                      "name": "Sam",
                      "birthDate": "1990-01-01",
                      "retirementDate": "2030-01-01",
                      "lifeExpectancy": 40
                    }
                  ],
                  "relationships": [
                    {"_type": "UNION", "personIds": ["alex", "sam"], "startDate": "2020-01-01"}
                  ],
                  "supporterIds": [],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 200000}
                  ],
                  "properties": [
                    {
                      "id": "sam-home",
                      "name": "Sam Home",
                      "type": "HOME",
                      "ownerId": "sam",
                      "value": 400000,
                      "growth": {"_type": "NONE"},
                      "acquired": {"_type": "DATE", "date": "2020-01-01"}
                    },
                    {
                      "id": "new-home",
                      "name": "New Home",
                      "type": "HOME",
                      "ownerId": "alex",
                      "value": 500000,
                      "growth": {"_type": "NONE"},
                      "acquired": {"_type": "DATE", "date": "2026-06-01"},
                      "purchase": {"fromAccountId": "cash"}
                    }
                  ]
                }
                """);

        assertThat(result.homeBuyersAmountByYear()).isEmpty();
    }

    @Test
    void unrelatedCoTaxpayerHomeDoesNotDisqualifyFirstTimeHomeBuyer() {
        var result = project("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1990-01-01",
                      "retirementDate": "2030-01-01",
                      "lifeExpectancy": 40
                    },
                    {
                      "id": "pat",
                      "_type": "TAXPAYER",
                      "name": "Pat",
                      "birthDate": "1990-01-01",
                      "retirementDate": "2030-01-01",
                      "lifeExpectancy": 40
                    }
                  ],
                  "relationships": [
                    {
                      "_type": "UNION",
                      "personIds": ["alex", "pat"],
                      "startDate": "2010-01-01",
                      "endDate": "2020-01-01",
                      "divorceDate": "2020-01-01"
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 200000}
                  ],
                  "properties": [
                    {
                      "id": "pat-home",
                      "name": "Pat Home",
                      "type": "HOME",
                      "ownerId": "pat",
                      "value": 400000,
                      "growth": {"_type": "NONE"},
                      "acquired": {"_type": "DATE", "date": "2020-01-01"}
                    },
                    {
                      "id": "new-home",
                      "name": "New Home",
                      "type": "HOME",
                      "ownerId": "alex",
                      "value": 500000,
                      "growth": {"_type": "NONE"},
                      "acquired": {"_type": "DATE", "date": "2026-06-01"},
                      "purchase": {"fromAccountId": "cash"}
                    }
                  ]
                }
                """);

        assertThat(result.homeBuyersAmountByYear().get(Year.of(2026)))
                .containsEntry(PersonId.of("alex"), Money.of(10_000));
    }

    @Test
    void purchaseCashAndMonthlyRentalCashShareRemainderCentsExactly() {
        var result = project("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1990-01-01",
                      "retirementDate": "2027-01-01",
                      "lifeExpectancy": 37
                    },
                    {
                      "id": "sam",
                      "_type": "TAXPAYER",
                      "name": "Sam",
                      "birthDate": "1990-01-01",
                      "retirementDate": "2027-01-01",
                      "lifeExpectancy": 37
                    }
                  ],
                  "supporterIds": [],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 200000}
                  ],
                  "properties": [
                    {
                      "id": "rental",
                      "name": "Rental",
                      "type": "RENTAL",
                      "ownerId": "alex",
                      "coOwnerId": "sam",
                      "value": 100000,
                      "growth": {"_type": "NONE"},
                      "acquired": {"_type": "DATE", "date": "2026-01-01"},
                      "purchase": {
                        "fromAccountId": "cash",
                        "otherClosingCosts": 0.01
                      },
                      "rental": {
                        "grossRents": 1000
                      }
                    }
                  ]
                }
                """);

        Money purchaseSum = result.flows().purchases().stream()
                .map(RealPropertyFlows.Purchase::amount)
                .collect(Money.summing());
        assertThat(result.flows().purchases()).hasSize(2);
        assertThat(result.flows()
                        .purchases()
                        .get(0)
                        .amount()
                        .minus(result.flows().purchases().get(1).amount())
                        .abs())
                .isEqualTo(Money.of("0.01"));
        assertThat(purchaseSum.cents() % 2).isEqualTo(1);

        Money rentalCash2026 = result.flows().rentalCash().stream()
                .filter(c -> c.date().getYear() == 2026)
                .map(RealPropertyFlows.RentalCash::amount)
                .collect(Money.summing());
        assertThat(rentalCash2026).isEqualTo(Money.of(1_000));
    }

    @Test
    void corporateRentalAlignsWithNonCalendarTaxYearAndGuardsStartDate() {
        var result = project("""
                {
                  "startDate": "2026-04-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1970-01-01",
                      "retirementDate": "2030-01-01",
                      "lifeExpectancy": 60
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 50000}
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "province": "ON",
                      "taxYearEnd": "--06-30",
                      "closes": {"_type": "DATE", "date": "2028-09-30"},
                      "shareClasses": [{"id": "common", "_type": "COMMON", "paidUpCapital": 0}],
                      "shareholders": [{"holderId": "alex", "holdings": [{"shareClassId": "common", "shares": 100}]}],
                      "accounts": [
                        {"id": "corp-cash", "_type": "CHEQUING", "name": "Corp Cash", "balance": 50000}
                      ],
                      "properties": [
                        {
                          "id": "corp-rental",
                          "name": "Corp Rental",
                          "type": "RENTAL",
                          "value": 500000,
                          "adjustedCostBase": 500000,
                          "growth": {"_type": "NONE"},
                          "acquired": {"_type": "DATE", "date": "2020-01-01"},
                          "rental": {
                            "grossRents": 12000
                          }
                        }
                      ]
                    }
                  ]
                }
                """);

        // No corporate rental cash flow emitted before startDate (2026-04-01)
        assertThat(result.flows().corporateRentalCash())
                .allSatisfy(c -> assertThat(c.date()).isAfterOrEqualTo(LocalDate.parse("2026-04-01")));

        // Corporate rental income booked on fiscal year ends (Jun 30) and closing date (Sep 30), never Dec 31
        assertThat(result.flows().corporateRentalIncome())
                .extracting(RealPropertyFlows.CorporateRentalIncome::date)
                .containsExactly(
                        LocalDate.parse("2026-06-30"),
                        LocalDate.parse("2027-06-30"),
                        LocalDate.parse("2028-06-30"),
                        LocalDate.parse("2028-09-30"));

        // Full fiscal years earn $12,000; closing short fiscal year (Jul 1..Sep 30 = 3 months) earns $3,000
        assertThat(result.flows().corporateRentalIncome())
                .extracting(RealPropertyFlows.CorporateRentalIncome::amount)
                .containsExactly(Money.of(12_000), Money.of(12_000), Money.of(12_000), Money.of(3_000));

        // Closing short fiscal year emits cash for Jul, Aug, Sep 2028 ($1,000 each)
        var closingYearCash = result.flows().corporateRentalCash().stream()
                .filter(c -> !c.date().isBefore(LocalDate.parse("2028-07-01")))
                .toList();
        assertThat(closingYearCash)
                .extracting(RealPropertyFlows.CorporateRentalCash::date)
                .containsExactly(
                        LocalDate.parse("2028-07-01"), LocalDate.parse("2028-08-01"), LocalDate.parse("2028-09-01"));
    }

    @Test
    void principalResidenceYearsDesignatedDeserializesAsYearSet() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1970-01-01",
                      "retirementDate": "2030-01-01",
                      "lifeExpectancy": 60,
                      "opening": {"principalResidenceYearsDesignated": [2020, 2021]}
                    }
                  ],
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 50000}
                  ]
                }
                """, ProjectionRequest.class);

        assertThat(request.getTaxpayers().getFirst().getOpening().getPrincipalResidenceYearsDesignated())
                .containsExactlyInAnyOrder(Year.of(2020), Year.of(2021));
    }

    @Test
    void nonResidentAcquisitionYearDropsPlusOneOnPrincipalResidenceAtDeath() {
        var result = project("""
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
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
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
                      "growth": {"_type": "NONE"},
                      "acquired": {"_type": "DATE", "date": "2025-01-01"}
                    }
                  ]
                }
                """);

        // Acquired in 2025 while non-resident for all of 2025, resident in 2026 (C = 2, B = 1, no +1 per s. 40(2)(b)):
        // gain $200,000, PRE $100,000, taxable capital gain on property at death $100,000.
        assertThat(result.realEstateGainsAtDeath().get(Year.of(2026)))
                .containsEntry(PersonId.of("alex"), Money.of(100_000));
    }

    @Test
    void partialIncomeResidenceAtDeathSplitsPersonalBuildingAndLandShares() {
        var result = project("""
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
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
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
                      "growth": {"_type": "NONE"},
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

        // 75% personal exempt; 25% building ($150k proceeds, $75k cost -> $75k gain, $60k UCC -> $15k recapture);
        // 25% land ($100k proceeds, $50k cost -> $50k gain). Total capital gain $125,000; rental recapture $15,000.
        assertThat(result.realEstateGainsAtDeath().get(Year.of(2026)))
                .containsEntry(PersonId.of("alex"), Money.of(125_000));
        assertThat(result.rentalIncomeByYear().get(Year.of(2026))).containsEntry(PersonId.of("alex"), Money.of(15_000));
    }

    @Test
    void futureRentalOnHomePreservesPrincipalResidenceExemptionAtDeathAndPoolsNonPrincipalClasses() {
        var futureRental = project("""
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
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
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
                      "growth": {"_type": "NONE"},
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

        // Rental hasn't begun by death (2026-12-31): home stays 100% principal residence with full PRE.
        assertThat(futureRental.realEstateGainsAtDeath()).isEmpty();

        var twoPartialResidences = project("""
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
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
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
                      "growth": {"_type": "NONE"},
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
                      "growth": {"_type": "NONE"},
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

        // Both residences have incomeUseShare <= 0.5 and Class 1, so they pool into one Class 1 (Reg. 1101(1))
        // rather than crashing on duplicate non-separate classes.
        assertThat(twoPartialResidences.realEstateGainsAtDeath().get(Year.of(2026)))
                .containsKey(PersonId.of("alex"));
    }

    private RealPropertySales.Result project(String body) {
        var request = Json.mapper().readValue(body, ProjectionRequest.class);
        var plan = planProjection.dated(request, RunInputs.PLAN);
        var projectedValues = new LinkedHashMap<Year, Map<PropertyId, Money>>();
        var valuesByProperty = new LinkedHashMap<PropertyId, Money>();
        plan.request().getProperties().forEach(p -> valuesByProperty.put(p.getId(), p.getValue()));
        plan.timeline().years().forEach(y -> projectedValues.put(y, valuesByProperty));
        return RealPropertySales.project(RealPropertySales.Inputs.builder()
                .plan(plan)
                .projectedValues(projectedValues)
                .mortgagePayoffsAtSale(Map.of())
                .mortgageInterestByProperty(Map.of())
                .mortgageAdvancesByProperty(Map.of())
                .cashFlowAccountId(AccountId.of("cash"))
                .propertyAtDeath(PlanningTestUtils.propertyAtDeathCalculator())
                .separateClassCost(
                        PlanningTestUtils.bean(PropertyAtDeathRules.class).separateClassCost())
                .realPropertyCalculator(realPropertyCalculator)
                .landTransferTaxCalculator(landTransferTaxCalculator)
                .taxRules(PlanningTestUtils.personalTaxRules())
                .build());
    }
}
