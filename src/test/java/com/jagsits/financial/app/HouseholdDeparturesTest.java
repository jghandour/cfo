package com.jagsits.financial.app;

import static java.util.Objects.requireNonNull;
import static org.assertj.core.api.Assertions.assertThat;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.projection.PlanNormalizer;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.projection.YearProjection;
import java.time.Year;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import tools.jackson.databind.json.JsonMapper;

/**
 * Verifies Household Departures H1: pre-plan {@code opening.yearBefore} / {@code twoYearsBefore} seeding
 * {@code BaseYearIncomes}, monthly OAS recovery tax withholding (ITA s. 180.2(3)–(4)), and corporate-owned life
 * insurance s. 15(1) / s. 56(2) shareholder benefit allocation when the insured holds no shares.
 */
@SpringBootTest(classes = CfoApplication.class)
@AutoConfigureMockMvc
class HouseholdDeparturesTest {

    @Autowired
    ProjectionEngine engine;

    @Autowired
    PlanNormalizer normalizer;

    @Autowired
    JsonMapper json;

    @Test
    void prePlanBaseYearIncomesStartChildBenefitsAndSalesTaxCreditsInYearOne() {
        String plan = """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1990-01-01",
                      "retirementDate": "2028-01-01",
                      "lifeExpectancy": 38,
                      "opening": {
                        "yearBefore": { "netIncome": 35000 },
                        "twoYearsBefore": { "netIncome": 35000 }
                      }
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Kid",
                      "birthDate": "2022-05-01"
                    }
                  ],
                  "relationships": [
                    { "_type": "PARENT", "parentId": "alex", "childId": "kid" }
                  ],
                  "accounts": [
                    {
                      "_type": "CHEQUING",
                      "id": "cash",
                      "ownerId": "alex",
                      "balance": 10000,
                      "annualReturnRate": 0,
                      "cashFlowAccount": true
                    }
                  ],
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "sal",
                      "personId": "alex",
                      "amount": { "_type": "FIXED", "value": 35000 },
                      "toAccountId": "cash"
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "alex"
                  },
                  "assumptions": {
                    "inflationRate": 0,
                    "chequingReturnRate": 0,
                    "annualReturnRate": 0
                  }
                }
                """;

        var proj = project(plan, false);
        var y2026 = json.valueToTree(year(proj, 2026));
        // With yearBefore and twoYearsBefore seeded, CCB and sales tax credits pay in full throughout 2026 (all 12
        // months, instead of $0 in year 1).
        assertThat(Money.of(y2026.get("nominal").get("childBenefits").asString()))
                .isGreaterThan(Money.of(7_000));
        assertThat(Money.of(y2026.get("nominal").get("salesTaxCredits").asString()))
                .isGreaterThan(Money.of(500));
    }

    @Test
    void oasRecoveryTaxIsWithheldMonthlyFromBaseYearAdjustedIncomeAndCreditedOnReturn() {
        // 2025 OAS recovery threshold is $93,454; with yearBefore & twoYearsBefore adjusted income = $113,454
        // ($20,000 above 2025 threshold -> 15% * $20,000 / 12 = $250.00/month withheld from July–Dec 2026,
        // and >$250/month withheld from Jan–Jun 2026 against indexed 2024 threshold).
        String plan = """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1960-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 68,
                      "oas": {
                        "starts": { "_type": "AGE", "personId": "alex", "age": 65 },
                        "residencyYears": 40
                      },
                      "opening": {
                        "yearBefore": { "netIncome": 113454 },
                        "twoYearsBefore": { "netIncome": 113454 }
                      }
                    }
                  ],
                  "accounts": [
                    {
                      "_type": "CHEQUING",
                      "id": "cash",
                      "ownerId": "alex",
                      "balance": 50000,
                      "annualReturnRate": 0,
                      "cashFlowAccount": true
                    }
                  ],
                  "incomes": [
                    {
                      "_type": "OTHER",
                      "id": "rent",
                      "personId": "alex",
                      "amount": { "_type": "FIXED", "value": 110000 },
                      "toAccountId": "cash"
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "alex"
                  },
                  "assumptions": {
                    "inflationRate": 0,
                    "chequingReturnRate": 0,
                    "annualReturnRate": 0
                  }
                }
                """;

        var proj = project(plan, true);
        var y2026 = year(proj, 2026);
        var flows = json.valueToTree(requireNonNull(y2026.trace())).get("household");
        int oasCount = 0;
        Money totalWithheld = Money.ZERO;
        for (var flow : flows) {
            if ("Income".equals(flow.get("_type").asString())
                    && "OAS".equals(flow.get("character").asString())) {
                oasCount++;
                Money gross = Money.of(flow.get("gross").asString());
                Money net = Money.of(flow.get("amount").asString());
                Money withheld = Money.of(flow.get("withheld").asString());
                assertThat(withheld).isGreaterThan(Money.ZERO);
                assertThat(net).isEqualTo(gross.minus(withheld));
                totalWithheld = totalWithheld.plus(withheld);
                if (flow.get("date").asString().startsWith("2026-07")) {
                    // July 2026 reads base year 2025 ($93,454 threshold): 15% * ($113,454 - $93,454) / 12 = $250.00.
                    assertThat(withheld).isEqualTo(Money.of(250));
                }
            }
        }
        assertThat(oasCount).isEqualTo(12);
        // Withheld tax is credited against T1 total payable, reducing the balance due paid on 2027-04-30.
        var tax = y2026.household().taxes().get(PersonId.of("alex")).nominal();
        var y2027 = year(proj, 2027);
        var flows2027 = json.valueToTree(requireNonNull(y2027.trace())).get("household");
        Money paid2026Balance = Money.ZERO;
        for (var flow : flows2027) {
            if ("TaxBalance".equals(flow.get("_type").asString())) {
                paid2026Balance =
                        paid2026Balance.plus(Money.of(flow.get("amount").asString()));
            }
        }
        assertThat(paid2026Balance).isEqualTo(tax.totalTax().minus(totalWithheld));
    }

