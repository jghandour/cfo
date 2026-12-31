package com.jagsits.financial.app;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.personal.benefit.cpp.CppEarningsRecord;
import com.jagsits.financial.personal.registered.WithdrawalLimitsRequest;
import com.jagsits.financial.planning.projection.FromPlan;
import com.jagsits.financial.planning.projection.ProjectionEngine.FromPlanRequest;
import com.jagsits.financial.planning.projection.ProjectionEngine.FromPlanRequest.Subject;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.Optional;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import tools.jackson.databind.json.JsonMapper;

/**
 * Contract and hand-checked tests for POST /api/v1/projections/calculator-requests: subject dispatch (household,
 * person, account, corporation, year) and the 6 hand-worked cases covering shares-at-death dividend stop-loss inputs,
 * suspended losses at death and on delayed wind-ups, chain holder losses, and post-death CPP child-rearing drop-out
 * months.
 */
@SpringBootTest(classes = CfoApplication.class)
@AutoConfigureMockMvc
@Tag("contract")
class CalculatorRequestsContractTest implements WithAssertions {

    private static final Path HOUSEHOLD_WIRE_CONTRACT =
            Path.of("src/test/resources/scenarios/calculator-requests/wire-contract/request.json");
    private static final Path CORPORATION_WIRE_CONTRACT =
            Path.of("src/test/resources/scenarios/calculator-requests/wire-contract-corporation/request.json");

    private static final String SUSPENDED_LOSS_PLAN = """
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
              "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
              "budget": {
                "ageBasisPersonId": "p1",
                "transfers": [
                  {
                    "id": "buy-b",
                    "name": "Into investments B",
                    "amount": {"_type": "FIXED", "value": 5000},
                    "frequency": "SINGLE",
                    "starts": {"_type": "DATE", "date": "2026-02-15"},
                    "fromAccountId": "holdco-chequing",
                    "toAccountId": "holdco-b"
                  },
                  {
                    "id": "cashout",
                    "name": "Cash out",
                    "amount": {"_type": "FIXED", "value": 10000},
                    "frequency": "SINGLE",
                    "starts": {"_type": "DATE", "date": "2026-03-01"},
                    "fromAccountId": "holdco-a",
                    "toAccountId": "holdco-savings"
                  }
                ]
              },
              "accounts": [
                {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1",
                  "balance": 0, "annualReturnRate": 0}
              ],
              "corporations": [
                {
                  "id": "holdco",
                  "name": "HoldCo",
                  "shareholders": [{"holderId": "p1", "activeInBusiness": true}],
                  "accounts": [
                    {"id": "holdco-chequing", "name": "Chequing", "_type": "CHEQUING",
                      "balance": 70000, "annualReturnRate": 0},
                    {"id": "holdco-savings", "name": "Savings", "_type": "SAVINGS",
                      "balance": 0, "annualReturnRate": 0},
                    {"id": "holdco-a", "name": "Investments A", "_type": "NON_REGISTERED",
                      "holdings": {"_type": "LISTED", "investments": [
                        {"id": "a-equity", "name": "All-equity ETF", "security": "XEQT",
                          "balance": 20000, "adjustedCostBase": 30000, "annualReturnRate": 0}
                      ]}},
                    {"id": "holdco-b", "name": "Investments B", "_type": "NON_REGISTERED",
                      "holdings": {"_type": "LISTED", "investments": [
                        {"id": "b-equity", "name": "All-equity ETF", "security": "XEQT",
                          "balance": 0, "adjustedCostBase": 0, "annualReturnRate": 0}
                      ]}},
                    {"id": "holdco-c", "name": "Investments C", "_type": "NON_REGISTERED",
                      "holdings": {"_type": "LISTED", "investments": [
                        {"id": "c-equity", "name": "S&P 500 ETF", "security": "VFV",
                          "balance": 50000, "adjustedCostBase": 10000, "annualReturnRate": 0}
                      ]}}
                  ]
                }
              ]
            }
            """;

