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
 * Validation of plan structure, people, relationships, wills, IDs, dates, references, and stress cases.
 */
class PlanStructureValidationTest implements WithAssertions {

    private final PlanNormalizer planNormalizer = PlanningTestUtils.planNormalizer();

    @Test
    void refusesAffairsSettled() {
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
                  "relationships": [
                    {
                      "_type": "UNION",
                      "personIds": [
                        "p1",
                        "p2"
                      ],
                      "startDate": "2000-01-01",
                      "endDate": "2020-06-30",
                      "affairsSettledDate": "2020-01-01"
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
                      "balance": 0
                    }
                  ],
                  "properties": [
                    {
                      "id": "land",
                      "name": "Land",
                      "type": "LAND",
                      "ownerId": "p1",
                      "value": 600000,
                      "adjustedCostBase": 200000,
                      "growth": {
                        "_type": "RATE",
                        "rate": 0.1
                      }
                    },
                    {
                      "id": "rental",
                      "name": "Rental",
                      "type": "RENTAL",
                      "ownerId": "p1",
                      "value": 400000,
                      "adjustedCostBase": 500000,
                      "growth": {
                        "_type": "RATE",
                        "rate": 0
                      }
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "relationships[0].affairsSettledDate", "must be a marriage's, on or after its endDate"));
    }

