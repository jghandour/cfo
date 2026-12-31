package com.jagsits.financial.planning.projection;

import static org.assertj.core.api.Assertions.assertThat;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import org.junit.jupiter.api.Test;

class CorporationCloseIntoPeopleTest {

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();

    @Test
    void closesCorporationHeldByPersonWithPucDividendsAndShareLoss() {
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
                              "id": "holdco",
                              "name": "HoldCo",
                              "shareClasses": [
                                {
                                  "_type": "COMMON",
                                  "id": "common",
                                  "name": "Common",
                                  "paidUpCapital": 1000
                                }
                              ],
                              "shareholders": [
                                {
                                  "holderId": "p1",
                                  "activeInBusiness": true,
                                  "holdings": [
                                    {
                                      "shareClassId": "common",
                                      "shares": 100,
                                      "adjustedCostBase": 5000
                                    }
                                  ]
                                }
                              ],
                              "closes": {
                                "_type": "DATE",
                                "date": "2026-12-31"
                              },
                              "opening": {
                                "notional": {
                                  "cda": 20000,
                                  "grip": 30000
                                }
                              },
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
                        """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var year2026 = response.years().getFirst();
        var holdco = year2026.corporations().get(CorporationId.of("holdco")).nominal();
        var alexDivs = year2026.household()
                .dividends()
                .get(PersonId.of("p1"))
                .nominal()
                .byType();
        var alexTax = year2026.household().taxes().get(PersonId.of("p1")).nominal();

        assertThat(holdco.netAssets()).isEqualTo(Money.ZERO);
        assertThat(holdco.cash()).isEqualTo(Money.ZERO);
        assertThat(holdco.paidUpCapitalReturned()).isEqualTo(Money.of(1000));
        assertThat(holdco.dividendsPaid().toPeople().capital()).isEqualTo(Money.of(20000));
        assertThat(holdco.dividendsPaid().toPeople().eligible()).isEqualTo(Money.of(30000));
        assertThat(holdco.dividendsPaid().toPeople().nonEligible()).isEqualTo(Money.of(49000));

        // Alex receives the wind-up dividends in 2026 and realizes the s. 54 capital loss ($1,000 PUC - $5,000 ACB).
        assertThat(alexDivs.capital()).isEqualTo(Money.of(20000));
        assertThat(alexDivs.eligible()).isEqualTo(Money.of(30000));
        assertThat(alexDivs.nonEligible()).isEqualTo(Money.of(49000));
        assertThat(alexTax.totalTax().isPositive()).isTrue();
        // The allowable loss, $2,000 ($4,000 at one half), is 2026's own net capital loss. Alex dies in 2027, so 2026
        // is
        // the year before a death: s. 111(2) has it deducted against any income ("net capital losses for all taxation
        // years not claimed ... for any other taxation year"), and the dividends leave ample room, so line 25300 claims
        // all of it and no balance is carried forward.
        assertThat(alexTax.findNetCapitalLossDeduction()).contains(Money.of(2000));
        assertThat(alexTax.netCapitalLosses()).isEmpty();
    }

    @Test
    void closesCorporationRepayingShareholderLoanBeforeWindUpDividends() {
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
                              "id": "holdco",
                              "name": "HoldCo",
                              "shareholders": [
                                {
                                  "holderId": "p1",
                                  "activeInBusiness": true
                                }
                              ],
                              "closes": {
                                "_type": "DATE",
                                "date": "2026-12-31"
                              },
                              "accounts": [
                                {
                                  "id": "holdco-chequing",
                                  "name": "Chequing",
                                  "_type": "CHEQUING",
                                  "balance": 100000
                                },
                                {
                                  "id": "holdco-loan",
                                  "name": "Shareholder Loan",
                                  "_type": "SHAREHOLDER_LOAN",
                                  "shareholderId": "p1",
                                  "balance": 40000
                                }
                              ]
                            }
                          ]
                        }
                        """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var year2026 = response.years().getFirst();
        var holdco = year2026.corporations().get(CorporationId.of("holdco")).nominal();
        var alexDivs = year2026.household()
                .dividends()
                .get(PersonId.of("p1"))
                .nominal()
                .byType();

        assertThat(holdco.netAssets()).isEqualTo(Money.ZERO);
        assertThat(holdco.shareholderLoanRepayments()).isEqualTo(Money.of(40000));
        assertThat(holdco.shareholderLoans()).isEqualTo(Money.ZERO);
        assertThat(holdco.dividendsPaid().toPeople().nonEligible()).isEqualTo(Money.of(60000));
        assertThat(alexDivs.nonEligible()).isEqualTo(Money.of(60000));
    }

