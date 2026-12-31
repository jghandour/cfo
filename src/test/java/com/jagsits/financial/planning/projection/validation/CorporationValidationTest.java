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
 * Validation of corporations, balance sheets, funding order, opening tax years, dividends, share classes, estate freezes, and year-end heirs.
 */
class CorporationValidationTest implements WithAssertions {

    private final PlanNormalizer planNormalizer = PlanningTestUtils.planNormalizer();

    @Test
    void refusesAttributionTransfer() {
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
                      "lifeExpectancy": 51
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2026-12-31",
                      "lifeExpectancy": 51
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
                      "id": "dividend",
                      "personId": "p1",
                      "_type": "DIVIDEND",
                      "payerId": "holdco",
                      "amount": {
                        "_type": "FIXED",
                        "value": 10000
                      },
                      "frequency": "YEARLY",
                      "starts": {
                        "_type": "DATE",
                        "date": "2026-07-01"
                      },
                      "dividendType": "ELIGIBLE"
                    },
                    {
                      "id": "dividend-sam",
                      "personId": "p2",
                      "_type": "DIVIDEND",
                      "payerId": "holdco",
                      "amount": {
                        "_type": "FIXED",
                        "value": 5000
                      },
                      "frequency": "SINGLE",
                      "starts": {
                        "_type": "DATE",
                        "date": "2026-07-01"
                      },
                      "dividendType": "ELIGIBLE"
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
                      "id": "holdco",
                      "name": "HoldCo",
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "activeInBusiness": true,
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 10
                            }
                          ]
                        },
                        {
                          "holderId": "p2",
                          "holdings": [
                            {
                              "shareClassId": "spouse-preferred",
                              "shares": 10
                            }
                          ]
                        }
                      ],
                      "accounts": [
                        {
                          "id": "holdco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 0,
                          "annualReturnRate": 0
                        },
                        {
                          "id": "holdco-investments",
                          "name": "Investments",
                          "_type": "NON_REGISTERED",
                          "holdings": {
                            "_type": "LISTED",
                            "investments": [
                              {
                                "id": "fund",
                                "name": "Fund",
                                "balance": 100000,
                                "adjustedCostBase": 50000,
                                "annualReturnRate": 0
                              }
                            ]
                          }
                        }
                      ],
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON"
                        },
                        {
                          "id": "spouse-preferred",
                          "_type": "PREFERRED",
                          "paidUpCapital": 10,
                          "redemptionValue": 10
                        }
                      ],
                      "transfers": [
                        {
                          "transferorId": "nobody",
                          "date": "2025-11-13",
                          "value": -1,
                          "shareClassId": "nope",
                          "shares": 10
                        }
                      ],
                      "opening": {
                        "notional": {
                          "grip": 20000
                        }
                      }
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
                ValidationError.of("corporations[0].transfers[0].transferorId", "must be a person id"),
                ValidationError.of("corporations[0].transfers[0].value", "must be greater than or equal to 0"),
                ValidationError.of(
                        "corporations[0].transfers[0].shareClassId",
                        "must be one of the corporation's share classes: nope"));
    }

    @Test
    void refusesClassDividendPools() {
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
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Kid",
                      "birthDate": "2015-01-01"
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
                          "holderId": "holdco",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100
                            }
                          ]
                        },
                        {
                          "holderId": "kid",
                          "holdings": [
                            {
                              "shareClassId": "pref",
                              "shares": 10
                            }
                          ]
                        }
                      ],
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON"
                        },
                        {
                          "id": "pref",
                          "_type": "PREFERRED"
                        }
                      ],
                      "opening": {
                        "notional": {
                          "cda": 30000,
                          "nonEligibleRdtoh": 3833.33
                        }
                      },
                      "dividends": [
                        {
                          "id": "cda-to-holdco",
                          "name": "CDA to HoldCo",
                          "shareClassId": "common",
                          "amount": {
                            "_type": "CAPITAL_DIVIDEND_ACCOUNT"
                          },
                          "type": "CAPITAL",
                          "frequency": "YEARLY",
                          "starts": {
                            "_type": "DATE",
                            "date": "2026-07-01"
                          }
                        },
                        {
                          "id": "refund-to-holdco",
                          "name": "NERDTOH refund to HoldCo",
                          "shareClassId": "common",
                          "amount": {
                            "_type": "NERDTOH"
                          },
                          "type": "ELIGIBLE",
                          "frequency": "YEARLY",
                          "starts": {
                            "_type": "DATE",
                            "date": "2026-07-01"
                          }
                        },
                        {
                          "id": "grip-to-kid",
                          "name": "GRIP to Kid",
                          "shareClassId": "pref",
                          "amount": {
                            "_type": "GENERAL_RATE_INCOME_POOL"
                          },
                          "type": "ELIGIBLE",
                          "frequency": "YEARLY",
                          "starts": {
                            "_type": "DATE",
                            "date": "2026-07-01"
                          }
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
                    },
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
                          "balance": 0,
                          "annualReturnRate": 0
                        }
                      ],
                      "associatedGroup": "family"
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].dividends[2].amount",
                        "can't pay a dependant out of a pool: their dividends leave the plan, a FIXED amount"),
                ValidationError.of(
                        "corporations[0].dividends[1].type", "must be NON_ELIGIBLE, the type its pool pays"));
    }

    @Test
    void refusesCorporateBalanceSheet() {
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
                      "lifeExpectancy": 51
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
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 0
                    }
                  ],
                  "corporations": [
                    {
                      "id": "opco",
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "activeInBusiness": true
                        }
                      ],
                      "accounts": [
                        {
                          "id": "opco-chequing",
                          "_type": "CHEQUING",
                          "balance": 50000
                        },
                        {
                          "id": "opco-loan",
                          "_type": "SHAREHOLDER_LOAN",
                          "shareholderId": "p1",
                          "balance": 50000
                        },
                        {
                          "id": "opco-shares",
                          "_type": "NON_REGISTERED",
                          "holdings": {
                            "_type": "SUMMARY",
                            "balance": 20000,
                            "investmentType": "SHARE_OF_A_CORPORATION",
                            "annualReturnRate": 0
                          }
                        }
                      ],
                      "opening": {
                        "taxableCapital": 60000,
                        "balanceSheet": {
                          "capitalStock": 100,
                          "loansAndAdvances": 40000,
                          "sharesOfOtherCorporations": 5000
                        }
                      }
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].opening.taxableCapital",
                        "must be left out with a balanceSheet, which it is worked out from"),
                ValidationError.of(
                        "corporations[0].opening.balanceSheet.loansAndAdvances",
                        "must be at least its shareholder loan accounts' balances, which it includes"),
                ValidationError.of(
                        "corporations[0].opening.balanceSheet.sharesOfOtherCorporations",
                        "must be at least what its investment accounts hold of it, which it includes"));
    }

    @Test
    void refusesCorporateFundingOrder() {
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
                    "shelterRate": 0,
                    "annualReturnRate": 0
                  },
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      {
                        "id": "renovation",
                        "name": "Office renovation",
                        "amount": {
                          "_type": "FIXED",
                          "value": 8000
                        },
                        "frequency": "SINGLE",
                        "starts": {
                          "_type": "DATE",
                          "date": "2026-03-01"
                        },
                        "paidBy": {
                          "corporationId": "holdco",
                          "category": "NON_DEDUCTIBLE"
                        }
                      },
                      {
                        "id": "equipment",
                        "name": "Equipment",
                        "amount": {
                          "_type": "FIXED",
                          "value": 5000
                        },
                        "frequency": "SINGLE",
                        "starts": {
                          "_type": "DATE",
                          "date": "2026-06-01"
                        },
                        "paidBy": {
                          "corporationId": "holdco",
                          "category": "NON_DEDUCTIBLE"
                        }
                      }
                    ]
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
                          "balance": 1000,
                          "annualReturnRate": 0
                        },
                        {
                          "id": "holdco-savings",
                          "name": "Savings",
                          "_type": "SAVINGS",
                          "balance": 5000,
                          "annualReturnRate": 0
                        },
                        {
                          "id": "holdco-investments-a",
                          "name": "Investments A",
                          "_type": "NON_REGISTERED",
                          "holdings": {
                            "_type": "LISTED",
                            "investments": [
                              {
                                "id": "fund-a",
                                "name": "Fund A",
                                "balance": 10000,
                                "adjustedCostBase": 10000,
                                "annualReturnRate": 0
                              }
                            ]
                          }
                        },
                        {
                          "id": "holdco-investments-b",
                          "name": "Investments B",
                          "_type": "NON_REGISTERED",
                          "holdings": {
                            "_type": "LISTED",
                            "investments": [
                              {
                                "id": "fund-b",
                                "name": "Fund B",
                                "balance": 10000,
                                "adjustedCostBase": 5000,
                                "annualReturnRate": 0
                              }
                            ]
                          }
                        }
                      ]
                    }
                  ],
                  "drawdown": {
                    "corporations": [
                      {
                        "corporationId": "holdco",
                        "accountIds": [
                          "chequing",
                          "holdco-savings"
                        ]
                      },
                      {
                        "corporationId": "holdco",
                        "accountIds": [
                          "holdco-savings"
                        ]
                      },
                      {
                        "corporationId": "nobody",
                        "accountIds": [
                          "holdco-savings"
                        ]
                      }
                    ]
                  }
                }
                """,
                ValidationError.of("drawdown.corporations[1].corporationId", "has another order"),
                ValidationError.of(
                        "drawdown.corporations[0].accountIds",
                        "isn't one of the corporation's cash or investment accounts: chequing"),
                ValidationError.of("drawdown.corporations[2].corporationId", "must be a corporation id"));
    }

    @Test
    void refusesCorporationOpeningTaxYears() {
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
                      "retirementDate": "2026-06-30",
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
                      "id": "starts-in-the-plan",
                      "name": "Starts in the plan",
                      "shareholders": [
                        {
                          "holderId": "p1"
                        }
                      ],
                      "opening": {
                        "federalTax": 10000,
                        "taxYearStart": "2026-01-01"
                      }
                    },
                    {
                      "id": "full-year-with-a-longer-one",
                      "name": "Full year with a longer one",
                      "shareholders": [
                        {
                          "holderId": "p1"
                        }
                      ],
                      "opening": {
                        "federalTax": 10000,
                        "lastYearOfMoreThan182Days": {
                          "taxYearStart": "2024-01-01",
                          "taxYearEnd": "2024-12-31",
                          "federalTax": 20000,
                          "provincialTax": 5000
                        }
                      }
                    },
                    {
                      "id": "longer-one-too-short",
                      "name": "Longer one too short",
                      "shareholders": [
                        {
                          "holderId": "p1"
                        }
                      ],
                      "opening": {
                        "federalTax": 10000,
                        "taxYearStart": "2025-09-01",
                        "lastYearOfMoreThan182Days": {
                          "taxYearStart": "2025-04-01",
                          "taxYearEnd": "2025-08-31",
                          "federalTax": 20000,
                          "provincialTax": 5000
                        }
                      }
                    }
                  ]
                }
                """,
                ValidationError.of("corporations[0].opening.taxYearStart", "must be before the tax year's start"),
                ValidationError.of(
                        "corporations[1].opening.lastYearOfMoreThan182Days",
                        "must be left out where last year has 183 days or more (Income Tax Regulations s. 5301(3) reads it only for a shorter one)"),
                ValidationError.of(
                        "corporations[2].opening.lastYearOfMoreThan182Days.taxYearStart",
                        "must be a tax year of more than 182 days and at most 53 weeks (Income Tax Regulations s. 5301(3)(b))"));
    }

    @Test
    void refusesCorporationWithoutId() {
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
                      "lifeExpectancy": 61,
                      "activeIn": [
                        "holdco"
                      ]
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
                      "name": "HoldCo",
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON",
                          "paidUpCapital": 100
                        }
                      ],
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100,
                              "adjustedCostBase": 100
                            }
                          ]
                        }
                      ],
                      "freeze": {
                        "freezes": {
                          "_type": "DATE",
                          "date": "2027-01-01"
                        },
                        "shareholders": []
                      },
                      "accounts": [
                        {
                          "id": "holdco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 0,
                          "annualReturnRate": 0
                        },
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
                                "balance": 1000000,
                                "adjustedCostBase": 1000000,
                                "annualReturnRate": 0.1
                              }
                            ]
                          }
                        },
                        {
                          "id": "holdco-loan",
                          "name": "Due to Alex",
                          "_type": "SHAREHOLDER_LOAN",
                          "shareholderId": "p1",
                          "balance": 20000
                        }
                      ]
                    }
                  ],
                  "drawdown": {
                    "sources": [
                      {
                        "_type": "ACCOUNT",
                        "accountId": "chequing"
                      },
                      {
                        "_type": "ACCOUNT",
                        "accountId": "holdco-loan"
                      }
                    ]
                  }
                }
                """,
                ValidationError.of("people[0].activeIn[0]", "must be a corporation id"),
                ValidationError.of(
                        "corporations[0].freeze.shareholders",
                        "must not be empty: with no dependants to take them by default, name who takes the new shares"),
                ValidationError.of("corporations[0].id", "must not be null"),
                ValidationError.of(
                        "drawdown.sources[1].accountId",
                        "is a shareholder loan repaid on its schedule (repayment ON_DEMAND to draw it): holdco-loan"));
    }

    @Test
    void refusesCorporations() {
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
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON",
                          "paidUpCapital": 100
                        }
                      ],
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100,
                              "adjustedCostBase": 100
                            }
                          ]
                        }
                      ],
                      "freeze": {
                        "freezes": {
                          "_type": "DATE",
                          "date": "2027-01-01"
                        },
                        "shareholders": []
                      },
                      "accounts": [
                        {
                          "id": "holdco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 0,
                          "annualReturnRate": 0
                        },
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
                                "balance": 1000000,
                                "adjustedCostBase": 1000000,
                                "annualReturnRate": 0.1
                              }
                            ]
                          }
                        },
                        {
                          "id": "holdco-loan",
                          "name": "Due to Alex",
                          "_type": "SHAREHOLDER_LOAN",
                          "shareholderId": "p1",
                          "balance": 20000
                        }
                      ]
                    }
                  ],
                  "drawdown": {
                    "sources": [
                      {
                        "_type": "ACCOUNT",
                        "accountId": "chequing"
                      },
                      {
                        "_type": "ACCOUNT",
                        "accountId": "holdco-loan"
                      }
                    ]
                  }
                }
                """,
                ValidationError.of(
                        "drawdown.sources[1].accountId",
                        "is a shareholder loan repaid on its schedule (repayment ON_DEMAND to draw it): holdco-loan"),
                ValidationError.of(
                        "corporations[0].freeze.shareholders",
                        "must not be empty: with no dependants to take them by default, name who takes the new shares"));
    }

    @Test
    void refusesCorporationsWoundUpDays() {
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
                      "lifeExpectancy": 61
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
                      "id": "term",
                      "name": "Term life",
                      "_type": "TERM",
                      "insuredId": "p1",
                      "ownerId": "holdco",
                      "deathBenefit": 500000,
                      "premium": 1200,
                      "startDate": "2020-03-01",
                      "termYears": 20,
                      "adjustedCostBase": 10000,
                      "claimPaidDaysAfterDeath": 30
                    }
                  ],
                  "corporationsWoundUpDaysAfterLastDeath": 1096
                }
                """,
                ValidationError.of("corporationsWoundUpDaysAfterLastDeath", "must be less than or equal to 1095"),
                ValidationError.of(
                        "corporationsWoundUpDaysAfterLastDeath",
                        "must be within the estate's first three taxation years: by the day before the last death's third anniversary"));
    }

    @Test
    void refusesCorporationsWoundUpDaysLeapYear() {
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
                      "id": "term",
                      "name": "Term life",
                      "_type": "TERM",
                      "insuredId": "p1",
                      "ownerId": "holdco",
                      "deathBenefit": 500000,
                      "premium": 1200,
                      "startDate": "2020-03-01",
                      "termYears": 20,
                      "adjustedCostBase": 10000,
                      "claimPaidDaysAfterDeath": 30
                    }
                  ],
                  "corporationsWoundUpDaysAfterLastDeath": 1095
                }
                """,
                ValidationError.of(
                        "corporationsWoundUpDaysAfterLastDeath",
                        "must be within the estate's first three taxation years: by the day before the last death's third anniversary"));
    }

    @Test
    void refusesDividendEntries() {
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
                      "balance": 100000,
                      "annualReturnRate": 0
                    }
                  ],
                  "drawdown": {
                    "sources": [
                      {
                        "_type": "ACCOUNT",
                        "accountId": "chequing"
                      },
                      {
                        "_type": "DIVIDENDS",
                        "corporationId": "holdco",
                        "pool": "CAPITAL_DIVIDEND_ACCOUNT"
                      },
                      {
                        "_type": "DIVIDENDS",
                        "corporationId": "nope",
                        "pool": "NON_ELIGIBLE"
                      }
                    ],
                    "incomeTargets": [
                      {
                        "id": "target-1",
                        "personId": "p1",
                        "floor": {
                          "_type": "FIXED",
                          "value": 50000
                        },
                        "sources": [
                          {
                            "_type": "DIVIDENDS",
                            "corporationId": "holdco",
                            "pool": "GENERAL_RATE_INCOME_POOL"
                          },
                          {
                            "_type": "DIVIDENDS",
                            "corporationId": "holdco",
                            "pool": "NON_ELIGIBLE"
                          }
                        ]
                      },
                      {
                        "id": "target-2",
                        "personId": "p1",
                        "floor": {
                          "_type": "FIXED",
                          "value": 40000
                        },
                        "starts": {
                          "_type": "DATE",
                          "date": "2027-01-01"
                        },
                        "sources": [
                          {
                            "_type": "DIVIDENDS",
                            "corporationId": "holdco",
                            "pool": "NON_ELIGIBLE"
                          },
                          {
                            "_type": "DIVIDENDS",
                            "corporationId": "holdco",
                            "pool": "GENERAL_RATE_INCOME_POOL"
                          },
                          {
                            "_type": "DIVIDENDS",
                            "corporationId": "holdco",
                            "pool": "CAPITAL_DIVIDEND_ACCOUNT"
                          },
                          {
                            "_type": "DIVIDENDS",
                            "corporationId": "holdco",
                            "pool": "ERDTOH",
                            "starts": {
                              "_type": "DATE",
                              "date": "2028-01-01"
                            }
                          },
                          {
                            "_type": "DIVIDENDS",
                            "corporationId": "holdco",
                            "pool": "ERDTOH"
                          }
                        ]
                      }
                    ]
                  },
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
                      "opening": {
                        "notional": {
                          "cda": 10000
                        }
                      },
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
                                "balance": 1000000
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
                  ]
                }
                """,
                ValidationError.of(
                        "drawdown.incomeTargets[1].sources[2].pool",
                        "can't top income up: a capital dividend adds no taxable income"),
                ValidationError.of(
                        "drawdown.incomeTargets[1].sources[3].starts",
                        "isn't for a target's source: the target has its own starts and ends"),
                ValidationError.of("drawdown.incomeTargets[1].sources[4].pool", "lists holdco's pool twice"),
                ValidationError.of("drawdown.sources[2].corporationId", "must be a corporation id"),
                ValidationError.of(
                        "drawdown.incomeTargets[1].sources",
                        "lists holdco's pools otherwise than an earlier target: a corporation's top-ups take one order, in the same runs"));
    }

    @Test
    void refusesDividendsReceivedBefore() {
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
                    "shelterRate": 0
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
                      "shareClasses": [
                        {
                          "id": "a",
                          "_type": "COMMON"
                        }
                      ],
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "holdings": [
                            {
                              "shareClassId": "a",
                              "shares": 100,
                              "dividendsReceivedBefore": 1000
                            }
                          ]
                        }
                      ],
                      "accounts": [
                        {
                          "id": "holdco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 1000
                        }
                      ]
                    },
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "shareClasses": [
                        {
                          "id": "a",
                          "_type": "COMMON"
                        }
                      ],
                      "shareholders": [
                        {
                          "holderId": "holdco",
                          "holdings": [
                            {
                              "shareClassId": "a",
                              "shares": 100,
                              "capitalDividendsReceivedBefore": 500,
                              "taxableDividendsReceivedBefore": 200
                            }
                          ]
                        }
                      ],
                      "accounts": [
                        {
                          "id": "opco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 1000
                        }
                      ]
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "p1"
                  }
                }
                """,
                ValidationError.of(
                        "corporations[0].shareholders[0].holdings[0].dividendsReceivedBefore",
                        "only a corporation's holding takes it (s. 112(3)(b))"),
                ValidationError.of(
                        "corporations[1].shareholders[0].holdings[0].capitalDividendsReceivedBefore",
                        "only a person's holding takes it (s. 112(3)(a))"),
                ValidationError.of(
                        "corporations[1].shareholders[0].holdings[0].taxableDividendsReceivedBefore",
                        "only a person's holding takes it (s. 112(3)(a))"));
    }

    @Test
    void refusesEstateFreeze() {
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
                      "lifeExpectancy": 70
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Kid",
                      "birthDate": "2000-01-01"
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
                      "balance": 0
                    }
                  ],
                  "corporations": [
                    {
                      "id": "early",
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON"
                        }
                      ],
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100
                            }
                          ]
                        }
                      ],
                      "freeze": {
                        "freezes": {
                          "_type": "DATE",
                          "date": "2025-01-01"
                        },
                        "shareholders": [
                          {
                            "holderId": "nobody",
                            "shares": 1
                          }
                        ]
                      }
                    },
                    {
                      "id": "first-year",
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON"
                        }
                      ],
                      "shareholders": [
                        {
                          "holderId": "p1"
                        }
                      ],
                      "freeze": {
                        "freezes": {
                          "_type": "DATE",
                          "date": "2026-01-01"
                        },
                        "shareholders": [
                          {
                            "holderId": "kid",
                            "shares": 0
                          }
                        ]
                      }
                    },
                    {
                      "id": "kids-only",
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON"
                        }
                      ],
                      "shareholders": [
                        {
                          "holderId": "kid",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100
                            }
                          ]
                        }
                      ],
                      "freeze": {
                        "freezes": {
                          "_type": "DATE",
                          "date": "2030-01-01"
                        },
                        "value": 1000,
                        "shareholders": []
                      }
                    }
                  ]
                }
                """,
                ValidationError.of("corporations[1].freeze.shareholders[0].shares", "must be greater than 0"),
                ValidationError.of("corporations[1].freeze.value", "must not be null in the plan's first year"),
                ValidationError.of(
                        "corporations[1].shareholders[0].holdings",
                        "must not be empty when the corporation has a freeze"),
                ValidationError.of(
                        "corporations[0].freeze.freezes",
                        "must not be before the plan's start: enter a freeze already done as preferred shares"),
                ValidationError.of(
                        "corporations[2].freeze",
                        "needs a taxpayer in the plan holding growth shares (common, discretionary, or preferred without a redemption value) to freeze"),
                ValidationError.of(
                        "corporations[0].freeze.shareholders[0].holderId", "must be a person or a trust in the plan"));
    }

    @Test
    void refusesPersonCorporationReferences() {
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
                      "lifeExpectancy": 51,
                      "activeIn": [
                        "nope"
                      ]
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "jordan",
                      "name": "Jordan",
                      "birthDate": "2010-06-01",
                      "independentlyManagedCorporationIds": [
                        "jordanco",
                        "nope"
                      ]
                    }
                  ],
                  "relationships": [
                    {
                      "_type": "PARENT",
                      "parentId": "p1",
                      "childId": "jordan"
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
                      "balance": 100000,
                      "annualReturnRate": 0
                    }
                  ],
                  "corporations": [
                    {
                      "id": "alexco",
                      "name": "Alex Consulting",
                      "shareholders": [
                        {
                          "holderId": "p1"
                        }
                      ],
                      "businessIncome": {
                        "amount": {
                          "_type": "FIXED",
                          "value": 300000
                        }
                      },
                      "accounts": [
                        {
                          "id": "alexco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 0,
                          "annualReturnRate": 0
                        }
                      ]
                    },
                    {
                      "id": "jordanco",
                      "name": "Jordan Designs",
                      "shareholders": [
                        {
                          "holderId": "jordan"
                        }
                      ],
                      "businessIncome": {
                        "amount": {
                          "_type": "FIXED",
                          "value": 300000
                        }
                      },
                      "accounts": [
                        {
                          "id": "jordanco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 0,
                          "annualReturnRate": 0
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of("people[0].activeIn[0]", "must be a corporation id"),
                ValidationError.of("people[1].independentlyManagedCorporationIds[1]", "must be a corporation id"));
    }

    @Test
    void refusesShareClasses() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1960-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 66
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1964-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 62
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Kid",
                      "birthDate": "2010-01-01"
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
                      "shareClasses": [
                        {
                          "id": "a",
                          "name": "Class A",
                          "_type": "COMMON"
                        },
                        {
                          "id": "b",
                          "name": "Class B",
                          "_type": "DISCRETIONARY"
                        },
                        {
                          "id": "c",
                          "_type": "PREFERRED"
                        }
                      ],
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "activeInBusiness": true,
                          "holdings": [
                            {
                              "shareClassId": "a",
                              "shares": 100
                            }
                          ]
                        },
                        {
                          "holderId": "p2",
                          "holdings": [
                            {
                              "shareClassId": "nope",
                              "shares": 100
                            }
                          ]
                        },
                        {
                          "holderId": "kid",
                          "holdings": [
                            {
                              "shareClassId": "b",
                              "shares": 100
                            }
                          ]
                        }
                      ],
                      "opening": {
                        "notional": {
                          "cda": 10000
                        }
                      },
                      "dividends": [
                        {
                          "id": "a-dividend",
                          "shareClassId": "a",
                          "amount": {
                            "_type": "FIXED",
                            "value": 40000
                          },
                          "starts": {
                            "_type": "DATE",
                            "date": "2026-12-15"
                          }
                        },
                        {
                          "id": "a-capital",
                          "shareClassId": "a",
                          "amount": {
                            "_type": "FIXED",
                            "value": 10000
                          },
                          "type": "CAPITAL",
                          "starts": {
                            "_type": "DATE",
                            "date": "2026-12-15"
                          }
                        },
                        {
                          "id": "b-dividend",
                          "shareClassId": "b",
                          "amount": {
                            "_type": "FIXED",
                            "value": 30000
                          },
                          "starts": {
                            "_type": "DATE",
                            "date": "2026-12-15"
                          }
                        },
                        {
                          "id": "c-dividend",
                          "shareClassId": "c",
                          "amount": {
                            "_type": "FIXED",
                            "value": 1000
                          }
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
                                "balance": 1000000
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
                  ]
                }
                """,
                ValidationError.of("corporations[0].dividends[3].shareClassId", "share class c has no holders to pay"),
                ValidationError.of(
                        "corporations[0].shareholders[1].holdings[0].shareClassId",
                        "must be one of the corporation's share classes: nope"));
    }

    @Test
    void refusesSharesElectedOutOfSpousalRollover() {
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
                      "lifeExpectancy": 70
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1964-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 75
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Jordan",
                      "birthDate": "2000-01-01"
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
                      "shareClasses": [
                        {
                          "id": "common",
                          "name": "Common",
                          "_type": "COMMON"
                        },
                        {
                          "id": "pref",
                          "name": "Preferred",
                          "_type": "PREFERRED",
                          "redemptionValue": 50000
                        }
                      ],
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 60,
                              "sharesElectedOutOfSpousalRollover": 70
                            },
                            {
                              "shareClassId": "common",
                              "shares": 40,
                              "passesBy": "PRIMARY_WILL",
                              "sharesElectedOutOfSpousalRollover": 40
                            },
                            {
                              "shareClassId": "pref",
                              "shares": 50,
                              "sharesElectedOutOfSpousalRollover": 12.5
                            }
                          ]
                        },
                        {
                          "holderId": "p2",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 20.5,
                              "sharesElectedOutOfSpousalRollover": 20.5
                            }
                          ]
                        },
                        {
                          "holderId": "kid",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 10,
                              "sharesElectedOutOfSpousalRollover": 5
                            }
                          ]
                        }
                      ],
                      "accounts": [
                        {
                          "id": "holdco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 200000,
                          "annualReturnRate": 0
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].shareholders[2].holdings[0].sharesElectedOutOfSpousalRollover",
                        "only a taxpayer's shares roll to a spouse at their death (s. 70(6)): a trust, a corporation or a dependant has no death in the plan to elect at"),
                ValidationError.of(
                        "corporations[0].shareholders[0].holdings[2].sharesElectedOutOfSpousalRollover",
                        "must be a whole number of shares, or all the holder's of the class: the election is made share by share (s. 70(6.2), s. 248(1) \"property\")"),
                ValidationError.of(
                        "corporations[0].shareholders[0].holdings[1].sharesElectedOutOfSpousalRollover",
                        "must be at most the holder's 100 shares of the class: their holdings of one class are one pool (s. 47(1))"),
                ValidationError.of(
                        "corporations[0].shareholders[0].holdings[0].sharesElectedOutOfSpousalRollover",
                        "must be at most the holder's 100 shares of the class: their holdings of one class are one pool (s. 47(1))"));
    }

    @Test
    void refusesSharesElectedOutOfSpousalRolloverNoSpouse() {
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
                      "lifeExpectancy": 70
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
                      "balance": 0,
                      "annualReturnRate": 0
                    }
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "shareClasses": [
                        {
                          "id": "common",
                          "name": "Common",
                          "_type": "COMMON"
                        }
                      ],
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100,
                              "sharesElectedOutOfSpousalRollover": 30
                            }
                          ]
                        }
                      ],
                      "accounts": [
                        {
                          "id": "holdco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 200000,
                          "annualReturnRate": 0
                        }
                      ],
                      "freeze": {
                        "freezes": {
                          "_type": "DATE",
                          "date": "2027-01-01"
                        },
                        "value": 500000,
                        "shareholders": [
                          {
                            "holderId": "p1",
                            "shares": 100,
                            "adjustedCostBase": 100,
                            "sharesElectedOutOfSpousalRollover": 10
                          }
                        ]
                      }
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].freeze.shareholders[0].sharesElectedOutOfSpousalRollover",
                        "the plan has no spouse for the shares to roll over to (s. 70(6)): leave it out"),
                ValidationError.of(
                        "corporations[0].shareholders[0].holdings[0].sharesElectedOutOfSpousalRollover",
                        "the plan has no spouse for the shares to roll over to (s. 70(6)): leave it out"));
    }

    @Test
    void refusesSpecifiedClassIssuedBeforePrescribedRates() {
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
                      "lifeExpectancy": 51
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2026-12-31",
                      "lifeExpectancy": 51
                    }
                  ],
                  "relationships": [
                    {
                      "_type": "UNION",
                      "personIds": [
                        "p1",
                        "p2"
                      ],
                      "startDate": "2000-06-01"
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
                    "ageBasisPersonId": "p1"
                  },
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
                  "corporations": [
                    {
                      "id": "alexco",
                      "name": "Alex Consulting",
                      "shareholders": [
                        {
                          "holderId": "p1"
                        }
                      ],
                      "businessIncome": {
                        "amount": {
                          "_type": "FIXED",
                          "value": 300000
                        }
                      },
                      "accounts": [
                        {
                          "id": "alexco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 0,
                          "annualReturnRate": 0
                        }
                      ]
                    },
                    {
                      "id": "samco",
                      "name": "Sam Designs",
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON"
                        },
                        {
                          "id": "preferred",
                          "_type": "PREFERRED",
                          "redemptionValue": 100000,
                          "paidUpCapital": 100000,
                          "nonVoting": true,
                          "specifiedClassTerms": {
                            "convertibleOrExchangeable": false,
                            "fixedDividend": true,
                            "maximumDividendRate": 0.02,
                            "issueDate": "2005-12-31",
                            "considerationFairMarketValue": 100000
                          }
                        }
                      ],
                      "shareholders": [
                        {
                          "holderId": "p2",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100
                            }
                          ]
                        },
                        {
                          "holderId": "p1",
                          "holdings": [
                            {
                              "shareClassId": "preferred",
                              "shares": 1000
                            }
                          ]
                        }
                      ],
                      "businessIncome": {
                        "amount": {
                          "_type": "FIXED",
                          "value": 250000
                        }
                      },
                      "accounts": [
                        {
                          "id": "samco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 1000000,
                          "annualReturnRate": 0
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[1].shareClasses[1].specifiedClassTerms.issueDate",
                        "must be on or after 2006-01-01: the prescribed rates CRA publishes start then (s. 256(1.1)(d))"));
    }

    @Test
    void refusesTaxYearEndDependantHolder() {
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
                      "retirementDate": "2026-06-30",
                      "lifeExpectancy": 52
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1978-01-01",
                      "retirementDate": "2026-06-30",
                      "lifeExpectancy": 60
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "robin",
                      "name": "Robin",
                      "type": "PARENT_OR_GRANDPARENT",
                      "birthDate": "1950-01-01",
                      "lifeExpectancy": 80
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
                      "id": "alex-holdco",
                      "name": "Alex's HoldCo",
                      "taxYearEnd": "--06-30",
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON",
                          "paidUpCapital": 100
                        }
                      ],
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 90,
                              "adjustedCostBase": 90
                            }
                          ]
                        },
                        {
                          "holderId": "robin",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 10,
                              "adjustedCostBase": 10
                            }
                          ]
                        }
                      ]
                    },
                    {
                      "id": "sam-holdco",
                      "name": "Sam's HoldCo",
                      "taxYearEnd": "--06-30",
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON",
                          "paidUpCapital": 100
                        }
                      ],
                      "shareholders": [
                        {
                          "holderId": "p2",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100,
                              "adjustedCostBase": 100
                            }
                          ]
                        }
                      ]
                    }
                  ],
                  "supporterIds": []
                }
                """,
                ValidationError.of(
                        "corporations[0].taxYearEnd",
                        "an heir not related to the deceased would acquire control (ITA s. 249(4)): not covered"));
    }

    @Test
    void refusesTaxYearEndEstateRedeemsHoldersNotRelated() {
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
                      "retirementDate": "2026-06-30",
                      "lifeExpectancy": 52
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1978-01-01",
                      "retirementDate": "2026-06-30",
                      "lifeExpectancy": 60
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "robin",
                      "name": "Robin",
                      "type": "PARENT_OR_GRANDPARENT",
                      "descendantIds": [
                        "p1"
                      ],
                      "birthDate": "1950-01-01"
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "casey",
                      "name": "Casey",
                      "type": "PARENT_OR_GRANDPARENT",
                      "descendantIds": [
                        "p1"
                      ],
                      "birthDate": "1951-01-01"
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "jordan",
                      "name": "Jordan",
                      "birthDate": "2016-01-01"
                    }
                  ],
                  "relationships": [
                    {
                      "_type": "UNION",
                      "type": "MARRIED",
                      "personIds": [
                        "p1",
                        "p2"
                      ],
                      "startDate": "2010-01-01",
                      "endDate": "2027-06-30"
                    },
                    {
                      "_type": "PARENT",
                      "parentId": "p2",
                      "childId": "jordan"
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
                      "id": "alex-holdco",
                      "name": "Alex's HoldCo",
                      "taxYearEnd": "--06-30",
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON",
                          "paidUpCapital": 100
                        }
                      ],
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 10,
                              "adjustedCostBase": 10
                            }
                          ]
                        },
                        {
                          "holderId": "robin",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 30,
                              "adjustedCostBase": 30
                            }
                          ]
                        },
                        {
                          "holderId": "casey",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 30,
                              "adjustedCostBase": 30
                            }
                          ]
                        },
                        {
                          "holderId": "jordan",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 30,
                              "adjustedCostBase": 30
                            }
                          ]
                        }
                      ]
                    }
                  ],
                  "supporterIds": []
                }
                """,
                ValidationError.of(
                        "corporations[0].taxYearEnd",
                        "an heir not related to the deceased would acquire control (ITA s. 249(4)): not covered"));
    }

    @Test
    void refusesTaxYearEndFreeze() {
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
                      "retirementDate": "2026-06-30",
                      "lifeExpectancy": 52
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1978-01-01",
                      "retirementDate": "2026-06-30",
                      "lifeExpectancy": 60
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
                      "id": "alex-holdco",
                      "name": "Alex's HoldCo",
                      "taxYearEnd": "--06-30",
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON",
                          "paidUpCapital": 100
                        }
                      ],
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100,
                              "adjustedCostBase": 100
                            }
                          ]
                        }
                      ],
                      "freeze": {
                        "freezes": {
                          "_type": "DATE",
                          "date": "2027-01-01"
                        },
                        "shareholders": [
                          {
                            "holderId": "p2",
                            "shares": 100
                          }
                        ]
                      }
                    },
                    {
                      "id": "sam-holdco",
                      "name": "Sam's HoldCo",
                      "taxYearEnd": "--06-30",
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON",
                          "paidUpCapital": 100
                        }
                      ],
                      "shareholders": [
                        {
                          "holderId": "p2",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100,
                              "adjustedCostBase": 100
                            }
                          ]
                        }
                      ]
                    }
                  ],
                  "supporterIds": []
                }
                """,
                ValidationError.of(
                        "corporations[0].taxYearEnd",
                        "a freeze's new shares or its redemptions could move control (ITA s. 249(4)): not covered"));
    }

    @Test
    void refusesTaxYearEndRollout() {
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
                      "retirementDate": "2026-06-30",
                      "lifeExpectancy": 52
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1978-01-01",
                      "retirementDate": "2026-06-30",
                      "lifeExpectancy": 60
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
                      "id": "alex-holdco",
                      "name": "Alex's HoldCo",
                      "taxYearEnd": "--06-30",
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON",
                          "paidUpCapital": 100
                        }
                      ],
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 50,
                              "adjustedCostBase": 50
                            }
                          ]
                        },
                        {
                          "holderId": "family-trust",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 50,
                              "adjustedCostBase": 50
                            }
                          ]
                        }
                      ]
                    },
                    {
                      "id": "sam-holdco",
                      "name": "Sam's HoldCo",
                      "taxYearEnd": "--06-30",
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON",
                          "paidUpCapital": 100
                        }
                      ],
                      "shareholders": [
                        {
                          "holderId": "p2",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100,
                              "adjustedCostBase": 100
                            }
                          ]
                        }
                      ]
                    }
                  ],
                  "supporterIds": [],
                  "trusts": [
                    {
                      "id": "family-trust",
                      "name": "Family trust",
                      "created": "2026-06-01",
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p2"
                        }
                      ],
                      "rollout": {
                        "date": "2027-03-31",
                        "distributions": [
                          {
                            "personId": "p2",
                            "share": 1
                          }
                        ]
                      }
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].taxYearEnd",
                        "a trust's rollout could give a beneficiary control (ITA s. 249(4)): not covered"));
    }

    private void assertRefused(String requestJson, ValidationError... expected) {
        var request = Json.mapper().readValue(requestJson, ProjectionRequest.class);
        assertThatThrownBy(() -> planNormalizer.validate(request))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors()).containsExactlyInAnyOrder(expected));
    }
}