    @Test
    void refusesAmbiguousIds() {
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
                      "retirementDate": "2025-01-01",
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
                      "id": "p1",
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "activeInBusiness": true
                        }
                      ],
                      "accounts": [
                        {
                          "id": "p1-cash",
                          "_type": "CHEQUING"
                        }
                      ]
                    },
                    {
                      "id": "chequing",
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "activeInBusiness": true
                        }
                      ],
                      "accounts": [
                        {
                          "id": "other-cash",
                          "_type": "CHEQUING"
                        }
                      ]
                    }
                  ]
                }
                """,
                ValidationError.of("corporations[0].id", "is also a person's id"),
                ValidationError.of("corporations[1].id", "is also an account's id"));
    }

    @Test
    void refusesAmbiguousOutsideIds() {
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
                      "retirementDate": "2025-01-01",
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
                      "id": "p1",
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "activeInBusiness": true
                        }
                      ],
                      "accounts": [
                        {
                          "id": "p1-cash",
                          "_type": "CHEQUING"
                        }
                      ]
                    },
                    {
                      "id": "chequing",
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "activeInBusiness": true
                        }
                      ],
                      "accounts": [
                        {
                          "id": "other-cash",
                          "_type": "CHEQUING"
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
                        }
                      ]
                    }
                  ],
                  "outsidePeople": [
                    {
                      "id": "chequing"
                    },
                    {
                      "id": "family-trust"
                    },
                    {
                      "id": "p1-estate"
                    }
                  ]
                }
                """,
                ValidationError.of("outsidePeople[1].id", "is also a trust's id"),
                ValidationError.of("corporations[0].id", "is also a person's id"),
                ValidationError.of("outsidePeople[0].id", "is also a corporation's id"),
                ValidationError.of("corporations[1].id", "is also an account's id"),
                ValidationError.of("outsidePeople[2].id", "is also an estate's id"));
    }

    @Test
    void refusesCommonLawBeforeTwelveMonths() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1972-01-15",
                      "retirementDate": "2018-12-31",
                      "lifeExpectancy": 54,
                      "cpp": {
                        "_type": "EARNINGS",
                        "earnings": {
                          "1990": 200000,
                          "1991": 200000,
                          "1992": 200000,
                          "1993": 200000,
                          "1994": 200000,
                          "1995": 200000,
                          "1996": 200000,
                          "1997": 200000,
                          "1998": 200000,
                          "1999": 200000,
                          "2000": 200000,
                          "2001": 200000,
                          "2002": 200000,
                          "2003": 200000,
                          "2004": 200000,
                          "2005": 200000,
                          "2006": 200000,
                          "2007": 200000,
                          "2008": 200000,
                          "2009": 200000,
                          "2010": 200000,
                          "2011": 200000,
                          "2012": 200000,
                          "2013": 200000,
                          "2014": 200000,
                          "2015": 200000,
                          "2016": 200000,
                          "2017": 200000,
                          "2018": 200000
                        }
                      }
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1972-06-15",
                      "retirementDate": "2018-12-31",
                      "lifeExpectancy": 55
                    }
                  ],
                  "relationships": [
                    {
                      "_type": "UNION",
                      "type": "COMMON_LAW",
                      "personIds": [
                        "p1",
                        "p2"
                      ],
                      "startDate": "2026-06-01",
                      "cohabitationStartDate": "2026-01-01"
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
                      "ownerId": "p2",
                      "balance": 0
                    }
                  ]
                }
                """,
                ValidationError.of(
                        "relationships[0].startDate",
                        "must be 12 months after cohabitationStartDate, or once they have a child together"));
    }

    @Test
    void refusesCppSurvivorDependentChildBefore2019() {
        assertRefused(
                """
                {
                  "startDate": "2017-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1950-03-15",
                      "retirementDate": "2015-01-01",
                      "lifeExpectancy": 67,
                      "cpp": {
                        "_type": "ESTIMATE",
                        "annualAt65": 12000,
                        "starts": {
                          "_type": "AGE",
                          "personId": "p1",
                          "age": 65
                        }
                      }
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1987-06-15",
                      "retirementDate": "2017-01-01",
                      "lifeExpectancy": 32
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Kid",
                      "birthDate": "2010-03-10"
                    }
                  ],
                  "relationships": [
                    {
                      "_type": "UNION",
                      "personIds": [
                        "p1",
                        "p2"
                      ]
                    },
                    {
                      "_type": "PARENT",
                      "parentId": "p1",
                      "childId": "kid"
                    },
                    {
                      "_type": "PARENT",
                      "parentId": "p2",
                      "childId": "kid"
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
                  ]
                }
                """, ValidationError.of("startDate", "must be 2026 or later: no earlier year's figures are stored"));
    }

    @Test
    void refusesDeemedAtArmsLength() {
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
                      "id": "outside",
                      "name": "Outside salary",
                      "personId": "p1",
                      "amount": {
                        "_type": "FIXED",
                        "value": 4000
                      },
                      "frequency": "MONTHLY",
                      "starts": {
                        "_type": "DATE",
                        "date": "2026-01-31"
                      },
                      "deemedAtArmsLength": true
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
                        "date": "2026-01-31"
                      }
                    },
                    {
                      "_type": "SALARY",
                      "id": "bonus",
                      "name": "OpCo bonus",
                      "personId": "p1",
                      "bonusToId": "salary",
                      "amount": {
                        "_type": "FIXED",
                        "value": 1000
                      },
                      "frequency": "SINGLE",
                      "starts": {
                        "_type": "DATE",
                        "date": "2026-06-30"
                      },
                      "deemedAtArmsLength": true
                    }
                  ]
                }
                """,
                ValidationError.of("incomes[2].deemedAtArmsLength", "must be empty for a bonus"),
                ValidationError.of(
                        "incomes[0].deemedAtArmsLengthOfAPlanCorporation",
                        "deemedAtArmsLength is for a salary from one of the plan's corporations (payerId)"),
                ValidationError.of(
                        "incomes[2].deemedAtArmsLengthOfAPlanCorporation",
                        "deemedAtArmsLength is for a salary from one of the plan's corporations (payerId)"));
    }

    @Test
    void refusesDependantTypeAndInfirmity() {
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
                      "retirementDate": "2040-01-01",
                      "lifeExpectancy": 85,
                      "infirm": true,
                      "infirmFrom": "2026-06-01"
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2040-01-01",
                      "lifeExpectancy": 85,
                      "infirmFrom": "2028-01-01",
                      "infirmTo": "2027-01-01"
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "child-with-desc",
                      "name": "Jordan",
                      "birthDate": "2018-01-01",
                      "descendantIds": [
                        "p1"
                      ],
                      "infirmFrom": "2017-12-31"
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "parent-extras",
                      "name": "Pat",
                      "type": "PARENT_OR_GRANDPARENT",
                      "descendantIds": [
                        "p1",
                        "p1"
                      ],
                      "birthDate": "1946-01-01",
                      "familyAllowanceRecipientId": "p1",
                      "eligibleDependantClaimantId": "p2",
                      "school": [
                        {
                          "from": "2026-09",
                          "to": "2026-12",
                          "attendance": "FULL_TIME",
                          "tuition": 0
                        }
                      ]
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "young-parent",
                      "name": "Morgan",
                      "type": "PARENT_OR_GRANDPARENT",
                      "descendantIds": [
                        "p1"
                      ],
                      "birthDate": "2010-01-01",
                      "lifeExpectancy": 15
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "ageless-old-parent",
                      "name": "Lee",
                      "type": "PARENT_OR_GRANDPARENT",
                      "descendantIds": [
                        "p1"
                      ],
                      "birthDate": "1900-01-01"
                    }
                  ],
                  "relationships": [
                    {
                      "_type": "PARENT",
                      "parentId": "p1",
                      "childId": "parent-extras"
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
                        "id": "parent-care",
                        "name": "Care",
                        "amount": {
                          "_type": "FIXED",
                          "value": 1000
                        },
                        "frequency": "YEARLY",
                        "starts": {
                          "_type": "DATE",
                          "date": "2026-01-01"
                        },
                        "fromAccountId": "chequing",
                        "credit": "CHILD_CARE",
                        "forPersonId": "parent-extras"
                      }
                    ]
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
                      "id": "resp",
                      "name": "RESP",
                      "_type": "RESP",
                      "ownerId": "p1",
                      "beneficiaryIds": [
                        "parent-extras"
                      ],
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 5000
                      }
                    }
                  ]
                }
                """,
                ValidationError.of("people[4].lifeExpectancy", "is below the person's age in startYear"),
                ValidationError.of("people[3].descendantIds[1]", "must not repeat a taxpayer id"),
                ValidationError.of("relationships[0].childId", "must be a child dependant id"),
                ValidationError.of("budget.expenses[0].forPersonId", "must be a child dependant id"),
                ValidationError.of("people[0].infirm", "must not be set together with infirmFrom or infirmTo"),
                ValidationError.of(
                        "people[3].familyAllowanceRecipientId", "must be null for a parent or grandparent dependant"),
                ValidationError.of("accounts[1].beneficiaryIds[0]", "must be a child dependant id"),
                ValidationError.of(
                        "people[5].lifeExpectancy", "must be set so the dependant's age does not exceed 120"),
                ValidationError.of("people[3].school", "must be empty for a parent or grandparent dependant"),
                ValidationError.of("people[3].eligibleDependantClaimantId", "must be one of the dependant's claimants"),
                ValidationError.of(
                        "people[4].birthDate",
                        "must be at least 18 in the plan's start year for a parent or grandparent"),
                ValidationError.of("people[2].infirmFrom", "must not be before birthDate"),
                ValidationError.of("people[1].infirmTo", "must not be before infirmFrom"),
                ValidationError.of("people[2].descendantIds", "must be empty for a child dependant"));
    }

    @Test
    void refusesDonor() {
        assertRefused("""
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
                      "endDate": "2026-07-01"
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
                        "id": "before",
                        "name": "Charity",
                        "amount": {
                          "_type": "FIXED",
                          "value": 1000
                        },
                        "frequency": "SINGLE",
                        "starts": {
                          "_type": "DATE",
                          "date": "2026-03-02"
                        },
                        "credit": "DONATION",
                        "fromAccountId": "chequing"
                      },
                      {
                        "id": "after",
                        "name": "Charity",
                        "amount": {
                          "_type": "FIXED",
                          "value": 1000
                        },
                        "frequency": "SINGLE",
                        "starts": {
                          "_type": "DATE",
                          "date": "2026-09-01"
                        },
                        "credit": "DONATION",
                        "fromAccountId": "chequing",
                        "donor": "nobody"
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
                  "incomes": [
                    {
                      "id": "d1",
                      "name": "Dividend",
                      "personId": "p1",
                      "_type": "DIVIDEND",
                      "amount": {
                        "_type": "FIXED",
                        "value": 10000
                      },
                      "frequency": "SINGLE",
                      "starts": {
                        "_type": "DATE",
                        "date": "2026-02-01"
                      },
                      "dividendType": "NON_ELIGIBLE"
                    },
                    {
                      "id": "d2",
                      "name": "Dividend",
                      "personId": "p2",
                      "_type": "DIVIDEND",
                      "amount": {
                        "_type": "FIXED",
                        "value": 60000
                      },
                      "frequency": "SINGLE",
                      "starts": {
                        "_type": "DATE",
                        "date": "2026-02-01"
                      },
                      "dividendType": "NON_ELIGIBLE"
                    }
                  ]
                }
                """, ValidationError.of("budget.expenses[1].donor", "must be a person id"));
    }

    @Test
    void refusesDonorNotSpouses() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1961-07-01",
                      "retirementDate": "2027-07-01",
                      "lifeExpectancy": 66
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1961-07-01",
                      "retirementDate": "2027-07-01",
                      "lifeExpectancy": 68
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
                        "id": "gift",
                        "name": "Charity",
                        "amount": {
                          "_type": "FIXED",
                          "value": 90000
                        },
                        "frequency": "SINGLE",
                        "starts": {
                          "_type": "DATE",
                          "date": "2027-03-01"
                        },
                        "credit": "DONATION",
                        "fromAccountId": "chequing"
                      }
                    ]
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 200000,
                      "annualReturnRate": 0
                    }
                  ],
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "salary",
                      "name": "Salary",
                      "personId": "p1",
                      "amount": {
                        "_type": "FIXED",
                        "value": 100000
                      },
                      "frequency": "YEARLY",
                      "starts": {
                        "_type": "DATE",
                        "date": "2026-01-01"
                      },
                      "ends": {
                        "_type": "DATE",
                        "date": "2027-06-30"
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
                      "endDate": "2026-03-01",
                      "type": "COMMON_LAW"
                    }
                  ],
                  "supporterIds": [
                    "p1",
                    "p2"
                  ]
                }
                """,
                ValidationError.of(
                        "budget.expenses[0].donor",
                        "must be given: the plan's two taxpayers may not be spouses when it's given, and a gift is the individual's who made it (s. 118.1(1) \"total charitable gifts\")"));
    }

    @Test
    void refusesDonorNotSpousesAtEvent() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1961-07-01",
                      "retirementDate": "2027-07-01",
                      "lifeExpectancy": 66
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1961-07-01",
                      "retirementDate": "2027-07-01",
                      "lifeExpectancy": 68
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
                        "id": "gift",
                        "name": "Charity",
                        "amount": {
                          "_type": "FIXED",
                          "value": 90000
                        },
                        "frequency": "SINGLE",
                        "starts": {
                          "_type": "RETIREMENT",
                          "personId": "p1"
                        },
                        "credit": "DONATION",
                        "fromAccountId": "chequing"
                      }
                    ]
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 200000,
                      "annualReturnRate": 0
                    }
                  ],
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "salary",
                      "name": "Salary",
                      "personId": "p1",
                      "amount": {
                        "_type": "FIXED",
                        "value": 100000
                      },
                      "frequency": "YEARLY",
                      "starts": {
                        "_type": "DATE",
                        "date": "2026-01-01"
                      },
                      "ends": {
                        "_type": "DATE",
                        "date": "2027-06-30"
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
                      "endDate": "2026-03-01",
                      "type": "COMMON_LAW"
                    }
                  ],
                  "supporterIds": [
                    "p1",
                    "p2"
                  ]
                }
                """,
                ValidationError.of(
                        "budget.expenses[0].donor",
                        "must be given: the plan's two taxpayers may not be spouses when it's given, and a gift is the individual's who made it (s. 118.1(1) \"total charitable gifts\")"));
    }

    @Test
    void refusesDonorUnionLaterNoStart() {
        assertRefused(
                """
                {
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1961-07-01",
                      "retirementDate": "2027-07-01",
                      "lifeExpectancy": 66
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1961-07-01",
                      "retirementDate": "2027-07-01",
                      "lifeExpectancy": 68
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
                        "id": "gift",
                        "name": "Charity",
                        "amount": {
                          "_type": "FIXED",
                          "value": 5000
                        },
                        "frequency": "YEARLY",
                        "credit": "DONATION",
                        "fromAccountId": "chequing"
                      }
                    ]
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
                  "relationships": [
                    {
                      "_type": "UNION",
                      "personIds": [
                        "p1",
                        "p2"
                      ],
                      "startDate": "2028-01-01"
                    }
                  ],
                  "supporterIds": [
                    "p1",
                    "p2"
                  ]
                }
                """,
                ValidationError.of(
                        "budget.expenses[0].donor",
                        "must be given: the plan's two taxpayers may not be spouses when it's given, and a gift is the individual's who made it (s. 118.1(1) \"total charitable gifts\")"));
    }

    @Test
    void refusesMissingSupporters() {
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
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0,
                    "annualReturnRate": 0
                  },
                  "budget": {
                    "ageBasisPersonId": "p1"
                  }
                }
                """,
                ValidationError.of(
                        "supporterIds",
                        "must be given for a couple: who supports their spouse (s. 118(1)(a)), empty where neither does"));
    }

    @Test
    void refusesNullCorporationAccount() {
        assertRefused("""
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
                        null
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
                """, ValidationError.of("corporations[0].accounts[0]", "must not be null"));
    }

    @Test
    void refusesNullElements() {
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
                    null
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
                    null
                  ],
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 0
                    },
                    null
                  ],
                  "properties": [
                    null
                  ],
                  "lifeInsurance": [
                    null
                  ],
                  "corporations": [
                    null
                  ],
                  "relationships": [
                    null
                  ]
                }
                """,
                ValidationError.of("people[1]", "must not be null"),
                ValidationError.of("incomes[0]", "must not be null"),
                ValidationError.of("lifeInsurance[0]", "must not be null"),
                ValidationError.of("properties[0]", "must not be null"),
                ValidationError.of("accounts[1]", "must not be null"),
                ValidationError.of("corporations[0]", "must not be null"),
                ValidationError.of("relationships[0]", "must not be null"));
    }

    @Test
    void refusesPeople() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1960-06-01",
                      "retirementDate": "2020-12-31",
                      "lifeExpectancy": 67,
                      "oas": {
                        "starts": {
                          "_type": "AGE",
                          "personId": "p1",
                          "age": 65
                        },
                        "residencyYears": 15,
                        "agreementPeriods": [
                          {
                            "country": "US",
                            "from": "1990-01-01",
                            "to": "1994-12-31"
                          },
                          {
                            "country": "XX",
                            "from": "1995-01-01",
                            "to": "1999-12-31"
                          }
                        ],
                        "statusOnJuly1977": "IMMIGRATION_VISA",
                        "residentInCanadaSince": "2026-06-02",
                        "periodsAbroad": [
                          {
                            "type": "CEASED_TO_RESIDE",
                            "from": "1960-05-01"
                          }
                        ]
                      },
                      "cpp": {
                        "_type": "ESTIMATE",
                        "starts": {
                          "_type": "AGE",
                          "personId": "p1",
                          "age": 70
                        },
                        "annualAt65": 6000,
                        "postRetirementBenefitsInPay": 1200
                      }
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1960-01-01",
                      "retirementDate": "2025-01-01",
                      "lifeExpectancy": 67,
                      "residences": [
                        {
                          "province": "ON"
                        }
                      ]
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
                      "balance": 1000,
                      "annualReturnRate": 0
                    }
                  ]
                }
                """,
                ValidationError.of("people[0].oas.statusOnJuly1977", "needs one 25 by July 1, 1977"),
                ValidationError.of(
                        "people[0].cpp.postRetirementBenefitsInPay",
                        "must be zero unless the CPP pension started in a year before the plan's start"),
                ValidationError.of(
                        "people[0].oas.agreementPeriods[1].country",
                        "must be US: only the Canada-United States agreement is modelled"),
                ValidationError.of("people[0].oas.periodsAbroad[0].from", "must be after the birth date"),
                ValidationError.of("people[0].oas.residentInCanadaSince", "must be by the 65th birthday"),
                ValidationError.of("people[1].residences[0].from", "must not be null"));
    }

    @Test
    void refusesPlanDates() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1950-03-01",
                      "retirementDate": "2015-03-01",
                      "lifeExpectancy": 77
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1960-03-01",
                      "retirementDate": "2028-03-01",
                      "lifeExpectancy": 69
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
                  "incomes": [
                    {
                      "id": "job",
                      "name": "Job",
                      "personId": "p2",
                      "_type": "SALARY",
                      "amount": {
                        "_type": "FIXED",
                        "value": 1000
                      },
                      "frequency": "MONTHLY",
                      "ends": {
                        "_type": "CLOSING",
                        "corporationId": "nope"
                      }
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      {
                        "id": "care",
                        "name": "Care",
                        "amount": {
                          "_type": "FIXED",
                          "value": 500,
                          "growth": {
                            "_type": "NONE"
                          }
                        },
                        "frequency": "MONTHLY",
                        "ends": {
                          "_type": "DATE"
                        }
                      },
                      {
                        "id": "gym",
                        "name": "Gym",
                        "amount": {
                          "_type": "FIXED",
                          "value": 100,
                          "growth": {
                            "_type": "NONE"
                          }
                        },
                        "frequency": "MONTHLY",
                        "ends": {
                          "_type": "RETIREMENT",
                          "personId": "p9"
                        }
                      },
                      {
                        "id": "once",
                        "name": "Once",
                        "amount": {
                          "_type": "FIXED",
                          "value": 10
                        },
                        "frequency": "SINGLE",
                        "starts": {
                          "_type": "DATE",
                          "date": "2026-05-01"
                        },
                        "ends": {
                          "_type": "DEATH",
                          "personId": "p1"
                        }
                      },
                      {
                        "id": "rent",
                        "name": "Rent",
                        "amount": {
                          "_type": "FIXED",
                          "value": 900
                        },
                        "frequency": "MONTHLY",
                        "starts": {
                          "_type": "RETIREMENT",
                          "personId": "p9"
                        }
                      },
                      {
                        "id": "trust",
                        "name": "Trust",
                        "amount": {
                          "_type": "FIXED",
                          "value": 50
                        },
                        "frequency": "MONTHLY",
                        "ends": {
                          "_type": "AGE",
                          "personId": "nobody",
                          "age": 18
                        }
                      },
                      {
                        "id": "fees",
                        "name": "Fees",
                        "amount": {
                          "_type": "FIXED",
                          "value": 5
                        },
                        "frequency": "MONTHLY",
                        "starts": {
                          "_type": "CONVERSION",
                          "accountId": "nope"
                        },
                        "ends": {
                          "_type": "PENSION_START",
                          "personId": "p9",
                          "pension": "OAS"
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
                      "balance": 100000,
                      "annualReturnRate": 0
                    }
                  ]
                }
                """,
                ValidationError.of("budget.expenses[0].ends.date", "must not be null"),
                ValidationError.of("budget.expenses[1].ends.personId", "must name a taxpayer in the plan"),
                ValidationError.of("budget.expenses[2].ends", "must be empty for SINGLE"),
                ValidationError.of("budget.expenses[3].starts.personId", "must name a taxpayer in the plan"),
                ValidationError.of("budget.expenses[4].ends.personId", "must name a person in the plan"),
                ValidationError.of("budget.expenses[5].starts.accountId", "must name an account in the plan"),
                ValidationError.of("budget.expenses[5].ends.personId", "must name a taxpayer in the plan"),
                ValidationError.of("incomes[0].ends.corporationId", "must name a corporation in the plan"));
    }

    @Test
    void refusesPlanStartBeforeFirstStoredYear() {
        assertRefused(
                """
                {
                  "name": "Alex & Sam",
                  "startDate": "2025-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1962-01-01",
                      "retirementDate": "2027-01-01",
                      "lifeExpectancy": 66,
                      "residences": [
                        {
                          "from": "2020-01-01",
                          "province": "ON"
                        }
                      ]
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1964-01-01",
                      "retirementDate": "2029-01-01",
                      "lifeExpectancy": 66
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
                    "survivorFactor": 0.7,
                    "expenses": [
                      {
                        "id": "living",
                        "name": "Living",
                        "amount": {
                          "_type": "FIXED",
                          "value": 10000
                        },
                        "starts": {
                          "_type": "DATE",
                          "date": "2027-01-01"
                        }
                      },
                      {
                        "id": "travel",
                        "name": "Travel",
                        "amount": {
                          "_type": "FIXED",
                          "value": 4000
                        },
                        "survivorFactor": 0.5,
                        "starts": {
                          "_type": "DATE",
                          "date": "2027-01-01"
                        }
                      },
                      {
                        "id": "gift",
                        "name": "Gift",
                        "amount": {
                          "_type": "FIXED",
                          "value": 5000
                        },
                        "frequency": "SINGLE",
                        "starts": {
                          "_type": "DATE",
                          "date": "2030-06-01"
                        }
                      }
                    ]
                  },
                  "accounts": [
                    {
                      "id": "tfsa-p1",
                      "name": "TFSA",
                      "_type": "TFSA",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 30000
                      }
                    },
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
                """, ValidationError.of("startDate", "must be 2026 or later: no earlier year's figures are stored"));
    }

    @Test
    void refusesReferences() {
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
                      "lifeExpectancy": 90
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1963-01-01",
                      "retirementDate": "2034-01-01",
                      "lifeExpectancy": 70
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "p1",
                      "birthDate": "2015-01-01"
                    }
                  ],
                  "supporterIds": [
                    "p1",
                    "p2"
                  ],
                  "assumptions": {
                    "inflationRate": 0.02,
                    "wageGrowthRate": 0.02,
                    "shelterRate": 0.02
                  },
                  "budget": {
                    "ageBasisPersonId": "nobody",
                    "survivorFactor": 0.7,
                    "expenses": [
                      {
                        "id": "travel",
                        "name": "Travel",
                        "amount": {
                          "_type": "FIXED",
                          "value": 5000
                        },
                        "schedule": [
                          {
                            "fromAge": 65,
                            "toAge": 80,
                            "factor": 1
                          },
                          {
                            "fromAge": 75,
                            "factor": 0.5
                          }
                        ]
                      },
                      {
                        "id": "health",
                        "name": "Health",
                        "amount": {
                          "_type": "FIXED",
                          "value": 1000
                        },
                        "schedule": [
                          {
                            "fromAge": 70,
                            "toAge": 60,
                            "factor": 1
                          }
                        ]
                      }
                    ],
                    "transfers": [
                      {
                        "id": "contribution",
                        "name": "Contribution",
                        "amount": {
                          "_type": "FIXED",
                          "value": 1000
                        },
                        "frequency": "YEARLY",
                        "toAccountId": "nope"
                      },
                      {
                        "id": "loop",
                        "name": "Loop",
                        "amount": {
                          "_type": "FIXED",
                          "value": 1000
                        },
                        "frequency": "YEARLY",
                        "fromAccountId": "a",
                        "toAccountId": "a"
                      }
                    ]
                  },
                  "accounts": [
                    {
                      "id": "a",
                      "name": "TFSA",
                      "_type": "TFSA",
                      "ownerId": "c1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 1000
                      }
                    },
                    {
                      "id": "a",
                      "name": "TFSA",
                      "_type": "TFSA",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 1000,
                        "annualReturnRate": 0.05
                      }
                    },
                    {
                      "id": "spousal",
                      "name": "Spousal",
                      "_type": "SPOUSAL_RRSP",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 1000,
                        "annualReturnRate": 0.05
                      }
                    },
                    {
                      "id": "joint-unknown",
                      "_type": "SAVINGS",
                      "ownerId": "p1",
                      "coOwnerId": "nobody",
                      "balance": 0,
                      "annualReturnRate": 0
                    },
                    {
                      "id": "joint-self",
                      "_type": "SAVINGS",
                      "ownerId": "p1",
                      "coOwnerId": "p1",
                      "balance": 0,
                      "annualReturnRate": 0
                    },
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 0,
                      "annualReturnRate": 0
                    }
                  ],
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "salary",
                      "personId": "nobody",
                      "amount": {
                        "_type": "FIXED",
                        "value": 1000
                      },
                      "toAccountId": "nope"
                    }
                  ]
                }
                """,
                ValidationError.of("accounts[4].coOwnerId", "must differ from ownerId"),
                ValidationError.of("budget.ageBasisPersonId", "must be a person id"),
                ValidationError.of("accounts[3].coOwnerId", "must be a person id"),
                ValidationError.of("budget.transfers[0].toAccountId", "must be an account id"),
                ValidationError.of("incomes[0].toAccountId", "must be an account id"),
                ValidationError.of(
                        "accounts[0].holdings.annualReturnRate", "is required when assumptions.annualReturn is empty"),
                ValidationError.of("budget.expenses[0].schedule", "segments overlap at age 75"),
                ValidationError.of("budget.expenses[1].schedule[0].toAge", "must not be below fromAge"),
                ValidationError.of("accounts[0].ownerId", "must be a person id"),
                ValidationError.of("accounts[1].id", "duplicate id a"),
                ValidationError.of("budget.transfers[1].toAccountId", "must differ from fromAccountId"),
                ValidationError.of("incomes[0].personId", "must be a person id"),
                ValidationError.of("people[2].id", "duplicate id p1"),
                ValidationError.of("accounts[2].contributorId", "must not be null"),
                ValidationError.of(
                        "people[1].retirementDate", "must not be after the year the person reaches lifeExpectancy"));
    }

    @Test
    void refusesRelationships() {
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
                      "lifeExpectancy": 90
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1968-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 90
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "birthDate": "2015-01-01",
                      "familyAllowanceRecipientId": "kid"
                    }
                  ],
                  "relationships": [
                    {
                      "_type": "UNION",
                      "personIds": [
                        "kid",
                        "kid"
                      ]
                    },
                    {
                      "_type": "UNION",
                      "personIds": [
                        "p1",
                        "p2"
                      ],
                      "startDate": "2010-01-01",
                      "endDate": "2020-01-01"
                    },
                    {
                      "_type": "UNION",
                      "personIds": [
                        "p1",
                        "p2"
                      ],
                      "startDate": "2015-01-01"
                    },
                    {
                      "_type": "UNION",
                      "personIds": [
                        "p1"
                      ],
                      "startDate": "2030-01-01",
                      "endDate": "2029-01-01",
                      "cohabitationStartDate": "2030-06-01"
                    },
                    {
                      "_type": "PARENT",
                      "parentId": "kid",
                      "childId": "p2"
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
                      "balance": 0
                    }
                  ]
                }
                """,
                ValidationError.of("relationships[3].personIds", "size must be between 2 and 2"),
                ValidationError.of("relationships[3].endDate", "must be after startDate"),
                ValidationError.of("people[2].familyAllowanceRecipientId", "must be one of the child's parents"),
                ValidationError.of(
                        "relationships[3].startDate", "must be after the separation ending the union before it"),
                ValidationError.of(
                        "relationships[2].startDate", "must be after the separation ending the union before it"),
                ValidationError.of("relationships[4].childId", "must be a dependant id"),
                ValidationError.of("relationships[4].parentId", "must be a taxpayer id"),
                ValidationError.of("relationships[3].cohabitationStartDate", "must not be after startDate"),
                ValidationError.of("relationships[0].personIds", "must be two different taxpayer ids"));
    }

    @Test
    void refusesRelationshipsFields() {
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
                    "inflationRate": 0.02,
                    "wageGrowthRate": 0.02,
                    "shelterRate": 0.02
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
                    }
                  ],
                  "properties": [
                    {
                      "id": "home",
                      "name": "Home",
                      "type": "HOME",
                      "ownerId": "p1",
                      "value": 1000000,
                      "growth": {
                        "_type": "RATE",
                        "rate": 0.03
                      },
                      "adjustedCostBase": 400000,
                      "principalResidence": true
                    },
                    {
                      "id": "cottage",
                      "name": "Cottage",
                      "type": "COTTAGE",
                      "ownerId": "p1",
                      "value": 500000,
                      "principalResidence": true,
                      "coOwnerId": "nobody"
                    }
                  ],
                  "pensionIncomeSplitting": {
                    "_type": "SHARE_OF_THE_MAXIMUM",
                    "pensionerId": "p3",
                    "share": 1.5
                  }
                }
                """,
                ValidationError.of("pensionIncomeSplitting.share", "must be less than or equal to 1"),
                ValidationError.of(
                        "properties[1].principalResidence", "only one property can be the principal residence"),
                ValidationError.of("properties[1].coOwnerId", "must be a person id"),
                ValidationError.of("pensionIncomeSplitting.pensionerId", "must be a person id"));
    }

    @Test
    void refusesSharedApart() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1986-01-01",
                      "retirementDate": "2028-01-01",
                      "lifeExpectancy": 44
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1988-01-01",
                      "retirementDate": "2050-01-01",
                      "lifeExpectancy": 90
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "adult",
                      "birthDate": "2000-01-01",
                      "infirm": true
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "birthDate": "2015-01-01"
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "own",
                      "birthDate": "2000-01-01",
                      "infirm": true
                    }
                  ],
                  "relationships": [
                    {
                      "_type": "UNION",
                      "personIds": [
                        "p1",
                        "p2"
                      ],
                      "startDate": "2010-01-01",
                      "endDate": "2027-03-15"
                    },
                    {
                      "_type": "PARENT",
                      "parentId": "p1",
                      "childId": "own"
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
                      "balance": 0
                    }
                  ]
                }
                """,
                ValidationError.of("people[2]", "must not be an infirm adult while the two taxpayers aren't a couple"));
    }

    @Test
    void refusesSharedCustody() {
        assertRefused(
                """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1986-01-01",
                      "retirementDate": "2050-01-01",
                      "lifeExpectancy": 90
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1988-01-01",
                      "retirementDate": "2050-01-01",
                      "lifeExpectancy": 90
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "birthDate": "2015-01-01",
                      "eligibleDependantClaimantId": "teen",
                      "sharedCustody": [
                        {
                          "from": "2027-03"
                        }
                      ]
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "baby",
                      "birthDate": "2020-01-01",
                      "sharedCustody": [
                        {
                          "from": "2029-05",
                          "to": "2029-01"
                        }
                      ]
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "teen",
                      "birthDate": "2012-01-01",
                      "sharedCustody": [
                        {
                          "from": "2026-01",
                          "to": "2026-06"
                        },
                        {
                          "from": "2026-05"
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
                      "startDate": "2010-01-01",
                      "endDate": "2027-03-15"
                    },
                    {
                      "_type": "PARENT",
                      "parentId": "p1",
                      "childId": "kid"
                    },
                    {
                      "_type": "PARENT",
                      "parentId": "p2",
                      "childId": "kid"
                    },
                    {
                      "_type": "PARENT",
                      "parentId": "p1",
                      "childId": "teen"
                    },
                    {
                      "_type": "PARENT",
                      "parentId": "p2",
                      "childId": "teen"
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
                      "balance": 0
                    }
                  ]
                }
                """,
                ValidationError.of("people[4].sharedCustody[1].from", "must be after the period before it ends"),
                ValidationError.of("people[3].sharedCustody[0].to", "must not be before from"),
                ValidationError.of(
                        "people[4].sharedCustody[0]",
                        "must not include a month the child's parents are cohabiting spouses of each other at its beginning"),
                ValidationError.of(
                        "people[2].sharedCustody[0]",
                        "must not include a month the child's parents are cohabiting spouses of each other at its beginning"),
                ValidationError.of(
                        "people[4].sharedCustody[1]",
                        "must not include a month the child's parents are cohabiting spouses of each other at its beginning"),
                ValidationError.of("people[2].eligibleDependantClaimantId", "must be one of the child's parents"));
    }

    @Test
    void refusesStressCases() {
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
                          "_type": "UNREALIZED_GAINS"
                        }
                      }
                    }
                  ],
                  "stressCases": [
                    {
                      "_type": "EARLY_DEATH",
                      "yearsAfterRetirement": 5,
                      "personId": "nobody"
                    },
                    {
                      "_type": "MARKET",
                      "from": "START",
                      "path": []
                    },
                    {
                      "_type": "LONGER_LIFE"
                    }
                  ]
                }
                """,
                ValidationError.of("stressCases[0].personId", "must be a person id"),
                ValidationError.of("stressCases[1].path", "must not be empty"),
                ValidationError.of("stressCases[2].age", "must not be null"));
    }

    @Test
    void refusesWillPeople() {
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
                        "p1",
                        "pat"
                      ],
                      "giftOverBeneficiaries": [
                        {
                          "id": "p1"
                        },
                        {
                          "id": "kim",
                          "interestValue": 0.7
                        },
                        {
                          "id": "kim",
                          "interestValue": 0.6
                        },
                        {
                          "id": "lee",
                          "interestValue": 0
                        }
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
                      "id": "p1"
                    },
                    {
                      "id": "kim",
                      "relatedPersonIds": [
                        "nobody",
                        "kim",
                        "lee"
                      ]
                    },
                    {
                      "id": "lee"
                    }
                  ]
                }
                """,
                ValidationError.of("people[0].giftOverBeneficiaries", "the interests add up to more than the whole"),
                ValidationError.of(
                        "outsidePeople[1].relatedPersonIds[0]", "must be a person id or an outsidePeople id"),
                ValidationError.of("people[0].giftOverBeneficiaries[3].interestValue", "must be greater than 0"),
                ValidationError.of("people[0].giftOverBeneficiaries[2].id", "must be named once"),
                ValidationError.of("people[0].estateTrusteeIds[0]", "must not be the one whose will it is"),
                ValidationError.of("outsidePeople[0].id", "must not be the plan's person"),
                ValidationError.of("people[0].giftOverBeneficiaries[0].id", "must not be the one whose will it is"),
                ValidationError.of("outsidePeople[1].relatedPersonIds[1]", "must not be themselves"),
                ValidationError.of("people[0].estateTrusteeIds[1]", "must be a person id or an outsidePeople id"));
    }

    @Test
    void refusesWillPeopleDependantWithoutId() {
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
                        "zz"
                      ]
                    },
                    {
                      "_type": "DEPENDANT",
                      "name": "Robin",
                      "birthDate": "2015-01-01"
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
                  ]
                }
                """,
                ValidationError.of("people[0].estateTrusteeIds[0]", "must be a person id or an outsidePeople id"),
                ValidationError.of("people[1].id", "must not be null"));
    }

    @Test
    void refusesWillPeopleOutsidePersonWithoutId() {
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
                        "pat"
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
                      "relatedPersonIds": []
                    }
                  ]
                }
                """,
                ValidationError.of("outsidePeople[0].id", "must not be null"),
                ValidationError.of("people[0].estateTrusteeIds[0]", "must be a person id or an outsidePeople id"));
    }

    private void assertRefused(String requestJson, ValidationError... expected) {
        var request = Json.mapper().readValue(requestJson, ProjectionRequest.class);
        assertThatThrownBy(() -> planNormalizer.validate(request))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors()).containsExactlyInAnyOrder(expected));
    }
}
