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
 * Validation and projection-time refusals for shareholder loans and due-from-shareholder accounts.
 */
class ShareholderDebtValidationTest implements WithAssertions {

    private final ProjectionEngine projectionEngine = PlanningTestUtils.projectionEngine();

    @Test
    void refusesDueFromShareholder() {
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
                    },
                    {
                      "id": "rrsp",
                      "name": "RRSP",
                      "_type": "RRSP",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 100000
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
                          "balance": 2000,
                          "annualReturnRate": 0
                        },
                        {
                          "id": "debt-1",
                          "name": "Debt 1",
                          "_type": "DUE_FROM_SHAREHOLDER",
                          "shareholderId": "ghost",
                          "advances": [
                            {
                              "year": 2025,
                              "amount": 1000
                            }
                          ],
                          "repayments": []
                        },
                        {
                          "id": "debt-2",
                          "name": "Debt 2",
                          "_type": "DUE_FROM_SHAREHOLDER",
                          "shareholderId": "p1",
                          "advances": [
                            {
                              "year": 2027,
                              "amount": 100
                            }
                          ],
                          "repayments": []
                        },
                        {
                          "id": "debt-3",
                          "name": "Debt 3",
                          "_type": "DUE_FROM_SHAREHOLDER",
                          "shareholderId": "p1",
                          "advances": [
                            {
                              "year": 2025,
                              "amount": 100
                            }
                          ],
                          "repayments": [
                            {
                              "date": "2025-12-01",
                              "amount": 100
                            }
                          ]
                        },
                        {
                          "id": "debt-4",
                          "name": "Debt 4",
                          "_type": "DUE_FROM_SHAREHOLDER",
                          "shareholderId": "p1",
                          "advances": [
                            {
                              "year": 2025,
                              "amount": 100
                            }
                          ],
                          "repayments": [
                            {
                              "date": "2026-02-01",
                              "amount": 200
                            }
                          ]
                        },
                        {
                          "id": "debt-5",
                          "name": "Debt 5",
                          "_type": "DUE_FROM_SHAREHOLDER",
                          "shareholderId": "p1",
                          "advances": [
                            {
                              "year": 2024,
                              "amount": 500
                            },
                            {
                              "year": 2025,
                              "amount": 300
                            }
                          ],
                          "repayments": [
                            {
                              "date": "2026-12-31",
                              "amount": 500
                            },
                            {
                              "date": "2027-01-02",
                              "amount": 300
                            }
                          ]
                        },
                        {
                          "id": "debt-6",
                          "name": "Debt 6",
                          "_type": "DUE_FROM_SHAREHOLDER",
                          "shareholderId": "p1",
                          "advances": [
                            {
                              "year": 2026,
                              "date": "2026-01-01",
                              "amount": 100
                            },
                            {
                              "year": 2026,
                              "date": "2027-03-01",
                              "amount": 100
                            }
                          ],
                          "repayments": []
                        },
                        {
                          "id": "debt-7",
                          "name": "Debt 7",
                          "_type": "DUE_FROM_SHAREHOLDER",
                          "shareholderId": "p1",
                          "advances": [
                            {
                              "year": 2025,
                              "amount": 100
                            },
                            {
                              "year": 2026,
                              "date": "2026-06-01",
                              "amount": 400
                            }
                          ],
                          "repayments": [
                            {
                              "date": "2026-03-01",
                              "amount": 300
                            },
                            {
                              "date": "2026-06-01",
                              "amount": 200
                            }
                          ]
                        },
                        {
                          "id": "debt-8",
                          "name": "Debt 8",
                          "_type": "DUE_FROM_SHAREHOLDER",
                          "shareholderId": "p1",
                          "advances": [
                            {
                              "year": 2025,
                              "amount": 1000
                            }
                          ],
                          "repayments": [
                            {
                              "date": "2026-03-01",
                              "amount": 1000,
                              "partOfASeries": true
                            },
                            {
                              "date": "2026-12-31",
                              "amount": 1000
                            }
                          ]
                        },
                        {
                          "id": "debt-9",
                          "name": "Debt 9",
                          "_type": "DUE_FROM_SHAREHOLDER",
                          "shareholderId": "p1",
                          "advances": [
                            {
                              "year": 2025,
                              "amount": 1000
                            },
                            {
                              "year": 2028,
                              "date": "2028-02-01",
                              "amount": 1000,
                              "partOfASeries": true
                            }
                          ],
                          "repayments": [
                            {
                              "date": "2026-03-01",
                              "amount": 1000,
                              "partOfASeries": true
                            },
                            {
                              "date": "2026-12-31",
                              "amount": 1000
                            }
                          ]
                        },
                        {
                          "id": "debt-10",
                          "name": "Debt 10",
                          "_type": "DUE_FROM_SHAREHOLDER",
                          "shareholderId": "p1",
                          "advances": [
                            {
                              "year": 2026,
                              "date": "2026-03-15",
                              "amount": 1000,
                              "partOfASeries": true
                            },
                            {
                              "year": 2025,
                              "amount": 1000
                            }
                          ],
                          "repayments": [
                            {
                              "date": "2026-03-01",
                              "amount": 1000,
                              "partOfASeries": true
                            }
                          ]
                        },
                        {
                          "id": "debt-11",
                          "name": "Debt 11",
                          "_type": "DUE_FROM_SHAREHOLDER",
                          "shareholderId": "p1",
                          "advances": [
                            {
                              "year": 2025,
                              "amount": 1000
                            },
                            {
                              "year": 2026,
                              "date": "2026-07-15",
                              "amount": 1500,
                              "partOfASeries": true
                            }
                          ],
                          "repayments": [
                            {
                              "date": "2026-06-30",
                              "amount": 1000,
                              "partOfASeries": true
                            },
                            {
                              "date": "2026-12-31",
                              "amount": 1000
                            }
                          ]
                        },
                        {
                          "id": "debt-12",
                          "name": "Debt 12",
                          "_type": "DUE_FROM_SHAREHOLDER",
                          "shareholderId": "p1",
                          "advances": [
                            {
                              "year": 2025,
                              "amount": 1000
                            },
                            {
                              "year": 2026,
                              "date": "2026-07-15",
                              "amount": 600,
                              "partOfASeries": true
                            }
                          ],
                          "repayments": [
                            {
                              "date": "2026-06-30",
                              "amount": 1000,
                              "partOfASeries": true
                            },
                            {
                              "date": "2026-12-31",
                              "amount": 600
                            }
                          ]
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].accounts[2].advances[0].year",
                        "must be lent by the start (2026-01-01), or dated"),
                ValidationError.of("corporations[0].accounts[1].shareholderId", "must name a person in the plan"),
                ValidationError.of(
                        "corporations[0].accounts[4].repayments", "must not repay more than is owed on its day"),
                ValidationError.of(
                        "corporations[0].accounts[7].repayments", "must not repay more than is owed on its day"),
                ValidationError.of(
                        "corporations[0].accounts[6].advances[0].date",
                        "must be after the start (2026-01-01): what's owed then has no date"),
                ValidationError.of(
                        "corporations[0].accounts[3].repayments[0].date", "must be on or after the start (2026-01-01)"),
                ValidationError.of("corporations[0].accounts[6].advances[1].date", "must be in its year"));
    }

    @Test
    void refusesDueFromShareholderAdvanceId() {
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
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      {
                        "id": "living",
                        "name": "Living",
                        "amount": {
                          "_type": "FIXED",
                          "value": 35000
                        },
                        "frequency": "SINGLE",
                        "starts": {
                          "_type": "DATE",
                          "date": "2026-03-01"
                        },
                        "fromAccountId": "rrsp"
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
                    },
                    {
                      "id": "rrsp",
                      "name": "RRSP",
                      "_type": "RRSP",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 100000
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
                          "balance": 30000,
                          "annualReturnRate": 0
                        },
                        {
                          "id": "holdco-debt",
                          "name": "Due from Alex",
                          "_type": "DUE_FROM_SHAREHOLDER",
                          "shareholderId": "p1",
                          "advances": [
                            {
                              "id": "april-2026",
                              "year": 2023,
                              "amount": 10000
                            },
                            {
                              "id": "april-2026",
                              "year": 2026,
                              "date": "2026-04-01",
                              "amount": 20000
                            }
                          ],
                          "repayments": [
                            {
                              "date": "2026-06-30",
                              "amount": 10000,
                              "advanceId": "may-2026"
                            },
                            {
                              "date": "2027-03-31",
                              "amount": 20000,
                              "advanceId": "april-2026"
                            }
                          ]
                        },
                        {
                          "id": "holdco-debt-lent-after",
                          "name": "Due from Alex, a repayment for an advance not yet lent",
                          "_type": "DUE_FROM_SHAREHOLDER",
                          "shareholderId": "p1",
                          "advances": [
                            {
                              "id": "y2023",
                              "year": 2023,
                              "amount": 10000
                            },
                            {
                              "id": "august-2026",
                              "year": 2026,
                              "date": "2026-08-01",
                              "amount": 5000
                            }
                          ],
                          "repayments": [
                            {
                              "date": "2026-06-30",
                              "amount": 1000,
                              "advanceId": "august-2026"
                            },
                            {
                              "date": "2027-03-31",
                              "amount": 5000
                            }
                          ]
                        },
                        {
                          "id": "holdco-debt-series-named",
                          "name": "Due from Alex, a repayment for a series' borrowing (accepted: s. 15(2), Folio S3-F1-C1 para. 1.81)",
                          "_type": "DUE_FROM_SHAREHOLDER",
                          "shareholderId": "p1",
                          "advances": [
                            {
                              "id": "y2023",
                              "year": 2023,
                              "amount": 10000
                            },
                            {
                              "id": "reborrowed",
                              "year": 2026,
                              "date": "2026-07-15",
                              "amount": 3000,
                              "partOfASeries": true
                            }
                          ],
                          "repayments": [
                            {
                              "date": "2026-06-30",
                              "amount": 3000,
                              "partOfASeries": true
                            },
                            {
                              "date": "2026-09-30",
                              "amount": 1000,
                              "advanceId": "reborrowed"
                            }
                          ]
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].accounts[1].repayments[0].advanceId", "must name one of the advances"),
                ValidationError.of("corporations[0].accounts[1].advances[1].id", "must be unique among the advances"),
                ValidationError.of(
                        "corporations[0].accounts[2].repayments[0].advanceId",
                        "must name an advance lent by the repayment's day"));
    }

    @Test
    void refusesDueFromShareholderIdenticalAdvancesOwedBeforeThePlan() {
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
                    },
                    {
                      "id": "rrsp",
                      "name": "RRSP",
                      "_type": "RRSP",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 100000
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
                          "balance": 2000,
                          "annualReturnRate": 0
                        },
                        {
                          "id": "debt",
                          "name": "Due from Alex",
                          "_type": "DUE_FROM_SHAREHOLDER",
                          "shareholderId": "p1",
                          "advances": [
                            {
                              "year": 2025,
                              "amount": 300
                            },
                            {
                              "year": 2025,
                              "amount": 300
                            }
                          ],
                          "repayments": [
                            {
                              "date": "2026-12-31",
                              "amount": 300
                            }
                          ]
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].accounts[1].advances[1]",
                        "must be repaid by 2026-12-31 (ITA s. 15(2.6)): lent in 2025, it's otherwise income for 2025 (s. 15(2)), which the plan can't reassess"));
    }

    @Test
    void refusesDueFromShareholderInterestAfterCall() {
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
                      "lifeExpectancy": 60
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1966-01-01",
                      "retirementDate": "2025-12-31",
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
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      {
                        "id": "living",
                        "name": "Living",
                        "amount": {
                          "_type": "FIXED",
                          "value": 35000
                        },
                        "frequency": "SINGLE",
                        "starts": {
                          "_type": "DATE",
                          "date": "2026-03-01"
                        },
                        "fromAccountId": "rrsp"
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
                    },
                    {
                      "id": "rrsp",
                      "name": "RRSP",
                      "_type": "RRSP",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 100000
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
                          "balance": 2000,
                          "annualReturnRate": 0
                        },
                        {
                          "id": "holdco-debt",
                          "name": "Due from Alex",
                          "_type": "DUE_FROM_SHAREHOLDER",
                          "shareholderId": "p1",
                          "advances": [
                            {
                              "year": 2025,
                              "amount": 20000
                            }
                          ],
                          "repayments": [
                            {
                              "date": "2026-12-31",
                              "amount": 20000
                            }
                          ],
                          "interestPaid": [
                            {
                              "year": 2026,
                              "date": "2027-01-20",
                              "amount": 200
                            },
                            {
                              "year": 2027,
                              "date": "2027-01-20",
                              "amount": 50
                            },
                            {
                              "year": 2026,
                              "date": "2027-02-01",
                              "amount": 50
                            }
                          ]
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].accounts[1].interestPaid[2].date",
                        "must be paid by the debt's call, or, the call being the borrower's death, be for its year and paid by 30 days after that year's end, the corporation not closed or wound up by an earlier estate by then (ITA s. 80.4(2)(e)(i))"),
                ValidationError.of(
                        "corporations[0].accounts[1].interestPaid[1].date",
                        "must be paid by the debt's call, or, the call being the borrower's death, be for its year and paid by 30 days after that year's end, the corporation not closed or wound up by an earlier estate by then (ITA s. 80.4(2)(e)(i))"));
    }

    @Test
    void refusesDueFromShareholderInterestPaidAfterTheWindUp() {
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
                      "lifeExpectancy": 60
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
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
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      {
                        "id": "living",
                        "name": "Living",
                        "amount": {
                          "_type": "FIXED",
                          "value": 35000
                        },
                        "frequency": "SINGLE",
                        "starts": {
                          "_type": "DATE",
                          "date": "2026-03-01"
                        },
                        "fromAccountId": "rrsp"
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
                    },
                    {
                      "id": "rrsp",
                      "name": "RRSP",
                      "_type": "RRSP",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 100000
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
                          "balance": 2000,
                          "annualReturnRate": 0
                        },
                        {
                          "id": "holdco-debt",
                          "name": "Due from Alex",
                          "_type": "DUE_FROM_SHAREHOLDER",
                          "shareholderId": "p1",
                          "advances": [
                            {
                              "year": 2025,
                              "amount": 20000
                            }
                          ],
                          "repayments": [
                            {
                              "date": "2026-12-31",
                              "amount": 20000
                            }
                          ],
                          "interestPaid": [
                            {
                              "year": 2026,
                              "date": "2027-01-20",
                              "amount": 200
                            }
                          ]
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
                      ],
                      "startDate": "2000-01-01",
                      "endDate": "2022-06-30"
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].accounts[1].interestPaid[0].date",
                        "must be paid by the debt's call, or, the call being the borrower's death, be for its year and paid by 30 days after that year's end, the corporation not closed or wound up by an earlier estate by then (ITA s. 80.4(2)(e)(i))"));
    }

    @Test
    void refusesDueFromShareholderOwedBeforeThePlan() {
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
                    },
                    {
                      "id": "rrsp",
                      "name": "RRSP",
                      "_type": "RRSP",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 100000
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
                          "balance": 2000,
                          "annualReturnRate": 0
                        },
                        {
                          "id": "debt",
                          "name": "Due from Alex",
                          "_type": "DUE_FROM_SHAREHOLDER",
                          "shareholderId": "p1",
                          "advances": [
                            {
                              "year": 2026,
                              "date": "2026-03-15",
                              "amount": 100,
                              "partOfASeries": true
                            },
                            {
                              "year": 2025,
                              "amount": 300
                            },
                            {
                              "year": 2024,
                              "amount": 500
                            }
                          ],
                          "repayments": [
                            {
                              "date": "2026-03-01",
                              "amount": 100,
                              "partOfASeries": true
                            },
                            {
                              "date": "2026-12-31",
                              "amount": 500
                            },
                            {
                              "date": "2027-01-02",
                              "amount": 300
                            }
                          ]
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].accounts[1].advances[1]",
                        "must be repaid by 2026-12-31 (ITA s. 15(2.6)): lent in 2025, it's otherwise income for 2025 (s. 15(2)), which the plan can't reassess"));
    }

    @Test
    void refusesDueFromShareholderSeriesAfterCall() {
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
                      "lifeExpectancy": 60
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1966-01-01",
                      "retirementDate": "2025-12-31",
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
                    },
                    {
                      "id": "rrsp",
                      "name": "RRSP",
                      "_type": "RRSP",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 100000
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
                          "balance": 2000,
                          "annualReturnRate": 0
                        },
                        {
                          "id": "debt",
                          "name": "Due from Alex",
                          "_type": "DUE_FROM_SHAREHOLDER",
                          "shareholderId": "p1",
                          "advances": [
                            {
                              "year": 2026,
                              "date": "2026-02-01",
                              "amount": 1000
                            },
                            {
                              "year": 2027,
                              "date": "2027-02-01",
                              "amount": 1000,
                              "partOfASeries": true
                            }
                          ],
                          "repayments": [
                            {
                              "date": "2026-06-30",
                              "amount": 1000,
                              "partOfASeries": true
                            }
                          ]
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].accounts[1].repayments[0].partOfASeries",
                        "must be replaced in full by the debt's call or the plan's end (2026-12-31) by the series' borrowings (ITA s. 15(2.6)): a repayment is part of a series only with the loans that make it; split what isn't replaced as an ordinary repayment"));
    }

    @Test
    void refusesDueFromShareholderSeriesAfterClosing() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1962-01-01",
                      "retirementDate": "2025-12-31",
                      "lifeExpectancy": 73,
                      "cpp": {
                        "_type": "ESTIMATE",
                        "annualAt65": 12000,
                        "starts": {
                          "_type": "DATE",
                          "date": "2027-03-01"
                        }
                      }
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1962-01-01",
                      "retirementDate": "2025-12-31",
                      "lifeExpectancy": 74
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
                      "balance": 50000,
                      "annualReturnRate": 0
                    },
                    {
                      "id": "rrsp",
                      "name": "RRSP",
                      "_type": "RRSP",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 100000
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
                          "balance": 2000,
                          "annualReturnRate": 0
                        }
                      ],
                      "associatedGroup": "family"
                    },
                    {
                      "id": "subco",
                      "name": "SubCo",
                      "associatedGroup": "family",
                      "shareholders": [
                        {
                          "holderId": "holdco"
                        }
                      ],
                      "closes": {
                        "_type": "PENSION_START",
                        "personId": "p1",
                        "pension": "CPP"
                      },
                      "accounts": [
                        {
                          "id": "subco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 20000,
                          "annualReturnRate": 0
                        },
                        {
                          "id": "debt",
                          "name": "Due from Alex",
                          "_type": "DUE_FROM_SHAREHOLDER",
                          "shareholderId": "p1",
                          "advances": [
                            {
                              "year": 2026,
                              "date": "2026-02-01",
                              "amount": 10000
                            },
                            {
                              "year": 2027,
                              "date": "2027-06-01",
                              "amount": 10000,
                              "partOfASeries": true
                            }
                          ],
                          "repayments": [
                            {
                              "date": "2026-12-31",
                              "amount": 10000,
                              "partOfASeries": true
                            }
                          ],
                          "interestPaid": [
                            {
                              "year": 2027,
                              "date": "2027-06-30",
                              "amount": 100
                            }
                          ]
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[1].accounts[1].interestPaid[0].date",
                        "must be paid by the debt's call, or, the call being the borrower's death, be for its year and paid by 30 days after that year's end, the corporation not closed or wound up by an earlier estate by then (ITA s. 80.4(2)(e)(i))"),
                ValidationError.of(
                        "corporations[1].accounts[1].repayments[0].partOfASeries",
                        "must be replaced in full by the debt's call or the plan's end (2027-04-27) by the series' borrowings (ITA s. 15(2.6)): a repayment is part of a series only with the loans that make it; split what isn't replaced as an ordinary repayment"));
    }

    @Test
    void refusesDueFromShareholderSeriesAfterWindow() {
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
                      "lifeExpectancy": 64
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1966-01-01",
                      "retirementDate": "2025-12-31",
                      "lifeExpectancy": 64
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
                      "balance": 50000,
                      "annualReturnRate": 0
                    },
                    {
                      "id": "rrsp",
                      "name": "RRSP",
                      "_type": "RRSP",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 100000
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
                          "balance": 40000,
                          "annualReturnRate": 0
                        },
                        {
                          "id": "debt",
                          "name": "Due from Alex",
                          "_type": "DUE_FROM_SHAREHOLDER",
                          "shareholderId": "p1",
                          "advances": [
                            {
                              "year": 2025,
                              "amount": 30000
                            },
                            {
                              "year": 2026,
                              "date": "2026-03-01",
                              "amount": 30000,
                              "partOfASeries": true
                            }
                          ],
                          "repayments": [
                            {
                              "date": "2026-12-31",
                              "amount": 30000
                            },
                            {
                              "date": "2028-06-30",
                              "amount": 30000,
                              "partOfASeries": true
                            }
                          ]
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].accounts[1].repayments[1].partOfASeries",
                        "must be replaced in full by the debt's call or the plan's end (2030-12-31) by the series' borrowings (ITA s. 15(2.6)): a repayment is part of a series only with the loans that make it; split what isn't replaced as an ordinary repayment"),
                ValidationError.of(
                        "corporations[0].accounts[1].advances[1].amount",
                        "must be no more than the series' repayments within the plan that it replaced (ITA s. 15(2.6)): lend the rest as an ordinary advance"));
    }

    @Test
    void refusesDueFromShareholderSetOffSeries() {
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
                    "ageBasisPersonId": "p1",
                    "expenses": []
                  },
                  "incomes": [
                    {
                      "id": "dividend",
                      "personId": "p1",
                      "_type": "DIVIDEND",
                      "payerId": "holdco",
                      "amount": {
                        "_type": "FIXED",
                        "value": 25000
                      },
                      "frequency": "SINGLE",
                      "starts": {
                        "_type": "DATE",
                        "date": "2026-12-31"
                      },
                      "toAccountId": "savings",
                      "dividendType": "NON_ELIGIBLE"
                    }
                  ],
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 1000,
                      "annualReturnRate": 0
                    },
                    {
                      "id": "savings",
                      "name": "Savings",
                      "_type": "SAVINGS",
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
                          "id": "holdco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 10000,
                          "annualReturnRate": 0
                        },
                        {
                          "id": "holdco-debt",
                          "name": "Due from Alex",
                          "_type": "DUE_FROM_SHAREHOLDER",
                          "shareholderId": "p1",
                          "advances": [
                            {
                              "year": 2025,
                              "amount": 20000
                            }
                          ],
                          "repayments": [
                            {
                              "date": "2026-12-31",
                              "amount": 20000,
                              "setOffAgainst": "dividend",
                              "partOfASeries": true
                            }
                          ]
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].accounts[1].repayments[0].setOffAgainst",
                        "must not be part of a series: a dividend, salary or bonus set off against the debt never is (CRA Folio S3-F1-C1 ¶1.86)"));
    }

    @Test
    void refusesShareholderLoan() {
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
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      {
                        "id": "home",
                        "amount": {
                          "_type": "FIXED",
                          "value": 2000
                        },
                        "paidBy": {
                          "corporationId": "opco",
                          "share": 0.25,
                          "method": "REIMBURSED"
                        }
                      },
                      {
                        "id": "car",
                        "amount": {
                          "_type": "FIXED",
                          "value": 3000
                        },
                        "fromAccountId": "sam-chequing",
                        "paidBy": {
                          "corporationId": "opco",
                          "method": "REIMBURSED"
                        }
                      },
                      {
                        "id": "phone",
                        "amount": {
                          "_type": "FIXED",
                          "value": 600
                        },
                        "paidBy": {
                          "method": "REIMBURSED"
                        }
                      }
                    ]
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 50000
                    },
                    {
                      "id": "sam-chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p2",
                      "balance": 1000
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
                          "balance": 0
                        },
                        {
                          "id": "opco-loan",
                          "_type": "SHAREHOLDER_LOAN",
                          "shareholderId": "p1",
                          "balance": 1000
                        },
                        {
                          "id": "opco-loan-2",
                          "_type": "SHAREHOLDER_LOAN",
                          "shareholderId": "p1"
                        },
                        {
                          "id": "opco-loan-other",
                          "_type": "SHAREHOLDER_LOAN",
                          "shareholderId": "nobody"
                        },
                        {
                          "id": "opco-loan-missing",
                          "_type": "SHAREHOLDER_LOAN"
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of("budget.expenses[2].paidBy.corporationId", "must not be null"),
                ValidationError.of(
                        "budget.expenses[1].paidBy.method",
                        "needs a SHAREHOLDER_LOAN account in the corporation for the owner of the account it's paid from"),
                ValidationError.of("corporations[0].accounts[4].shareholderId", "must not be null"),
                ValidationError.of(
                        "corporations[0].accounts[2].shareholderId",
                        "already has a shareholder loan account in this corporation"),
                ValidationError.of(
                        "corporations[0].accounts[3].shareholderId",
                        "must be one of the corporation's shareholders who is a person"));
    }

    private void assertRefused(String requestJson, ValidationError... expected) {
        var request = Json.mapper().readValue(requestJson, ProjectionRequest.class);
        assertThatThrownBy(() -> projectionEngine.project(request, false))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors()).containsExactlyInAnyOrder(expected));
    }
}