    private static final String CHILD_DIES_PLAN_TEMPLATE = """
            {
              "startDate": "2026-01-01",
              "people": [
                {
                  "_type": "TAXPAYER",
                  "id": "p1",
                  "name": "Alex",
                  "birthDate": "1970-03-01",
                  "retirementDate": "2030-01-01",
                  "lifeExpectancy": 90,
                  "cpp": {
                    "_type": "EARNINGS",
                    "earnings": {"2024": 50000, "2025": 55000},
                    "familyAllowanceMonths": [{"from": "2010-01", "to": "2010-12"}],
                    "starts": {"_type": "AGE", "personId": "p1", "age": 67}
                  },
                  "oas": {
                    "residencyYears": 30,
                    "periodsAbroad": [{"type": "CEASED_TO_RESIDE", "from": "2035-03-01"}]
                  }
                },
                {
                  "_type": "TAXPAYER",
                  "id": "p2",
                  "name": "Sam",
                  "birthDate": "1972-08-01",
                  "retirementDate": "2030-01-01",
                  "lifeExpectancy": 90,
                  "cpp": {
                    "_type": "EARNINGS",
                    "earnings": {"2024": 20000, "2025": 22000},
                    "starts": {"_type": "AGE", "personId": "p2", "age": 65}
                  }
                },
                {
                  "_type": "DEPENDANT",
                  "id": "kid",
                  "name": "Kid",
                  "birthDate": "2026-03-10",
                  %s
                  "lifeExpectancy": 3
                }
              ],
              "supporterIds": ["p1", "p2"],
              "assumptions": {"inflationRate": 0.02, "wageGrowthRate": 0.02, "shelterRate": 0.02},
              "incomes": [
                {
                  "id": "pay",
                  "name": "Pay",
                  "personId": "p1",
                  "_type": "SALARY",
                  "amount": {"_type": "FIXED", "value": 5000, "growth": {"_type": "INFLATION"}},
                  "frequency": "MONTHLY"
                },
                {
                  "id": "bonus",
                  "name": "Bonus",
                  "personId": "p1",
                  "_type": "SALARY",
                  "amount": {"_type": "FIXED", "value": 10000},
                  "frequency": "SINGLE",
                  "daysInPayPeriod": 365,
                  "starts": {"_type": "DATE", "date": "2026-06-30"}
                }
              ],
              "budget": {"ageBasisPersonId": "p1"},
              "accounts": [
                {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1",
                  "balance": 0, "annualReturnRate": 0}
              ]
            }
            """;

    @Autowired
    FromPlan fromPlan;

    @Autowired
    JsonMapper json;

    @Test
    void subjectDispatchReturnsOnlyTheSubjectsCalculators() throws Exception {
        var householdPlan = json.readValue(Files.readString(HOUSEHOLD_WIRE_CONTRACT), FromPlanRequest.class)
                .getPlan();

        // Household (no subject): personalTax, childBenefits, salesTaxCredits only.
        var household = fromPlan.calculatorRequests(
                FromPlanRequest.builder().plan(householdPlan).build());
        assertThat(household.personalTax()).isNotNull();
        assertThat(household.childBenefits()).isNotNull();
        assertThat(household.salesTaxCredits()).isNotNull();
        assertThat(household.cpp()).isNull();
        assertThat(household.corporateTax()).isNull();
        assertThat(household.withdrawalLimits()).isNull();

        // Person: cpp, oas, gis, payroll, probate, propertyAtDeath, rrsp only.
        var person = fromPlan.calculatorRequests(FromPlanRequest.builder()
                .plan(householdPlan)
                .subject(Subject.OfPerson.builder().personId(PersonId.of("p1")).build())
                .build());
        assertThat(person.cpp()).isNotNull();
        assertThat(person.oas()).isNotNull();
        assertThat(person.gis()).isNotNull();
        assertThat(person.payroll()).isNotNull();
        assertThat(person.probate()).isNotNull();
        assertThat(person.propertyAtDeath()).isNotNull();
        assertThat(person.rrsp()).isNotNull();
        assertThat(person.personalTax()).isNull();
        assertThat(person.corporateTax()).isNull();

        // Account: LIF for LIRA, RRIF for RRSP, none for TFSA.
        var lira = fromPlan.calculatorRequests(FromPlanRequest.builder()
                .plan(householdPlan)
                .subject(Subject.OfAccount.builder()
                        .accountId(AccountId.of("lira"))
                        .build())
                .build());
        assertThat(lira.withdrawalLimits()).isInstanceOf(WithdrawalLimitsRequest.Lif.class);

        var rrsp = fromPlan.calculatorRequests(FromPlanRequest.builder()
                .plan(householdPlan)
                .subject(Subject.OfAccount.builder()
                        .accountId(AccountId.of("rrsp-alex"))
                        .build())
                .build());
        assertThat(rrsp.withdrawalLimits()).isInstanceOf(WithdrawalLimitsRequest.Rrif.class);

        var tfsa = fromPlan.calculatorRequests(FromPlanRequest.builder()
                .plan(householdPlan)
                .subject(Subject.OfAccount.builder()
                        .accountId(AccountId.of("tfsa-sam"))
                        .build())
                .build());
        assertThat(tfsa.withdrawalLimits()).isNull();

        // Year: personalTax only (no childBenefits or salesTaxCredits).
        var year = fromPlan.calculatorRequests(FromPlanRequest.builder()
                .plan(householdPlan)
                .subject(Subject.OfYear.builder().year(Year.of(2026)).build())
                .build());
        assertThat(year.personalTax()).isNotNull();
        assertThat(year.childBenefits()).isNull();
        assertThat(year.salesTaxCredits()).isNull();

        // Corporation: corporateTax, hst, sharesAtDeath.
        var corpRequest = json.readValue(Files.readString(CORPORATION_WIRE_CONTRACT), FromPlanRequest.class);
        var corp = fromPlan.calculatorRequests(corpRequest);
        assertThat(corp.corporateTax()).isNotNull();
        assertThat(corp.hst()).isNotNull();
        assertThat(corp.sharesAtDeath()).isNotNull();
        assertThat(corp.personalTax()).isNull();
    }

