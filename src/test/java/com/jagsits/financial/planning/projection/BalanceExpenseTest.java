package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class BalanceExpenseTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("p1");
    private static final AccountId CHEQUING = AccountId.of("chequing");
    private static final AccountId INVESTMENTS = AccountId.of("investments");

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();
    private final PlanNormalizer planNormalizer = PlanningTestUtils.planNormalizer();

    @Test
    void balanceExpenseLiquidatesNonRegisteredAccountAndRealizesGains() {
        var request = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2020-01-01",
                      "lifeExpectancy": 47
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
                    "expenses": [
                      {
                        "id": "renovation",
                        "name": "Renovation",
                        "amount": { "_type": "BALANCE" },
                        "frequency": "SINGLE",
                        "starts": { "_type": "DATE", "date": "2026-06-01" },
                        "fromAccountId": "investments",
                        "survivorFactor": 0.5,
                        "schedule": [{ "fromAge": 40, "toAge": 50, "factor": 0.25 }]
                      }
                    ]
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 10000,
                      "annualReturnRate": 0
                    },
                    {
                      "id": "investments",
                      "name": "Renovation Fund",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {
                            "id": "eq",
                            "name": "Equity",
                            "security": "XEQT",
                            "balance": 50000,
                            "adjustedCostBase": 20000,
                            "annualReturnRate": 0
                          }
                        ]
                      }
                    }
                  ]
                }
                """);

        var result = engine.project(request, false);
        var y2026 = result.years().getFirst();
        var investments = y2026.household().accounts().get(INVESTMENTS).nominal();
        var chequing = y2026.household().accounts().get(CHEQUING).nominal();
        var alexTax = y2026.household().taxes().get(ALEX).nominal();

        assertThat(investments.opening()).isEqualTo(Money.of(50_000));
        assertThat(investments.withdrawals()).isEqualTo(Money.of(50_000));
        assertThat(investments.closing()).isEqualTo(Money.ZERO);
        assertThat(investments.adjustedCostBase()).isEqualTo(Money.ZERO);
        assertThat(investments.realizedGain()).isEqualTo(Money.of(30_000));
        assertThat(alexTax.income().sharesGainOrLoss()).isEqualTo(Money.of(30_000));
        assertThat(y2026.nominal().flows().spending()).isEqualTo(Money.of(50_000));
        assertThat(chequing.withdrawals()).isEqualTo(Money.ZERO);
        assertThat(y2026.nominal().flows().shortfall()).isEqualTo(Money.ZERO);
    }

    @Test
    void balanceExpenseSpendsCashAboveMinimumBalance() {
        var request = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2020-01-01",
                      "lifeExpectancy": 47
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
                    "expenses": [
                      {
                        "id": "renovation",
                        "name": "Move",
                        "amount": { "_type": "BALANCE" },
                        "frequency": "SINGLE",
                        "starts": { "_type": "DATE", "date": "2026-06-01" },
                        "fromAccountId": "savings"
                      }
                    ]
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 10000,
                      "annualReturnRate": 0
                    },
                    {
                      "id": "savings",
                      "name": "Move Savings",
                      "_type": "SAVINGS",
                      "ownerId": "p1",
                      "balance": 12000,
                      "minimumBalance": 2000,
                      "annualReturnRate": 0
                    }
                  ]
                }
                """);

        var result = engine.project(request, false);
        var y2026 = result.years().getFirst();
        var savings = y2026.household().accounts().get(AccountId.of("savings")).nominal();

        assertThat(savings.withdrawals()).isEqualTo(Money.of(10_000));
        assertThat(savings.closing()).isEqualTo(Money.of(2_000));
        assertThat(y2026.nominal().flows().spending()).isEqualTo(Money.of(10_000));
        assertThat(y2026.household().accounts().get(CHEQUING).nominal().withdrawals())
                .isEqualTo(Money.ZERO);
    }

    @Test
    void balanceExpenseCreditsResolvedDonationAmount() {
        var request = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2020-01-01",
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
                      "id": "income",
                      "personId": "p1",
                      "amount": { "_type": "FIXED", "value": 100000 },
                      "frequency": "YEARLY",
                      "ends": { "_type": "DATE", "date": "2027-01-01" }
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      {
                        "id": "gift",
                        "name": "Gift",
                        "amount": { "_type": "BALANCE" },
                        "frequency": "SINGLE",
                        "starts": { "_type": "DATE", "date": "2026-06-01" },
                        "fromAccountId": "savings",
                        "credit": "DONATION"
                      }
                    ]
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 10000,
                      "annualReturnRate": 0
                    },
                    {
                      "id": "savings",
                      "name": "Giving Fund",
                      "_type": "SAVINGS",
                      "ownerId": "p1",
                      "balance": 5000,
                      "annualReturnRate": 0
                    }
                  ]
                }
                """);

        var result = engine.project(request, false);
        var y2026 = result.years().getFirst();
        assertThat(y2026.household().taxes().get(ALEX).nominal().allowableDonations())
                .isEqualTo(Money.of(5_000));
    }

    @Test
    void rejectsBalanceExpenseWithoutFromAccountId() {
        var request = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2020-01-01",
                      "lifeExpectancy": 47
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
                    "expenses": [
                      {
                        "id": "renovation",
                        "name": "Renovation",
                        "amount": { "_type": "BALANCE" },
                        "frequency": "SINGLE",
                        "starts": { "_type": "DATE", "date": "2026-06-01" }
                      }
                    ]
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 10000,
                      "annualReturnRate": 0
                    }
                  ]
                }
                """);

        assertThatThrownBy(() -> planNormalizer.validate(request))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .containsExactly(ValidationError.of(
                                        "budget.expenses[0].fromAccountId", "must be given when amount is BALANCE")));
    }

    @Test
    void rejectsBalanceExpenseFromLockedInAccount() {
        var request = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2020-01-01",
                      "lifeExpectancy": 47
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
                    "expenses": [
                      {
                        "id": "renovation",
                        "name": "Renovation",
                        "amount": { "_type": "BALANCE" },
                        "frequency": "SINGLE",
                        "starts": { "_type": "DATE", "date": "2026-06-01" },
                        "fromAccountId": "lira"
                      }
                    ]
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 10000,
                      "annualReturnRate": 0
                    },
                    {
                      "id": "lira",
                      "name": "LIRA",
                      "_type": "LIRA",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 20000
                      }
                    }
                  ]
                }
                """);

        assertThatThrownBy(() -> planNormalizer.validate(request))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .containsExactly(ValidationError.of(
                                        "budget.expenses[0].amount._type", "is not allowed from a locked-in account")));
    }

    @Test
    void rejectsBalanceExpenseWithIncompatibleOptions() {
        var request = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2020-01-01",
                      "lifeExpectancy": 47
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
                    "expenses": [
                      {
                        "id": "bad",
                        "name": "Bad",
                        "amount": { "_type": "BALANCE" },
                        "frequency": "SINGLE",
                        "starts": { "_type": "DATE", "date": "2026-06-01" },
                        "fromAccountId": "investments",
                        "credit": "DONATION",
                        "inKind": true,
                        "carryingChargeFor": "investments",
                        "paidBy": { "corporationId": "opco" },
                        "businessPart": { "businessId": "biz" }
                      }
                    ]
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 10000,
                      "annualReturnRate": 0
                    },
                    {
                      "id": "investments",
                      "name": "Investments",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {
                            "id": "eq",
                            "name": "Equity",
                            "security": "XEQT",
                            "balance": 10000,
                            "adjustedCostBase": 10000,
                            "annualReturnRate": 0
                          }
                        ]
                      }
                    }
                  ],
                  "businesses": [
                    {
                      "id": "biz",
                      "name": "Biz",
                      "ownerId": "p1"
                    }
                  ],
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "shareholders": [{ "holderId": "p1", "activeInBusiness": true }],
                      "accounts": [
                        {
                          "id": "opco-cash",
                          "name": "OpCo Cash",
                          "_type": "CHEQUING",
                          "balance": 10000,
                          "annualReturnRate": 0
                        }
                      ]
                    }
                  ]
                }
                """);

        assertThatThrownBy(() -> planNormalizer.validate(request))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .contains(
                                        ValidationError.of(
                                                "budget.expenses[0].inKind", "must be false when amount is BALANCE"),
                                        ValidationError.of(
                                                "budget.expenses[0].carryingChargeFor",
                                                "must be left out when amount is BALANCE"),
                                        ValidationError.of(
                                                "budget.expenses[0].paidBy", "must be left out when amount is BALANCE"),
                                        ValidationError.of(
                                                "budget.expenses[0].businessPart",
                                                "must be left out when amount is BALANCE")));
    }

    private static ProjectionRequest parse(String json) {
        return Json.mapper().readValue(json, ProjectionRequest.class);
    }
}
