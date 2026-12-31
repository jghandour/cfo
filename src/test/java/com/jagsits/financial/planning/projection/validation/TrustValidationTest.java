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
 * Validation of trusts, alter ego trusts, rollouts, allocations, contributions, corporate beneficiaries, openings, and trustees.
 */
class TrustValidationTest implements WithAssertions {

    private final PlanNormalizer planNormalizer = PlanningTestUtils.planNormalizer();

    @Test
    void refusesAlterEgoTrust() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1955-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 72
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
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
                          "holderId": "alter-ego-trust",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100,
                              "adjustedCostBase": 100
                            }
                          ]
                        }
                      ],
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON"
                        }
                      ],
                      "accounts": [
                        {
                          "id": "opco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 60000,
                          "annualReturnRate": 0
                        }
                      ]
                    }
                  ],
                  "trusts": [
                    {
                      "id": "alter-ego-trust",
                      "name": "Alter ego trust",
                      "trustType": "ALTER_EGO_TRUST",
                      "settlorId": "p1",
                      "created": "2015-03-01",
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p1"
                        },
                        {
                          "beneficiaryId": "kid",
                          "income": true
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of("trusts[0].beneficiaries", "must give an income interest to the settlor only"),
                ValidationError.of("trusts[0].settlorId", "must be a taxpayer 65 or older when the trust was created"));
    }

    @Test
    void refusesAlterEgoTrustRollout() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1955-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 72
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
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
                          "holderId": "alter-ego-trust",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100,
                              "adjustedCostBase": 100
                            }
                          ]
                        }
                      ],
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON"
                        }
                      ],
                      "accounts": [
                        {
                          "id": "opco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 60000,
                          "annualReturnRate": 0
                        }
                      ]
                    }
                  ],
                  "trusts": [
                    {
                      "id": "alter-ego-trust",
                      "name": "Alter ego trust",
                      "trustType": "ALTER_EGO_TRUST",
                      "settlorId": "p1",
                      "created": "2021-03-01",
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p1"
                        },
                        {
                          "beneficiaryId": "kid",
                          "income": false
                        }
                      ],
                      "rollout": {
                        "date": "2027-03-31",
                        "distributions": [
                          {
                            "personId": "kid",
                            "share": 1
                          }
                        ]
                      }
                    },
                    {
                      "id": "second-trust",
                      "name": "Second alter ego trust",
                      "trustType": "ALTER_EGO_TRUST",
                      "settlorId": "p1",
                      "created": "2021-03-01",
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p1"
                        },
                        {
                          "beneficiaryId": "opco"
                        }
                      ],
                      "rollout": {
                        "date": "2027-03-31",
                        "distributions": [
                          {
                            "personId": "p1",
                            "share": 1
                          }
                        ]
                      }
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "trusts[0].rollout.distributions",
                        "must distribute to the trust's lifetime beneficiaries only before their death"),
                ValidationError.of(
                        "trusts[1].beneficiaries[1].beneficiaryId",
                        "a corporation as a beneficiary of an alter ego or joint trust isn't covered"),
                ValidationError.of("trusts[1].beneficiaries", "must give an income interest to the settlor only"));
    }

    @Test
    void refusesAlterEgoTrustTransfer() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1955-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 72
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Sam",
                      "birthDate": "2010-01-01"
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Jordan",
                      "birthDate": "1956-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 80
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
                    },
                    {
                      "id": "investments",
                      "name": "Alex's investments",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 100000,
                        "adjustedCostBase": 60000,
                        "annualReturnRate": 0.05
                      }
                    },
                    {
                      "id": "jordan-investments",
                      "name": "Jordan's investments",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p2",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 1000,
                        "adjustedCostBase": 1000
                      }
                    }
                  ],
                  "trusts": [
                    {
                      "id": "alter-ego-trust",
                      "name": "Alter ego trust",
                      "trustType": "ALTER_EGO_TRUST",
                      "settlorId": "p1",
                      "created": "2025-07-01",
                      "transfers": [
                        {
                          "fromAccountId": "jordan-investments"
                        }
                      ],
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p1"
                        },
                        {
                          "beneficiaryId": "kid",
                          "income": false
                        }
                      ],
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 1000
                      }
                    },
                    {
                      "id": "family-trust",
                      "name": "Family trust",
                      "created": "2026-01-01",
                      "transfers": [
                        {
                          "fromAccountId": "jordan-investments"
                        }
                      ],
                      "beneficiaries": [
                        {
                          "beneficiaryId": "kid"
                        }
                      ]
                    },
                    {
                      "id": "alter-ego-cheq",
                      "name": "Second alter ego trust",
                      "trustType": "ALTER_EGO_TRUST",
                      "settlorId": "p1",
                      "created": "2026-03-01",
                      "transfers": [
                        {
                          "fromAccountId": "chequing"
                        }
                      ],
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p1"
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "trusts[0].holdings",
                        "must be null for a trust funded from an account: its investments are the account's"),
                ValidationError.of("trusts[0].transfers[0].fromAccountId", "must be an account the settlor owns"),
                ValidationError.of("trusts[2].transfers[0].fromAccountId", "must be a NON_REGISTERED account"),
                ValidationError.of(
                        "trusts[0].created",
                        "must be on or after the plan's start for a trust funded from an account"));
    }

    @Test
    void refusesNewTrustees() {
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
                      "lifeExpectancy": 68,
                      "estateTrusteeIds": [
                        "kim"
                      ],
                      "newEstateTrusteeIds": [
                        "p1",
                        "kim",
                        "nobody",
                        "lee"
                      ]
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1961-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 68,
                      "newEstateTrusteeIds": [
                        "lee"
                      ]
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
                      }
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
                  ],
                  "outsidePeople": [
                    {
                      "id": "kim"
                    },
                    {
                      "id": "lee"
                    }
                  ],
                  "trusts": [
                    {
                      "id": "alex-trust",
                      "name": "Alex's trust",
                      "created": "2020-01-01",
                      "trusteeIds": [
                        "kim"
                      ],
                      "newTrusteeIds": [
                        "kim",
                        "nobody",
                        "lee"
                      ],
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p1"
                        }
                      ]
                    },
                    {
                      "id": "sam-trust",
                      "name": "Sam's trust",
                      "created": "2020-01-01",
                      "newTrusteeIds": [
                        "lee"
                      ],
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p2"
                        }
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
                        "people[1].newEstateTrusteeIds[0]",
                        "must replace an estate trustee: the will names none in estateTrusteeIds"),
                ValidationError.of("trusts[0].newTrusteeIds[1]", "must be a person id or an outsidePeople id"),
                ValidationError.of(
                        "trusts[1].newTrusteeIds[0]", "must replace a trustee: the trust names none in trusteeIds"),
                ValidationError.of(
                        "people[0].newEstateTrusteeIds[0]",
                        "must be neither the testator nor one of the estateTrusteeIds it replaces"),
                ValidationError.of("trusts[0].newTrusteeIds[0]", "must not be one of the trusteeIds it replaces"),
                ValidationError.of("people[0].newEstateTrusteeIds[2]", "must be a person id or an outsidePeople id"),
                ValidationError.of(
                        "people[0].newEstateTrusteeIds[1]",
                        "must be neither the testator nor one of the estateTrusteeIds it replaces"));
    }

    @Test
    void refusesShareLossFactsTrust() {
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
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 57
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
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
                      "balance": 0,
                      "annualReturnRate": 0
                    },
                    {
                      "id": "broker",
                      "name": "Brokerage",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {
                            "id": "bcme",
                            "name": "BCME common shares",
                            "security": "BCME",
                            "type": "SHARE_OF_A_CORPORATION",
                            "balance": 10000,
                            "adjustedCostBase": 10000,
                            "annualReturnRate": 0,
                            "designatedToCorporationsPartnershipsOrTrustsBefore": 300
                          }
                        ]
                      }
                    }
                  ],
                  "trusts": [
                    {
                      "id": "family-trust",
                      "name": "Family trust",
                      "created": "2006-06-30",
                      "beneficiaries": [
                        {
                          "beneficiaryId": "kid"
                        }
                      ],
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          {
                            "id": "acme",
                            "name": "ACME common shares",
                            "security": "ACME",
                            "type": "SHARE_OF_A_CORPORATION",
                            "balance": 60000,
                            "adjustedCostBase": 100,
                            "annualReturnRate": 0,
                            "ownedSince": "2020-01-01",
                            "capitalDividendsReceivedBefore": 1000,
                            "moreThanFivePercentOfAClassOwned": true,
                            "exactlyFivePercentOfAClassOwned": true,
                            "deemedDispositionGain": 500
                          }
                        ]
                      }
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "accounts[1].holdings.investments[0].designatedToCorporationsPartnershipsOrTrustsBefore",
                        "a trust's alone (s. 112(3.2), (3.3))"),
                ValidationError.of(
                        "trusts[0].holdings.investments[0].deemedDispositionGain",
                        "the trust had no s. 104(4) day before the plan (s. 112(3.3))"),
                ValidationError.of(
                        "trusts[0].holdings.investments[0].exactlyFivePercentOfAClassOwned",
                        "is more than 5% already (moreThanFivePercentOfAClassOwned)"));
    }

    @Test
    void refusesTaxYearEndDependantTrustee() {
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
                      "id": "family-holdco",
                      "name": "Family HoldCo",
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
                          "holderId": "family-trust",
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
                      "created": "2020-01-01",
                      "trusteeIds": [
                        "robin",
                        "p2"
                      ],
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p2"
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].taxYearEnd",
                        "a trustee not related to the deceased would acquire control (ITA s. 249(4)): not covered"));
    }

    @Test
    void refusesTaxYearEndEstateRedeemsBesideTrust() {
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
                      "id": "kid",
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
                              "shares": 60,
                              "adjustedCostBase": 60
                            }
                          ]
                        },
                        {
                          "holderId": "pat-trust",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 40,
                              "adjustedCostBase": 40
                            }
                          ]
                        }
                      ]
                    },
                    {
                      "id": "alex-opco",
                      "name": "Alex's OpCo",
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
                              "shares": 60,
                              "adjustedCostBase": 60
                            }
                          ]
                        },
                        {
                          "holderId": "kid",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 40,
                              "adjustedCostBase": 40
                            }
                          ]
                        }
                      ]
                    }
                  ],
                  "supporterIds": [],
                  "outsidePeople": [
                    {
                      "id": "kim"
                    }
                  ],
                  "trusts": [
                    {
                      "id": "pat-trust",
                      "name": "Pat's trust",
                      "created": "2020-01-01",
                      "trusteeIds": [
                        "kim"
                      ],
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p2"
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].taxYearEnd",
                        "an heir not related to the deceased would acquire control (ITA s. 249(4)): not covered"));
    }

    @Test
    void refusesTaxYearEndTrustBeneficiaryDies() {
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
                      "id": "family-holdco",
                      "name": "Family HoldCo",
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
                          "holderId": "family-trust",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100,
                              "adjustedCostBase": 100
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
                          "holderId": "sam-trust",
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
                      "created": "2020-01-01",
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p1"
                        },
                        {
                          "beneficiaryId": "p2"
                        }
                      ]
                    },
                    {
                      "id": "sam-trust",
                      "name": "Sam's trust",
                      "created": "2020-01-01",
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p2"
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].taxYearEnd",
                        "a change in a trust's beneficiaries could deem control acquired (ITA s. 256(7)(h), 249(4)): not covered"));
    }

    @Test
    void refusesTaxYearEndTrustCorporateBeneficiaryCloses() {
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
                      "id": "family-holdco",
                      "name": "Family HoldCo",
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON",
                          "paidUpCapital": 100
                        }
                      ],
                      "shareholders": [
                        {
                          "holderId": "family-trust",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100,
                              "adjustedCostBase": 100
                            }
                          ]
                        }
                      ],
                      "taxYearEnd": "--06-30"
                    },
                    {
                      "id": "sam-opco",
                      "name": "Sam's OpCo",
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
                      ],
                      "closes": {
                        "_type": "DATE",
                        "date": "2030-06-30"
                      }
                    }
                  ],
                  "supporterIds": [],
                  "trusts": [
                    {
                      "id": "family-trust",
                      "name": "Family trust",
                      "created": "2020-01-01",
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p2"
                        },
                        {
                          "beneficiaryId": "sam-opco"
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].taxYearEnd",
                        "a change in a trust's beneficiaries could deem control acquired (ITA s. 256(7)(h), 249(4)): not covered"));
    }

    @Test
    void refusesTaxYearEndTrusteeNotRelated() {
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
                      "shareholders": [
                        {
                          "holderId": "alex-trust"
                        }
                      ]
                    },
                    {
                      "id": "family-holdco",
                      "name": "Family HoldCo",
                      "taxYearEnd": "--06-30",
                      "shareholders": [
                        {
                          "holderId": "family-trust"
                        }
                      ]
                    }
                  ],
                  "supporterIds": [],
                  "trusts": [
                    {
                      "id": "alex-trust",
                      "name": "Alex's trust",
                      "created": "2020-01-01",
                      "trusteeIds": [
                        "p1"
                      ],
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p2"
                        }
                      ]
                    },
                    {
                      "id": "family-trust",
                      "name": "Family trust",
                      "created": "2020-01-01",
                      "trusteeIds": [
                        "p1",
                        "p2"
                      ],
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p2"
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "corporations[0].taxYearEnd",
                        "a trustee not related to the deceased would acquire control (ITA s. 249(4)): not covered"));
    }

    @Test
    void refusesTrustAccountTransfers() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1955-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 72
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Sam",
                      "birthDate": "2010-01-01"
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Jordan",
                      "birthDate": "1956-01-01",
                      "retirementDate": "2026-01-01",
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
                    },
                    {
                      "id": "investments",
                      "name": "Alex's investments",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 100000,
                        "adjustedCostBase": 60000,
                        "annualReturnRate": 0.05
                      }
                    },
                    {
                      "id": "jordan-investments",
                      "name": "Jordan's investments",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p2",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 1000,
                        "adjustedCostBase": 1000
                      }
                    },
                    {
                      "id": "joint-investments",
                      "name": "Joint investments",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "coOwnerId": "p2",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 10000,
                        "adjustedCostBase": 10000
                      }
                    },
                    {
                      "id": "more-investments",
                      "name": "More investments",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 10000,
                        "adjustedCostBase": 10000
                      }
                    },
                    {
                      "id": "p2-investments",
                      "name": "Jordan's other investments",
                      "_type": "NON_REGISTERED",
                      "ownerId": "p2",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 10000,
                        "adjustedCostBase": 10000
                      }
                    }
                  ],
                  "trusts": [
                    {
                      "id": "co-owned",
                      "name": "Co-owned account's trust",
                      "created": "2026-03-01",
                      "transfers": [
                        {
                          "fromAccountId": "joint-investments"
                        }
                      ],
                      "beneficiaries": [
                        {
                          "beneficiaryId": "kid"
                        }
                      ]
                    },
                    {
                      "id": "minor",
                      "name": "A minor beneficiary",
                      "created": "2026-03-01",
                      "transfers": [
                        {
                          "fromAccountId": "investments"
                        }
                      ],
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p1"
                        },
                        {
                          "beneficiaryId": "kid"
                        }
                      ]
                    },
                    {
                      "id": "spouse",
                      "name": "Spouse's trust",
                      "created": "2026-03-01",
                      "transfers": [
                        {
                          "fromAccountId": "more-investments"
                        }
                      ],
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p2"
                        }
                      ]
                    },
                    {
                      "id": "early",
                      "name": "Transferred before its creation",
                      "created": "2026-03-01",
                      "transfers": [
                        {
                          "fromAccountId": "p2-investments",
                          "date": "2026-02-01"
                        }
                      ],
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p1",
                          "capital": false
                        }
                      ]
                    },
                    {
                      "id": "no-account",
                      "name": "A date without an account",
                      "created": "2026-03-01",
                      "transfers": [
                        {
                          "date": "2026-04-01"
                        }
                      ],
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p1",
                          "capital": false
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
                      "startDate": "2000-01-01"
                    }
                  ],
                  "supporterIds": [
                    "p1",
                    "p2"
                  ]
                }
                """,
                ValidationError.of("trusts[4].transfers[0].fromAccountId", "must not be null"),
                ValidationError.of("trusts[3].transfers[0].date", "must be on or after the trust's creation"));
    }

    @Test
    void refusesTrustAllocation() {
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
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 57
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1970-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 57
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Casey",
                      "birthDate": "2006-01-01"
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
                      "shareholders": [
                        {
                          "holderId": "too-much",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100
                            }
                          ]
                        }
                      ],
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON"
                        }
                      ],
                      "dividends": [
                        {
                          "id": "to-trust",
                          "name": "To the trust",
                          "shareClassId": "common",
                          "amount": {
                            "_type": "FIXED",
                            "value": 120000
                          },
                          "type": "NON_ELIGIBLE",
                          "frequency": "SINGLE",
                          "starts": {
                            "_type": "DATE",
                            "date": "2026-12-31"
                          }
                        }
                      ],
                      "accounts": [
                        {
                          "id": "opco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 150000,
                          "annualReturnRate": 0
                        }
                      ]
                    }
                  ],
                  "trusts": [
                    {
                      "id": "too-much",
                      "created": "2026-01-01",
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p1"
                        },
                        {
                          "beneficiaryId": "kid"
                        }
                      ],
                      "allocation": {
                        "_type": "SHARES",
                        "shares": [
                          {
                            "beneficiaryId": "p1",
                            "share": 0.75
                          },
                          {
                            "beneficiaryId": "kid",
                            "share": 0.5
                          }
                        ]
                      }
                    },
                    {
                      "id": "not-theirs",
                      "created": "2026-01-01",
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p1"
                        },
                        {
                          "beneficiaryId": "p2",
                          "income": false
                        }
                      ],
                      "allocation": {
                        "_type": "SHARES",
                        "shares": [
                          {
                            "beneficiaryId": "p1",
                            "share": 0.25
                          },
                          {
                            "beneficiaryId": "p1",
                            "share": 0.25
                          },
                          {
                            "beneficiaryId": "p2",
                            "share": 0.25
                          },
                          {
                            "beneficiaryId": "kid",
                            "share": 0.25
                          }
                        ]
                      }
                    }
                  ],
                  "relationships": [
                    {
                      "_type": "UNION",
                      "personIds": [
                        "p1",
                        "p2"
                      ],
                      "startDate": "2000-01-01"
                    }
                  ],
                  "supporterIds": [
                    "p1",
                    "p2"
                  ]
                }
                """,
                ValidationError.of(
                        "trusts[1].allocation.shares[3].beneficiaryId",
                        "must be a beneficiary of the trust with an income interest"),
                ValidationError.of("trusts[0].allocation.shares", "must add up to at most 1"),
                ValidationError.of("trusts[1].allocation.shares[1].beneficiaryId", "is already given a share"),
                ValidationError.of(
                        "trusts[1].allocation.shares[2].beneficiaryId",
                        "must be a beneficiary of the trust with an income interest"));
    }

    @Test
    void refusesTrustContributions() {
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
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 57
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1970-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 57
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Casey",
                      "birthDate": "2006-01-01"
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
                      "shareholders": [
                        {
                          "holderId": "family-trust",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100
                            }
                          ]
                        }
                      ],
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON"
                        }
                      ],
                      "dividends": [
                        {
                          "id": "to-trust",
                          "name": "To the trust",
                          "shareClassId": "common",
                          "amount": {
                            "_type": "FIXED",
                            "value": 120000
                          },
                          "type": "NON_ELIGIBLE",
                          "frequency": "SINGLE",
                          "starts": {
                            "_type": "DATE",
                            "date": "2026-12-31"
                          }
                        }
                      ],
                      "accounts": [
                        {
                          "id": "opco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 150000,
                          "annualReturnRate": 0
                        }
                      ]
                    }
                  ],
                  "trusts": [
                    {
                      "id": "family-trust",
                      "name": "Family trust",
                      "created": "2026-01-01",
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p1"
                        },
                        {
                          "beneficiaryId": "p2"
                        },
                        {
                          "beneficiaryId": "kid"
                        }
                      ],
                      "contributions": [
                        {
                          "_type": "GIFT",
                          "id": "gift-1",
                          "contributorId": "kid",
                          "date": "2026-01-01",
                          "amount": 100,
                          "corporationId": "opco"
                        },
                        {
                          "_type": "GIFT",
                          "id": "gift-1",
                          "contributorId": "p1",
                          "date": "2026-01-01",
                          "amount": 0,
                          "corporationId": "holdco"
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
                      "startDate": "2000-01-01"
                    }
                  ],
                  "supporterIds": [
                    "p1",
                    "p2"
                  ]
                }
                """,
                ValidationError.of("trusts[0].contributions[1].id", "duplicate id gift-1"),
                ValidationError.of(
                        "trusts[0].contributions[1].corporationId", "must be a corporation the trust holds shares of"),
                ValidationError.of("trusts[0].contributions[0].contributorId", "must be a taxpayer's id"),
                ValidationError.of("trusts[0].contributions[1].amount", "must be greater than 0"));
    }

    @Test
    void refusesTrustCorporateBeneficiary() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1955-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 72
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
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
                          "holderId": "family-trust",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100,
                              "adjustedCostBase": 100
                            }
                          ]
                        }
                      ],
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON"
                        }
                      ],
                      "accounts": [
                        {
                          "id": "opco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 0,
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
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100,
                              "adjustedCostBase": 100
                            }
                          ]
                        }
                      ],
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON"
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
                  "trusts": [
                    {
                      "id": "family-trust",
                      "name": "Family trust",
                      "created": "2021-03-01",
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p1"
                        },
                        {
                          "beneficiaryId": "holdco",
                          "interestValue": 0.5
                        },
                        {
                          "beneficiaryId": "other-trust"
                        },
                        {
                          "beneficiaryId": "holdco"
                        }
                      ],
                      "rollout": {
                        "date": "2027-03-31",
                        "distributions": [
                          {
                            "personId": "holdco",
                            "share": 0.5
                          },
                          {
                            "personId": "p1",
                            "share": 0.5
                          }
                        ]
                      }
                    },
                    {
                      "id": "other-trust",
                      "name": "Alter ego trust",
                      "trustType": "ALTER_EGO_TRUST",
                      "settlorId": "p1",
                      "created": "2021-03-01",
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p1"
                        },
                        {
                          "beneficiaryId": "holdco",
                          "income": false
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "trusts[1].beneficiaries[1].beneficiaryId",
                        "a corporation as a beneficiary of an alter ego or joint trust isn't covered"),
                ValidationError.of(
                        "trusts[0].rollout.distributions[0].personId", "a rollout to a corporation isn't covered"),
                ValidationError.of("trusts[0].beneficiaries[3].beneficiaryId", "is already a beneficiary"),
                ValidationError.of(
                        "trusts[0].beneficiaries[2].beneficiaryId", "must be a person's or a corporation's id"),
                ValidationError.of(
                        "trusts[0].beneficiaries[1].interestValue",
                        "is a person's interest for TOSI (s. 120.4(1) \"related business\" (c)): a corporation is no specified individual"));
    }

    @Test
    void refusesTrustCorporateBeneficiaryCircle() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1955-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 72
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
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
                          "holderId": "family-trust",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100,
                              "adjustedCostBase": 100
                            }
                          ]
                        }
                      ],
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON"
                        }
                      ],
                      "accounts": [
                        {
                          "id": "opco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 0,
                          "annualReturnRate": 0
                        }
                      ]
                    },
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "shareholders": [
                        {
                          "holderId": "family-trust",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100,
                              "adjustedCostBase": 100
                            }
                          ]
                        }
                      ],
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON"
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
                  "trusts": [
                    {
                      "id": "family-trust",
                      "name": "Family trust",
                      "created": "2021-03-01",
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p1"
                        },
                        {
                          "beneficiaryId": "opco"
                        },
                        {
                          "beneficiaryId": "holdco"
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "trusts", "corporations can't receive each other's dividends in a circle through trusts"));
    }

    @Test
    void refusesTrustCorporateBeneficiaryCircleAfterFreeze() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1955-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 72
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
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
                          "holderId": "holdco",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100,
                              "adjustedCostBase": 100
                            }
                          ]
                        }
                      ],
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON"
                        }
                      ],
                      "accounts": [
                        {
                          "id": "opco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 0,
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
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100,
                              "adjustedCostBase": 100
                            }
                          ]
                        }
                      ],
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON"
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
                      "freeze": {
                        "freezes": {
                          "_type": "DATE",
                          "date": "2028-01-01"
                        },
                        "shareholders": [
                          {
                            "holderId": "family-trust",
                            "shares": 100,
                            "adjustedCostBase": 100
                          }
                        ]
                      }
                    }
                  ],
                  "trusts": [
                    {
                      "id": "family-trust",
                      "name": "Family trust",
                      "created": "2021-03-01",
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p1"
                        },
                        {
                          "beneficiaryId": "opco"
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "trusts", "corporations can't receive each other's dividends in a circle through trusts"));
    }

    @Test
    void refusesTrustOpeningDividendsOnTheShares() {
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
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 57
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
                      "shareholders": [
                        {
                          "holderId": "family-trust",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100,
                              "adjustedCostBase": 30100
                            }
                          ]
                        }
                      ],
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON",
                          "paidUpCapital": 100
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
                          "balance": 20100,
                          "annualReturnRate": 0
                        }
                      ]
                    }
                  ],
                  "trusts": [
                    {
                      "id": "family-trust",
                      "name": "Family trust",
                      "created": "2020-06-30",
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p1"
                        }
                      ],
                      "opening": {
                        "dividendsOnTheShares": [
                          {
                            "corporationId": "holdco",
                            "capitalDividendsPerShare": 1
                          },
                          {
                            "corporationId": "opco",
                            "taxableDividendsPerShare": -1,
                            "deemedDispositionGainPerShare": 5
                          },
                          {
                            "corporationId": "opco"
                          }
                        ]
                      }
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "trusts[0].opening.dividendsOnTheShares[1].taxableDividendsPerShare",
                        "must be greater than or equal to 0"),
                ValidationError.of("trusts[0].opening.dividendsOnTheShares[2].corporationId", "is given twice"),
                ValidationError.of(
                        "trusts[0].opening.dividendsOnTheShares[1].deemedDispositionGainPerShare",
                        "must be left out: no s. 104(4) day before the plan"),
                ValidationError.of(
                        "trusts[0].opening.dividendsOnTheShares[0].corporationId",
                        "must be a corporation whose shares the trust holds"));
    }

    @Test
    void refusesTrustOpeningMinimumTaxBeforeCreated() {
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
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 56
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
                  "trusts": [
                    {
                      "id": "family-trust",
                      "name": "Family trust",
                      "created": "2024-06-01",
                      "opening": {
                        "minimumTaxCarryover": {
                          "2023": 1500,
                          "2024": 800
                        }
                      },
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 1000000,
                        "adjustedCostBase": 1000000,
                        "annualReturnRate": 0.05,
                        "yields": {
                          "interestRate": 0.05
                        }
                      },
                      "allocation": {
                        "_type": "KEEP"
                      },
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p1"
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "trusts[0].opening.minimumTaxCarryover",
                        "must give taxation years of the trust's before the plan's first year: none before the year it was created"));
    }

    @Test
    void refusesTrustPartI2InstalmentBase() {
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
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 56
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
                  "trusts": [
                    {
                      "id": "family-trust",
                      "name": "Family trust",
                      "created": "2020-01-01",
                      "opening": {
                        "instalmentBases": {
                          "partI": 3700,
                          "provincial": 2300,
                          "partI2": 500,
                          "partX5": 300
                        },
                        "instalmentBasesYearBefore": {
                          "partI": 2460,
                          "provincial": 1540,
                          "partI2": 400
                        }
                      },
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 1000000,
                        "adjustedCostBase": 1000000,
                        "annualReturnRate": 0.05,
                        "yields": {
                          "interestRate": 0.05
                        }
                      },
                      "allocation": {
                        "_type": "KEEP"
                      },
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p1"
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "trusts[0].opening.instalmentBases.partI2",
                        "must be nil: a trust receives no OAS pension, so owes no Part I.2 tax (ITA s. 180.2)"),
                ValidationError.of(
                        "trusts[0].opening.instalmentBasesYearBefore.partI2",
                        "must be nil: a trust receives no OAS pension, so owes no Part I.2 tax (ITA s. 180.2)"));
    }

    @Test
    void refusesTrustRollouts() {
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
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 57
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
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
                          "holderId": "family-trust",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 100,
                              "adjustedCostBase": 100
                            }
                          ]
                        }
                      ],
                      "shareClasses": [
                        {
                          "id": "common",
                          "_type": "COMMON"
                        }
                      ],
                      "accounts": [
                        {
                          "id": "opco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 60000,
                          "annualReturnRate": 0
                        }
                      ],
                      "dividends": [
                        {
                          "id": "to-trust",
                          "name": "To the trust",
                          "shareClassId": "common",
                          "amount": {
                            "_type": "FIXED",
                            "value": 1000
                          },
                          "type": "NON_ELIGIBLE",
                          "frequency": "YEARLY"
                        }
                      ]
                    },
                    {
                      "id": "holdco",
                      "name": "HoldCo",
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
                              "shares": 50,
                              "adjustedCostBase": 50
                            }
                          ]
                        },
                        {
                          "holderId": "t2",
                          "holdings": [
                            {
                              "shareClassId": "common",
                              "shares": 50,
                              "adjustedCostBase": 50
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
                            "holderId": "kid",
                            "shares": 100,
                            "adjustedCostBase": 100
                          }
                        ]
                      },
                      "accounts": [
                        {
                          "id": "holdco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 1000,
                          "annualReturnRate": 0
                        }
                      ]
                    }
                  ],
                  "trusts": [
                    {
                      "id": "family-trust",
                      "name": "Family trust",
                      "created": "2006-06-30",
                      "beneficiaries": [
                        {
                          "beneficiaryId": "kid"
                        }
                      ],
                      "rollout": {
                        "date": "2006-01-01",
                        "distributions": [
                          {
                            "personId": "kid",
                            "share": 0.7
                          },
                          {
                            "personId": "kid",
                            "share": 0.7
                          },
                          {
                            "personId": "p1",
                            "share": 0
                          }
                        ]
                      }
                    },
                    {
                      "id": "t2",
                      "name": "t2",
                      "created": "2006-06-30",
                      "beneficiaries": [
                        {
                          "beneficiaryId": "kid"
                        },
                        {
                          "beneficiaryId": "p1"
                        }
                      ],
                      "rollout": {
                        "date": "2027-03-31",
                        "distributions": [
                          {
                            "personId": "p1",
                            "share": 1
                          }
                        ]
                      }
                    },
                    {
                      "id": "t3",
                      "name": "t3",
                      "created": "2006-06-30",
                      "beneficiaries": [
                        {
                          "beneficiaryId": "kid"
                        },
                        {
                          "beneficiaryId": "p1"
                        }
                      ],
                      "designatedPersonsExcluded": true,
                      "rollout": {
                        "date": "2026-06-01",
                        "distributions": [
                          {
                            "personId": "kid",
                            "share": 1
                          }
                        ]
                      }
                    },
                    {
                      "id": "t4",
                      "name": "t4",
                      "created": "2006-06-30",
                      "beneficiaries": [
                        {
                          "beneficiaryId": "kid"
                        },
                        {
                          "beneficiaryId": "p1"
                        }
                      ],
                      "contributions": [
                        {
                          "_type": "GIFT",
                          "id": "gift-1",
                          "contributorId": "p1",
                          "date": "2006-06-30",
                          "amount": 100,
                          "corporationId": "opco"
                        }
                      ],
                      "rollout": {
                        "date": "2027-03-31",
                        "distributions": [
                          {
                            "personId": "kid",
                            "share": 1
                          }
                        ]
                      }
                    },
                    {
                      "id": "t5",
                      "name": "t5",
                      "created": "2006-06-30",
                      "beneficiaries": [
                        {
                          "beneficiaryId": "kid",
                          "capital": false
                        }
                      ],
                      "rollout": {
                        "date": "2027-03-31",
                        "distributions": [
                          {
                            "personId": "kid",
                            "share": 1
                          }
                        ]
                      }
                    }
                  ]
                }
                """,
                ValidationError.of("trusts[0].rollout.distributions", "must add up to at most 1"),
                ValidationError.of(
                        "trusts[3].contributions[0].corporationId", "must be a corporation the trust holds shares of"),
                ValidationError.of(
                        "trusts[0].rollout.distributions[2].personId", "must be a beneficiary with a capital interest"),
                ValidationError.of("trusts[0].rollout.distributions[2].share", "must be greater than 0"),
                ValidationError.of("trusts[0].rollout.distributions[1].personId", "is already distributed to"),
                ValidationError.of("trusts[0].rollout.date", "must be on or after the day the trust was created"),
                ValidationError.of(
                        "trusts[2].rollout.distributions[0].personId",
                        "is a designated person the trust's terms bar from its capital (s. 74.4(4)(b))"),
                ValidationError.of(
                        "trusts[4].rollout.distributions[0].personId",
                        "must be a beneficiary with a capital interest"));
    }

    @Test
    void refusesTrustTrusteeOutsidePersonWithoutId() {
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
                      }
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
                  ],
                  "outsidePeople": [
                    {
                      "relatedPersonIds": []
                    }
                  ],
                  "trusts": [
                    {
                      "id": "family-trust",
                      "created": "2026-01-01",
                      "trusteeIds": [
                        "pat"
                      ],
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p1"
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of("outsidePeople[0].id", "must not be null"),
                ValidationError.of("trusts[0].trusteeIds[0]", "must be a person id or an outsidePeople id"));
    }

    @Test
    void refusesTrusts() {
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
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 90
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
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
                      "_type": "CHEQUING",
                      "ownerId": "p1"
                    }
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "shareholders": [
                        {
                          "holderId": "p1"
                        },
                        {
                          "holderId": "family-trust"
                        }
                      ],
                      "accounts": [
                        {
                          "id": "holdco-cash",
                          "_type": "CHEQUING"
                        }
                      ]
                    }
                  ],
                  "trusts": [
                    {
                      "id": "family-trust",
                      "created": "2026-01-01",
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p1"
                        },
                        {
                          "beneficiaryId": "kid"
                        },
                        {
                          "beneficiaryId": "kid"
                        },
                        {
                          "beneficiaryId": "nobody"
                        },
                        {
                          "beneficiaryId": "holdco"
                        },
                        {
                          "beneficiaryId": "family-trust"
                        }
                      ]
                    },
                    {
                      "id": "p1",
                      "created": "1971-12-31",
                      "beneficiaries": []
                    },
                    {
                      "id": "holdco",
                      "beneficiaries": [
                        {
                          "beneficiaryId": "p1"
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of("trusts[1].id", "is also a person's id"),
                ValidationError.of("trusts[2].created", "must not be null"),
                ValidationError.of("trusts[2].id", "is also a corporation's id"),
                ValidationError.of(
                        "trusts[0].beneficiaries[5].beneficiaryId", "must be a person's or a corporation's id"),
                ValidationError.of(
                        "trusts[0].beneficiaries[3].beneficiaryId", "must be a person's or a corporation's id"),
                ValidationError.of("trusts[1].created", "a trust created before 1972 isn't covered"),
                ValidationError.of("trusts[1].beneficiaries", "must not be empty"),
                ValidationError.of("trusts[0].beneficiaries[2].beneficiaryId", "is already a beneficiary"));
    }

    private void assertRefused(String requestJson, ValidationError... expected) {
        var request = Json.mapper().readValue(requestJson, ProjectionRequest.class);
        assertThatThrownBy(() -> planNormalizer.validate(request))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors()).containsExactlyInAnyOrder(expected));
    }
}