    @Test
    void refusesUnknownSubjectIds() throws Exception {
        var householdPlan = json.readValue(Files.readString(HOUSEHOLD_WIRE_CONTRACT), FromPlanRequest.class)
                .getPlan();

        assertThatThrownBy(() -> fromPlan.calculatorRequests(FromPlanRequest.builder()
                        .plan(householdPlan)
                        .subject(Subject.OfAccount.builder()
                                .accountId(AccountId.of("nope"))
                                .build())
                        .build()))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .containsExactly(ValidationError.of(
                                        "subject.accountId", "is not a household account in the plan")));

        assertThatThrownBy(() -> fromPlan.calculatorRequests(FromPlanRequest.builder()
                        .plan(householdPlan)
                        .subject(Subject.OfCorporation.builder()
                                .corporationId(CorporationId.of("nope"))
                                .build())
                        .build()))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .containsExactly(ValidationError.of(
                                        "subject.corporationId", "is not a corporation in the plan")));

        assertThatThrownBy(() -> fromPlan.calculatorRequests(FromPlanRequest.builder()
                        .plan(householdPlan)
                        .subject(Subject.OfPerson.builder()
                                .personId(PersonId.of("nope"))
                                .build())
                        .build()))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .containsExactly(
                                        ValidationError.of("subject.personId", "is not a taxpayer in the plan")));
    }

    /**
     * Hand-checked (ITA s. 70(5), 112(3)(a), 112(3.01), 112(6.1)): Alex alone holds 100 common shares of HoldCo
     * (ACB $300,000, pre-plan capital dividends $5,000, pre-plan taxable dividends $2,000). HoldCo pays $10,000 CDA
     * and $30,000 non-eligible dividends in 2026 and funds 2027 living expenses with non-eligible dividends before
     * Alex dies at the end of 2027. Since Alex owns >5%, s. 112(3.01) excludes none: sharesAtDeath receives ACB
     * $300,000, capitalDividendsReceived $15,000 ($5,000 + $10,000), and taxableDividendsReceived $73,083.14 ($2,000 +
     * $30,000 + 2027 non-eligible funding dividend).
     */
    @Test
    void corporationSharesDividendsReceivedCarriedIntoSharesAtDeathRequest() {
        var request = json.readValue("""
                {
                  "plan": {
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
                    "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                    "budget": {
                      "ageBasisPersonId": "p1",
                      "expenses": [
                        {"id": "living", "name": "Living", "amount": {"_type": "FIXED", "value": 40000},
                          "frequency": "YEARLY", "starts": {"_type": "DATE", "date": "2026-01-01"}}
                      ]
                    },
                    "accounts": [
                      {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1",
                        "balance": 0, "annualReturnRate": 0}
                    ],
                    "drawdown": {
                      "sources": [
                        {"_type": "DIVIDENDS", "corporationId": "holdco", "pool": "CAPITAL_DIVIDEND_ACCOUNT"},
                        {"_type": "DIVIDENDS", "corporationId": "holdco", "pool": "NON_ELIGIBLE"}
                      ]
                    },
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
                                "shares": 100,
                                "adjustedCostBase": 300000,
                                "capitalDividendsReceivedBefore": 5000,
                                "taxableDividendsReceivedBefore": 2000
                              }
                            ]
                          }
                        ],
                        "opening": {"notional": {"cda": 10000}},
                        "accounts": [
                          {"id": "holdco-chequing", "name": "Chequing", "_type": "CHEQUING",
                            "balance": 200000, "annualReturnRate": 0}
                        ],
                        "shareClasses": [{"id": "common", "_type": "COMMON", "paidUpCapital": 100}]
                      }
                    ]
                  },
                  "subject": {"_type": "CORPORATION", "corporationId": "holdco"}
                }
                """, FromPlanRequest.class);

        var sharesAtDeath = requireNonNull(fromPlan.calculatorRequests(request).sharesAtDeath());
        var holding = sharesAtDeath.getHoldings().getFirst();
        assertThat(holding.getSharesAdjustedCostBase()).isEqualTo(Money.of("300000"));
        assertThat(holding.getCapitalDividendsReceived()).isEqualTo(Money.of("15000"));
        assertThat(holding.getTaxableDividendsReceived()).isEqualTo(Money.of("73083.14"));
    }

    /**
     * Hand-checked (ITA s. 40(3.4)(a), 40(3.4)(b)(v)(B); T2 Schedule 1 lines 401 and 111): HoldCo's 2026 sale lost
     * $4,000 with $2,000 suspended; its statements booked the whole loss in 2026. Alex dies in 2026 and HoldCo's
     * wind-up on 2027-01-01 realizes the suspended $2,000 loss (capitalGains -$2,000), while financial statements have
     * nil disposal gain/loss (explicitly $0, not omitted).
     */
    @Test
    void corporationSuspendedLossRealizedAtDeathWithZeroStatementsDisposal() {
        var plan = json.readValue(SUSPENDED_LOSS_PLAN, ProjectionRequest.class);
        var request = FromPlanRequest.builder()
                .plan(plan)
                .subject(Subject.OfCorporation.builder()
                        .corporationId(CorporationId.of("holdco"))
                        .build())
                .build();

        var sharesAtDeath = requireNonNull(fromPlan.calculatorRequests(request).sharesAtDeath());
        var holdco = sharesAtDeath.getCorporations().getFirst();
        assertThat(holdco.findTaxYearStart()).contains(LocalDate.parse("2027-01-01"));
        assertThat(holdco.findTaxYearEnd()).contains(LocalDate.parse("2027-01-01"));
        assertThat(holdco.getInvestmentIncome().getCapitalGains()).isEqualTo(Money.of("-2000"));
        assertThat(holdco.findGainOnDisposalOfAssets()).contains(Money.ZERO);
        assertThat(holdco.findLossOnDisposalOfAssets()).contains(Money.ZERO);
    }

    /**
     * Hand-checked (ITA s. 40(3.4)(b)(v)(B)): as {@link #corporationSuspendedLossRealizedAtDeathWithZeroStatementsDisposal},
     * but wound up 90 days after the last death (2027-01-01 to 2027-03-31). The wind-up realizes the suspended -$2,000
     * capital loss while financial statements disposal gain/loss remain explicitly $0.
     */
    @Test
    void corporationSuspendedLossRealizedOnDelayedWindUpWithZeroStatementsDisposal() {
        var plan = json.readValue(SUSPENDED_LOSS_PLAN, ProjectionRequest.class)
                .withCorporationsWoundUpDaysAfterLastDeath(90);
        var request = FromPlanRequest.builder()
                .plan(plan)
                .subject(Subject.OfCorporation.builder()
                        .corporationId(CorporationId.of("holdco"))
                        .build())
                .build();

        var sharesAtDeath = requireNonNull(fromPlan.calculatorRequests(request).sharesAtDeath());
        var holdco = sharesAtDeath.getCorporations().getFirst();
        assertThat(holdco.findTaxYearStart()).contains(LocalDate.parse("2027-01-01"));
        assertThat(holdco.findTaxYearEnd()).contains(LocalDate.parse("2027-03-31"));
        assertThat(holdco.getInvestmentIncome().getCapitalGains()).isEqualTo(Money.of("-2000"));
        assertThat(holdco.findGainOnDisposalOfAssets()).contains(Money.ZERO);
        assertThat(holdco.findLossOnDisposalOfAssets()).contains(Money.ZERO);
    }

    /**
     * Hand-checked (ITA s. 70(5)(a), 84(2), 54 "proceeds of disposition" (j), 112(3)(b)): OpCo closes on 2026-12-31
     * paying a $40,000 s. 84(2) dividend to HoldCo (80% holder, ACB $60,000, pre-plan dividends $4,000); s. 112(3)(b)
     * reduces HoldCo's $60,000 share loss by $44,000 to -$16,000 while statements book -$60,000. Valued immediately
     * before Alex's death on 2026-12-31 (s. 70(5)(a)), HoldCo in TopCo's sharesAtDeath.atDeath stands before OpCo's
     * closing: capitalGains $0 and neither gainOnDisposalOfAssets nor lossOnDisposalOfAssets given.
     */
    @Test
    void corporationsClosingAtDeathChainStandsHoldCoBeforeOpCoClosingLoss() {
        var request = json.readValue("""
                {
                  "plan": {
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
                    "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
                    "budget": {"ageBasisPersonId": "p1"},
                    "accounts": [
                      {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1",
                        "balance": 0, "annualReturnRate": 0}
                    ],
                    "corporations": [
                      {
                        "id": "opco",
                        "name": "OpCo",
                        "associatedGroup": "family",
                        "shareholders": [
                          {"holderId": "holdco", "holdings": [
                            {"shareClassId": "common", "shares": 80, "adjustedCostBase": 60000,
                              "dividendsReceivedBefore": 4000}
                          ]},
                          {"holderId": "p1", "holdings": [
                            {"shareClassId": "common", "shares": 20, "adjustedCostBase": 0}
                          ]}
                        ],
                        "closes": {"_type": "DATE", "date": "2026-12-31"},
                        "accounts": [
                          {"id": "opco-chequing", "name": "Chequing", "_type": "CHEQUING",
                            "balance": 50000, "annualReturnRate": 0}
                        ],
                        "shareClasses": [{"id": "common", "_type": "COMMON", "paidUpCapital": 0}]
                      },
                      {
                        "id": "holdco",
                        "name": "HoldCo",
                        "associatedGroup": "family",
                        "shareholders": [
                          {"holderId": "topco", "holdings": [
                            {"shareClassId": "common", "shares": 100, "adjustedCostBase": 70000}
                          ]}
                        ],
                        "closes": {"_type": "DEATH", "personId": "p1"},
                        "accounts": [
                          {"id": "holdco-chequing", "name": "Chequing", "_type": "CHEQUING",
                            "balance": 20000, "annualReturnRate": 0}
                        ],
                        "shareClasses": [{"id": "common", "_type": "COMMON", "paidUpCapital": 0}]
                      },
                      {
                        "id": "topco",
                        "name": "TopCo",
                        "associatedGroup": "family",
                        "shareholders": [
                          {"holderId": "p1", "holdings": [
                            {"shareClassId": "common", "shares": 100, "adjustedCostBase": 70000}
                          ]}
                        ],
                        "accounts": [
                          {"id": "topco-chequing", "name": "Chequing", "_type": "CHEQUING",
                            "balance": 0, "annualReturnRate": 0}
                        ],
                        "shareClasses": [{"id": "common", "_type": "COMMON", "paidUpCapital": 0}]
                      }
                    ]
                  },
                  "subject": {"_type": "CORPORATION", "corporationId": "topco"}
                }
                """, FromPlanRequest.class);

        var sharesAtDeath = requireNonNull(fromPlan.calculatorRequests(request).sharesAtDeath());
        var atDeath = sharesAtDeath.findAtDeath().orElseThrow();
        var holdco = atDeath.getCorporations().stream()
                .filter(c -> c.getId().equals(CorporationId.of("holdco")))
                .findFirst()
                .orElseThrow();
        assertThat(holdco.getInvestmentIncome().getCapitalGains()).isEqualTo(Money.ZERO);
        assertThat(holdco.findGainOnDisposalOfAssets()).isEmpty();
        assertThat(holdco.findLossOnDisposalOfAssets()).isEmpty();
    }

    /**
     * Hand-checked (ITA s. 122.6, 122.62(9)-(10); CPP Regulations s. 77(1)(c)): Kid is born 2026-03-10 and dies
     * 2029-12-31. Alex (first parent alive, resident in Canada until 2035) is the CCB eligible individual from April
     * 2026 to December 2029 and deemed eligible for the six post-death months January to June 2030. Alex's CPP
     * familyAllowanceMonths holds the statement's 2010 plus 2026-04 to 2030-06 for Kid.
     */
    @Test
    void personFamilyAllowanceIncludesSixPostDeathMonthsForRecipient() {
        var plan = json.readValue(CHILD_DIES_PLAN_TEMPLATE.formatted(""), ProjectionRequest.class);
        var cpp = requireNonNull(fromPlan.calculatorRequests(FromPlanRequest.builder()
                        .plan(plan)
                        .subject(Subject.OfPerson.builder()
                                .personId(PersonId.of("p1"))
                                .build())
                        .build())
                .cpp());

        var earnings = (CppEarningsRecord) cpp.getSource();
        assertThat(earnings.getFamilyAllowanceMonths())
                .extracting(
                        CppEarningsRecord.FamilyAllowanceMonths::getFrom,
                        CppEarningsRecord.FamilyAllowanceMonths::getTo,
                        CppEarningsRecord.FamilyAllowanceMonths::findChildBorn)
                .containsExactly(
                        tuple(YearMonth.parse("2010-01"), YearMonth.parse("2010-12"), Optional.empty()),
                        tuple(
                                YearMonth.parse("2026-04"),
                                YearMonth.parse("2030-06"),
                                Optional.of(YearMonth.parse("2026-03"))));
    }

    /**
     * Hand-checked (ITA s. 122.62(9)-(10); CPP Regulations s. 77(1)(a), (c)): as
     * {@link #personFamilyAllowanceIncludesSixPostDeathMonthsForRecipient}, but Kid's familyAllowanceRecipientId names
     * Sam (p2) as primary caregiver at home. Sam takes April 2026 to December 2029 under s. 77(1)(a); after Kid dies,
     * no one remains at home as primary caregiver, so January to June 2030 revert to Alex (the CCB eligible individual)
     * under s. 77(1)(c).
     */
    @Test
    void personFamilyAllowancePostDeathMonthsRevertToCcbRecipientWhenCaregiverNamed() {
        var plan = json.readValue(
                CHILD_DIES_PLAN_TEMPLATE.formatted("\"familyAllowanceRecipientId\": \"p2\","), ProjectionRequest.class);
        var cpp = requireNonNull(fromPlan.calculatorRequests(FromPlanRequest.builder()
                        .plan(plan)
                        .subject(Subject.OfPerson.builder()
                                .personId(PersonId.of("p1"))
                                .build())
                        .build())
                .cpp());

        var earnings = (CppEarningsRecord) cpp.getSource();
        assertThat(earnings.getFamilyAllowanceMonths())
                .extracting(
                        CppEarningsRecord.FamilyAllowanceMonths::getFrom,
                        CppEarningsRecord.FamilyAllowanceMonths::getTo,
                        CppEarningsRecord.FamilyAllowanceMonths::findChildBorn)
                .containsExactly(
                        tuple(YearMonth.parse("2010-01"), YearMonth.parse("2010-12"), Optional.empty()),
                        tuple(
                                YearMonth.parse("2030-01"),
                                YearMonth.parse("2030-06"),
                                Optional.of(YearMonth.parse("2026-03"))));
    }
}