    @Test
    void closesCorporationUnderFreezePayingFrozenClassBeforeGrowthClass() {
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
                              "lifeExpectancy": 52
                            },
                            {
                              "_type": "TAXPAYER",
                              "id": "p2",
                              "name": "Sam",
                              "birthDate": "1978-01-01",
                              "retirementDate": "2026-01-01",
                              "lifeExpectancy": 50
                            }
                          ],
                          "supporterIds": [],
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
                              "id": "p1-chequing",
                              "name": "Alex Chequing",
                              "_type": "CHEQUING",
                              "ownerId": "p1",
                              "balance": 0,
                              "annualReturnRate": 0
                            },
                            {
                              "id": "p2-chequing",
                              "name": "Sam Chequing",
                              "_type": "CHEQUING",
                              "ownerId": "p2",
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
                                  "_type": "COMMON",
                                  "id": "common",
                                  "name": "Common",
                                  "paidUpCapital": 100
                                }
                              ],
                              "shareholders": [
                                {
                                  "holderId": "p1",
                                  "activeInBusiness": true,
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
                                  "date": "2026-01-01"
                                },
                                "value": 60000,
                                "shareholders": [
                                  {
                                    "holderId": "p2",
                                    "shares": 100,
                                    "adjustedCostBase": 100
                                  }
                                ]
                              },
                              "closes": {
                                "_type": "DATE",
                                "date": "2027-12-31"
                              },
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
                        """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var year2027 = response.years().get(1);
        var holdco = year2027.corporations().get(CorporationId.of("holdco")).nominal();
        var alexDivs = year2027.household()
                .dividends()
                .get(PersonId.of("p1"))
                .nominal()
                .byType();
        var samDivs = year2027.household()
                .dividends()
                .get(PersonId.of("p2"))
                .nominal()
                .byType();

        assertThat(holdco.netAssets()).isEqualTo(Money.ZERO);
        // Alex holds the $60,000 frozen class ($100 PUC + $59,900 dividend); Sam holds the growth class, the rest of
        // the $100,000 and the $100 she paid for it ($100 PUC + $40,000 dividend).
        assertThat(alexDivs.nonEligible()).isEqualTo(Money.of(59900));
        assertThat(samDivs.nonEligible()).isEqualTo(Money.of(40000));
    }

    /**
     * An associate corporation closing mid-year inside the registrant's threshold period still counts toward the quick
     * method's $400,000 threshold, with its short final fiscal year annualized by 365 / days (SAR s. 2(3)(b), ETA s.
     * 249(1)(b)): $220,000 (+13% HST = $248,600) plus $200,000 annual supplies in a 120-day closing year ($65,753.42
     * actual, annualized to $200,000 + HST = $226,000) exceeds $400,000, disqualifying the quick method in 2027.
     */
    @Test
    void closedAssociateShortYearAnnualizedDisqualifiesQuickMethod() {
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
                              "id": "opco",
                              "name": "OpCo",
                              "shareholders": [{"holderId": "p1"}],
                              "businessIncome": {
                                "amount": {"_type": "FIXED", "value": 220000},
                                "hst": {"method": "QUICK", "revenue": 220000, "businessType": "SERVICES"}
                              },
                              "accounts": [
                                {"id": "opco-cash", "name": "Cash", "_type": "CHEQUING", "balance": 10000}
                              ]
                            },
                            {
                              "id": "closedco",
                              "name": "ClosedCo",
                              "shareholders": [{"holderId": "p1"}],
                              "closes": {"_type": "DATE", "date": "2026-04-30"},
                              "businessIncome": {
                                "amount": {"_type": "FIXED", "value": 200000},
                                "hst": {"method": "REGULAR", "revenue": 200000, "businessType": "SERVICES"}
                              },
                              "accounts": [
                                {"id": "closed-cash", "name": "Cash", "_type": "CHEQUING", "balance": 10000}
                              ]
                            }
                          ]
                        }
                        """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var opco2027 = response.years()
                .get(1)
                .corporations()
                .get(CorporationId.of("opco"))
                .nominal();
        assertThat(opco2027.hstKept()).isEqualTo(Money.ZERO);
    }

    /**
     * OBCA s. 221(1)(b): on a corporate winding-up with insufficient cash to pay both unpaid wages and shareholder
     * loans, up to three months' unpaid wages are paid in priority ahead of the shareholder loan (through payroll), and
     * any remaining unpaid wages rank rateably with ordinary creditors ahead of shareholder wind-up distributions.
     */
    @Test
    void closingPaysPriorityUnpaidWagesAheadOfShareholderLoan() {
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
                          "incomes": [
                            {
                              "id": "sal",
                              "name": "Salary",
                              "personId": "p1",
                              "_type": "SALARY",
                              "payerId": "opco",
                              "toAccountId": "chequing",
                              "frequency": "MONTHLY",
                              "amount": {"_type": "FIXED", "value": 10000},
                              "starts": {"_type": "DATE", "date": "2026-01-01"},
                              "ends": {"_type": "DATE", "date": "2026-06-30"}
                            }
                          ],
                          "corporations": [
                            {
                              "id": "opco",
                              "name": "OpCo",
                              "shareholders": [{"holderId": "p1"}],
                              "closes": {"_type": "DATE", "date": "2026-06-30"},
                              "businessIncome": {
                                "amount": {"_type": "FIXED", "value": 50000},
                                "starts": {"_type": "DATE", "date": "2026-06-01"},
                                "ends": {"_type": "DATE", "date": "2026-06-30"}
                              },
                              "accounts": [
                                {"id": "opco-cash", "name": "Cash", "_type": "CHEQUING", "balance": 0},
                                {
                                  "id": "sh-loan",
                                  "name": "Shareholder Loan",
                                  "_type": "SHAREHOLDER_LOAN",
                                  "shareholderId": "p1",
                                  "balance": 30000
                                }
                              ]
                            }
                          ]
                        }
                        """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var opco2026 = response.years()
                .getFirst()
                .corporations()
                .get(CorporationId.of("opco"))
                .nominal();
        // Business earns 30/365 of $50,000 = $4,109.59 (well under 3 months' wages of $30,000): all available cash
        // goes to priority unpaid wages through payroll, leaving $0 for the shareholder loan and $0 for shareholders.
        assertThat(opco2026.payroll()).isGreaterThan(Money.ZERO);
        assertThat(opco2026.shareholderLoanRepayments()).isEqualTo(Money.ZERO);
        assertThat(opco2026.paidUpCapitalReturned()).isEqualTo(Money.ZERO);
    }

    /**
     * OBCA s. 221(1)(b): when available closing cash exceeds three months' priority wages ($30,000) but cannot cover
     * both all unpaid wages ($60,000) and ordinary creditors ($30,000 shareholder loan), three months' wages are paid in
     * priority and the residue ranks rateably with the shareholder loan, leaving nothing for shareholders.
     */
    @Test
    void closingSplitsResidueUnpaidWagesRateablyWithShareholderLoan() {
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
                          "incomes": [
                            {
                              "id": "sal",
                              "name": "Salary",
                              "personId": "p1",
                              "_type": "SALARY",
                              "payerId": "opco",
                              "toAccountId": "chequing",
                              "frequency": "MONTHLY",
                              "amount": {"_type": "FIXED", "value": 10000},
                              "starts": {"_type": "DATE", "date": "2026-01-01"},
                              "ends": {"_type": "DATE", "date": "2026-06-30"}
                            }
                          ],
                          "corporations": [
                            {
                              "id": "opco",
                              "name": "OpCo",
                              "shareholders": [{"holderId": "p1"}],
                              "closes": {"_type": "DATE", "date": "2026-06-30"},
                              "businessIncome": {
                                "amount": {"_type": "FIXED", "value": 608333.33},
                                "starts": {"_type": "DATE", "date": "2026-06-01"},
                                "ends": {"_type": "DATE", "date": "2026-06-30"}
                              },
                              "accounts": [
                                {"id": "opco-cash", "name": "Cash", "_type": "CHEQUING", "balance": 0},
                                {
                                  "id": "sh-loan",
                                  "name": "Shareholder Loan",
                                  "_type": "SHAREHOLDER_LOAN",
                                  "shareholderId": "p1",
                                  "balance": 30000
                                }
                              ]
                            }
                          ]
                        }
                        """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var opco2026 = response.years()
                .getFirst()
                .corporations()
                .get(CorporationId.of("opco"))
                .nominal();
        // Business earns 30/365 of $608,333.33 = $50,000 on June 30.
        // 3 months' priority wages (~$30k gross + employer CPP/EI) paid first; residue (~$30k) shares remaining cash
        // rateably with the $30,000 shareholder loan. Both receive positive amounts, wages exceed priority alone,
        // shareholder loan gets less than full $30,000, and shareholders receive $0.
        assertThat(opco2026.payroll()).isGreaterThan(Money.of(35_000));
        assertThat(opco2026.shareholderLoanRepayments()).isGreaterThan(Money.ZERO);
        assertThat(opco2026.shareholderLoanRepayments()).isLessThan(Money.of(15_000));
        assertThat(opco2026.paidUpCapitalReturned()).isEqualTo(Money.ZERO);
    }
}
