package com.jagsits.financial.app;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.projection.PlanNormalizer;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.projection.YearProjection;
import java.time.Year;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import tools.jackson.databind.json.JsonMapper;

/** End-to-end projection tests for Real estate Slice 3 (rentals, CCA, mortgage interest on T776, change of use). */
@SpringBootTest(classes = CfoApplication.class)
@AutoConfigureMockMvc
class RentalProjectionTest implements WithAssertions {

    @Autowired
    ProjectionEngine engine;

    @Autowired
    PlanNormalizer normalizer;

    @Autowired
    JsonMapper json;

    @Test
    void rentalIncomeWithMortgageInterestCcaAndRecaptureAtSale() {
        var projection = project("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1975-01-01",
                      "retirementDate": "2025-01-01",
                      "lifeExpectancy": 55
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {
                      "id": "cash",
                      "_type": "CHEQUING",
                      "name": "Cash",
                      "ownerId": "alex",
                      "balance": 100000,
                      "annualReturnRate": 0
                    }
                  ],
                  "properties": [
                    {
                      "id": "duplex",
                      "name": "Rental Duplex",
                      "type": "RENTAL",
                      "ownerId": "alex",
                      "value": 500000,
                      "adjustedCostBase": 400000,
                      "growth": {"_type": "NONE"},
                      "acquired": {"_type": "DATE", "date": "2020-01-01"},
                      "sold": {"_type": "DATE", "date": "2028-12-31"},
                      "sale": {"proceedsToAccountId": "cash"},
                      "building": {
                        "capitalCost": 300000,
                        "classNumber": 1,
                        "undepreciatedCapitalCost": 250000
                      },
                      "rental": {
                        "grossRents": 36000,
                        "propertyTaxes": 4000,
                        "insurance": 2000,
                        "growth": {"_type": "NONE"},
                        "rentsToAccountId": "cash"
                      }
                    }
                  ],
                  "debts": [
                    {
                      "id": "mtg",
                      "name": "Rental Mortgage",
                      "type": "MORTGAGE",
                      "ownerId": "alex",
                      "fromAccountId": "cash",
                      "securedByPropertyId": "duplex",
                      "borrowedToAcquirePropertyId": "duplex",
                      "balance": 200000,
                      "interestRate": 0.05,
                      "amortizationYears": 25
                    }
                  ]
                }
                """);

        var alex = PersonId.of("alex");
        var year2026 = yearOf(projection, 2026).household().taxes().get(alex).nominal();
        var year2028 = yearOf(projection, 2028).household().taxes().get(alex).nominal();

        // 2026: rental income (36k - 6k expenses - ~9.8k mortgage interest on T776 - 10k CCA) is taxed on T1 line 12600
        assertThat(year2026.totalIncome()).isGreaterThan(Money.ZERO);
        // 2028: sale at 500k (building share 300/400 = 75% -> 375k >= 300k capital cost) triggers recapture + 100k gain
        assertThat(year2028.totalTax()).isGreaterThan(year2026.totalTax());
    }

    @Test
    void homeBecomesRentalChangeOfUseElectedVsNotElected() {
        String template = """
                {
                  "startDate": "2026-01-01",
                  "realPropertyPolicy": {"changeOfUse": "%s"},
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1975-01-01",
                      "retirementDate": "2025-01-01",
                      "lifeExpectancy": 55
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {
                      "id": "cash",
                      "_type": "CHEQUING",
                      "name": "Cash",
                      "ownerId": "alex",
                      "balance": 100000,
                      "annualReturnRate": 0
                    }
                  ],
                  "properties": [
                    {
                      "id": "home",
                      "name": "Home",
                      "type": "HOME",
                      "ownerId": "alex",
                      "value": 600000,
                      "adjustedCostBase": 400000,
                      "growth": {"_type": "NONE"},
                      "acquired": {"_type": "DATE", "date": "2020-01-01"},
                      "rental": {
                        "grossRents": 30000,
                        "propertyTaxes": 5000,
                        "growth": {"_type": "NONE"},
                        "rentedFrom": {"_type": "DATE", "date": "2027-01-01"},
                        "rentsToAccountId": "cash"
                      }
                    }
                  ]
                }
                """;

        var alex = PersonId.of("alex");
        var elected = project(template.formatted("ELECTED"));
        var notElected = project(template.formatted("NOT_ELECTED"));

        // Elected (s. 45(2)): no CCA in 2028 -> higher 2028 tax than NOT_ELECTED (which gets s. 13(7)(b) building UCC &
        // CCA)
        Money tax2028Elected =
                yearOf(elected, 2028).household().taxes().get(alex).nominal().totalTax();
        Money tax2028NotElected =
                yearOf(notElected, 2028).household().taxes().get(alex).nominal().totalTax();
        assertThat(tax2028Elected).isGreaterThan(tax2028NotElected);
    }

    private ProjectionEngine.ProjectionResponse project(String requestJson) {
        return engine.project(
                normalizer
                        .normalize(json.readValue(requestJson, ProjectionRequest.class))
                        .value(),
                false);
    }

    private static YearProjection yearOf(ProjectionEngine.ProjectionResponse plan, int year) {
        return plan.years().stream()
                .filter(y -> y.year().equals(Year.of(year)))
                .findFirst()
                .orElseThrow();
    }
}