    @Test
    void corporateLifeInsurancePolicyInsuringNonShareholderTaxesShareholderUnderSection56_2() {
        // Alex owns 100% of OpCo. OpCo owns a policy insuring non-shareholder Sam and payable to Sam.
        // Under ITA s. 56(2), the $2,400/yr premium benefit is taxed to shareholder Alex, not non-shareholder Sam.
        String plan = """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2028-01-01",
                      "lifeExpectancy": 48
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "sam",
                      "name": "Sam",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2028-01-01",
                      "lifeExpectancy": 49
                    }
                  ],
                  "relationships": [
                    { "_type": "UNION", "type": "MARRIED", "personIds": ["alex", "sam"] }
                  ],
                  "supporterIds": [],
                  "accounts": [
                    {
                      "_type": "CHEQUING",
                      "id": "cash",
                      "ownerId": "alex",
                      "balance": 50000,
                      "annualReturnRate": 0,
                      "cashFlowAccount": true
                    }
                  ],
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "accounts": [
                        {
                          "_type": "CHEQUING",
                          "id": "opco-cash",
                          "balance": 50000,
                          "annualReturnRate": 0,
                          "cashFlowAccount": true
                        }
                      ],
                      "shareClasses": [
                        { "_type": "COMMON", "id": "common", "name": "Common" }
                      ],
                      "shareholders": [
                        {
                          "holderId": "alex",
                          "holdings": [{ "shareClassId": "common", "shares": 100, "adjustedCostBase": 100 }]
                        }
                      ]
                    }
                  ],
                  "lifeInsurance": [
                    {
                      "id": "pol",
                      "name": "Sam Term",
                      "_type": "TERM",
                      "insuredId": "sam",
                      "ownerId": "opco",
                      "beneficiaryId": "sam",
                      "deathBenefit": 500000,
                      "premium": 2400,
                      "premiumFrequency": "YEARLY",
                      "startDate": "2026-01-01",
                      "termYears": 10
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "alex"
                  },
                  "assumptions": {
                    "inflationRate": 0,
                    "chequingReturnRate": 0,
                    "annualReturnRate": 0
                  }
                }
                """;

        var proj = project(plan, false);
        var y2026 = year(proj, 2026);
        assertThat(y2026.household().taxes().get(PersonId.of("alex")).nominal().totalIncome())
                .isEqualTo(Money.of(2_400));
        assertThat(y2026.household().taxes().get(PersonId.of("sam")).nominal().totalIncome())
                .isEqualTo(Money.ZERO);
    }

    private ProjectionEngine.ProjectionResponse project(String planJson, boolean explain) {
        var req = json.readValue(planJson, ProjectionRequest.class);
        normalizer.validate(req);
        var normalized = normalizer.normalize(req);
        return engine.project(normalized.value(), explain);
    }

    private static YearProjection year(ProjectionEngine.ProjectionResponse proj, int y) {
        return proj.years().stream()
                .filter(row -> row.year().equals(Year.of(y)))
                .findFirst()
                .orElseThrow();
    }
}
