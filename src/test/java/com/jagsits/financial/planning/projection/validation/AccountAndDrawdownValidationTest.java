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
 * Validation of household and corporate accounts, conversions, drawdown, transfers, RESP openings, holdings, and share loss facts.
 */
class AccountAndDrawdownValidationTest implements WithAssertions {

    private final PlanNormalizer planNormalizer = PlanningTestUtils.planNormalizer();

    @Test
    void refusesAccountOwnerKinds() {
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
                      "lifeExpectancy": 60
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
                      "balance": 50000
                    },
                    {
                      "id": "loan",
                      "name": "Loan",
                      "_type": "SHAREHOLDER_LOAN",
                      "ownerId": "p1",
                      "shareholderId": "p1",
                      "balance": 1000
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
                      "accounts": [
                        {
                          "id": "opco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 1000,
                          "passesBy": "PRIMARY_WILL"
                        },
                        {
                          "id": "opco-tfsa",
                          "name": "TFSA",
                          "_type": "TFSA",
                          "holdings": {
                            "_type": "SUMMARY",
                            "balance": 1000,
                            "annualReturnRate": 0
                          }
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of("accounts[1]._type", "is not a kind of account a person holds"),
                ValidationError.of("corporations[0].accounts[1]._type", "is not a kind of account a corporation holds"),
                ValidationError.of("corporations[0].accounts[0].passesBy", "doesn't apply to a corporation's account"));
    }

    @Test
    void refusesAccounts() {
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
                      "lifeExpectancy": 60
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
                      "balance": 1000,
                      "minimumBalance": -500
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
                          "id": "chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 5000
                        },
                        {
                          "id": "holdco-savings",
                          "name": "Savings",
                          "_type": "SAVINGS",
                          "ownerId": "p1"
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of("corporations[0].accounts[1].ownerId", "doesn't apply to a corporation's account"),
                ValidationError.of("accounts[0].minimumBalance", "must be greater than or equal to 0"),
                ValidationError.of(
                        "corporations[0].accounts", "includes an account id used elsewhere in the plan: chequing"));
    }

