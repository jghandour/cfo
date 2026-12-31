package com.jagsits.financial.planning.projection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.DebtId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import org.junit.jupiter.api.Test;

class CorporateDebtTest {

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();

    @Test
    void corporatePlocDeductsInterestFromInvestmentIncomeAndReducesNetAssets() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2027-01-01",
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
                    }
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "shareholders": [
                        { "holderId": "p1" }
                      ],
                      "accounts": [
                        {
                          "id": "holdco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 50000
                        },
                        {
                          "id": "holdco-nonreg",
                          "name": "Portfolio",
                          "_type": "NON_REGISTERED",
                          "holdings": {
                            "_type": "SUMMARY",
                            "balance": 400000,
                            "adjustedCostBase": 400000,
                            "annualReturnRate": 0.05,
                            "yields": {
                              "interestRate": 0.05
                            }
                          }
                        }
                      ],
                      "debts": [
                        {
                          "id": "ploc",
                          "name": "HoldCo PLOC",
                          "type": "PORTFOLIO_LINE_OF_CREDIT",
                          "balance": 100000,
                          "interestRate": 0.06,
                          "frequency": "MONTHLY",
                          "interestDeductible": true,
                          "securedByAccountId": "holdco-nonreg"
                        }
                      ]
                    }
                  ]
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var year2026 = response.years().getFirst();
        var holdco = year2026.corporations().get(CorporationId.of("holdco")).nominal();
        var ploc = holdco.debts().get(DebtId.of("ploc"));

        // Interest-only PLOC: $100,000 * 6% = $6,000 interest paid, $0 principal paid, closing balance $100,000.
        assertThat(ploc.interestPaid()).isEqualTo(Money.of(6000));
        assertThat(ploc.principalPaid()).isEqualTo(Money.ZERO);
        assertThat(ploc.closingBalance()).isEqualTo(Money.of(100000));

        // HoldCo has no active business, so deductible interest comes off investment income ($20,000 - $6,000 =
        // $14,000).
        assertThat(holdco.tax().aggregateInvestmentIncome()).isEqualTo(Money.of(14000));

        // Opening corporate net worth reflects the $100,000 opening PLOC ($450,000 - $100,000 = $350,000).
        assertThat(response.summary().milestones().getFirst().nominal().corporations())
                .isEqualTo(Money.of(350000));
        // Year-end netAssets has the $100,000 closing PLOC subtracted.
        assertThat(holdco.netAssets())
                .isEqualTo(holdco.cash()
                        .plus(holdco.portfolio())
                        .minus(holdco.taxOwing())
                        .minus(Money.of(100000)));
    }

    @Test
    void corporateAmortizingLoanDeductsOnlyInterestNotPrincipalFromBusinessIncome() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2027-01-01",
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
                    }
                  ],
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "shareholders": [
                        { "holderId": "p1", "activeInBusiness": true }
                      ],
                      "businessIncome": {
                        "amount": { "_type": "FIXED", "value": 100000 }
                      },
                      "accounts": [
                        {
                          "id": "opco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 50000
                        }
                      ],
                      "debts": [
                        {
                          "id": "biz-loc",
                          "name": "Operating LOC",
                          "type": "LINE_OF_CREDIT",
                          "balance": 20000,
                          "interestRate": 0.06,
                          "payment": 1000,
                          "frequency": "MONTHLY",
                          "interestDeductible": true
                        }
                      ]
                    }
                  ]
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var opco = response.years()
                .getFirst()
                .corporations()
                .get(CorporationId.of("opco"))
                .nominal();
        var loc = opco.debts().get(DebtId.of("biz-loc"));

        assertThat(loc.totalPaid()).isEqualTo(Money.of(12000));
        assertThat(loc.principalPaid()).isGreaterThan(Money.ZERO);
        assertThat(loc.interestPaid()).isGreaterThan(Money.ZERO);
        // Only interestPaid (not principalPaid) reduces active business income.
        assertThat(opco.activeBusinessIncome()).isEqualTo(Money.of(100000).minus(loc.interestPaid()));
    }

    @Test
    void refusesPlocSecuredByNonExistentOrNonInvestmentAccount() {
        var request = Json.mapper().readValue("""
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
                    }
                  ],
                  "debts": [
                    {
                      "id": "personal-ploc",
                      "name": "Personal PLOC",
                      "type": "PORTFOLIO_LINE_OF_CREDIT",
                      "ownerId": "p1",
                      "balance": 10000,
                      "interestRate": 0.06,
                      "securedByAccountId": "chequing"
                    }
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "shareholders": [
                        { "holderId": "p1" }
                      ],
                      "accounts": [
                        {
                          "id": "holdco-chequing",
                          "name": "Chequing",
                          "_type": "CHEQUING",
                          "balance": 50000
                        }
                      ],
                      "debts": [
                        {
                          "id": "corp-ploc",
                          "name": "HoldCo PLOC",
                          "type": "PORTFOLIO_LINE_OF_CREDIT",
                          "balance": 10000,
                          "interestRate": 0.06,
                          "securedByAccountId": "holdco-chequing"
                        }
                      ]
                    }
                  ]
                }
                """, ProjectionRequest.class);

        assertThatThrownBy(() -> engine.project(request, false))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("debts[0].securedByAccountId")
                .hasMessageContaining("corporations[0].debts[0].securedByAccountId");
    }
}
