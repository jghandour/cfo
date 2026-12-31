package com.jagsits.financial.planning.projection.validation;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Validation and projection-time refusals for earlier estates, dissolved corporations, pipeline holdings, and corporate closings.
 */
class EarlierEstateAndClosingValidationTest implements WithAssertions {

    private final ProjectionEngine projectionEngine = PlanningTestUtils.projectionEngine();

    @Test
    void refusesClosingSharesWithoutAParent() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "harvestLosses": false,
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2026-12-31",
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
                          "holderId": "p1"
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
                    },
                    {
                      "id": "otherco",
                      "name": "OtherCo",
                      "shareholders": [
                        {
                          "holderId": "p1"
                        }
                      ],
                      "accounts": [
                        {
                          "id": "otherco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 1000,
                          "annualReturnRate": 0
                        }
                      ]
                    },
                    {
                      "id": "midco",
                      "name": "MidCo",
                      "shareholders": [
                        {
                          "holderId": "holdco"
                        },
                        {
                          "holderId": "otherco"
                        }
                      ],
                      "closes": {
                        "_type": "DATE",
                        "date": "2026-06-30"
                      },
                      "accounts": [
                        {
                          "id": "midco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 10000,
                          "annualReturnRate": 0
                        }
                      ]
                    },
                    {
                      "id": "subco",
                      "name": "SubCo",
                      "shareholders": [
                        {
                          "holderId": "midco"
                        }
                      ],
                      "closes": {
                        "_type": "DATE",
                        "date": "2026-12-31"
                      },
                      "opening": {
                        "netCapitalLosses": {
                          "2025-12-31": 20000
                        },
                        "nonCapitalLosses": 15000,
                        "nonCapitalLossesByYear": {
                          "2024-12-31": 15000
                        }
                      },
                      "accounts": [
                        {
                          "id": "subco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 10000,
                          "annualReturnRate": 0
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[2].closes",
                        "can't distribute another plan corporation's shares with no 90% corporate holder, or with other holders beside it: not covered (one corporation must hold all its shares)"));
    }

    @Test
    void refusesCorporationOpeningTaxableIncome() {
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
                      "id": "opco",
                      "name": "OpCo",
                      "associatedGroup": "family",
                      "shareholders": [
                        {
                          "holderId": "holdco"
                        }
                      ],
                      "closes": {
                        "_type": "DATE",
                        "date": "2026-06-30"
                      },
                      "businessIncome": {
                        "amount": {
                          "_type": "FIXED",
                          "value": 100000
                        }
                      },
                      "opening": {
                        "notional": {
                          "cda": 10000
                        },
                        "federalTax": 24000,
                        "provincialTax": 12000
                      },
                      "accounts": [
                        {
                          "id": "opco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 50000
                        },
                        {
                          "id": "opco-investments",
                          "name": "Investments",
                          "_type": "NON_REGISTERED",
                          "holdings": {
                            "_type": "LISTED",
                            "investments": [
                              {
                                "id": "fund",
                                "name": "Fund",
                                "balance": 100000,
                                "adjustedCostBase": 60000,
                                "annualReturnRate": 0
                              }
                            ]
                          }
                        }
                      ]
                    },
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "associatedGroup": "family",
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
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].opening.taxableIncome",
                        "must be given: s. 157(1.2)(a) reads the preceding year's taxable income"));
    }

    @Test
    void refusesDissolvedCorporationAfterItsWindUp() {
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
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1966-01-01",
                      "retirementDate": "2020-01-01",
                      "lifeExpectancy": 61
                    }
                  ],
                  "relationships": [
                    {
                      "_type": "UNION",
                      "personIds": [
                        "p1",
                        "p2"
                      ],
                      "endDate": "2026-03-01",
                      "type": "COMMON_LAW"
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
                    "ageBasisPersonId": "p2"
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p2",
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
                          "holderId": "p1"
                        }
                      ],
                      "accounts": [
                        {
                          "id": "holdco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 100000,
                          "annualReturnRate": 0
                        },
                        {
                          "id": "holdco-loan",
                          "name": "Due from Sam",
                          "_type": "DUE_FROM_SHAREHOLDER",
                          "shareholderId": "p2",
                          "advances": [
                            {
                              "year": 2027,
                              "date": "2027-02-01",
                              "amount": 10000
                            }
                          ]
                        }
                      ]
                    }
                  ],
                  "lifeInsurance": [
                    {
                      "id": "term-on-sam",
                      "name": "Term on Sam",
                      "_type": "TERM",
                      "insuredId": "p2",
                      "ownerId": "holdco",
                      "deathBenefit": 100000,
                      "premium": 0,
                      "startDate": "2027-03-01",
                      "termYears": 10
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "lifeInsurance[0].startDate",
                        "must be before 2027-01-01, when Alex's estate, with no heir to the shares, winds the corporation up (the day after the year of the death)"),
                ValidationError.of(
                        "corporations[0].accounts[1].advances[0].date",
                        "must be before 2027-01-01, when Alex's estate, with no heir to the shares, winds the corporation up (the day after the year of the death)"));
    }

    @Test
    void refusesDissolvedCorporationFrozenAfterTheDeath() {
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
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1966-01-01",
                      "retirementDate": "2020-01-01",
                      "lifeExpectancy": 61
                    }
                  ],
                  "relationships": [
                    {
                      "_type": "UNION",
                      "personIds": [
                        "p1",
                        "p2"
                      ],
                      "endDate": "2026-03-01",
                      "type": "COMMON_LAW"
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
                    "ageBasisPersonId": "p2"
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p2",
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
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100,
                              "adjustedCostBase": 100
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
                      ],
                      "freeze": {
                        "freezes": {
                          "_type": "DATE",
                          "date": "2027-03-01"
                        },
                        "shareholders": [
                          {
                            "holderId": "p2",
                            "shares": 100,
                            "adjustedCostBase": 100
                          }
                        ]
                      },
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON",
                          "paidUpCapital": 100
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].freeze.freezes",
                        "must be before 2027-01-01, when Alex's estate, with no heir to the shares, winds the corporation up (the day after the year of the death)"));
    }

    @Test
    void refusesDissolvedCorporationPayingASalaryAfterItsWindUp() {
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
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1966-01-01",
                      "retirementDate": "2020-01-01",
                      "lifeExpectancy": 61
                    }
                  ],
                  "relationships": [
                    {
                      "_type": "UNION",
                      "personIds": [
                        "p1",
                        "p2"
                      ],
                      "endDate": "2026-03-01",
                      "type": "COMMON_LAW"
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
                    "ageBasisPersonId": "p2"
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p2",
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
                          "holderId": "p1"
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
                  ],
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "salary",
                      "name": "HoldCo salary",
                      "personId": "p2",
                      "payerId": "holdco",
                      "amount": {
                        "_type": "FIXED",
                        "value": 10000
                      },
                      "frequency": "YEARLY",
                      "starts": {
                        "_type": "DATE",
                        "date": "2026-06-30"
                      },
                      "ends": {
                        "_type": "DATE",
                        "date": "2027-12-31"
                      }
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "incomes[0].ends",
                        "must be before 2027-01-01, when Alex's estate, with no heir to the shares, winds the corporation up (the day after the year of the death)"));
    }

    @Test
    void refusesDissolvedCorporationTransferOnTheWindUpDay() {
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
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1966-01-01",
                      "retirementDate": "2020-01-01",
                      "lifeExpectancy": 61
                    }
                  ],
                  "relationships": [
                    {
                      "_type": "UNION",
                      "personIds": [
                        "p1",
                        "p2"
                      ],
                      "endDate": "2026-03-01",
                      "type": "COMMON_LAW"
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
                    "ageBasisPersonId": "p2"
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p2",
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
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100,
                              "adjustedCostBase": 100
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
                      ],
                      "transfers": [
                        {
                          "transferorId": "p1",
                          "date": "2026-06-01",
                          "value": 1000,
                          "shareClassId": "common",
                          "shares": 1
                        },
                        {
                          "transferorId": "p2",
                          "date": "2027-01-01",
                          "value": 1000,
                          "shareClassId": "common",
                          "shares": 1
                        }
                      ],
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON",
                          "paidUpCapital": 100
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].transfers[1].date",
                        "must be before 2027-01-01, when Alex's estate, with no heir to the shares, winds the corporation up (the day after the year of the death)"));
    }

    @Test
    void refusesDissolvedSubsidiaryClosingAfterTheWindUp() {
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
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1966-01-01",
                      "retirementDate": "2020-01-01",
                      "lifeExpectancy": 61
                    }
                  ],
                  "relationships": [
                    {
                      "_type": "UNION",
                      "personIds": [
                        "p1",
                        "p2"
                      ],
                      "endDate": "2026-03-01",
                      "type": "COMMON_LAW"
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
                    "ageBasisPersonId": "p2"
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p2",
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
                          "holderId": "p1"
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
                    },
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "shareholders": [
                        {
                          "holderId": "holdco"
                        }
                      ],
                      "closes": {
                        "_type": "DATE",
                        "date": "2027-06-30"
                      },
                      "accounts": [
                        {
                          "id": "opco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 10000,
                          "annualReturnRate": 0
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[1].closes",
                        "must be before 2027-01-01, when Alex's estate, with no heir to the shares, winds the corporation up (the day after the year of the death)"));
    }

    @Test
    void refusesDissolvedSubsidiarysPolicyPayableToAnother() {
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
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 50
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 52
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
                      "id": "opco",
                      "name": "OpCo",
                      "associatedGroup": "family",
                      "shareholders": [
                        {
                          "holderId": "holdco",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100,
                              "adjustedCostBase": 110000
                            }
                          ],
                          "lastAcquiredControl": {
                            "investmentsFairMarketValue": 100000,
                            "investmentsCostAmount": 40000
                          }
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
                          "id": "opco-investments",
                          "name": "Investments",
                          "_type": "NON_REGISTERED",
                          "holdings": {
                            "_type": "LISTED",
                            "investments": [
                              {
                                "id": "growth",
                                "name": "Growth",
                                "balance": 100000,
                                "adjustedCostBase": 40000,
                                "annualReturnRate": 0
                              }
                            ]
                          }
                        }
                      ],
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON",
                          "paidUpCapital": 0
                        }
                      ]
                    },
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "associatedGroup": "family",
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON",
                          "paidUpCapital": 0
                        }
                      ],
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100,
                              "adjustedCostBase": 100000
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
                        }
                      ]
                    }
                  ],
                  "supporterIds": [
                    "p1",
                    "p2"
                  ],
                  "lifeInsurance": [
                    {
                      "id": "whole-on-sam",
                      "name": "Whole life on Sam",
                      "_type": "WHOLE_LIFE",
                      "insuredId": "p2",
                      "ownerId": "opco",
                      "beneficiaryId": "holdco",
                      "deathBenefit": 200000,
                      "startDate": "2017-01-01"
                    }
                  ],
                  "relationships": [
                    {
                      "_type": "UNION",
                      "personIds": [
                        "p1",
                        "p2"
                      ],
                      "endDate": "2026-03-01",
                      "type": "COMMON_LAW"
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "lifeInsurance[0].beneficiaryId",
                        "must be its owner: the owner is a subsidiary that Alex's estate winds up on 2027-01-01, which then passes the policy to its parent in kind or surrenders it, a route chosen only once the plan's years are run, so whether the policy still pays anyone else after that day can't be known"));
    }

    @Test
    void refusesEarlierEstateHoldingPartThroughAHoldingCorporation() {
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
                      "retirementDate": "2026-12-31",
                      "lifeExpectancy": 60
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1966-01-01",
                      "retirementDate": "2026-12-31",
                      "lifeExpectancy": 61
                    }
                  ],
                  "relationships": [
                    {
                      "_type": "UNION",
                      "personIds": [
                        "p1",
                        "p2"
                      ],
                      "startDate": "2000-01-01",
                      "endDate": "2022-06-30"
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
                      "ownerId": "p2",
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
                          "holderId": "p1",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100
                            }
                          ]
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
                      ],
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON"
                        }
                      ]
                    },
                    {
                      "id": "samco",
                      "name": "Sam Designs",
                      "shareholders": [
                        {
                          "holderId": "p2",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 50
                            }
                          ]
                        },
                        {
                          "holderId": "alexco",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 50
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
                          "balance": 0,
                          "annualReturnRate": 0
                        }
                      ],
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON"
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[1].shareholders[1].holderId",
                        "can't be held in part by a corporation an earlier death's estate with no heir to the shares (Alex's) winds up: its shares of this one would pass to the estate on its winding-up beside other holders, which isn't modelled"));
    }

    @Test
    void refusesNoRemainingProperty() {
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
                          "id": "a",
                          "name": "Class A preferred",
                          "_type": "PREFERRED",
                          "redemptionValue": 50000
                        },
                        {
                          "id": "b",
                          "name": "Class B preferred",
                          "_type": "PREFERRED",
                          "redemptionValue": 20000
                        }
                      ],
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "holdings": [
                            {
                              "shareClassId": "a",
                              "shares": 100
                            },
                            {
                              "shareClassId": "b",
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
                          "balance": 100000,
                          "annualReturnRate": 0
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].shareClasses",
                        "one class must have the right to the remaining property on dissolution"));
    }

    @Test
    void refusesPipelineNotHeldWholly() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "pipeline": {
                    "distributedOnWindingUp": false
                  },
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1946-01-01",
                      "retirementDate": "2011-01-01",
                      "lifeExpectancy": 80
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "d1",
                      "name": "Child",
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
                      "balance": 20000,
                      "annualReturnRate": 0
                    }
                  ],
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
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
                              "shares": 70
                            }
                          ]
                        },
                        {
                          "holderId": "d1",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 30
                            }
                          ]
                        }
                      ],
                      "accounts": [
                        {
                          "id": "opco-cash",
                          "name": "Cash",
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
                        "pipeline",
                        "must have every corporation held wholly by one deceased taxpayer at the last death: cannot take a post-mortem pipeline alongside other holders, dependants, trusts, or unrolled earlier estates"));
    }

    private void assertRefused(String requestJson, ValidationError... expected) {
        var request = Json.mapper().readValue(requestJson, ProjectionRequest.class);
        assertThatThrownBy(() -> projectionEngine.project(request, false))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors()).containsExactlyInAnyOrder(expected));
    }
}
