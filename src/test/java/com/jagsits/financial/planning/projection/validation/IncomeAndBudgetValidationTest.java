package com.jagsits.financial.planning.projection.validation;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.planning.projection.PlanNormalizer;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Validation of incomes, bonuses, payroll, budget, HST, instalments, and life insurance policies.
 */
class IncomeAndBudgetValidationTest implements WithAssertions {

    private final PlanNormalizer planNormalizer = PlanningTestUtils.planNormalizer();

    @Test
    void refusesBonuses() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2030-01-01",
                      "lifeExpectancy": 51
                    }
                  ],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0,
                    "annualReturnRate": 0
                  },
                  "budget": {
                    "ageBasisPersonId": "p1"
                  },
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "salary",
                      "personId": "p1",
                      "payerId": "opco",
                      "eiExempt": true,
                      "amount": {
                        "_type": "FIXED",
                        "value": 5000
                      },
                      "frequency": "MONTHLY",
                      "lastPayLastYear": {
                        "payDate": "2024-12-31",
                        "regularRemuneration": {
                          "grossPay": 100,
                          "enhancedCpp": 150
                        }
                      }
                    },
                    {
                      "_type": "SALARY",
                      "id": "into-rrsp",
                      "personId": "p1",
                      "amount": {
                        "_type": "FIXED",
                        "value": 100
                      },
                      "frequency": "MONTHLY",
                      "toAccountId": "rrsp"
                    },
                    {
                      "_type": "SALARY",
                      "id": "outside-bonus",
                      "personId": "p1",
                      "bonusToId": "salary",
                      "payerId": "opco",
                      "provinceOfEmployment": "ON",
                      "eiExempt": true,
                      "amount": {
                        "_type": "FIXED",
                        "value": 1000
                      },
                      "frequency": "YEARLY",
                      "lastPayLastYear": {
                        "payDate": "2025-12-31",
                        "regularRemuneration": {
                          "grossPay": 100
                        }
                      }
                    },
                    {
                      "_type": "SALARY",
                      "id": "bonus-to-dividend",
                      "personId": "p1",
                      "bonusToId": "dividend",
                      "amount": {
                        "_type": "FIXED",
                        "value": 1000
                      },
                      "frequency": "YEARLY"
                    },
                    {
                      "_type": "SALARY",
                      "id": "bonus-to-bonus",
                      "personId": "p1",
                      "bonusToId": "outside-bonus",
                      "amount": {
                        "_type": "FIXED",
                        "value": 1000
                      },
                      "frequency": "YEARLY"
                    },
                    {
                      "_type": "SALARY",
                      "id": "bonus-at-ympe",
                      "personId": "p1",
                      "bonusToId": "salary",
                      "amount": {
                        "_type": "YMPE"
                      },
                      "frequency": "YEARLY"
                    },
                    {
                      "_type": "SALARY",
                      "id": "bonus-into-group-rrsp",
                      "personId": "p1",
                      "bonusToId": "salary",
                      "amount": {
                        "_type": "FIXED",
                        "value": 1000
                      },
                      "frequency": "YEARLY",
                      "toAccountId": "group-rrsp"
                    },
                    {
                      "_type": "SALARY",
                      "id": "bonus-to-rrsp-salary",
                      "personId": "p1",
                      "bonusToId": "into-rrsp",
                      "amount": {
                        "_type": "FIXED",
                        "value": 1000
                      },
                      "frequency": "YEARLY"
                    },
                    {
                      "_type": "DIVIDEND",
                      "id": "dividend",
                      "personId": "p1",
                      "amount": {
                        "_type": "FIXED",
                        "value": 1000
                      }
                    }
                  ],
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 50000
                    },
                    {
                      "id": "rrsp",
                      "name": "RRSP",
                      "_type": "RRSP",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 0
                      }
                    },
                    {
                      "id": "group-rrsp",
                      "name": "Group RRSP",
                      "_type": "GROUP_RRSP",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 0
                      }
                    }
                  ],
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "shareholders": [
                        {
                          "holderId": "p1"
                        }
                      ],
                      "accounts": [
                        {
                          "id": "opco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 10000
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of("incomes[5].amount._type", "is not allowed here"),
                ValidationError.of("incomes[2].lastPayLastYear", "must be empty for a bonus"),
                ValidationError.of("incomes[0].lastPayLastYear.payDate", "must be in the year before the plan's start"),
                ValidationError.of("incomes[2].provinceOfEmployment", "must be empty for a bonus"),
                ValidationError.of("incomes[2].eiExempt", "must be empty for a bonus"),
                ValidationError.of("incomes[4].bonusToId", "must not be a bonus itself"),
                ValidationError.of("incomes[3].bonusToId", "must be a salary of the same person"),
                ValidationError.of(
                        "incomes[0].lastPayLastYear.regularRemuneration.registeredPlanContributions",
                        "with the support payments, union dues and enhanced CPP, must not be more than the gross pay, arrears and taxable benefits they're deducted from"),
                ValidationError.of("incomes[7].bonusToId", "must be a salary paid in cash"),
                ValidationError.of("incomes[2].payerId", "must be empty for a bonus"));
    }

    @Test
    void refusesBudget() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1966-01-01",
                      "retirementDate": "2020-01-01",
                      "lifeExpectancy": 63
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1966-01-01",
                      "retirementDate": "2020-01-01",
                      "lifeExpectancy": 63
                    }
                  ],
                  "supporterIds": [
                    "p1",
                    "p2"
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
                        "id": "food",
                        "name": "Food",
                        "amount": {
                          "_type": "TFSA_DOLLAR_LIMIT"
                        },
                        "frequency": "YEARLY"
                      },
                      {
                        "id": "rent-balance",
                        "name": "Rent",
                        "amount": {
                          "_type": "BALANCE"
                        },
                        "frequency": "MONTHLY"
                      },
                      {
                        "id": "interest",
                        "name": "Investment loan interest",
                        "amount": {
                          "_type": "FIXED",
                          "value": 2000
                        },
                        "frequency": "SINGLE",
                        "starts": {
                          "_type": "DATE",
                          "date": "2026-06-30"
                        },
                        "carryingChargeFor": "tfsa"
                      },
                      {
                        "id": "kids",
                        "name": "Kids",
                        "amount": {
                          "_type": "FIXED",
                          "value": 500
                        },
                        "frequency": "MONTHLY",
                        "starts": {
                          "_type": "DATE",
                          "date": "2026-01-01"
                        },
                        "ends": {
                          "_type": "YOUNGEST_DEPENDANT_AGE",
                          "age": 18
                        }
                      },
                      {
                        "id": "unknown-person",
                        "name": "Cottage costs paid by HoldCo",
                        "amount": {
                          "_type": "FIXED",
                          "value": 60000
                        },
                        "frequency": "YEARLY",
                        "starts": {
                          "_type": "DATE",
                          "date": "2026-06-01"
                        },
                        "paidBy": {
                          "corporationId": "holdco",
                          "taxableBenefitToId": "p9",
                          "taxableBenefitAs": "SHAREHOLDER"
                        }
                      },
                      {
                        "id": "no-payer",
                        "name": "Cottage costs paid by HoldCo",
                        "amount": {
                          "_type": "FIXED",
                          "value": 60000
                        },
                        "frequency": "YEARLY",
                        "starts": {
                          "_type": "DATE",
                          "date": "2026-06-01"
                        },
                        "paidBy": {
                          "taxableBenefitToId": "p1",
                          "taxableBenefitAs": "EMPLOYEE"
                        }
                      },
                      {
                        "id": "food-growth",
                        "name": "Food",
                        "amount": {
                          "_type": "FIXED",
                          "value": 500,
                          "growth": {
                            "_type": "RATE",
                            "rate": 0.5
                          }
                        },
                        "frequency": "MONTHLY"
                      },
                      {
                        "id": "car",
                        "name": "Car",
                        "amount": {
                          "_type": "FIXED",
                          "value": 20000
                        },
                        "frequency": "SINGLE",
                        "starts": {
                          "_type": "DATE",
                          "date": "2035-06-01"
                        }
                      },
                      {
                        "id": "rent",
                        "name": "Rent",
                        "amount": {
                          "_type": "FIXED",
                          "value": 2000
                        },
                        "frequency": "MONTHLY",
                        "starts": {
                          "_type": "DATE",
                          "date": "2027-01-01"
                        },
                        "ends": {
                          "_type": "DATE",
                          "date": "2026-12-01"
                        }
                      },
                      {
                        "id": "gift",
                        "name": "Gift",
                        "amount": {
                          "_type": "FIXED",
                          "value": 1000
                        },
                        "frequency": "SINGLE"
                      },
                      {
                        "id": "roof",
                        "name": "Roof",
                        "amount": {
                          "_type": "FIXED",
                          "value": 15000
                        },
                        "frequency": "SINGLE",
                        "starts": {
                          "_type": "DATE",
                          "date": "2027-05-01"
                        },
                        "ends": {
                          "_type": "DATE",
                          "date": "2027-06-01"
                        }
                      }
                    ],
                    "transfers": [
                      {
                        "id": "save",
                        "name": "Save",
                        "amount": {
                          "_type": "FIXED",
                          "value": 100,
                          "growth": {
                            "_type": "RATE"
                          }
                        },
                        "frequency": "MONTHLY",
                        "toAccountId": "savings"
                      }
                    ]
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 20000,
                      "annualReturnRate": 0
                    },
                    {
                      "id": "investments",
                      "name": "Investments",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "coOwnerId": "p2",
                      "ownerShare": 0.5,
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 1000000,
                        "adjustedCostBase": 1000000,
                        "annualReturnRate": 0.05,
                        "yields": {
                          "interestRate": 0.05
                        }
                      }
                    },
                    {
                      "id": "tfsa",
                      "name": "TFSA",
                      "_type": "TFSA",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 10000
                      }
                    },
                    {
                      "id": "savings",
                      "name": "Savings",
                      "_type": "SAVINGS",
                      "ownerId": "p1",
                      "balance": 0
                    }
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "shareholders": [
                        {
                          "holderId": "p1"
                        }
                      ],
                      "accounts": [
                        {
                          "id": "holdco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 100000
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of("budget.expenses[0].amount._type", "is not allowed here"),
                ValidationError.of("budget.expenses[4].paidBy.taxableBenefitToId", "must be a person id"),
                ValidationError.of("budget.transfers[0].amount.growth.rate", "must not be null"),
                ValidationError.of("budget.expenses[6].amount.growth.rate", "must be less than or equal to 0.2"),
                ValidationError.of("budget.expenses[8].ends", "must not be before starts"),
                ValidationError.of("budget.expenses[9].starts", "is required for SINGLE"),
                ValidationError.of("budget.expenses[1].fromAccountId", "must be given when amount is BALANCE"),
                ValidationError.of(
                        "budget.expenses[2].carryingChargeFor",
                        "must be a non-registered account: carrying charges are deductible against income it's taxed on"),
                ValidationError.of("budget.expenses[3].ends", "needs a dependant in the plan"),
                ValidationError.of("budget.expenses[7].starts.date", "must be between 2026-01-01 and 2029-12-31"),
                ValidationError.of("budget.expenses[10].ends", "must be empty for SINGLE"),
                ValidationError.of("budget.expenses[5].paidBy.corporationId", "must not be null"));
    }

    @Test
    void refusesDaysInPayPeriod() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2027-01-01",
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
                    "ageBasisPersonId": "p1"
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 0,
                      "annualReturnRate": 0
                    }
                  ],
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "associatedGroup": "family",
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "activeInBusiness": true
                        }
                      ],
                      "accounts": [
                        {
                          "id": "opco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 100000,
                          "annualReturnRate": 0
                        }
                      ]
                    }
                  ],
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "one-time",
                      "name": "OpCo one-time salary",
                      "personId": "p1",
                      "payerId": "opco",
                      "amount": {
                        "_type": "FIXED",
                        "value": 6000
                      },
                      "frequency": "SINGLE",
                      "starts": {
                        "_type": "DATE",
                        "date": "2026-06-30"
                      }
                    },
                    {
                      "_type": "SALARY",
                      "id": "salary",
                      "name": "OpCo salary",
                      "personId": "p1",
                      "payerId": "opco",
                      "amount": {
                        "_type": "FIXED",
                        "value": 4000
                      },
                      "frequency": "MONTHLY",
                      "starts": {
                        "_type": "DATE",
                        "date": "2026-10-31"
                      },
                      "daysInPayPeriod": 30
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "incomes[0].daysInPayPeriodOfAOneTimeSalary",
                        "daysInPayPeriod is required for a one-time salary that isn't a bonus, and empty for others"),
                ValidationError.of(
                        "incomes[1].daysInPayPeriodOfAOneTimeSalary",
                        "daysInPayPeriod is required for a one-time salary that isn't a bonus, and empty for others"));
    }

    @Test
    void refusesDeductionsNotRecoveredAtStart() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Sam",
                      "birthDate": "1990-01-01",
                      "retirementDate": "2027-01-01",
                      "lifeExpectancy": 37
                    }
                  ],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0
                  },
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "salary",
                      "name": "Salary",
                      "personId": "p1",
                      "amount": {
                        "_type": "FIXED",
                        "value": 2000
                      },
                      "frequency": "BIWEEKLY",
                      "starts": {
                        "_type": "DATE",
                        "date": "2026-01-02"
                      },
                      "deductionsNotRecovered": [
                        {
                          "payDate": "2026-01-01",
                          "cpp": 50
                        },
                        {
                          "payDate": "2024-12-31",
                          "cpp": 30
                        },
                        {
                          "payDate": "2025-06-01",
                          "cpp": 9000
                        }
                      ]
                    },
                    {
                      "_type": "SALARY",
                      "id": "bonus",
                      "name": "Bonus",
                      "personId": "p1",
                      "bonusToId": "salary",
                      "amount": {
                        "_type": "FIXED",
                        "value": 1000
                      },
                      "frequency": "SINGLE",
                      "starts": {
                        "_type": "DATE",
                        "date": "2026-03-06"
                      },
                      "deductionsNotRecovered": [
                        {
                          "payDate": "2025-12-19",
                          "cpp": 5
                        }
                      ]
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "p1"
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 0,
                      "annualReturnRate": 0
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "incomes[0].deductionsNotRecovered[0].payDate", "must be before the plan's first year"),
                ValidationError.of(
                        "incomes[0].deductionsNotRecovered[2].cpp",
                        "must not be more than its year's maximum contribution"),
                ValidationError.of("incomes[1].deductionsNotRecovered", "must be empty for a bonus"),
                ValidationError.of(
                        "incomes[0].deductionsNotRecovered[1].payDate",
                        "must be within the 12 months before the plan's first year"));
    }

    @Test
    void refusesHstChanges() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2026-12-31",
                      "lifeExpectancy": 50
                    }
                  ],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0
                  },
                  "budget": {
                    "ageBasisPersonId": "p1"
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 0,
                      "annualReturnRate": 0
                    }
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "activeInBusiness": true
                        }
                      ],
                      "businessIncome": {
                        "amount": {
                          "_type": "FIXED",
                          "value": 100000
                        },
                        "hst": {
                          "method": "REGULAR",
                          "revenue": 150000,
                          "changes": [
                            {
                              "fromYear": 2027,
                              "method": "QUICK"
                            },
                            {
                              "fromYear": 2027,
                              "method": "REGULAR"
                            },
                            {
                              "fromYear": 2028
                            }
                          ]
                        }
                      },
                      "accounts": [
                        {
                          "id": "holdco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 0
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].businessIncome.hst.changes[1].fromYear",
                        "must be after the previous change's year"),
                ValidationError.of("corporations[0].businessIncome.hst.changes[2].method", "must not be null"));
    }

    @Test
    void refusesIncomeHourly() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1961-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 68
                    }
                  ],
                  "assumptions": {
                    "inflationRate": 0.02,
                    "wageGrowthRate": 0.02,
                    "shelterRate": 0.02
                  },
                  "budget": {
                    "ageBasisPersonId": "p1"
                  },
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "pay",
                      "personId": "p1",
                      "amount": {
                        "_type": "FIXED",
                        "value": 50000
                      },
                      "frequency": "HOURLY"
                    }
                  ],
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 0,
                      "annualReturnRate": 0
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "incomes[0].frequency",
                        "must be paid on dates: hourly, daily and ten months' pays are an employee's alone"));
    }

    @Test
    void refusesInstalmentOwingBeforeStart() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1966-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 62
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1966-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 62
                    }
                  ],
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
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 0,
                      "annualReturnRate": 0
                    }
                  ],
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "associatedGroup": "family",
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "activeInBusiness": true
                        }
                      ],
                      "accounts": [
                        {
                          "id": "opco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 10000,
                          "annualReturnRate": 0
                        }
                      ],
                      "unpaidInstalments": [
                        {
                          "dueDate": "2025-12-31",
                          "amount": 3000
                        }
                      ]
                    }
                  ],
                  "relationships": [
                    {
                      "_type": "UNION",
                      "personIds": [
                        "p1",
                        "p2"
                      ]
                    }
                  ],
                  "supporterIds": [
                    "p1",
                    "p2"
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].unpaidInstalments[0].dueDate",
                        "must be on or after the start (2026-01-01): one due before it isn't owing at the start"));
    }

    @Test
    void refusesLifeInsurance() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1966-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 60
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1966-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 62
                    }
                  ],
                  "supporterIds": [
                    "p1",
                    "p2"
                  ],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0
                  },
                  "budget": {
                    "ageBasisPersonId": "p1"
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "coOwnerId": "p2",
                      "balance": 50000,
                      "annualReturnRate": 0
                    }
                  ],
                  "lifeInsurance": [
                    {
                      "id": "no-term",
                      "_type": "TERM",
                      "insuredId": "p1",
                      "ownerId": "p1",
                      "deathBenefit": 100000,
                      "startDate": "2020-01-01",
                      "claimPaidDaysAfterDeath": -1
                    },
                    {
                      "id": "bad-refs",
                      "_type": "WHOLE_LIFE",
                      "insuredId": "nobody",
                      "ownerId": "nope",
                      "beneficiaryId": "nada",
                      "deathBenefit": 100000,
                      "startDate": "2020-01-01"
                    }
                  ]
                }
                """,
                ValidationError.of("lifeInsurance[1].insuredId", "must be a person id"),
                ValidationError.of("lifeInsurance[1].beneficiaryId", "must be a person or corporation id"),
                ValidationError.of("lifeInsurance[1].ownerId", "must be a person or corporation id"),
                ValidationError.of("lifeInsurance[0].termYears", "must not be null"),
                ValidationError.of("lifeInsurance[0].claimPaidDaysAfterDeath", "must be greater than or equal to 0"));
    }

    @Test
    void refusesPayrollRemittanceOwingBeforeStart() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1966-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 62
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1966-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 62
                    }
                  ],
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
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 0,
                      "annualReturnRate": 0
                    }
                  ],
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "associatedGroup": "family",
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "activeInBusiness": true
                        }
                      ],
                      "accounts": [
                        {
                          "id": "opco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 10000,
                          "annualReturnRate": 0
                        }
                      ],
                      "unpaidRemittances": [
                        {
                          "dueDate": "2025-12-15",
                          "amount": 1500
                        }
                      ]
                    }
                  ],
                  "relationships": [
                    {
                      "_type": "UNION",
                      "personIds": [
                        "p1",
                        "p2"
                      ]
                    }
                  ],
                  "supporterIds": [
                    "p1",
                    "p2"
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].unpaidRemittances[0].dueDate",
                        "must be on or after the start (2026-01-01): one due before it isn't owing at the start"));
    }

    @Test
    void refusesPayrollTaxOpening() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2028-12-31",
                      "lifeExpectancy": 53
                    }
                  ],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0
                  },
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "opco-salary",
                      "name": "OpCo salary",
                      "personId": "p1",
                      "payerId": "opco",
                      "amount": {
                        "_type": "FIXED",
                        "value": 120000
                      },
                      "frequency": "MONTHLY",
                      "eiExempt": true,
                      "starts": {
                        "_type": "DATE",
                        "date": "2026-01-20"
                      },
                      "ends": {
                        "_type": "DATE",
                        "date": "2026-12-31"
                      }
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "p1"
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 0,
                      "annualReturnRate": 0
                    }
                  ],
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "activeInBusiness": true
                        }
                      ],
                      "businessIncome": {
                        "amount": {
                          "_type": "FIXED",
                          "value": 2000000
                        }
                      },
                      "accounts": [
                        {
                          "id": "opco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 2000000,
                          "annualReturnRate": 0
                        }
                      ],
                      "payrollTaxBefore": {
                        "yearsSubjectToTax": [
                          2025,
                          2026
                        ],
                        "remuneration": 300000,
                        "amountsOwing": [
                          {
                            "dueDate": "2025-12-15",
                            "amount": 1758
                          }
                        ]
                      }
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].payrollTaxBefore.amountsOwing[0].dueDate",
                        "must be on or after the start (2026-01-01): one due before it isn't owing at the start"),
                ValidationError.of(
                        "corporations[0].payrollTaxBefore.yearsSubjectToTax[1]",
                        "must be before the start's year (2026): the plan's own years are its own"));
    }

    @Test
    void refusesPayrollTaxOpeningLastYearLeftOut() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2028-12-31",
                      "lifeExpectancy": 53
                    }
                  ],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0
                  },
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "opco-salary",
                      "name": "OpCo salary",
                      "personId": "p1",
                      "payerId": "opco",
                      "amount": {
                        "_type": "FIXED",
                        "value": 120000
                      },
                      "frequency": "MONTHLY",
                      "eiExempt": true,
                      "starts": {
                        "_type": "DATE",
                        "date": "2026-01-20"
                      },
                      "ends": {
                        "_type": "DATE",
                        "date": "2026-12-31"
                      }
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "p1"
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 0,
                      "annualReturnRate": 0
                    }
                  ],
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "activeInBusiness": true
                        }
                      ],
                      "businessIncome": {
                        "amount": {
                          "_type": "FIXED",
                          "value": 2000000
                        }
                      },
                      "accounts": [
                        {
                          "id": "opco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 2000000,
                          "annualReturnRate": 0
                        }
                      ],
                      "payrollTaxBefore": {
                        "yearsSubjectToTax": [
                          2023,
                          2024
                        ],
                        "remuneration": 300000
                      }
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].payrollTaxBefore.yearsSubjectToTax",
                        "must include 2025: remuneration paid in it makes it a year subject to the tax"));
    }

    @Test
    void refusesPolicyYears() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1966-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 61
                    }
                  ],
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
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 0,
                      "annualReturnRate": 0
                    }
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "activeInBusiness": true
                        }
                      ],
                      "accounts": [
                        {
                          "id": "holdco-investments",
                          "name": "Investments",
                          "_type": "NON_REGISTERED",
                          "holdings": {
                            "_type": "LISTED",
                            "investments": [
                              {
                                "id": "portfolio",
                                "name": "Portfolio",
                                "balance": 100000
                              }
                            ]
                          }
                        },
                        {
                          "id": "holdco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 0,
                          "annualReturnRate": 0
                        }
                      ]
                    }
                  ],
                  "lifeInsurance": [
                    {
                      "id": "whole",
                      "name": "Whole life",
                      "_type": "WHOLE_LIFE",
                      "insuredId": "p1",
                      "ownerId": "holdco",
                      "deathBenefit": 500000,
                      "premium": 1200,
                      "startDate": "2020-03-01",
                      "adjustedCostBase": 10000,
                      "values": [
                        {
                          "yearsInForce": 6,
                          "cashSurrenderValue": 30000,
                          "adjustedCostBase": 8000
                        },
                        {
                          "yearsInForce": 6,
                          "cashSurrenderValue": 40000,
                          "adjustedCostBase": 6000
                        },
                        {
                          "yearsInForce": 8,
                          "cashSurrenderValue": 50000,
                          "adjustedCostBase": 4000
                        }
                      ]
                    }
                  ]
                }
                """, ValidationError.of("lifeInsurance[0].values[1].yearsInForce", "policy year 6 is given twice"));
    }

    @Test
    void refusesSlipsBeforeJanuaryStart() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1966-01-01",
                      "retirementDate": "2025-12-31",
                      "lifeExpectancy": 61
                    }
                  ],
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
                        "_type": "SUMMARY",
                        "balance": 50000,
                        "adjustedCostBase": 50000,
                        "annualReturnRate": 0
                      },
                      "slipsBeforeStart": {
                        "t5": {
                          "interest": 30000
                        },
                        "t3": {
                          "capitalGains": 4000
                        }
                      }
                    }
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "activeInBusiness": true
                        }
                      ],
                      "accounts": [
                        {
                          "id": "holdco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 100000,
                          "annualReturnRate": 0,
                          "interestBeforeStart": 10000
                        },
                        {
                          "id": "holdco-investments",
                          "name": "Investments",
                          "_type": "NON_REGISTERED",
                          "holdings": {
                            "_type": "SUMMARY",
                            "balance": 50000,
                            "adjustedCostBase": 50000,
                            "annualReturnRate": 0
                          },
                          "slipsBeforeStart": {
                            "t3": {
                              "capitalGains": 2000
                            }
                          }
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "accounts[1].slipsBeforeStart",
                        "must be zero: the plan starts on January 1, so nothing was paid in its year before it"),
                ValidationError.of(
                        "corporations[0].accounts[0].interestBeforeStart",
                        "must be zero: the plan starts on January 1, so nothing was paid in its year before it"),
                ValidationError.of(
                        "corporations[0].accounts[1].slipsBeforeStart",
                        "must be zero: the plan starts on January 1, so nothing was paid in its year before it"));
    }

    @Test
    void refusesSupplementsBeforeJanuaryStart() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1956-01-01",
                      "retirementDate": "2020-12-31",
                      "lifeExpectancy": 71,
                      "opening": {
                        "netSupplementsPaidBeforeStart": 2000
                      }
                    }
                  ],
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
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 1000,
                      "annualReturnRate": 0
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "people[0].opening.netSupplementsPaidBeforeStart",
                        "must be zero: the plan starts on January 1, so nothing was paid in its year before it"));
    }

    @Test
    void refusesPlanCorporationPayerIdOnDependantIncomes() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2030-01-01",
                      "lifeExpectancy": 51
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "child",
                      "name": "Sam",
                      "birthDate": "2010-01-01"
                    }
                  ],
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
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 50000
                    }
                  ],
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "shareholders": [
                        {
                          "holderId": "p1"
                        }
                      ],
                      "accounts": [
                        {
                          "id": "opco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 10000
                        }
                      ]
                    }
                  ],
                  "incomes": [
                    {
                      "_type": "DIVIDEND",
                      "id": "child-corp-div",
                      "personId": "child",
                      "payerId": "opco",
                      "dividendType": "NON_ELIGIBLE",
                      "amount": { "_type": "FIXED", "value": 5000 },
                      "frequency": "YEARLY",
                      "starts": { "_type": "DATE", "date": "2026-06-01" },
                      "ends": { "_type": "DATE", "date": "2027-12-31" }
                    },
                    {
                      "_type": "SALARY",
                      "id": "child-corp-salary",
                      "personId": "child",
                      "payerId": "opco",
                      "amount": { "_type": "FIXED", "value": 10000 },
                      "frequency": "YEARLY",
                      "starts": { "_type": "DATE", "date": "2026-01-01" },
                      "ends": { "_type": "DATE", "date": "2027-12-31" }
                    },
                    {
                      "_type": "DIVIDEND",
                      "id": "child-unknown-corp-div",
                      "personId": "child",
                      "payerId": "no-such-corp",
                      "dividendType": "NON_ELIGIBLE",
                      "amount": { "_type": "FIXED", "value": 1000 },
                      "frequency": "YEARLY",
                      "starts": { "_type": "DATE", "date": "2026-06-01" },
                      "ends": { "_type": "DATE", "date": "2027-12-31" }
                    },
                    {
                      "_type": "DIVIDEND",
                      "id": "child-ext-div",
                      "personId": "child",
                      "dividendType": "ELIGIBLE",
                      "amount": { "_type": "FIXED", "value": 3000 },
                      "frequency": "YEARLY",
                      "starts": { "_type": "DATE", "date": "2026-06-01" },
                      "ends": { "_type": "DATE", "date": "2027-12-31" }
                    },
                    {
                      "_type": "SALARY",
                      "id": "child-ext-salary",
                      "personId": "child",
                      "amount": { "_type": "FIXED", "value": 8000 },
                      "frequency": "YEARLY",
                      "starts": { "_type": "DATE", "date": "2026-01-01" },
                      "ends": { "_type": "DATE", "date": "2027-12-31" }
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "incomes[0].payerId",
                        "a dependant's corporate dividends must be declared on corporations[].dividends[]"),
                ValidationError.of("incomes[1].payerId", "a dependant's income cannot be paid by a plan corporation"),
                ValidationError.of("incomes[2].payerId", "must be a corporation id"));
    }

    private void assertRefused(String requestJson, ValidationError... expected) {
        var request = Json.mapper().readValue(requestJson, ProjectionRequest.class);
        assertThatThrownBy(() -> planNormalizer.validate(request))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors()).containsExactlyInAnyOrder(expected));
    }
}
