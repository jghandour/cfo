package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class MedicalExpenseOptimizerTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("p1");
    private static final PersonId SAM = PersonId.of("p2");

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();
    private final PlanNormalizer planNormalizer = PlanningTestUtils.planNormalizer();

    @Test
    void shiftsMedicalExpenseFromHigherIncomeAccountOwnerToLowerIncomeSpouse() {
        var request = parse("""
                {
                  "startDate": "2026-01-01",
                  "supporterIds": [],
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2026-12-31",
                      "lifeExpectancy": 46
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2026-12-31",
                      "lifeExpectancy": 46
                    }
                  ],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0,
                    "annualReturnRate": 0
                  },
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "alex-sal",
                      "name": "Alex salary",
                      "personId": "p1",
                      "amount": { "_type": "FIXED", "value": 150000 },
                      "frequency": "YEARLY",
                      "starts": { "_type": "DATE", "date": "2026-01-01" },
                      "toAccountId": "alex-cheq"
                    },
                    {
                      "_type": "SALARY",
                      "id": "sam-sal",
                      "name": "Sam salary",
                      "personId": "p2",
                      "amount": { "_type": "FIXED", "value": 40000 },
                      "frequency": "YEARLY",
                      "starts": { "_type": "DATE", "date": "2026-01-01" },
                      "toAccountId": "sam-cheq"
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      {
                        "id": "dental",
                        "name": "Dental",
                        "amount": { "_type": "FIXED", "value": 5000 },
                        "frequency": "SINGLE",
                        "starts": { "_type": "DATE", "date": "2026-06-01" },
                        "fromAccountId": "alex-cheq",
                        "credit": "MEDICAL_EXPENSE",
                        "forPersonId": "p1"
                      }
                    ]
                  },
                  "accounts": [
                    {
                      "id": "alex-cheq",
                      "name": "Alex Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 50000,
                      "annualReturnRate": 0
                    },
                    {
                      "id": "sam-cheq",
                      "name": "Sam Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p2",
                      "balance": 50000,
                      "annualReturnRate": 0
                    }
                  ]
                }
                """);

        var projection = engine.project(planNormalizer.normalize(request).value(), false);
        var year = projection.years().getFirst();
        var alexTax = year.household().taxes().get(ALEX).nominal();
        var samTax = year.household().taxes().get(SAM).nominal();

        // Sam has lower net income ($40k -> 3% threshold ~$1,200) than Alex ($150k -> max threshold),
        // so the optimizer shifts the $5,000 expense paid from Alex's account onto Sam's return.
        assertThat(alexTax.federalCredits().medicalExpenses()).isEqualByComparingTo(Money.ZERO);
        assertThat(samTax.federalCredits().medicalExpenses()).isGreaterThan(Money.of("3000"));
    }

    @Test
    void splitsAttendantCareAboveFederalCapAcrossBothSpouses() {
        var request = parse("""
                {
                  "startDate": "2026-01-01",
                  "supporterIds": [],
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2026-12-31",
                      "lifeExpectancy": 47,
                      "disabilityTaxCredit": true
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2026-12-31",
                      "lifeExpectancy": 47
                    }
                  ],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0,
                    "annualReturnRate": 0
                  },
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "alex-sal",
                      "name": "Alex salary",
                      "personId": "p1",
                      "amount": { "_type": "FIXED", "value": 80000 },
                      "frequency": "YEARLY",
                      "starts": { "_type": "DATE", "date": "2026-01-01" },
                      "toAccountId": "alex-cheq"
                    },
                    {
                      "_type": "SALARY",
                      "id": "sam-sal",
                      "name": "Sam salary",
                      "personId": "p2",
                      "amount": { "_type": "FIXED", "value": 80000 },
                      "frequency": "YEARLY",
                      "starts": { "_type": "DATE", "date": "2026-01-01" },
                      "toAccountId": "sam-cheq"
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      {
                        "id": "attendant",
                        "name": "Attendant care",
                        "amount": { "_type": "FIXED", "value": 18000 },
                        "frequency": "SINGLE",
                        "starts": { "_type": "DATE", "date": "2026-06-01" },
                        "fromAccountId": "alex-cheq",
                        "credit": "MEDICAL_EXPENSE",
                        "medicalKind": "ATTENDANT_CARE_CAP",
                        "forPersonId": "p1"
                      }
                    ]
                  },
                  "accounts": [
                    {
                      "id": "alex-cheq",
                      "name": "Alex Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 50000,
                      "annualReturnRate": 0
                    },
                    {
                      "id": "sam-cheq",
                      "name": "Sam Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p2",
                      "balance": 50000,
                      "annualReturnRate": 0
                    }
                  ]
                }
                """);

        var projection = engine.project(planNormalizer.normalize(request).value(), false);
        var year = projection.years().getFirst();
        var alexTax = year.household().taxes().get(ALEX).nominal();
        var samTax = year.household().taxes().get(SAM).nominal();

        // Splitting $18,000 attendant care ($9,000 each) avoids the $10,000 federal per-payer cap
        // (s. 118.2(2)(b.1)), so both spouses claim positive federal medical expenses.
        assertThat(alexTax.federalCredits().medicalExpenses()).isGreaterThan(Money.of("6000"));
        assertThat(samTax.federalCredits().medicalExpenses()).isGreaterThan(Money.of("6000"));
    }

    private static ProjectionRequest parse(String json) {
        return Json.mapper().readValue(json, ProjectionRequest.class);
    }
}
