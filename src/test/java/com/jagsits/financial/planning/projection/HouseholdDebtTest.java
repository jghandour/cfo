package com.jagsits.financial.planning.projection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.DebtId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import org.junit.jupiter.api.Test;

class HouseholdDebtTest {

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();

    @Test
    void amortizingLoanPaysOffAndReducesNetWorth() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2027-01-01",
                      "lifeExpectancy": 52
                    }
                  ],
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
                      "balance": 50000,
                      "annualReturnRate": 0
                    }
                  ],
                  "debts": [
                    {
                      "id": "car-loan",
                      "name": "Car Loan",
                      "type": "LOAN",
                      "ownerId": "p1",
                      "balance": 12000,
                      "interestRate": 0.06,
                      "payment": 1000,
                      "frequency": "MONTHLY"
                    }
                  ]
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var year2026 = response.years().get(0);
        var year2027 = response.years().get(1);
        var loan2026 = year2026.household().debts().get(DebtId.of("car-loan")).nominal();
        var loan2027 = year2027.household().debts().get(DebtId.of("car-loan")).nominal();

        // 12 monthly payments of $1,000 at 6%/12 = 0.5% per month leave a small balance at end of 2026, paid off in
        // 2027.
        assertThat(loan2026.openingBalance()).isEqualTo(Money.of(12000));
        assertThat(loan2026.totalPaid()).isEqualTo(Money.of(12000));
        assertThat(loan2026.interestPaid()).isGreaterThan(Money.ZERO);
        assertThat(loan2026.closingBalance()).isGreaterThan(Money.ZERO);
        assertThat(year2026.nominal().debts()).isEqualTo(loan2026.closingBalance());
        // Household net worth = chequing closing balance - loan closing balance (no tax owing).
        assertThat(year2026.nominal().netWorth().household())
                .isEqualTo(year2026.nominal().accountBalances().minus(loan2026.closingBalance()));

        // Paid off completely in 2027.
        assertThat(loan2027.closingBalance()).isEqualTo(Money.ZERO);
        assertThat(year2027.nominal().debts()).isEqualTo(Money.ZERO);
    }

    @Test
    void interestOnlyHelocDeductsInterestAndReducesProbateValue() {
        String template = """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 50
                    }
                  ],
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
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "sal",
                      "name": "Salary",
                      "personId": "p1",
                      "amount": { "_type": "FIXED", "value": 100000 },
                      "frequency": "YEARLY"
                    }
                  ],
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 100000,
                      "annualReturnRate": 0
                    }
                  ],
                  "properties": [
                    {
                      "id": "home",
                      "name": "Home",
                      "type": "HOME",
                      "principalResidence": true,
                      "ownerId": "p1",
                      "value": 500000
                    }
                  ],
                  "debts": [
                    {
                      "id": "heloc",
                      "name": "Investment HELOC",
                      "type": "HELOC",
                      "ownerId": "p1",
                      "balance": 200000,
                      "interestRate": 0.06,
                      "frequency": "MONTHLY",
                      "interestDeductible": true%s
                    }
                  ]
                }
                """;

        var secured = engine.project(
                Json.mapper()
                        .readValue(template.formatted(", \"securedByPropertyId\": \"home\""), ProjectionRequest.class),
                false);
        var unsecured = engine.project(Json.mapper().readValue(template.formatted(""), ProjectionRequest.class), false);

        var heloc = secured.years()
                .getFirst()
                .household()
                .debts()
                .get(DebtId.of("heloc"))
                .nominal();
        // Interest-only: principal stays at $200,000; 12 months * ($200,000 * 0.06 / 12) = $12,000 interest.
        assertThat(heloc.closingBalance()).isEqualTo(Money.of(200000));
        assertThat(heloc.principalPaid()).isEqualTo(Money.ZERO);
        assertThat(heloc.interestPaid()).isEqualTo(Money.of(12000));

        // Deductible interest claimed on T1 line 22100 reduces taxable income by $12,000.
        var tax = secured.years()
                .getFirst()
                .household()
                .taxes()
                .get(PersonId.of("p1"))
                .nominal();
        assertThat(tax.carryingCharges()).isEqualTo(Money.of(12000));

        // Secured HELOC reduces the home's probate value by $200,000 -> lower Ontario probate tax ($3,000 less at
        // 1.5%).
        Money securedProbate =
                secured.summary().estates().getFirst().nominal().probate().tax();
        Money unsecuredProbate =
                unsecured.summary().estates().getFirst().nominal().probate().tax();
        assertThat(unsecuredProbate.minus(securedProbate)).isEqualTo(Money.of(3000));
    }

    @Test
    void coOwnedDeductibleLineOfCreditSplitsCarryingChargesEqually() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 50
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1978-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 48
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
                    "ageBasisPersonId": "p1",
                    "expenses": []
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 50000,
                      "annualReturnRate": 0
                    }
                  ],
                  "debts": [
                    {
                      "id": "loc",
                      "name": "Joint LOC",
                      "type": "LINE_OF_CREDIT",
                      "ownerId": "p1",
                      "coOwnerId": "p2",
                      "balance": 100000,
                      "interestRate": 0.06,
                      "frequency": "MONTHLY",
                      "interestDeductible": true
                    }
                  ]
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var taxes = response.years().getFirst().household().taxes();
        assertThat(taxes.get(PersonId.of("p1")).nominal().carryingCharges()).isEqualTo(Money.of(3000));
        assertThat(taxes.get(PersonId.of("p2")).nominal().carryingCharges()).isEqualTo(Money.of(3000));
    }

    @Test
    void refusesInvalidDebtReferences() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 50
                    }
                  ],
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
                      "balance": 50000,
                      "annualReturnRate": 0
                    }
                  ],
                  "debts": [
                    {
                      "id": "bad-heloc",
                      "name": "Bad HELOC",
                      "type": "HELOC",
                      "ownerId": "p1",
                      "coOwnerId": "p1",
                      "balance": 10000,
                      "interestRate": 0.05,
                      "fromAccountId": "missing-acct",
                      "securedByPropertyId": "missing-prop"
                    }
                  ]
                }
                """, ProjectionRequest.class);

        assertThatThrownBy(() -> engine.project(request, false))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("debts[0].coOwnerId")
                .hasMessageContaining("debts[0].fromAccountId")
                .hasMessageContaining("debts[0].securedByPropertyId");
    }
}
