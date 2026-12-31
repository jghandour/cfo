package com.jagsits.financial.planning.projection.validation;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.planning.projection.PlanNormalizer;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class KnownDebtReferencesTest implements WithAssertions {

    private final PlanNormalizer planNormalizer = PlanningTestUtils.planNormalizer();

    @Test
    void refusesDependantOwnedAccountOnHouseholdPloc() {
        var request = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 55
                    },
                    {
                      "id": "kid",
                      "_type": "DEPENDANT",
                      "name": "Jordan",
                      "birthDate": "2015-01-01"
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "annualReturnRate": 0.05},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 50000},
                    {"id": "kid-inv", "_type": "NON_REGISTERED", "name": "Kid Inv", "ownerId": "kid", "holdings": {"_type": "SUMMARY", "balance": 20000}}
                  ],
                  "debts": [
                    {
                      "id": "ploc",
                      "name": "PLOC",
                      "type": "PORTFOLIO_LINE_OF_CREDIT",
                      "ownerId": "alex",
                      "balance": 0,
                      "interestRate": 0.05,
                      "securedByAccountId": "kid-inv",
                      "maxLtvRate": 0.5
                    }
                  ]
                }
                """);

        assertThatThrownBy(() -> planNormalizer.validate(request))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("debts[0].securedByAccountId")
                .hasMessageContaining("dependant-owned");
    }

    @Test
    void refusesSpousesTfsaAndJointPlocSecuredByTfsa() {
        var spousesTfsa = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 55
                    },
                    {
                      "id": "sam",
                      "_type": "TAXPAYER",
                      "name": "Sam",
                      "birthDate": "1982-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 55
                    }
                  ],
                  "relationships": [
                    {"_type": "UNION", "personIds": ["alex", "sam"], "startDate": "2010-01-01"}
                  ],
                  "supporterIds": [],
                  "assumptions": {"inflationRate": 0, "annualReturnRate": 0.05},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 50000},
                    {"id": "sam-tfsa", "_type": "TFSA", "name": "Sam TFSA", "ownerId": "sam", "holdings": {"_type": "SUMMARY", "balance": 50000}}
                  ],
                  "debts": [
                    {
                      "id": "ploc",
                      "name": "Alex PLOC",
                      "type": "PORTFOLIO_LINE_OF_CREDIT",
                      "ownerId": "alex",
                      "balance": 0,
                      "interestRate": 0.05,
                      "securedByAccountId": "sam-tfsa",
                      "maxLtvRate": 0.5
                    }
                  ]
                }
                """);

        assertThatThrownBy(() -> planNormalizer.validate(spousesTfsa))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("debts[0].securedByAccountId")
                .hasMessageContaining("146.2(4)(b)");

        var jointPlocOnTfsa = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 55
                    },
                    {
                      "id": "sam",
                      "_type": "TAXPAYER",
                      "name": "Sam",
                      "birthDate": "1982-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 55
                    }
                  ],
                  "relationships": [
                    {"_type": "UNION", "personIds": ["alex", "sam"], "startDate": "2010-01-01"}
                  ],
                  "supporterIds": [],
                  "assumptions": {"inflationRate": 0, "annualReturnRate": 0.05},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 50000},
                    {"id": "alex-tfsa", "_type": "TFSA", "name": "Alex TFSA", "ownerId": "alex", "holdings": {"_type": "SUMMARY", "balance": 50000}}
                  ],
                  "debts": [
                    {
                      "id": "joint-ploc",
                      "name": "Joint PLOC",
                      "type": "PORTFOLIO_LINE_OF_CREDIT",
                      "ownerId": "alex",
                      "coOwnerId": "sam",
                      "balance": 0,
                      "interestRate": 0.05,
                      "securedByAccountId": "alex-tfsa",
                      "maxLtvRate": 0.5
                    }
                  ]
                }
                """);

        assertThatThrownBy(() -> planNormalizer.validate(jointPlocOnTfsa))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("debts[0].securedByAccountId")
                .hasMessageContaining("146.2(4)(b)");
    }

    @Test
    void allowsOwnTfsaAndOwnOrJointNonRegisteredAccounts() {
        var request = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 55
                    },
                    {
                      "id": "sam",
                      "_type": "TAXPAYER",
                      "name": "Sam",
                      "birthDate": "1982-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 55
                    }
                  ],
                  "relationships": [
                    {"_type": "UNION", "personIds": ["alex", "sam"], "startDate": "2010-01-01"}
                  ],
                  "supporterIds": [],
                  "assumptions": {"inflationRate": 0, "annualReturnRate": 0.05},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 50000},
                    {"id": "alex-tfsa", "_type": "TFSA", "name": "Alex TFSA", "ownerId": "alex", "holdings": {"_type": "SUMMARY", "balance": 50000}},
                    {"id": "alex-inv", "_type": "NON_REGISTERED", "name": "Alex Inv", "ownerId": "alex", "holdings": {"_type": "SUMMARY", "balance": 50000}},
                    {
                      "id": "joint-inv",
                      "_type": "NON_REGISTERED",
                      "name": "Joint Inv",
                      "ownerId": "alex",
                      "coOwnerId": "sam",
                      "holdings": {"_type": "SUMMARY", "balance": 100000}
                    }
                  ],
                  "debts": [
                    {
                      "id": "ploc-tfsa",
                      "name": "Own TFSA PLOC",
                      "type": "PORTFOLIO_LINE_OF_CREDIT",
                      "ownerId": "alex",
                      "balance": 0,
                      "interestRate": 0.05,
                      "securedByAccountId": "alex-tfsa",
                      "maxLtvRate": 0.5
                    },
                    {
                      "id": "ploc-own",
                      "name": "Own NonReg PLOC",
                      "type": "PORTFOLIO_LINE_OF_CREDIT",
                      "ownerId": "alex",
                      "balance": 0,
                      "interestRate": 0.05,
                      "securedByAccountId": "alex-inv",
                      "maxLtvRate": 0.5
                    },
                    {
                      "id": "ploc-joint-on-joint",
                      "name": "Joint PLOC on Joint NonReg",
                      "type": "PORTFOLIO_LINE_OF_CREDIT",
                      "ownerId": "alex",
                      "coOwnerId": "sam",
                      "balance": 0,
                      "interestRate": 0.05,
                      "securedByAccountId": "joint-inv",
                      "maxLtvRate": 0.5
                    },
                    {
                      "id": "ploc-sole-on-joint",
                      "name": "Sole PLOC on Joint NonReg",
                      "type": "PORTFOLIO_LINE_OF_CREDIT",
                      "ownerId": "sam",
                      "balance": 0,
                      "interestRate": 0.05,
                      "securedByAccountId": "joint-inv",
                      "maxLtvRate": 0.5
                    }
                  ]
                }
                """);

        assertThatCode(() -> planNormalizer.validate(request)).doesNotThrowAnyException();
    }

    @Test
    void refusesSpousesSoleNonRegisteredAccountOnSolePloc() {
        var request = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 55
                    },
                    {
                      "id": "sam",
                      "_type": "TAXPAYER",
                      "name": "Sam",
                      "birthDate": "1982-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 55
                    }
                  ],
                  "relationships": [
                    {"_type": "UNION", "personIds": ["alex", "sam"], "startDate": "2010-01-01"}
                  ],
                  "supporterIds": [],
                  "assumptions": {"inflationRate": 0, "annualReturnRate": 0.05},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 50000},
                    {"id": "sam-inv", "_type": "NON_REGISTERED", "name": "Sam Inv", "ownerId": "sam", "holdings": {"_type": "SUMMARY", "balance": 50000}}
                  ],
                  "debts": [
                    {
                      "id": "ploc",
                      "name": "Alex PLOC",
                      "type": "PORTFOLIO_LINE_OF_CREDIT",
                      "ownerId": "alex",
                      "balance": 0,
                      "interestRate": 0.05,
                      "securedByAccountId": "sam-inv",
                      "maxLtvRate": 0.5
                    }
                  ]
                }
                """);

        assertThatThrownBy(() -> planNormalizer.validate(request))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("debts[0].securedByAccountId")
                .hasMessageContaining("must belong to an owner of the debt");
    }

    @Test
    void refusesCorporateDebtWithInterestDeductibleBesideBorrowedToAcquirePropertyId() {
        var request = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 55
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "annualReturnRate": 0.05},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 50000}
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "shareholders": [{"holderId": "alex"}],
                      "accounts": [
                        {"id": "corp-cash", "_type": "CHEQUING", "name": "Corp Cash", "balance": 50000}
                      ],
                      "properties": [
                        {"id": "corp-rental", "name": "Corp Rental", "type": "RENTAL", "value": 500000}
                      ],
                      "debts": [
                        {
                          "id": "corp-mtg",
                          "name": "Rental Mortgage",
                          "type": "MORTGAGE",
                          "balance": 200000,
                          "interestRate": 0.05,
                          "amortizationYears": 25,
                          "interestDeductible": true,
                          "securedByPropertyId": "corp-rental",
                          "borrowedToAcquirePropertyId": "corp-rental"
                        }
                      ]
                    }
                  ]
                }
                """);

        assertThatThrownBy(() -> planNormalizer.validate(request))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("corporations[0].debts[0].interestDeductible")
                .hasMessageContaining("borrowedToAcquirePropertyId");
    }

    @Test
    void requiresSecuredByPropertyIdOnCorporateMortgage() {
        var request = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 55
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "annualReturnRate": 0.05},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 50000}
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "shareholders": [{"holderId": "alex"}],
                      "accounts": [
                        {"id": "corp-cash", "_type": "CHEQUING", "name": "Corp Cash", "balance": 50000}
                      ],
                      "properties": [
                        {"id": "corp-rental", "name": "Corp Rental", "type": "RENTAL", "value": 500000}
                      ],
                      "debts": [
                        {
                          "id": "corp-mtg",
                          "name": "Rental Mortgage",
                          "type": "MORTGAGE",
                          "balance": 200000,
                          "interestRate": 0.05,
                          "amortizationYears": 25
                        }
                      ]
                    }
                  ]
                }
                """);

        assertThatThrownBy(() -> planNormalizer.validate(request))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("corporations[0].debts[0].securedByPropertyId")
                .hasMessageContaining("mortgage");
    }

    @Test
    void refusesCorporateDebtReferencingHouseholdOrOtherCorporationsProperty() {
        String template = """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 55
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "annualReturnRate": 0.05},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 50000}
                  ],
                  "properties": [
                    {"id": "home", "name": "Home", "type": "HOME", "ownerId": "alex", "value": 800000}
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "shareholders": [{"holderId": "alex"}],
                      "accounts": [
                        {"id": "holdco-cash", "_type": "CHEQUING", "name": "HoldCo Cash", "balance": 50000}
                      ],
                      "properties": [
                        {"id": "holdco-rental", "name": "HoldCo Rental", "type": "RENTAL", "value": 500000}
                      ],
                      "debts": [
                        {
                          "id": "corp-mtg",
                          "name": "Rental Mortgage",
                          "type": "MORTGAGE",
                          "balance": 200000,
                          "interestRate": 0.05,
                          "amortizationYears": 25,
                          "securedByPropertyId": "%s",
                          "borrowedToAcquirePropertyId": "%s"
                        }
                      ]
                    },
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "shareholders": [{"holderId": "alex"}],
                      "accounts": [
                        {"id": "opco-cash", "_type": "CHEQUING", "name": "OpCo Cash", "balance": 50000}
                      ],
                      "properties": [
                        {"id": "opco-rental", "name": "OpCo Rental", "type": "RENTAL", "value": 400000}
                      ]
                    }
                  ]
                }
                """;

        assertThatThrownBy(() -> planNormalizer.validate(parse(template.formatted("home", "holdco-rental"))))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("corporations[0].debts[0].securedByPropertyId")
                .hasMessageContaining("property id of this corporation");

        assertThatThrownBy(() -> planNormalizer.validate(parse(template.formatted("opco-rental", "holdco-rental"))))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("corporations[0].debts[0].securedByPropertyId")
                .hasMessageContaining("property id of this corporation");

        assertThatThrownBy(() -> planNormalizer.validate(parse(template.formatted("holdco-rental", "home"))))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("corporations[0].debts[0].borrowedToAcquirePropertyId")
                .hasMessageContaining("property id of this corporation");

        assertThatThrownBy(() -> planNormalizer.validate(parse(template.formatted("holdco-rental", "opco-rental"))))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("corporations[0].debts[0].borrowedToAcquirePropertyId")
                .hasMessageContaining("property id of this corporation");

        assertThatCode(() -> planNormalizer.validate(parse(template.formatted("holdco-rental", "holdco-rental"))))
                .doesNotThrowAnyException();
    }

    @Test
    void refusesHouseholdDebtReferencingCorporateProperty() {
        var request = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 55
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "annualReturnRate": 0.05},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 50000}
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "shareholders": [{"holderId": "alex"}],
                      "accounts": [
                        {"id": "corp-cash", "_type": "CHEQUING", "name": "Corp Cash", "balance": 50000}
                      ],
                      "properties": [
                        {"id": "corp-rental", "name": "Corp Rental", "type": "RENTAL", "value": 500000}
                      ]
                    }
                  ],
                  "debts": [
                    {
                      "id": "hh-mtg",
                      "name": "Household Mortgage",
                      "type": "MORTGAGE",
                      "ownerId": "alex",
                      "balance": 200000,
                      "interestRate": 0.05,
                      "amortizationYears": 25,
                      "securedByPropertyId": "corp-rental",
                      "borrowedToAcquirePropertyId": "corp-rental"
                    }
                  ]
                }
                """);

        assertThatThrownBy(() -> planNormalizer.validate(request))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("debts[0].securedByPropertyId")
                .hasMessageContaining("debts[0].borrowedToAcquirePropertyId")
                .hasMessageContaining("household property id");
    }

    @Test
    void refusesBorrowedToAcquirePropertyIdOnDrawnHouseholdAndCorporateDebts() {
        var householdRequest = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 55
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "annualReturnRate": 0.05},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 50000}
                  ],
                  "properties": [
                    {"id": "rental", "name": "Rental", "type": "RENTAL", "ownerId": "alex", "value": 500000}
                  ],
                  "debts": [
                    {
                      "id": "loc",
                      "name": "LOC",
                      "type": "LINE_OF_CREDIT",
                      "ownerId": "alex",
                      "balance": 0,
                      "creditLimit": 100000,
                      "interestRate": 0.06,
                      "borrowedToAcquirePropertyId": "rental"
                    }
                  ],
                  "drawdown": {
                    "sources": [{"_type": "DEBT", "debtId": "loc"}]
                  }
                }
                """);

        assertThatThrownBy(() -> planNormalizer.validate(householdRequest))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("debts[0].borrowedToAcquirePropertyId")
                .hasMessageContaining("drawn");

        var corporateRequest = parse("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2035-01-01",
                      "lifeExpectancy": 55
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "annualReturnRate": 0.05},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 50000}
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "shareholders": [{"holderId": "alex"}],
                      "accounts": [
                        {"id": "corp-cash", "_type": "CHEQUING", "name": "Corp Cash", "balance": 50000}
                      ],
                      "properties": [
                        {"id": "corp-rental", "name": "Corp Rental", "type": "RENTAL", "value": 500000}
                      ],
                      "debts": [
                        {
                          "id": "corp-loc",
                          "name": "Corp LOC",
                          "type": "LINE_OF_CREDIT",
                          "balance": 0,
                          "creditLimit": 100000,
                          "interestRate": 0.06,
                          "drawOrder": 1,
                          "borrowedToAcquirePropertyId": "corp-rental"
                        }
                      ]
                    }
                  ]
                }
                """);

        assertThatThrownBy(() -> planNormalizer.validate(corporateRequest))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("corporations[0].debts[0].borrowedToAcquirePropertyId")
                .hasMessageContaining("drawn");
    }

    private static ProjectionRequest parse(String json) {
        return Json.mapper().readValue(json, ProjectionRequest.class);
    }
}
