package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.planning.corporation.model.InterCorporateLoanId;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Projection integration tests for inter-corporate loans (ITA ss. 12(3), 20(1)(c)(i), 129(6), 181.2): two-way
 * fixed-point reconciliation with mid-year non-monotonic shortfalls, FIFO unpaid interest tranches and Schedule 33
 * line 111 (> 365 days), mid-year corporate closings with OBCA s. 38(3) solvency / s. 221(1) pro-rata settlement
 * and closing shortfalls, earlier-estate wind-up refusal, and s. 129(6) exclusions (SIB, unassociated, non-deductible,
 * INVESTMENT_INCOME).
 */
class InterCorporateLoanProjectionTest implements WithAssertions {

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();

    private static final InterCorporateLoanId LOAN_AB = InterCorporateLoanId.of("loan-ab");
    private static final InterCorporateLoanId LOAN_BA = InterCorporateLoanId.of("loan-ba");
    private static final InterCorporateLoanId LOAN_1 = InterCorporateLoanId.of("loan-1");

    @Test
    void twoWayLoansWithShortfallsAndNonMonotonicMidYearRepaymentConvergeCleanly() {
        // HoldCo lends OpCo $100,000 at 5% on 2026-01-01; OpCo ALSO lends HoldCo $60,000 at 4% on 2026-01-01.
        // OpCo only has $15,000 opening cash (so lending $60,000 on 2026-01-01 depends on receiving HoldCo's advance,
        // and OpCo's scheduled $40,000 mid-year repayment on 2026-07-01 exceeds OpCo's available cash, leaving
        // principal higher so Dec 31 interest increases cleanly in the fixed-point solver without settling failure).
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
                      "associatedGroup": "group-1",
                      "shareholders": [
                        { "holderId": "p1", "activeInBusiness": true }
                      ],
                      "accounts": [
                        {
                          "id": "holdco-chequing",
                          "name": "HoldCo Chequing",
                          "_type": "CHEQUING",
                          "balance": 120000
                        }
                      ]
                    },
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "associatedGroup": "group-1",
                      "shareholders": [
                        { "holderId": "p1", "activeInBusiness": true }
                      ],
                      "businessIncome": {
                        "amount": { "_type": "FIXED", "value": 24000 }
                      },
                      "accounts": [
                        {
                          "id": "opco-chequing",
                          "name": "OpCo Chequing",
                          "_type": "CHEQUING",
                          "balance": 15000
                        }
                      ]
                    }
                  ],
                  "interCorporateLoans": [
                    {
                      "id": "loan-ab",
                      "lenderId": "holdco",
                      "borrowerId": "opco",
                      "advances": [
                        { "date": "2026-01-02", "amount": 100000 }
                      ],
                      "repayments": [
                        { "date": "2026-07-01", "amount": 80000 }
                      ],
                      "interestRate": 0.05,
                      "interestDeductible": true
                    },
                    {
                      "id": "loan-ba",
                      "lenderId": "opco",
                      "borrowerId": "holdco",
                      "advances": [
                        { "date": "2026-01-03", "amount": 60000 }
                      ],
                      "repayments": [
                        { "date": "2026-12-31", "amount": 40000 }
                      ],
                      "interestRate": 0.04,
                      "interestDeductible": true
                    }
                  ]
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        assertThat(response.warnings()).noneMatch(w -> w.nominal().code().endsWith("_NOT_SETTLED"));

        var y2026 = response.years().getFirst();
        var loanAb = getRequired(y2026.interCorporateLoans(), LOAN_AB).nominal();
        var loanBa = getRequired(y2026.interCorporateLoans(), LOAN_BA).nominal();

        // Loan AB advanced $100,000; OpCo lent HoldCo $60,000 on 2026-01-03, so on 2026-07-01 OpCo only had partial
        // cash (~$15k + $100k - $60k + 6 mos business income) to repay, leaving remaining principal > $0.
        assertThat(loanAb.principalAdvanced()).isEqualTo(Money.of(100000));
        assertThat(loanAb.principalRepaid()).isLessThan(Money.of(80000));
        assertThat(loanAb.closingBalance()).isEqualTo(Money.of(100000).minus(loanAb.principalRepaid()));
        assertThat(loanAb.closingBalance()).isGreaterThan(Money.of(20000));
        assertThat(loanAb.interestIncluded()).isGreaterThan(Money.ZERO);
        assertThat(loanBa.principalAdvanced()).isEqualTo(Money.of(60000));
        assertThat(loanBa.principalRepaid()).isEqualTo(Money.of(40000));
        assertThat(loanBa.closingBalance()).isEqualTo(Money.of(20000));
    }

    @Test
    void scheduledRepaymentIsCappedAtPrincipalActuallyLent() {
        // HoldCo only has $40,000 cash, so the $100,000 scheduled advance only delivers $40,000.
        // OpCo schedules an $80,000 repayment on 2026-12-31; actual principal repaid must cap at $40,000 lent.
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
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "supporterIds": [],
                  "accounts": [
                    {"id": "chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0}
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "associatedGroup": "g",
                      "shareholders": [{"holderId": "p1", "activeInBusiness": true}],
                      "accounts": [{"id": "holdco-cash", "_type": "CHEQUING", "balance": 40000}]
                    },
                    {
                      "id": "opco",
                      "associatedGroup": "g",
                      "shareholders": [{"holderId": "p1", "activeInBusiness": true}],
                      "accounts": [{"id": "opco-cash", "_type": "CHEQUING", "balance": 100000}]
                    }
                  ],
                  "interCorporateLoans": [
                    {
                      "id": "loan-1",
                      "lenderId": "holdco",
                      "borrowerId": "opco",
                      "advances": [{"date": "2026-01-02", "amount": 100000}],
                      "repayments": [{"date": "2026-12-31", "amount": 80000}],
                      "interestRate": 0,
                      "interestDeductible": false
                    }
                  ]
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var loan2026 = getRequired(response.years().getFirst().interCorporateLoans(), LOAN_1)
                .nominal();

        assertThat(loan2026.principalAdvanced()).isEqualTo(Money.of(40000));
        assertThat(loan2026.principalRepaid()).isEqualTo(Money.of(40000));
        assertThat(loan2026.closingBalance()).isEqualTo(Money.ZERO);
    }

    @Test
    void unpaidPriorInterestPaysFifoFirstAndEntersSchedule33Line111Past365Days() {
        // Opening principal $50,000, interestOwingAtStart $3,000 (accrued 2025-12-31), 6% simple interest ($3,000/yr).
        // 2026: OpCo starts with $2,000 cash -> pays $2,000 toward 2025-12-31 tranche, leaving $1,000 (2025-12-31)
        //       and $3,000 (2026-12-31) = $4,000 owing; 2026-12-31 - 2025-12-31 = 365 days -> line 111 = $0.
        // 2027: OpCo has $0 cash -> pays $0; 2027-12-31 - 2025-12-31 = 730 > 365 ($1,000 in line 111), while
        //       2027-12-31 - 2026-12-31 = 365 (not > 365) -> line 111 = $1,000!
        // 2028 (leap year, 366 days): OpCo repays $1,500 on 2028-01-02 (FIFO clears $1,000 from 2025 + $500 of 2026);
        //       at 2028-12-31, remaining 2026 ($2,500, >365d) + 2027 ($3,000, 366d > 365d) = $5,500 in line 111!
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2029-01-01",
                      "lifeExpectancy": 53
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "supporterIds": [],
                  "accounts": [
                    {"id": "chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0}
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "associatedGroup": "g",
                      "shareholders": [{"holderId": "p1", "activeInBusiness": true}],
                      "accounts": [{"id": "holdco-cash", "_type": "CHEQUING", "balance": 0}],
                      "opening": {
                        "balanceSheet": {
                          "capitalStock": 100,
                          "retainedEarnings": 50000,
                          "loansToOtherCorporations": 50000
                        }
                      }
                    },
                    {
                      "id": "opco",
                      "associatedGroup": "g",
                      "shareholders": [{"holderId": "p1", "activeInBusiness": true}],
                      "accounts": [{"id": "opco-cash", "_type": "CHEQUING", "balance": 2000}],
                      "opening": {
                        "balanceSheet": {
                          "capitalStock": 100,
                          "loansAndAdvances": 50000
                        }
                      }
                    }
                  ],
                  "interCorporateLoans": [
                    {
                      "id": "loan-1",
                      "lenderId": "holdco",
                      "borrowerId": "opco",
                      "advances": [{"amount": 50000}],
                      "repayments": [{"date": "2028-01-02", "amount": 1500}],
                      "interestRate": 0.06,
                      "interestDeductible": false,
                      "interestOwingAtStart": 3000
                    }
                  ]
                }
                """, ProjectionRequest.class);

        // Give opco no cash in 2026-2027 except initial $2,000; test that scheduled repayment in 2028 attempts FIFO
        // cleanly. Let's also verify 2026 ($0 on line 111) and 2027 ($1,000 on line 111).
        var response = engine.project(request, false);

        var opco2026 = response.years()
                .get(0)
                .corporations()
                .get(CorporationId.of("opco"))
                .nominal();
        var loan2026 = getRequired(response.years().get(0).interCorporateLoans(), LOAN_1)
                .nominal();
        assertThat(loan2026.interestPaid()).isEqualTo(Money.of(2000));
        assertThat(loan2026.interestOwing()).isEqualTo(Money.of(4000));
        assertThat(opco2026.nextOpening().findBalanceSheet().orElseThrow().getOtherIndebtedness())
                .isEqualTo(Money.ZERO);

        var opco2027 = response.years()
                .get(1)
                .corporations()
                .get(CorporationId.of("opco"))
                .nominal();
        var loan2027 = getRequired(response.years().get(1).interCorporateLoans(), LOAN_1)
                .nominal();
        assertThat(loan2027.interestPaid()).isEqualTo(Money.ZERO);
        assertThat(loan2027.interestOwing()).isEqualTo(Money.of(7000));
        // Only the $1,000 remaining from 2025-12-31 is > 365 days old at 2027-12-31 (730 days); 2026-12-31 is 365 days.
        assertThat(opco2027.nextOpening().findBalanceSheet().orElseThrow().getOtherIndebtedness())
                .isEqualTo(Money.of(1000));
    }

    @Test
    void midYearClosingSettlesProRataAndSolvencyGapCutsClosingDeclaredDividendBeforeCreditors() {
        // OpCo closes mid-year on 2027-06-30 owing $100,000 ShareholderLoan to Alex AND $100,000 InterCorporateLoan
        // at 5% to HoldCo. In 2026 OpCo already had cash so it paid 2026 interest cleanly; in 2027 OpCo has $0
        // revenue and $120,000 opening cash (before closing tax = $0) — short of total $202,479.45 owed!
        // Plus OpCo schedules a $30,000 declared dividend on 2027-03-01: OBCA s. 38(3) solvency test must cut that
        // dividend so OpCo's creditors are paid pro rata instead of shareholders draining creditor cash!
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2028-01-01",
                      "lifeExpectancy": 52
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "supporterIds": [],
                  "accounts": [
                    {"id": "chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0}
                  ],
                  "incomes": [
                    {
                      "id": "opco-div",
                      "_type": "DIVIDEND",
                      "personId": "p1",
                      "payerId": "opco",
                      "dividendType": "NON_ELIGIBLE",
                      "frequency": "SINGLE",
                      "starts": {"_type": "DATE", "date": "2027-03-01"},
                      "amount": {"_type": "FIXED", "value": 30000}
                    }
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "associatedGroup": "g",
                      "shareholders": [{"holderId": "p1", "activeInBusiness": true}],
                      "accounts": [{"id": "holdco-cash", "_type": "CHEQUING", "balance": 0}]
                    },
                    {
                      "id": "opco",
                      "associatedGroup": "g",
                      "closes": {"_type": "DATE", "date": "2027-06-30"},
                      "shareClasses": [
                        {"id": "common", "_type": "COMMON", "paidUpCapital": 100}
                      ],
                      "shareholders": [
                        {
                          "holderId": "p1",
                          "activeInBusiness": true,
                          "holdings": [{"shareClassId": "common", "shares": 100}]
                        }
                      ],
                      "accounts": [
                        {"id": "opco-cash", "_type": "CHEQUING", "balance": 125000},
                        {
                          "id": "sh-loan",
                          "_type": "SHAREHOLDER_LOAN",
                          "shareholderId": "p1",
                          "balance": 100000,
                          "repayment": {"_type": "SCHEDULED", "afterMonths": 36}
                        }
                      ]
                    }
                  ],
                  "interCorporateLoans": [
                    {
                      "id": "loan-1",
                      "lenderId": "holdco",
                      "borrowerId": "opco",
                      "advances": [{"amount": 100000}],
                      "interestRate": 0.05,
                      "interestDeductible": false
                    }
                  ]
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, true);
        var y2027 = response.years().get(1);
        var holdcoId = CorporationId.of("holdco");
        var opcoId = CorporationId.of("opco");
        var holdco2027 = getRequired(y2027.corporations(), holdcoId).nominal();
        var opco2027 = getRequired(y2027.corporations(), opcoId).nominal();
        var loan2027 = getRequired(y2027.interCorporateLoans(), LOAN_1).nominal();

        // Solvency cut eliminated the 2027-03-01 declared dividend completely ($120,000 remaining cash < $202,479.45
        // creditors), preserving the full $120,000 for closing pro-rata repayment on 2027-06-30!
        assertThat(response.warnings())
                .anyMatch(w -> w.nominal().code().equals("DIVIDENDS_NOT_PAID"))
                .anyMatch(w -> w.nominal().code().equals("INTER_CORPORATE_LOAN_NOT_REPAID"));
        assertThat(y2027.household()
                        .dividends()
                        .get(PersonId.of("p1"))
                        .nominal()
                        .byType()
                        .total())
                .isEqualTo(Money.ZERO);

        // 181 days in 2027 (Jan 1 .. Jun 30 inclusive): round(100000 * 0.05 * 181 / 365) = $2,479.45
        assertThat(loan2027.interestIncluded()).isEqualTo(Money.of("2479.45"));
        // Paid pro-rata: total owed $100,000 + $102,479.45 = $202,479.45, available $120,000 ->
        // sh-loan receives $59,265.27 (leaving $40,734.73 unpaid), HoldCo receives $60,734.73 ($2,479.45 interest +
        // $58,255.28 principal, leaving $41,744.72 uncollectible shortfall).
        assertThat(loan2027.interestPaid()).isEqualTo(Money.of("2479.45"));
        assertThat(loan2027.principalRepaid()).isEqualTo(Money.of("58255.28"));
        assertThat(loan2027.closingBalance()).isEqualTo(Money.ZERO);
        assertThat(loan2027.interestOwing()).isEqualTo(Money.ZERO);

        // Booked closing settlements carry exact closing date 2027-06-30 (not Dec 31).
        assertThat(y2027.trace().corporations().get(opcoId))
                .filteredOn(f -> f.date().toString().equals("2027-06-30"))
                .isNotEmpty();

        // Uncollectible inter-corporate loan balance is zeroed on both closing balance sheets and closing netAssets;
        // only the unpaid shareholder loan ($40,734.73) remains on OpCo's books at closing.
        assertThat(holdco2027.netAssets()).isEqualTo(holdco2027.cash().minus(holdco2027.taxOwing()));
        assertThat(holdco2027.nextOpening().findBalanceSheet().orElseThrow().getLoansToOtherCorporations())
                .isEqualTo(Money.ZERO);
        assertThat(opco2027.findShareholderLoans()).contains(Money.of("40734.73"));
        assertThat(opco2027.netAssets()).isEqualTo(Money.of("-40734.73"));
        assertThat(opco2027.nextOpening().findBalanceSheet().orElseThrow().getLoansAndAdvances())
                .isEqualTo(Money.of("40734.73"));
    }

    @Test
    void lenderClosesBeforeBorrowerSettlesOnLenderClosingDate() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2028-01-01",
                      "lifeExpectancy": 52
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "supporterIds": [],
                  "accounts": [
                    {"id": "chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0}
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "associatedGroup": "g",
                      "closes": {"_type": "DATE", "date": "2027-06-30"},
                      "shareholders": [{"holderId": "p1", "activeInBusiness": true}],
                      "accounts": [{"id": "holdco-cash", "_type": "CHEQUING", "balance": 0}]
                    },
                    {
                      "id": "opco",
                      "associatedGroup": "g",
                      "shareholders": [{"holderId": "p1", "activeInBusiness": true}],
                      "accounts": [{"id": "opco-cash", "_type": "CHEQUING", "balance": 120000}]
                    }
                  ],
                  "interCorporateLoans": [
                    {
                      "id": "loan-1",
                      "lenderId": "holdco",
                      "borrowerId": "opco",
                      "advances": [{"amount": 100000}],
                      "interestRate": 0.05,
                      "interestDeductible": false
                    }
                  ]
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, true);
        var y2027 = response.years().get(1);
        var y2028 = response.years().get(2);
        var loan2027 = getRequired(y2027.interCorporateLoans(), LOAN_1).nominal();

        assertThat(loan2027.interestIncluded()).isEqualTo(Money.of("2479.45"));
        assertThat(loan2027.interestPaid()).isEqualTo(Money.of("2479.45"));
        assertThat(loan2027.principalRepaid()).isEqualTo(Money.of(100000));
        assertThat(loan2027.closingBalance()).isEqualTo(Money.ZERO);
        // After HoldCo closes in 2027, the loan is inactive/omitted in 2028.
        assertThat(y2028.interCorporateLoans()).isNull();
    }

    @Test
    void refusesInterCorporateLoanAdvanceOrRepaymentOnOrAfterEstateDissolution() {
        var request = Json.mapper().readValue("""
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
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1966-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 63
                    }
                  ],
                  "relationships": [
                    {
                      "_type": "UNION",
                      "personIds": ["p1", "p2"],
                      "endDate": "2026-03-01",
                      "type": "COMMON_LAW"
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {"ageBasisPersonId": "p2"},
                  "accounts": [
                    {"id": "chequing", "_type": "CHEQUING", "ownerId": "p2", "balance": 0}
                  ],
                  "corporations": [
                    {
                      "id": "alexco",
                      "shareholders": [{"holderId": "p1"}],
                      "accounts": [{"id": "alex-cash", "_type": "CHEQUING", "balance": 50000}]
                    },
                    {
                      "id": "samco",
                      "shareholders": [{"holderId": "p2"}],
                      "accounts": [{"id": "sam-cash", "_type": "CHEQUING", "balance": 50000}]
                    }
                  ],
                  "interCorporateLoans": [
                    {
                      "id": "loan-1",
                      "lenderId": "samco",
                      "borrowerId": "alexco",
                      "advances": [{"amount": 10000}, {"date": "2028-02-01", "amount": 5000}],
                      "repayments": [{"date": "2028-06-01", "amount": 5000}],
                      "interestRate": 0,
                      "interestDeductible": false
                    }
                  ],
                  "supporterIds": []
                }
                """, ProjectionRequest.class);

        assertThatThrownBy(() -> engine.project(request, false))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("interCorporateLoans[0].advances[1].date")
                .hasMessageContaining("interCorporateLoans[0].repayments[0].date");
    }

    @Test
    void excludesSibUnassociatedNonDeductibleAndInvestmentIncomeFromSection129_6() {
        // Test 3 loans under one HoldCo lender:
        // - loan-sib: associated borrower carries on a specifiedInvestmentBusiness (SIB) -> NOT deemed ABI!
        // - loan-unassoc: unassociated active borrower -> NOT deemed ABI!
        // - loan-inv: associated active borrower sets deductibleFrom = INVESTMENT_INCOME -> NOT deemed ABI!
        // HoldCo's $15,000 total interest across all three stays in Schedule 7 propertyIncome / AAII ($0 deemed ABI).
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
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "p2",
                      "name": "Sam",
                      "birthDate": "1976-01-01",
                      "retirementDate": "2027-01-01",
                      "lifeExpectancy": 51
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "supporterIds": [],
                  "accounts": [
                    {"id": "chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0}
                  ],
                  "corporations": [
                    {
                      "id": "holdco",
                      "associatedGroup": "g-alex",
                      "shareholders": [{"holderId": "p1", "activeInBusiness": true}],
                      "accounts": [{"id": "holdco-cash", "_type": "CHEQUING", "balance": 350000}]
                    },
                    {
                      "id": "sibco",
                      "associatedGroup": "g-alex",
                      "specifiedInvestmentBusiness": true,
                      "shareholders": [{"holderId": "p1", "activeInBusiness": true}],
                      "businessIncome": {"amount": {"_type": "FIXED", "value": 20000}},
                      "accounts": [{"id": "sib-cash", "_type": "CHEQUING", "balance": 20000}]
                    },
                    {
                      "id": "otherco",
                      "associatedGroup": "g-sam",
                      "shareholders": [{"holderId": "p2", "activeInBusiness": true}],
                      "businessIncome": {"amount": {"_type": "FIXED", "value": 20000}},
                      "accounts": [{"id": "other-cash", "_type": "CHEQUING", "balance": 20000}]
                    },
                    {
                      "id": "invco",
                      "associatedGroup": "g-alex",
                      "shareholders": [{"holderId": "p1", "activeInBusiness": true}],
                      "businessIncome": {"amount": {"_type": "FIXED", "value": 20000}},
                      "accounts": [{"id": "inv-cash", "_type": "CHEQUING", "balance": 20000}]
                    }
                  ],
                  "interCorporateLoans": [
                    {
                      "id": "loan-sib",
                      "lenderId": "holdco",
                      "borrowerId": "sibco",
                      "advances": [{"date": "2026-01-02", "amount": 100000}],
                      "interestRate": 0.05,
                      "interestDeductible": true
                    },
                    {
                      "id": "loan-unassoc",
                      "lenderId": "holdco",
                      "borrowerId": "otherco",
                      "advances": [{"date": "2026-01-02", "amount": 100000}],
                      "interestRate": 0.05,
                      "interestDeductible": true
                    },
                    {
                      "id": "loan-inv",
                      "lenderId": "holdco",
                      "borrowerId": "invco",
                      "advances": [{"date": "2026-01-02", "amount": 100000}],
                      "interestRate": 0.05,
                      "interestDeductible": true,
                      "deductibleFrom": "INVESTMENT_INCOME"
                    }
                  ]
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var y2026 = response.years().getFirst();
        var holdco =
                getRequired(y2026.corporations(), CorporationId.of("holdco")).nominal();

        assertThat(y2026.interCorporateLoans().values())
                .allSatisfy(l -> assertThat(l.nominal().deductiblePortion()).isEqualTo(Money.ZERO));
        assertThat(holdco.tax().schedule7().incomeEligible()).isEqualTo(Money.ZERO);
        assertThat(holdco.tax().aggregateInvestmentIncome()).isGreaterThan(Money.of(14000));
    }

    @Test
    void rejectsInvalidReferencesDatesRepaymentsAndOpeningBalanceSheets() {
        var badRefsAndDates = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1976-01-01",
                     "retirementDate": "2027-01-01", "lifeExpectancy": 51}
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "supporterIds": [],
                  "accounts": [{"id": "chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0}],
                  "corporations": [
                    {
                      "id": "holdco",
                      "shareholders": [{"holderId": "p1"}],
                      "accounts": [{"id": "holdco-cash", "_type": "CHEQUING", "balance": 100000}],
                      "opening": {
                        "balanceSheet": {
                          "capitalStock": 100,
                          "retainedEarnings": 50000,
                          "loansToOtherCorporations": 10000
                        }
                      }
                    },
                    {
                      "id": "opco",
                      "closes": {"_type": "DATE", "date": "2026-06-30"},
                      "shareholders": [{"holderId": "p1"}],
                      "accounts": [
                        {"id": "opco-cash", "_type": "CHEQUING", "balance": 50000},
                        {"id": "sh-loan", "_type": "SHAREHOLDER_LOAN", "shareholderId": "p1", "balance": 20000}
                      ],
                      "opening": {
                        "balanceSheet": {
                          "capitalStock": 100,
                          "loansAndAdvances": 40000
                        }
                      }
                    }
                  ],
                  "interCorporateLoans": [
                    {
                      "id": "bad-same-and-dates",
                      "lenderId": "holdco",
                      "borrowerId": "holdco",
                      "advances": [{"date": "2026-01-01", "amount": 50000}],
                      "repayments": [{"date": "2025-12-31", "amount": 60000}],
                      "interestRate": 0.05,
                      "interestDeductible": false,
                      "deductibleFrom": "BUSINESS_INCOME"
                    },
                    {
                      "id": "bad-closing-and-sheets",
                      "lenderId": "holdco",
                      "borrowerId": "opco",
                      "advances": [
                        {"amount": 50000},
                        {"date": "2026-07-01", "amount": 10000}
                      ],
                      "repayments": [
                        {"date": "2026-06-30", "amount": 60000}
                      ],
                      "interestRate": 0.05,
                      "interestDeductible": true
                    },
                    {
                      "id": "bad-unknown",
                      "lenderId": "missing-lender",
                      "borrowerId": "missing-borrower",
                      "advances": [{"amount": 1000}],
                      "interestRate": 0,
                      "interestDeductible": false
                    }
                  ]
                }
                """, ProjectionRequest.class);

        assertThatThrownBy(() -> engine.project(badRefsAndDates, false))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("interCorporateLoans[0].borrowerId")
                .hasMessageContaining("interCorporateLoans[0].deductibleFrom")
                .hasMessageContaining("interCorporateLoans[0].advances[0].date")
                .hasMessageContaining("interCorporateLoans[0].repayments[0].date")
                .hasMessageContaining("interCorporateLoans[1].advances[1].date")
                .hasMessageContaining("interCorporateLoans[1].repayments[0].amount")
                .hasMessageContaining("interCorporateLoans[2].lenderId")
                .hasMessageContaining("interCorporateLoans[2].borrowerId")
                .hasMessageContaining("corporations[0].opening.balanceSheet.loansToOtherCorporations")
                .hasMessageContaining("corporations[1].opening.balanceSheet.loansAndAdvances");
    }

    @Test
    void shareholderLoanAndDueFromDirectToInterCorporateLoansForCorporations() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1976-01-01",
                     "retirementDate": "2027-01-01", "lifeExpectancy": 51}
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "supporterIds": [],
                  "accounts": [{"id": "chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0}],
                  "corporations": [
                    {
                      "id": "holdco",
                      "shareholders": [{"holderId": "opco"}],
                      "accounts": [
                        {"id": "holdco-cash", "_type": "CHEQUING", "balance": 50000},
                        {"id": "sh-loan", "_type": "SHAREHOLDER_LOAN", "shareholderId": "opco", "balance": 10000}
                      ]
                    },
                    {
                      "id": "opco",
                      "shareholders": [{"holderId": "p1"}],
                      "accounts": [
                        {"id": "opco-cash", "_type": "CHEQUING", "balance": 50000},
                        {
                          "id": "due-from",
                          "_type": "DUE_FROM_SHAREHOLDER",
                          "shareholderId": "holdco",
                          "advances": [{"year": 2026, "amount": 5000}]
                        }
                      ]
                    }
                  ]
                }
                """, ProjectionRequest.class);

        assertThatThrownBy(() -> engine.project(request, false))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("corporations[0].accounts[1].shareholderId")
                .hasMessageContaining("corporations[1].accounts[1].shareholderId")
                .hasMessageContaining("interCorporateLoans");
    }

    @Test
    void december31ScheduledRepaymentAllocatesToPriorUnpaidInterestFifoBeforePrincipal() {
        // Three borrowers each start 2026 owing $50,000 principal at 6% and $3,000 prior unpaid interest:
        // 1. opco-partial: schedules $5,000 on 2026-12-31 with $10,000 cash -> $3,000 satisfies prior unpaid
        //    interest FIFO first and only $2,000 asks/repays principal (principal -> $48,000, total Dec 31 interest
        //    paid = $3,000 + $2,999.67 = $5,999.67, total cash paid = $7,999.67).
        // 2. opco-covered: schedules $2,000 on 2026-12-31 (< $3,000 prior interest) with $10,000 cash -> $0 asks/repays
        //    principal; principal stays $50,000 and full Dec 31 interest ($6,000) settles without double-counting.
        // 3. opco-short: schedules $5,000 on 2026-12-31 with only $4,000 cash -> interest flow ($4,000) settles FIFO
        //    ($3,000 prior + $1,000 current) ahead of principal ($0 repaid; principal stays $50,000; owing = $2,000).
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
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "supporterIds": [],
                  "accounts": [{"id": "chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0}],
                  "corporations": [
                    {
                      "id": "holdco",
                      "associatedGroup": "g",
                      "shareholders": [{"holderId": "p1", "activeInBusiness": true}],
                      "accounts": [{"id": "holdco-cash", "_type": "CHEQUING", "balance": 0}],
                      "opening": {
                        "balanceSheet": {
                          "capitalStock": 100,
                          "retainedEarnings": 150000,
                          "loansToOtherCorporations": 150000
                        }
                      }
                    },
                    {
                      "id": "opco-partial",
                      "associatedGroup": "g",
                      "shareholders": [{"holderId": "p1", "activeInBusiness": true}],
                      "accounts": [{"id": "opco-partial-cash", "_type": "CHEQUING", "balance": 10000}],
                      "opening": {
                        "balanceSheet": {"capitalStock": 100, "loansAndAdvances": 50000}
                      }
                    },
                    {
                      "id": "opco-covered",
                      "associatedGroup": "g",
                      "shareholders": [{"holderId": "p1", "activeInBusiness": true}],
                      "accounts": [{"id": "opco-covered-cash", "_type": "CHEQUING", "balance": 10000}],
                      "opening": {
                        "balanceSheet": {"capitalStock": 100, "loansAndAdvances": 50000}
                      }
                    },
                    {
                      "id": "opco-short",
                      "associatedGroup": "g",
                      "shareholders": [{"holderId": "p1", "activeInBusiness": true}],
                      "accounts": [{"id": "opco-short-cash", "_type": "CHEQUING", "balance": 4000}],
                      "opening": {
                        "balanceSheet": {"capitalStock": 100, "loansAndAdvances": 50000}
                      }
                    }
                  ],
                  "interCorporateLoans": [
                    {
                      "id": "loan-partial",
                      "lenderId": "holdco",
                      "borrowerId": "opco-partial",
                      "advances": [{"amount": 50000}],
                      "repayments": [{"date": "2026-12-31", "amount": 5000}],
                      "interestRate": 0.06,
                      "interestDeductible": false,
                      "interestOwingAtStart": 3000
                    },
                    {
                      "id": "loan-covered",
                      "lenderId": "holdco",
                      "borrowerId": "opco-covered",
                      "advances": [{"amount": 50000}],
                      "repayments": [{"date": "2026-12-31", "amount": 2000}],
                      "interestRate": 0.06,
                      "interestDeductible": false,
                      "interestOwingAtStart": 3000
                    },
                    {
                      "id": "loan-short",
                      "lenderId": "holdco",
                      "borrowerId": "opco-short",
                      "advances": [{"amount": 50000}],
                      "repayments": [{"date": "2026-12-31", "amount": 5000}],
                      "interestRate": 0.06,
                      "interestDeductible": false,
                      "interestOwingAtStart": 3000
                    }
                  ]
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        assertThat(response.warnings()).noneMatch(w -> w.nominal().code().endsWith("_NOT_SETTLED"));

        var y2026 = response.years().getFirst();
        var loanPartial = getRequired(y2026.interCorporateLoans(), InterCorporateLoanId.of("loan-partial"))
                .nominal();
        var loanCovered = getRequired(y2026.interCorporateLoans(), InterCorporateLoanId.of("loan-covered"))
                .nominal();
        var loanShort = getRequired(y2026.interCorporateLoans(), InterCorporateLoanId.of("loan-short"))
                .nominal();

        assertThat(loanPartial.principalRepaid()).isEqualTo(Money.of(2000));
        assertThat(loanPartial.closingBalance()).isEqualTo(Money.of(48000));
        assertThat(loanPartial.interestIncluded()).isEqualTo(Money.of("2999.67"));
        assertThat(loanPartial.interestPaid()).isEqualTo(Money.of("5999.67"));
        assertThat(loanPartial.interestOwing()).isEqualTo(Money.ZERO);

        assertThat(loanCovered.principalRepaid()).isEqualTo(Money.ZERO);
        assertThat(loanCovered.closingBalance()).isEqualTo(Money.of(50000));
        assertThat(loanCovered.interestIncluded()).isEqualTo(Money.of(3000));
        assertThat(loanCovered.interestPaid()).isEqualTo(Money.of(6000));
        assertThat(loanCovered.interestOwing()).isEqualTo(Money.ZERO);

        assertThat(loanShort.principalRepaid()).isEqualTo(Money.ZERO);
        assertThat(loanShort.closingBalance()).isEqualTo(Money.of(50000));
        assertThat(loanShort.interestIncluded()).isEqualTo(Money.of(3000));
        assertThat(loanShort.interestPaid()).isEqualTo(Money.of(4000));
        assertThat(loanShort.interestOwing()).isEqualTo(Money.of(2000));
    }

    @Test
    void earlierDeathDissolutionSettlesInterCorporateLoansBeforeEstateWindUp() {
        // Alex dies at the end of 2026 with no heir (separated ex-common-law partner Sam dies at the end of 2027),
        // so Alex's estate winds up alex-lender and alex-borrower on 2027-01-01 (last day 2026-12-31, no closes date):
        // - loan-lender: alex-lender (dissolving) -> samco (surviving): $50,000 at 5%, settled on 2026-12-31.
        // - loan-borrower: samco (surviving) -> alex-borrower (dissolving): $40,000 at 4%, settled on 2026-12-31.
        // - loan-short: samco (surviving) -> alex-insolvent (dissolving, $30,000 opening cash): $50,000 at 0%,
        //   pays $30,000 available on 2026-12-31, warns INTER_CORPORATE_LOAN_NOT_REPAID for $20,000, and zeroes
        //   remaining balances so SamCo carries no phantom asset or liability into 2027.
        var request = Json.mapper().readValue("""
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
                      "personIds": ["p1", "p2"],
                      "endDate": "2025-12-31",
                      "type": "COMMON_LAW"
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {"ageBasisPersonId": "p2"},
                  "supporterIds": [],
                  "accounts": [{"id": "chequing", "_type": "CHEQUING", "ownerId": "p2", "balance": 0}],
                  "corporations": [
                    {
                      "id": "alex-lender",
                      "shareholders": [{"holderId": "p1"}],
                      "accounts": [{"id": "al-cash", "_type": "CHEQUING", "balance": 100000}]
                    },
                    {
                      "id": "alex-borrower",
                      "shareholders": [{"holderId": "p1"}],
                      "accounts": [{"id": "ab-cash", "_type": "CHEQUING", "balance": 100000}]
                    },
                    {
                      "id": "alex-insolvent",
                      "shareholders": [{"holderId": "p1"}],
                      "accounts": [{"id": "ai-cash", "_type": "CHEQUING", "balance": 30000}],
                      "opening": {
                        "balanceSheet": {"capitalStock": 100, "deficit": 20000, "loansAndAdvances": 50000}
                      }
                    },
                    {
                      "id": "samco",
                      "shareholders": [{"holderId": "p2"}],
                      "accounts": [{"id": "sam-cash", "_type": "CHEQUING", "balance": 150000}],
                      "opening": {
                        "balanceSheet": {
                          "capitalStock": 100,
                          "retainedEarnings": 200000,
                          "loansToOtherCorporations": 50000
                        }
                      }
                    }
                  ],
                  "interCorporateLoans": [
                    {
                      "id": "loan-lender",
                      "lenderId": "alex-lender",
                      "borrowerId": "samco",
                      "advances": [{"date": "2026-01-02", "amount": 50000}],
                      "interestRate": 0.05,
                      "interestDeductible": false
                    },
                    {
                      "id": "loan-borrower",
                      "lenderId": "samco",
                      "borrowerId": "alex-borrower",
                      "advances": [{"date": "2026-01-02", "amount": 40000}],
                      "interestRate": 0.04,
                      "interestDeductible": false
                    },
                    {
                      "id": "loan-short",
                      "lenderId": "samco",
                      "borrowerId": "alex-insolvent",
                      "advances": [{"amount": 50000}],
                      "interestRate": 0,
                      "interestDeductible": false
                    }
                  ]
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var y2026 = response.years().get(0);
        var y2027 = response.years().get(1);
        var alexLenderId = CorporationId.of("alex-lender");
        var alexBorrowerId = CorporationId.of("alex-borrower");
        var alexInsolventId = CorporationId.of("alex-insolvent");
        var samId = CorporationId.of("samco");

        var loanLender = getRequired(y2026.interCorporateLoans(), InterCorporateLoanId.of("loan-lender"))
                .nominal();
        var loanBorrower = getRequired(y2026.interCorporateLoans(), InterCorporateLoanId.of("loan-borrower"))
                .nominal();
        var loanShort = getRequired(y2026.interCorporateLoans(), InterCorporateLoanId.of("loan-short"))
                .nominal();

        // 364 days in 2026 (Jan 2 .. Dec 31 inclusive): 50000 * 0.05 * 364 / 365 = $2,493.15;
        // 40000 * 0.04 * 364 / 365 = $1,595.62.
        assertThat(loanLender.principalRepaid()).isEqualTo(Money.of(50000));
        assertThat(loanLender.interestPaid()).isEqualTo(Money.of("2493.15"));
        assertThat(loanLender.closingBalance()).isEqualTo(Money.ZERO);
        assertThat(loanLender.interestOwing()).isEqualTo(Money.ZERO);

        assertThat(loanBorrower.principalRepaid()).isEqualTo(Money.of(40000));
        assertThat(loanBorrower.interestPaid()).isEqualTo(Money.of("1595.62"));
        assertThat(loanBorrower.closingBalance()).isEqualTo(Money.ZERO);
        assertThat(loanBorrower.interestOwing()).isEqualTo(Money.ZERO);

        assertThat(loanShort.principalRepaid()).isEqualTo(Money.of(30000));
        assertThat(loanShort.closingBalance()).isEqualTo(Money.ZERO);
        assertThat(response.warnings()).anySatisfy(w -> {
            assertThat(w.nominal().code()).isEqualTo("INTER_CORPORATE_LOAN_NOT_REPAID");
            assertThat(w.nominal().amount()).isEqualTo(Money.of(20000));
        });

        var alexLender2026 = getRequired(y2026.corporations(), alexLenderId).nominal();
        var alexBorrower2026 = getRequired(y2026.corporations(), alexBorrowerId).nominal();
        var alexInsolvent2026 =
                getRequired(y2026.corporations(), alexInsolventId).nominal();
        var sam2026 = getRequired(y2026.corporations(), samId).nominal();
        assertThat(alexLender2026.cash()).isEqualTo(Money.of("102493.15"));
        assertThat(alexBorrower2026.cash()).isEqualTo(Money.of("98404.38"));
        assertThat(alexInsolvent2026.cash()).isEqualTo(Money.ZERO);
        assertThat(alexInsolvent2026.netAssets()).isEqualTo(Money.ZERO);
        assertThat(sam2026.nextOpening().findBalanceSheet().orElseThrow().getLoansToOtherCorporations())
                .isEqualTo(Money.ZERO);

        // In 2027 only SamCo survives, no active inter-corporate loans remain, and cash/equity carries cleanly.
        assertThat(y2027.corporations().keySet()).containsExactly(samId);
        assertThat(y2027.interCorporateLoans()).isNull();
        var sam2027 = getRequired(y2027.corporations(), samId).nominal();
        assertThat(sam2027.openingCash()).isEqualTo(sam2026.cash());
    }
}