    @Test
    void refusesCashFlowAccount() {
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
                      "lifeExpectancy": 60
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
                      "balance": 1000,
                      "cashFlowAccount": true
                    },
                    {
                      "id": "savings",
                      "name": "Savings",
                      "_type": "SAVINGS",
                      "ownerId": "p1",
                      "balance": 1000,
                      "cashFlowAccount": true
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
                          "balance": 1000,
                          "cashFlowAccount": true
                        },
                        {
                          "id": "opco-savings",
                          "name": "Savings",
                          "_type": "SAVINGS",
                          "balance": 1000,
                          "cashFlowAccount": true
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].accounts[1].cashFlowAccount", "only one account can be the cash-flow account"),
                ValidationError.of("accounts[1].cashFlowAccount", "only one account can be the cash-flow account"));
    }

    @Test
    void refusesConversionDates() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1970-01-01",
                      "retirementDate": "2030-12-31",
                      "lifeExpectancy": 90
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1990-01-01",
                      "retirementDate": "2050-12-31",
                      "lifeExpectancy": 90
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
                      "balance": 20000
                    },
                    {
                      "id": "rrsp-a",
                      "name": "RRSP-A",
                      "_type": "RRSP",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 1000
                      }
                    },
                    {
                      "id": "rrsp-b",
                      "name": "RRSP-B",
                      "_type": "RRSP",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 1000
                      }
                    },
                    {
                      "id": "rrsp-c",
                      "name": "RRSP-C",
                      "_type": "RRSP",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 1000
                      }
                    },
                    {
                      "id": "rrsp-d",
                      "name": "RRSP-D",
                      "_type": "RRSP",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 1000
                      }
                    },
                    {
                      "id": "rrsp-e",
                      "name": "RRSP-E",
                      "_type": "RRSP",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 1000
                      }
                    },
                    {
                      "id": "rrsp-f",
                      "name": "RRSP-F",
                      "_type": "RRSP",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 1000
                      }
                    },
                    {
                      "id": "rrsp-g",
                      "name": "RRSP-G",
                      "_type": "RRSP",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 1000
                      }
                    },
                    {
                      "id": "rrsp-h",
                      "name": "RRSP-H",
                      "_type": "RRSP",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 1000
                      }
                    }
                  ],
                  "drawdown": {
                    "conversions": [
                      {
                        "_type": "RRIF",
                        "accountId": "rrsp-a",
                        "converts": {
                          "_type": "DATE",
                          "date": "2043-06-01"
                        }
                      },
                      {
                        "_type": "RRIF",
                        "accountId": "rrsp-b",
                        "converts": {
                          "_type": "AGE",
                          "personId": "p2",
                          "age": 53
                        }
                      },
                      {
                        "_type": "RRIF",
                        "accountId": "rrsp-c",
                        "converts": {
                          "_type": "DEATH",
                          "personId": "p1"
                        }
                      },
                      {
                        "_type": "RRIF",
                        "accountId": "rrsp-d",
                        "converts": {
                          "_type": "CLOSING",
                          "corporationId": "opco"
                        }
                      },
                      {
                        "_type": "RRIF",
                        "accountId": "rrsp-e",
                        "converts": {
                          "_type": "CONVERSION",
                          "accountId": "rrsp-e"
                        }
                      },
                      {
                        "_type": "RRIF",
                        "accountId": "rrsp-f",
                        "converts": {
                          "_type": "CONVERSION",
                          "accountId": "rrsp-g"
                        }
                      },
                      {
                        "_type": "RRIF",
                        "accountId": "rrsp-g",
                        "converts": {
                          "_type": "CONVERSION",
                          "accountId": "rrsp-f"
                        }
                      },
                      {
                        "_type": "RRIF",
                        "accountId": "rrsp-h",
                        "converts": {
                          "_type": "AGE",
                          "personId": "nobody",
                          "age": 60
                        }
                      }
                    ]
                  }
                }
                """,
                ValidationError.of(
                        "drawdown.conversions[1].converts.age",
                        "must fall in 2041 or earlier: RRSPs must be converted by the end of the year the owner turns 71"),
                ValidationError.of("drawdown.conversions[4].converts.accountId", "can't wait on its own conversion"),
                ValidationError.of(
                        "drawdown.conversions[0].converts.date",
                        "must fall in 2041 or earlier: RRSPs must be converted by the end of the year the owner turns 71"),
                ValidationError.of("drawdown.conversions[5].converts.accountId", "can't wait on its own conversion"),
                ValidationError.of(
                        "drawdown.conversions[2].converts",
                        "can't be the owner's own death: the account is settled at it"),
                ValidationError.of(
                        "drawdown.conversions[3].converts.corporationId", "must name a corporation in the plan"),
                ValidationError.of("drawdown.conversions[7].converts.personId", "must name a person in the plan"),
                ValidationError.of(
                        "drawdown.conversions[3].converts",
                        "can't follow a closing: closings are dated after the conversions"),
                ValidationError.of("drawdown.conversions[6].converts.accountId", "can't wait on its own conversion"));
    }

    @Test
    void refusesConversions() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1970-01-01",
                      "retirementDate": "2025-12-31",
                      "lifeExpectancy": 58,
                      "oas": {
                        "residencyYears": 40,
                        "periodsAbroad": [
                          {
                            "type": "CEASED_TO_RESIDE",
                            "from": "2025-06-30"
                          }
                        ]
                      }
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1970-01-01",
                      "retirementDate": "2025-12-31",
                      "lifeExpectancy": 57,
                      "oas": {
                        "residencyYears": 38,
                        "periodsAbroad": [
                          {
                            "type": "CEASED_TO_RESIDE",
                            "from": "2000-01-01",
                            "to": "2002-01-01"
                          }
                        ]
                      }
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
                      "balance": 20000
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
                      "id": "rrsp-a",
                      "name": "RRSP-A",
                      "_type": "RRSP",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 100000
                      }
                    },
                    {
                      "id": "rrsp-q",
                      "name": "RRSP-Q",
                      "_type": "RRSP",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 100000
                      }
                    },
                    {
                      "id": "lira-age",
                      "name": "LIRA (age)",
                      "_type": "LIRA",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 87000
                      }
                    },
                    {
                      "id": "lira-abroad",
                      "name": "LIRA (not resident)",
                      "_type": "LIRA",
                      "ownerId": "p2",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 40000
                      }
                    },
                    {
                      "id": "lira-partial",
                      "name": "LIRA (partial)",
                      "_type": "LIRA",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 40000
                      }
                    },
                    {
                      "id": "lira-fed",
                      "name": "LIRA (federal)",
                      "_type": "LIRA",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 40000
                      },
                      "lockedInJurisdiction": "FED",
                      "lockedInFund": "RESTRICTED_LIFE_INCOME_FUND"
                    }
                  ],
                  "drawdown": {
                    "conversions": [
                      {
                        "_type": "LIF",
                        "accountId": "lira-age",
                        "converts": {
                          "_type": "AGE",
                          "personId": "p1",
                          "age": 50
                        },
                        "unlockToId": "rrsp"
                      },
                      {
                        "_type": "LIF",
                        "accountId": "lira-abroad",
                        "unlockOnNonResidency": true
                      },
                      {
                        "_type": "LIF",
                        "accountId": "lira-partial",
                        "unlockOnNonResidency": true,
                        "nonResidencyWithdrawal": 10000
                      },
                      {
                        "_type": "LIF",
                        "accountId": "lira-fed",
                        "shortenedLifeExpectancyFrom": {
                          "_type": "DATE",
                          "date": "2027-03-01"
                        },
                        "shortenedLifeExpectancyWithdrawal": 10000
                      },
                      {
                        "_type": "RRIF",
                        "accountId": "rrsp-q",
                        "converts": {
                          "_type": "AGE",
                          "personId": "p1",
                          "age": 56
                        },
                        "qualifyingFund": true
                      },
                      {
                        "_type": "RRIF",
                        "accountId": "rrsp-a",
                        "converts": {
                          "_type": "YEAR_AFTER",
                          "event": {
                            "_type": "RETIREMENT",
                            "personId": "nobody"
                          }
                        }
                      }
                    ]
                  }
                }
                """,
                ValidationError.of(
                        "drawdown.conversions[0].converts.age",
                        "must be at least 55: LIRAs under ON rules can't become LIFs any earlier"),
                ValidationError.of(
                        "drawdown.conversions[1].unlockOnNonResidency",
                        "needs the owner to cease to reside in Canada (a CEASED_TO_RESIDE period in their oas.periodsAbroad not over by the plan's start)"),
                ValidationError.of(
                        "drawdown.conversions[4].qualifyingFund",
                        "must be a RRIF by the plan's start (converts in 2025 or earlier): a qualifying fund takes nothing from an RRSP after 1992"),
                ValidationError.of(
                        "drawdown.conversions[5].converts.event.personId", "must name a taxpayer in the plan"),
                ValidationError.of(
                        "drawdown.conversions[3].shortenedLifeExpectancyWithdrawal",
                        "must be empty: the law for Federal (OSFI) lets all of the money out, not part"),
                ValidationError.of(
                        "drawdown.conversions[2].nonResidencyWithdrawal",
                        "must be empty: the law for Ontario (FSRA) lets all of the money out, not part"));
    }

    @Test
    void refusesDrawdown() {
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
                      "retirementDate": "2020-01-01",
                      "lifeExpectancy": 67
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
                        "id": "living",
                        "name": "Living",
                        "amount": {
                          "_type": "FIXED",
                          "value": 30000
                        },
                        "frequency": "YEARLY",
                        "starts": {
                          "_type": "DATE",
                          "date": "2026-01-01"
                        }
                      }
                    ]
                  },
                  "accounts": [
                    {
                      "id": "rrsp",
                      "name": "RRSP",
                      "_type": "RRSP",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 50000
                      }
                    },
                    {
                      "id": "tfsa",
                      "name": "TFSA",
                      "_type": "TFSA",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 50000
                      }
                    },
                    {
                      "id": "savings",
                      "name": "Savings",
                      "_type": "SAVINGS",
                      "ownerId": "p1",
                      "balance": 5000,
                      "annualReturnRate": 0
                    },
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 0,
                      "annualReturnRate": 0
                    },
                    {
                      "id": "lira",
                      "name": "LIRA",
                      "_type": "LIRA",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 10000
                      }
                    }
                  ],
                  "drawdown": {
                    "sources": [
                      {
                        "_type": "ACCOUNT",
                        "accountId": "rrsp"
                      },
                      {
                        "_type": "ACCOUNT",
                        "accountId": "rrsp"
                      },
                      {
                        "_type": "ACCOUNT",
                        "accountId": "nope"
                      },
                      {
                        "_type": "ACCOUNT",
                        "accountId": "tfsa"
                      }
                    ],
                    "incomeTargets": [
                      {
                        "id": "target-1",
                        "personId": "nobody",
                        "floor": {
                          "_type": "FIXED",
                          "value": -1
                        },
                        "depositToId": "nope"
                      },
                      {
                        "id": "target-1",
                        "personId": "ghost",
                        "starts": {
                          "_type": "AGE",
                          "personId": "ghost",
                          "age": -1
                        }
                      },
                      {
                        "floor": {
                          "_type": "FIXED",
                          "value": 60000
                        },
                        "ceiling": {
                          "_type": "FIXED",
                          "value": 50000
                        },
                        "sources": [
                          {
                            "_type": "ACCOUNT",
                            "accountId": "rrsp"
                          },
                          {
                            "_type": "ACCOUNT",
                            "accountId": "rrsp"
                          },
                          {
                            "_type": "ACCOUNT",
                            "accountId": "tfsa"
                          }
                        ]
                      }
                    ],
                    "rrspDeductions": [
                      {
                        "personId": "ghost",
                        "starts": {
                          "_type": "AGE",
                          "personId": "ghost",
                          "age": -1
                        }
                      },
                      {
                        "floor": {
                          "_type": "FIXED",
                          "value": -1
                        }
                      },
                      {
                        "floor": {
                          "_type": "TFSA_ROOM"
                        }
                      }
                    ],
                    "conversions": [
                      {
                        "_type": "RRIF",
                        "accountId": "rrsp",
                        "converts": {
                          "_type": "AGE",
                          "personId": "p1",
                          "age": 17
                        }
                      },
                      {
                        "_type": "RRIF",
                        "accountId": "tfsa"
                      },
                      {
                        "_type": "RRIF",
                        "accountId": "nope"
                      },
                      {
                        "_type": "RRIF",
                        "accountId": "rrsp",
                        "converts": {
                          "_type": "AGE",
                          "personId": "p1",
                          "age": 65
                        }
                      },
                      {
                        "_type": "LIF",
                        "accountId": "rrsp"
                      },
                      {
                        "_type": "LIF",
                        "accountId": "lira",
                        "converts": {
                          "_type": "AGE",
                          "personId": "p1",
                          "age": 73
                        },
                        "oneTimeUnlock": {
                          "_type": "FIXED",
                          "share": 1.5
                        },
                        "unlockToId": "tfsa",
                        "unlockSmallBalance": true,
                        "smallBalanceFrom": {
                          "_type": "LAST_DEATH"
                        }
                      }
                    ],
                    "corporations": [
                      {
                        "corporationId": "nocorp",
                        "accountIds": [
                          "tfsa"
                        ]
                      }
                    ]
                  }
                }
                """,
                ValidationError.of(
                        "drawdown.conversions[1].accountId", "tfsa isn't an RRSP, spousal RRSP or group RRSP"),
                ValidationError.of(
                        "drawdown.conversions[5].smallBalanceFrom",
                        "can't be the last death: the owner has died by then"),
                ValidationError.of("drawdown.incomeTargets[2].id", "must not be null"),
                ValidationError.of("drawdown.incomeTargets[0].depositToId", "must be an account id"),
                ValidationError.of("drawdown.rrspDeductions[0].starts.age", "must be greater than or equal to 0"),
                ValidationError.of("drawdown.conversions[2].accountId", "must be an account id"),
                ValidationError.of("drawdown.incomeTargets[1]", "needs a floor, a ceiling or both"),
                ValidationError.of("drawdown.incomeTargets[1].starts.age", "must be greater than or equal to 0"),
                ValidationError.of(
                        "drawdown.incomeTargets[2].sources[2].accountId",
                        "tfsa isn't an RRSP, RRIF, LIF or corporation: drawing it adds no taxable income"),
                ValidationError.of("drawdown.rrspDeductions[1].floor.value", "must be greater than or equal to 0"),
                ValidationError.of(
                        "drawdown.sources[2].accountId",
                        "must name a household account or a shareholder loan in the request"),
                ValidationError.of("drawdown.rrspDeductions[2].floor._type", "is not allowed here"),
                ValidationError.of("drawdown.conversions[5].oneTimeUnlock.share", "must be less than or equal to 1"),
                ValidationError.of("drawdown.sources[1].accountId", "lists rrsp twice"),
                ValidationError.of("drawdown.incomeTargets[1].id", "duplicate id target-1"),
                ValidationError.of("drawdown.corporations[0].corporationId", "must be a corporation id"),
                ValidationError.of("drawdown.incomeTargets[2].floor", "must not be above the ceiling"),
                ValidationError.of("drawdown.conversions[4].accountId", "rrsp isn't a LIRA or LIF"),
                ValidationError.of("drawdown.incomeTargets[0].personId", "must be a person id"),
                ValidationError.of("drawdown.rrspDeductions[0].personId", "must be a person id"),
                ValidationError.of("drawdown.incomeTargets[2].sources[1].accountId", "lists rrsp twice"),
                ValidationError.of(
                        "drawdown.conversions[5].converts.age",
                        "must be at most 71: RRSPs must be converted by the end of the year the owner turns 71"),
                ValidationError.of("drawdown.rrspDeductions[0].floor", "must not be null"),
                ValidationError.of(
                        "drawdown.conversions[5].unlockToId",
                        "must be an RRSP (the unlocked money moves to the owner's RRSP or RRIF)"),
                ValidationError.of("drawdown.conversions[0].converts.age", "must be at least 18"),
                ValidationError.of("drawdown.incomeTargets[0].floor.value", "must be greater than or equal to 0"),
                ValidationError.of("drawdown.incomeTargets[1].starts.personId", "must name a person in the plan"),
                ValidationError.of("drawdown.rrspDeductions[0].starts.personId", "must name a person in the plan"),
                ValidationError.of("drawdown.incomeTargets[1].personId", "must be a person id"),
                ValidationError.of("drawdown.conversions[3].accountId", "rrsp has more than one conversion rule"));
    }

    @Test
    void refusesHoldingOwnedSinceAfterStart() {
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
                              "ownedSince": "2020-03-01"
                            },
                            {
                              "shareClassId": "common",
                              "shares": 50,
                              "ownedSince": "2026-01-02"
                            }
                          ]
                        }
                      ],
                      "accounts": [
                        {
                          "id": "holdco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 100000,
                          "annualReturnRate": 0
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].shareholders[0].holdings[1].ownedSince",
                        "must be on or before startDate: the day the shares held then were acquired"));
    }

    @Test
    void refusesLockedInFundMissing() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1970-01-01",
                      "retirementDate": "2025-12-31",
                      "lifeExpectancy": 62,
                      "oas": {
                        "residencyYears": 40,
                        "periodsAbroad": [
                          {
                            "type": "CEASED_TO_RESIDE",
                            "from": "2025-06-30"
                          }
                        ]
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
                      "balance": 10000
                    },
                    {
                      "id": "lira",
                      "name": "LIRA",
                      "_type": "LIRA",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 40000
                      },
                      "lockedInJurisdiction": "FED"
                    }
                  ],
                  "drawdown": {
                    "conversions": [
                      {
                        "_type": "LIF",
                        "accountId": "lira",
                        "unlockOnNonResidency": true,
                        "nonResidencyWithdrawal": 10000
                      }
                    ]
                  }
                }
                """,
                ValidationError.of(
                        "accounts[1].lockedInFund", "must be given: LIFE_INCOME_FUND, RESTRICTED_LIFE_INCOME_FUND"));
    }

    @Test
    void refusesLockedInFundOfAnotherJurisdiction() {
        assertRefused("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1970-01-01",
                      "retirementDate": "2025-12-31",
                      "lifeExpectancy": 62,
                      "oas": {
                        "residencyYears": 40,
                        "periodsAbroad": [
                          {
                            "type": "CEASED_TO_RESIDE",
                            "from": "2025-06-30"
                          }
                        ]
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
                      "balance": 10000
                    },
                    {
                      "id": "lira",
                      "name": "LIRA",
                      "_type": "LIRA",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 40000
                      },
                      "lockedInJurisdiction": "ON",
                      "lockedInFund": "RESTRICTED_LIFE_INCOME_FUND"
                    }
                  ],
                  "drawdown": {
                    "conversions": [
                      {
                        "_type": "LIF",
                        "accountId": "lira"
                      }
                    ]
                  }
                }
                """, ValidationError.of("accounts[1].lockedInFund", "must be one of LIFE_INCOME_FUND"));
    }

    @Test
    void refusesOpeningNetCapitalLossYears() {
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
                      "lifeExpectancy": 60,
                      "opening": {
                        "netCapitalLosses": {
                          "1999": 1000,
                          "2026": 3000
                        },
                        "taxOwing": 1000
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
                      "balance": 5000,
                      "annualReturnRate": 0
                    },
                    {
                      "id": "investments",
                      "name": "Investments",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 100000,
                        "adjustedCostBase": 50000,
                        "annualReturnRate": 0
                      },
                      "realizeGains": {
                        "amount": {
                          "_type": "FIXED",
                          "value": 20000
                        }
                      }
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "people[0].opening.netCapitalLosses",
                        "must give loss years before the plan's first, none from 1988 to 2000 (an inclusion rate other than one-half)"));
    }

    @Test
    void refusesOwnedSinceAfterStart() {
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
                    "ageBasisPersonId": "p1",
                    "transfers": [
                      {
                        "id": "sell",
                        "name": "Sell ACME",
                        "amount": {
                          "_type": "FIXED",
                          "value": 10000
                        },
                        "frequency": "SINGLE",
                        "starts": {
                          "_type": "DATE",
                          "date": "2026-03-01"
                        },
                        "fromAccountId": "broker",
                        "toAccountId": "chequing"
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
                      "id": "broker",
                      "name": "Broker",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {
                            "id": "acme",
                            "name": "ACME common shares",
                            "security": "ACME",
                            "type": "SHARE_OF_A_CORPORATION",
                            "balance": 10000,
                            "adjustedCostBase": 15000,
                            "annualReturnRate": 0,
                            "ownedSince": "2026-02-01",
                            "capitalDividendsReceivedBefore": 2000
                          }
                        ]
                      }
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "accounts[1].holdings.investments[0].ownedSince",
                        "must be on or before startDate: the day the shares held then were acquired"));
    }

    @Test
    void refusesOwnerBornAfterStart() {
        assertRefused("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "2030-01-01",
                      "lifeExpectancy": 90,
                      "retirementDate": "2095-12-31"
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
                      "balance": 10000
                    },
                    {
                      "id": "lira",
                      "name": "LIRA",
                      "_type": "LIRA",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 10000
                      }
                    }
                  ],
                  "drawdown": {
                    "conversions": [
                      {
                        "_type": "LIF",
                        "accountId": "lira",
                        "converts": {
                          "_type": "AGE",
                          "personId": "p1",
                          "age": 50
                        },
                        "nonResidencyWithdrawal": 500
                      }
                    ]
                  }
                }
                """, ValidationError.of("people[0].birthDate", "is after startDate"));
    }

    @Test
    void refusesPre1986CapitalLossBalance() {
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
                      "retirementDate": "2020-06-30",
                      "lifeExpectancy": 73,
                      "opening": {
                        "netCapitalLosses": {
                          "1984": 1000,
                          "2025": 5000
                        },
                        "pre1986CapitalLossBalance": 1000.01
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
                      "balance": 100000,
                      "annualReturnRate": 0
                    },
                    {
                      "id": "rrif",
                      "name": "RRIF",
                      "_type": "RRSP",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 600000
                      }
                    }
                  ],
                  "drawdown": {
                    "conversions": [
                      {
                        "_type": "RRIF",
                        "accountId": "rrif",
                        "converts": {
                          "_type": "AGE",
                          "personId": "p1",
                          "age": 65
                        }
                      }
                    ]
                  }
                }
                """,
                ValidationError.of(
                        "people[0].opening.pre1986CapitalLossBalance",
                        "must not be more than the netCapitalLosses of loss years before 1986"));
    }

    @Test
    void refusesRespOpening() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "assumptions": {
                    "inflationRate": 0,
                    "annualReturnRate": 0
                  },
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2027-12-31",
                      "lifeExpectancy": 51
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "child",
                      "name": "Sam",
                      "birthDate": "2009-03-01"
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kim",
                      "name": "Kim",
                      "birthDate": "2009-05-01"
                    }
                  ],
                  "accounts": [
                    {
                      "_type": "CHEQUING",
                      "id": "cash",
                      "ownerId": "alex",
                      "balance": 50000,
                      "cashFlowAccount": true
                    },
                    {
                      "_type": "RESP",
                      "id": "resp",
                      "ownerId": "alex",
                      "beneficiaryIds": [
                        "child"
                      ],
                      "openedYear": 2009,
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 2500
                      },
                      "lifetimeContributionsByBeneficiary": {
                        "child": 2500
                      },
                      "unusedCesgRoomByBeneficiary": {
                        "child": 1000
                      },
                      "yearsWithMin100BeforeAge16ByBeneficiary": {
                        "child": 0
                      },
                      "assistedContributionsWithdrawnYear": 2026
                    },
                    {
                      "_type": "RESP",
                      "id": "resp-2",
                      "ownerId": "alex",
                      "beneficiaryIds": [
                        "kim"
                      ],
                      "openedYear": 2009,
                      "lifetimeContributionsByBeneficiary": {
                        "kim": 2500
                      },
                      "contributionsBeforeYearOf16NotWithdrawnByBeneficiary": {
                        "kim": 3000
                      }
                    }
                  ],
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "alex-salary",
                      "personId": "alex",
                      "amount": {
                        "_type": "FIXED",
                        "value": 150000
                      },
                      "starts": {
                        "_type": "DATE",
                        "date": "2026-01-01"
                      },
                      "ends": {
                        "_type": "DATE",
                        "date": "2027-12-31"
                      },
                      "toAccountId": "cash"
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "alex",
                    "expenses": [],
                    "transfers": [
                      {
                        "id": "contribution-2026",
                        "fromAccountId": "cash",
                        "toAccountId": "resp",
                        "amount": {
                          "_type": "FIXED",
                          "value": 1000
                        },
                        "starts": {
                          "_type": "DATE",
                          "date": "2026-06-01"
                        },
                        "ends": {
                          "_type": "DATE",
                          "date": "2026-06-01"
                        }
                      }
                    ]
                  }
                }
                """,
                ValidationError.of("accounts[1].assistedContributionsWithdrawnYear", "must be before the start year"),
                ValidationError.of(
                        "accounts[1].contributionsBeforeYearOf16NotWithdrawnByBeneficiary",
                        "must give child's, who attains 17 in the start year (CESR s. 4(1)(c)(i))"),
                ValidationError.of(
                        "accounts[2].contributionsBeforeYearOf16NotWithdrawnByBeneficiary",
                        "is more than kim's lifetime contributions"));
    }

    @Test
    void refusesRespOpeningAcrossPlans() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "assumptions": {
                    "inflationRate": 0,
                    "annualReturnRate": 0
                  },
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2027-12-31",
                      "lifeExpectancy": 51
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "sam",
                      "name": "Sam",
                      "birthDate": "2009-03-01"
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kim",
                      "name": "Kim",
                      "birthDate": "2010-03-01"
                    }
                  ],
                  "accounts": [
                    {
                      "_type": "CHEQUING",
                      "id": "cash",
                      "ownerId": "alex",
                      "balance": 50000,
                      "cashFlowAccount": true
                    },
                    {
                      "_type": "RESP",
                      "id": "resp-sam-1",
                      "ownerId": "alex",
                      "beneficiaryIds": [
                        "sam"
                      ],
                      "openedYear": 2010,
                      "lifetimeContributionsByBeneficiary": {
                        "sam": 2500
                      },
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 2500
                      }
                    },
                    {
                      "_type": "RESP",
                      "id": "resp-sam-2",
                      "ownerId": "alex",
                      "beneficiaryIds": [
                        "sam"
                      ],
                      "openedYear": 2010,
                      "contributionsBeforeYearOf16NotWithdrawnByBeneficiary": {
                        "sam": 2000
                      }
                    },
                    {
                      "_type": "RESP",
                      "id": "resp-kim-1",
                      "ownerId": "alex",
                      "beneficiaryIds": [
                        "kim"
                      ],
                      "openedYear": 2010,
                      "lifetimeContributionsByBeneficiary": {
                        "kim": 1000
                      },
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 1000
                      }
                    },
                    {
                      "_type": "RESP",
                      "id": "resp-kim-2",
                      "ownerId": "alex",
                      "beneficiaryIds": [
                        "kim"
                      ],
                      "openedYear": 2010,
                      "contributionsBeforeYearOf16NotWithdrawnByBeneficiary": {
                        "kim": 3000
                      }
                    }
                  ],
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "alex-salary",
                      "personId": "alex",
                      "amount": {
                        "_type": "FIXED",
                        "value": 150000
                      },
                      "starts": {
                        "_type": "DATE",
                        "date": "2026-01-01"
                      },
                      "ends": {
                        "_type": "DATE",
                        "date": "2027-12-31"
                      },
                      "toAccountId": "cash"
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "alex",
                    "expenses": [],
                    "transfers": []
                  }
                }
                """,
                ValidationError.of(
                        "accounts[4].contributionsBeforeYearOf16NotWithdrawnByBeneficiary",
                        "is more than kim's lifetime contributions"));
    }

    @Test
    void refusesRespOpeningExcess() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "assumptions": {
                    "inflationRate": 0,
                    "annualReturnRate": 0
                  },
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2027-12-31",
                      "lifeExpectancy": 51
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "child",
                      "name": "Sam",
                      "birthDate": "2016-03-01"
                    }
                  ],
                  "accounts": [
                    {
                      "_type": "CHEQUING",
                      "id": "cash",
                      "ownerId": "alex",
                      "balance": 50000,
                      "cashFlowAccount": true
                    },
                    {
                      "_type": "RESP",
                      "id": "resp",
                      "ownerId": "alex",
                      "beneficiaryIds": [
                        "child"
                      ],
                      "openedYear": 2016,
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 1000
                      },
                      "lifetimeContributionsByBeneficiary": {
                        "child": 1000
                      },
                      "excessContributionsByBeneficiary": {
                        "child": 1500
                      }
                    },
                    {
                      "_type": "RESP",
                      "id": "resp-2",
                      "ownerId": "alex",
                      "beneficiaryIds": [
                        "child"
                      ],
                      "openedYear": 2018,
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 500
                      },
                      "excessContributionsByBeneficiary": {
                        "child": 400
                      }
                    }
                  ],
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "alex-salary",
                      "personId": "alex",
                      "amount": {
                        "_type": "FIXED",
                        "value": 150000
                      },
                      "starts": {
                        "_type": "DATE",
                        "date": "2026-01-01"
                      },
                      "ends": {
                        "_type": "DATE",
                        "date": "2027-12-31"
                      },
                      "toAccountId": "cash"
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "alex",
                    "expenses": [],
                    "transfers": [
                      {
                        "id": "contribution-2026",
                        "fromAccountId": "cash",
                        "toAccountId": "resp",
                        "amount": {
                          "_type": "FIXED",
                          "value": 1000
                        },
                        "starts": {
                          "_type": "DATE",
                          "date": "2026-06-01"
                        },
                        "ends": {
                          "_type": "DATE",
                          "date": "2026-06-01"
                        }
                      }
                    ]
                  }
                }
                """,
                ValidationError.of(
                        "accounts[1].excessContributionsByBeneficiary", "is more than child's lifetime contributions"),
                ValidationError.of(
                        "accounts[2].excessContributionsByBeneficiary",
                        "must state child's as the subscriber's other plans for them do: it is the subscriber's across those plans"));
    }

    @Test
    void refusesRespOpeningPlansDisagree() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "assumptions": {
                    "inflationRate": 0,
                    "annualReturnRate": 0
                  },
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2027-12-31",
                      "lifeExpectancy": 51
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "child",
                      "name": "Sam",
                      "birthDate": "2016-03-01"
                    }
                  ],
                  "accounts": [
                    {
                      "_type": "CHEQUING",
                      "id": "cash",
                      "ownerId": "alex",
                      "balance": 50000,
                      "cashFlowAccount": true
                    },
                    {
                      "_type": "RESP",
                      "id": "resp",
                      "ownerId": "alex",
                      "beneficiaryIds": [
                        "child"
                      ],
                      "openedYear": 2016,
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 1000
                      },
                      "lifetimeContributionsByBeneficiary": {
                        "child": 1000
                      }
                    },
                    {
                      "_type": "RESP",
                      "id": "resp-2",
                      "ownerId": "alex",
                      "beneficiaryIds": [
                        "child"
                      ],
                      "openedYear": 2018,
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 500
                      },
                      "lifetimeContributionsByBeneficiary": {
                        "child": 1500
                      }
                    }
                  ],
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "alex-salary",
                      "personId": "alex",
                      "amount": {
                        "_type": "FIXED",
                        "value": 150000
                      },
                      "starts": {
                        "_type": "DATE",
                        "date": "2026-01-01"
                      },
                      "ends": {
                        "_type": "DATE",
                        "date": "2027-12-31"
                      },
                      "toAccountId": "cash"
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "alex",
                    "expenses": [],
                    "transfers": [
                      {
                        "id": "contribution-2026",
                        "fromAccountId": "cash",
                        "toAccountId": "resp",
                        "amount": {
                          "_type": "FIXED",
                          "value": 1000
                        },
                        "starts": {
                          "_type": "DATE",
                          "date": "2026-06-01"
                        },
                        "ends": {
                          "_type": "DATE",
                          "date": "2026-06-01"
                        }
                      }
                    ]
                  }
                }
                """,
                ValidationError.of(
                        "accounts[2].lifetimeContributionsByBeneficiary",
                        "must state child's as their other plans do: it is theirs across their plans"));
    }

    @Test
    void refusesRespOpeningYearsOf100() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "assumptions": {
                    "inflationRate": 0,
                    "annualReturnRate": 0
                  },
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2027-12-31",
                      "lifeExpectancy": 51
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "child",
                      "name": "Sam",
                      "birthDate": "2010-03-01"
                    }
                  ],
                  "accounts": [
                    {
                      "_type": "CHEQUING",
                      "id": "cash",
                      "ownerId": "alex",
                      "balance": 50000,
                      "cashFlowAccount": true
                    },
                    {
                      "_type": "RESP",
                      "id": "resp",
                      "ownerId": "alex",
                      "beneficiaryIds": [
                        "child"
                      ],
                      "openedYear": 2010,
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 1000
                      },
                      "lifetimeContributionsByBeneficiary": {
                        "child": 1000
                      }
                    }
                  ],
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "alex-salary",
                      "personId": "alex",
                      "amount": {
                        "_type": "FIXED",
                        "value": 150000
                      },
                      "starts": {
                        "_type": "DATE",
                        "date": "2026-01-01"
                      },
                      "ends": {
                        "_type": "DATE",
                        "date": "2027-12-31"
                      },
                      "toAccountId": "cash"
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "alex",
                    "expenses": [],
                    "transfers": [
                      {
                        "id": "contribution-2026",
                        "fromAccountId": "cash",
                        "toAccountId": "resp",
                        "amount": {
                          "_type": "FIXED",
                          "value": 1000
                        },
                        "starts": {
                          "_type": "DATE",
                          "date": "2026-06-01"
                        },
                        "ends": {
                          "_type": "DATE",
                          "date": "2026-06-01"
                        }
                      }
                    ]
                  }
                }
                """,
                ValidationError.of(
                        "accounts[1].yearsWithMin100BeforeAge16ByBeneficiary",
                        "must give child's, who attains 16 or 17 in the start year with less than $2,000 of contributions before the year of 16 (CESR s. 4(1)(c)(ii))"));
    }

    @Test
    void refusesReturnRate() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1970-03-01",
                      "retirementDate": "2030-01-01",
                      "lifeExpectancy": 90
                    }
                  ],
                  "assumptions": {
                    "inflationRate": 0.02,
                    "wageGrowthRate": 0.02,
                    "shelterRate": 0.02,
                    "annualReturnRate": 5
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
                      "annualReturnRate": 5
                    },
                    {
                      "id": "fund",
                      "name": "Fund",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 10000,
                        "adjustedCostBase": 10000,
                        "annualReturnRate": 5
                      }
                    },
                    {
                      "id": "etf",
                      "name": "ETFs",
                      "_type": "TFSA",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {
                            "id": "etf-equity",
                            "name": "All-equity ETF",
                            "balance": 10000,
                            "annualReturnRate": 5,
                            "security": "XEQT"
                          },
                          {
                            "id": "etf-bonds",
                            "name": "Bond ETF",
                            "balance": 10000,
                            "annualReturnRate": -0.6,
                            "security": "ZAG"
                          }
                        ]
                      }
                    }
                  ]
                }
                """,
                ValidationError.of("assumptions.annualReturnRate", "must be less than or equal to 0.5"),
                ValidationError.of("accounts[0].annualReturnRate", "must be less than or equal to 0.5"),
                ValidationError.of("accounts[1].holdings.annualReturnRate", "must be less than or equal to 0.5"),
                ValidationError.of(
                        "accounts[2].holdings.investments[0].annualReturnRate", "must be less than or equal to 0.5"),
                ValidationError.of(
                        "accounts[2].holdings.investments[1].annualReturnRate",
                        "must be greater than or equal to -0.5"));
    }

    @Test
    void refusesShareLossFactsNotAShare() {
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
                    "ageBasisPersonId": "p1",
                    "transfers": [
                      {
                        "id": "sell",
                        "name": "Sell ACME",
                        "amount": {
                          "_type": "FIXED",
                          "value": 10000
                        },
                        "frequency": "SINGLE",
                        "starts": {
                          "_type": "DATE",
                          "date": "2026-03-01"
                        },
                        "fromAccountId": "broker",
                        "toAccountId": "chequing"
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
                      "id": "broker",
                      "name": "Broker",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {
                            "id": "acme",
                            "name": "Canada bond",
                            "security": "CAN",
                            "type": "DEBT_OF_A_GOVERNMENT",
                            "balance": 10000,
                            "adjustedCostBase": 15000,
                            "annualReturnRate": 0,
                            "ownedSince": "2025-01-01",
                            "capitalDividendsReceivedBefore": 2000,
                            "moreThanFivePercentOfAClassOwned": true
                          }
                        ]
                      }
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "accounts[1].holdings.investments[0].capitalDividendsReceivedBefore",
                        "dividends reduce a loss on a share alone (s. 112(3))"),
                ValidationError.of(
                        "accounts[1].holdings.investments[0].moreThanFivePercentOfAClassOwned",
                        "dividends reduce a loss on a share alone (s. 112(3))"),
                ValidationError.of(
                        "accounts[1].holdings.investments[0].ownedSince",
                        "dividends reduce a loss on a share alone (s. 112(3))"));
    }

    @Test
    void refusesShareLossFactsRegistered() {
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
                    "ageBasisPersonId": "p1",
                    "transfers": [
                      {
                        "id": "sell",
                        "name": "Sell ACME",
                        "amount": {
                          "_type": "FIXED",
                          "value": 10000
                        },
                        "frequency": "SINGLE",
                        "starts": {
                          "_type": "DATE",
                          "date": "2026-03-01"
                        },
                        "fromAccountId": "broker",
                        "toAccountId": "chequing"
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
                      "id": "broker",
                      "name": "TFSA",
                      "_type": "TFSA",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {
                            "id": "acme",
                            "name": "ACME common shares",
                            "security": "ACME",
                            "type": "SHARE_OF_A_CORPORATION",
                            "balance": 10000,
                            "adjustedCostBase": 15000,
                            "annualReturnRate": 0,
                            "ownedSince": "2025-01-01",
                            "capitalDividendsReceivedBefore": 2000,
                            "taxableDividendsReceivedBefore": 500
                          }
                        ]
                      }
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "accounts[1].holdings.investments[0].ownedSince",
                        "a registered plan's loss is no taxpayer's (s. 112(3))"),
                ValidationError.of(
                        "accounts[1].holdings.investments[0].capitalDividendsReceivedBefore",
                        "a registered plan's loss is no taxpayer's (s. 112(3))"),
                ValidationError.of(
                        "accounts[1].holdings.investments[0].taxableDividendsReceivedBefore",
                        "a registered plan's loss is no taxpayer's (s. 112(3))"));
    }

    @Test
    void refusesTargetSources() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1965-01-01",
                      "retirementDate": "2030-12-31",
                      "lifeExpectancy": 90
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1967-01-01",
                      "retirementDate": "2030-12-31",
                      "lifeExpectancy": 90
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
                      "balance": 20000
                    },
                    {
                      "id": "rrsp-alex",
                      "name": "RRSP Alex",
                      "_type": "RRSP",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 1000
                      }
                    },
                    {
                      "id": "rrsp-sam",
                      "name": "RRSP Sam",
                      "_type": "RRSP",
                      "ownerId": "p2",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 1000
                      }
                    },
                    {
                      "id": "tfsa-alex",
                      "name": "TFSA Alex",
                      "_type": "TFSA",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 1000
                      }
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
                        "accountId": "nope"
                      },
                      {
                        "_type": "ACCOUNT",
                        "accountId": "chequing"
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
                            "_type": "ACCOUNT",
                            "accountId": "rrsp-alex"
                          },
                          {
                            "_type": "ACCOUNT",
                            "accountId": "rrsp-sam"
                          },
                          {
                            "_type": "ACCOUNT",
                            "accountId": "tfsa-alex"
                          },
                          {
                            "_type": "ACCOUNT",
                            "accountId": "rrsp-alex"
                          },
                          {
                            "_type": "ACCOUNT",
                            "accountId": "nope"
                          }
                        ]
                      },
                      {
                        "id": "target-2",
                        "floor": {
                          "_type": "FIXED",
                          "value": 40000
                        },
                        "sources": [
                          {
                            "_type": "ACCOUNT",
                            "accountId": "rrsp-sam"
                          },
                          {
                            "_type": "ACCOUNT",
                            "accountId": "rrsp-alex"
                          }
                        ]
                      }
                    ]
                  }
                }
                """,
                ValidationError.of(
                        "drawdown.incomeTargets[0].sources[1].accountId",
                        "rrsp-sam isn't the target's person's: it tops up only its owner's income"),
                ValidationError.of("drawdown.incomeTargets[0].sources[3].accountId", "lists rrsp-alex twice"),
                ValidationError.of(
                        "drawdown.sources[1].accountId",
                        "must name a household account or a shareholder loan in the request"),
                ValidationError.of(
                        "drawdown.incomeTargets[0].sources[4].accountId", "includes an unknown account: nope"),
                ValidationError.of(
                        "drawdown.incomeTargets[0].sources[2].accountId",
                        "tfsa-alex isn't an RRSP, RRIF, LIF or corporation: drawing it adds no taxable income"),
                ValidationError.of("drawdown.sources[2].accountId", "lists chequing twice"));
    }

    @Test
    void refusesTargetWeights() {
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
                      "lifeExpectancy": 66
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
                        "id": "living",
                        "name": "Living",
                        "amount": {
                          "_type": "FIXED",
                          "value": 25000
                        },
                        "frequency": "YEARLY",
                        "starts": {
                          "_type": "DATE",
                          "date": "2027-01-01"
                        }
                      }
                    ],
                    "transfers": [
                      {
                        "id": "invest",
                        "name": "Invest",
                        "amount": {
                          "_type": "FIXED",
                          "value": 30000
                        },
                        "frequency": "SINGLE",
                        "starts": {
                          "_type": "DATE",
                          "date": "2026-03-01"
                        },
                        "toAccountId": "investments"
                      }
                    ]
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 30000,
                      "annualReturnRate": 0
                    },
                    {
                      "id": "investments",
                      "name": "Investments",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "LISTED",
                        "trading": {
                          "_type": "TARGET_WEIGHTS",
                          "weights": [
                            {
                              "investmentId": "bonds",
                              "share": 0.4
                            },
                            {
                              "investmentId": "stocks",
                              "share": 0.3
                            },
                            {
                              "investmentId": "bonds",
                              "share": 0.1
                            },
                            {
                              "investmentId": "gold",
                              "share": 0.1
                            }
                          ]
                        },
                        "investments": [
                          {
                            "id": "bonds",
                            "name": "Bonds",
                            "balance": 20000,
                            "adjustedCostBase": 20000,
                            "annualReturnRate": 0
                          },
                          {
                            "id": "stocks",
                            "name": "Stocks",
                            "balance": 80000,
                            "adjustedCostBase": 40000,
                            "annualReturnRate": 0
                          },
                          {
                            "id": "international",
                            "name": "International",
                            "balance": 10000,
                            "adjustedCostBase": 10000,
                            "annualReturnRate": 0
                          },
                          {
                            "id": "legacy",
                            "name": "Legacy fund",
                            "balance": 10000,
                            "adjustedCostBase": 4000,
                            "annualReturnRate": 0
                          }
                        ]
                      }
                    }
                  ]
                }
                """,
                ValidationError.of("accounts[1].holdings.trading.weights", "shares must add up to 1"),
                ValidationError.of(
                        "accounts[1].holdings.trading.weights[2].investmentId", "investment bonds is weighted twice"),
                ValidationError.of(
                        "accounts[1].holdings.trading.weights[3].investmentId",
                        "must be one of the account's investments: gold"));
    }

    @Test
    void refusesTransfers() {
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
                      "retirementDate": "2028-01-01",
                      "lifeExpectancy": 48,
                      "opening": {
                        "rrspRoom": 10000,
                        "tfsaRoom": 7000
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
                    "ageBasisPersonId": "p1",
                    "transfers": [
                      {
                        "id": "rrsp",
                        "name": "RRSP room, monthly",
                        "amount": {
                          "_type": "RRSP_ROOM"
                        },
                        "frequency": "MONTHLY",
                        "starts": {
                          "_type": "DATE",
                          "date": "2026-01-15"
                        },
                        "toAccountId": "tfsa"
                      },
                      {
                        "id": "tfsa-room",
                        "name": "TFSA room into chequing",
                        "amount": {
                          "_type": "TFSA_ROOM"
                        },
                        "frequency": "YEARLY",
                        "fromAccountId": "tfsa",
                        "toAccountId": "chequing"
                      },
                      {
                        "id": "no-amount",
                        "name": "No amount",
                        "frequency": "MONTHLY",
                        "toAccountId": "tfsa"
                      },
                      {
                        "id": "unlock",
                        "name": "Empty the LIRA",
                        "amount": {
                          "_type": "BALANCE"
                        },
                        "frequency": "SINGLE",
                        "starts": {
                          "_type": "DATE",
                          "date": "2026-06-30"
                        },
                        "fromAccountId": "lira",
                        "toAccountId": "chequing"
                      },
                      {
                        "id": "to-holdco",
                        "name": "To HoldCo",
                        "amount": {
                          "_type": "FIXED",
                          "value": 1000
                        },
                        "frequency": "SINGLE",
                        "starts": {
                          "_type": "DATE",
                          "date": "2026-03-01"
                        },
                        "fromAccountId": "chequing",
                        "toAccountId": "holdco-chequing"
                      },
                      {
                        "id": "loan-out",
                        "name": "Loan out",
                        "amount": {
                          "_type": "FIXED",
                          "value": 1000
                        },
                        "frequency": "SINGLE",
                        "starts": {
                          "_type": "DATE",
                          "date": "2026-03-01"
                        },
                        "fromAccountId": "holdco-chequing",
                        "toAccountId": "holdco-loan"
                      }
                    ]
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 0,
                      "annualReturnRate": 0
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
                      "id": "savings",
                      "name": "Savings",
                      "_type": "SAVINGS",
                      "ownerId": "p1",
                      "balance": 0,
                      "annualReturnRate": 0
                    },
                    {
                      "id": "tfsa",
                      "name": "TFSA",
                      "_type": "TFSA",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 0
                      }
                    },
                    {
                      "id": "lira",
                      "name": "LIRA",
                      "_type": "LIRA",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 50000,
                        "annualReturnRate": 0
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
                          "balance": 70000,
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
                                "balance": 10000,
                                "adjustedCostBase": 10000,
                                "annualReturnRate": 0
                              }
                            ]
                          }
                        },
                        {
                          "id": "holdco-loan",
                          "name": "Due to Alex",
                          "_type": "SHAREHOLDER_LOAN",
                          "shareholderId": "p1",
                          "balance": 0
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of("budget.transfers[5].toAccountId", "must be an account id"),
                ValidationError.of(
                        "budget.transfers[1].amount._type", "is not allowed into an account that isn't a TFSA"),
                ValidationError.of(
                        "budget.transfers[0].amount._type", "is not allowed into an account that isn't an RRSP"),
                ValidationError.of("budget.transfers[2].amount", "must not be null"),
                ValidationError.of("budget.transfers[3].amount._type", "is not allowed from a locked-in account"),
                ValidationError.of("budget.transfers[4].toAccountId", "must have the same owner as fromAccountId"));
    }

    @Test
    void refusesUnitsElectedOutOfSpousalRolloverCorporation() {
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
                      "birthDate": "1961-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 70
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
                      "balance": 0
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
                              "shares": 100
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
                        },
                        {
                          "id": "holdco-investments",
                          "name": "Investments",
                          "_type": "NON_REGISTERED",
                          "holdings": {
                            "_type": "SUMMARY",
                            "balance": 10000,
                            "adjustedCostBase": 5000,
                            "electedOutOfSpousalRolloverShare": 0.4
                          }
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].accounts[1].holdings.electedOutOfSpousalRolloverShare",
                        "only a taxpayer's holdings roll to a spouse at their death (s. 70(6)): a trust, a corporation or a dependant has no death in the plan to elect at"));
    }

    @Test
    void refusesUnitsElectedOutOfSpousalRolloverNoSpouse() {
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
                    "ageBasisPersonId": "p1"
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 0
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
                            "id": "investments-xeqt",
                            "security": "XEQT",
                            "balance": 10000,
                            "adjustedCostBase": 5000,
                            "electedOutOfSpousalRolloverShare": 0.4
                          }
                        ]
                      }
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "accounts[1].holdings.investments[0].electedOutOfSpousalRolloverShare",
                        "the plan has no spouse for the holdings to roll over to (s. 70(6)): leave it out"));
    }

    @Test
    void refusesUnitsElectedOutOfSpousalRolloverRegistered() {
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
                      "birthDate": "1961-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 70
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
                      "balance": 0
                    },
                    {
                      "id": "rrsp",
                      "name": "RRSP",
                      "_type": "RRSP",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {
                            "id": "rrsp-xeqt",
                            "security": "XEQT",
                            "balance": 10000,
                            "adjustedCostBase": 5000,
                            "electedOutOfSpousalRolloverShare": 0.5
                          }
                        ]
                      }
                    },
                    {
                      "id": "tfsa",
                      "name": "TFSA",
                      "_type": "TFSA",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 10000,
                        "adjustedCostBase": 5000,
                        "electedOutOfSpousalRolloverShare": 1
                      }
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "accounts[2].holdings.electedOutOfSpousalRolloverShare",
                        "only a non-registered account's holdings roll to a spouse at their cost (s. 70(6)): a registered plan passes by its own rules"),
                ValidationError.of(
                        "accounts[1].holdings.investments[0].electedOutOfSpousalRolloverShare",
                        "only a non-registered account's holdings roll to a spouse at their cost (s. 70(6)): a registered plan passes by its own rules"));
    }

    @Test
    void refusesUnitsElectedOutOfSpousalRolloverShare() {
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
                      "birthDate": "1961-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 70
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
                      "balance": 0
                    },
                    {
                      "id": "listed",
                      "name": "Listed",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {
                            "id": "listed-xeqt",
                            "security": "XEQT",
                            "balance": 10000,
                            "adjustedCostBase": 5000,
                            "electedOutOfSpousalRolloverShare": 1.5
                          }
                        ]
                      }
                    },
                    {
                      "id": "summary",
                      "name": "Summary",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 10000,
                        "adjustedCostBase": 5000,
                        "electedOutOfSpousalRolloverShare": -0.1
                      }
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "accounts[2].holdings.electedOutOfSpousalRolloverShare", "must be greater than or equal to 0"),
                ValidationError.of(
                        "accounts[1].holdings.investments[0].electedOutOfSpousalRolloverShare",
                        "must be less than or equal to 1"));
    }

    @Test
    void refusesNonCashListedHoldingWithoutAnnualReturnRateWhenCashHoldingAllowed() {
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
                      "retirementDate": "2045-01-01",
                      "lifeExpectancy": 90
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
                    },
                    {
                      "id": "broker",
                      "name": "Broker",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {
                            "id": "cash",
                            "type": "CASH",
                            "balance": 5000
                          },
                          {
                            "id": "missing-rate",
                            "balance": 10000
                          }
                        ]
                      }
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "accounts[1].holdings.investments[1].annualReturnRate",
                        "is required when assumptions.annualReturn is empty"));
    }

    @Test
    void acceptsCashHoldingWithoutAnnualReturnRateWhenAssumedReturnOmitted() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2045-01-01",
                      "lifeExpectancy": 90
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
                    },
                    {
                      "id": "broker",
                      "name": "Broker",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {
                            "id": "etf",
                            "balance": 10000,
                            "annualReturnRate": 0.06
                          },
                          {
                            "id": "cash",
                            "type": "CASH",
                            "balance": 5000
                          }
                        ]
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
                          "balance": 0,
                          "annualReturnRate": 0
                        },
                        {
                          "id": "opco-broker",
                          "name": "Broker",
                          "_type": "NON_REGISTERED",
                          "holdings": {
                            "_type": "LISTED",
                            "investments": [
                              {
                                "id": "opco-etf",
                                "balance": 10000,
                                "annualReturnRate": 0.06
                              },
                              {
                                "id": "opco-cash",
                                "type": "CASH",
                                "balance": 2000
                              }
                            ]
                          }
                        }
                      ]
                    }
                  ]
                }
                """, ProjectionRequest.class);
        assertThatCode(() -> planNormalizer.validate(request)).doesNotThrowAnyException();
    }

    private void assertRefused(String requestJson, ValidationError... expected) {
        var request = Json.mapper().readValue(requestJson, ProjectionRequest.class);
        assertThatThrownBy(() -> planNormalizer.validate(request))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors()).containsExactlyInAnyOrder(expected));
    }
}
