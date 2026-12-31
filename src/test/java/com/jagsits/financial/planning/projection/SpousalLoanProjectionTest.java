package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.SpousalLoanId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Projection integration tests for direct spousal prescribed-rate loans (ITA s. 74.5(2)), including validation,
 * rate/payment disqualification rules, pre-start balances, mid-year repayments, mixed gift/loan accounts, and indirect
 * trust transfers (s. 74.5(9)).
 */
class SpousalLoanProjectionTest implements WithAssertions {

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();

    private static final PersonId ALEX = PersonId.of("p1");
    private static final PersonId SAM = PersonId.of("p2");
    private static final SpousalLoanId LOAN = SpousalLoanId.of("loan-1");
    private static final TrustId TRUST = TrustId.of("family-trust");

    @Test
    void rejectsInvalidSpousalLoanDefinitions() {
        var badPeopleAndAccounts = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1986-01-01",
                     "retirementDate": "2026-01-01", "lifeExpectancy": 41}
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 100000,
                     "annualReturnRate": 0, "cashFlowAccount": true},
                    {"id": "tfsa", "name": "TFSA", "_type": "TFSA", "ownerId": "p1",
                     "holdings": {"_type": "SUMMARY", "balance": 0, "adjustedCostBase": 0, "annualReturnRate": 0}}
                  ],
                  "spousalLoans": [
                    {
                      "id": "bad",
                      "name": "Bad loan",
                      "lenderId": "p1",
                      "borrowerId": "p1",
                      "date": "2005-12-31",
                      "amount": 100000,
                      "fromAccountId": "missing-from",
                      "toAccountId": "tfsa",
                      "interestFromAccountId": "missing-interest",
                      "lenderToAccountId": "tfsa",
                      "interestRate": 0.03,
                      "missedInterestYears": [2004],
                      "repayments": [
                        {"date": "2025-12-31", "amount": 200000, "fromAccountId": "missing-repay"}
                      ]
                    }
                  ],
                  "supporterIds": []
                }
                """, ProjectionRequest.class);

        assertThatThrownBy(() -> engine.project(badPeopleAndAccounts, false))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("spousalLoans[0].borrowerId")
                .hasMessageContaining("spousalLoans[0].date")
                .hasMessageContaining("spousalLoans[0].fromAccountId")
                .hasMessageContaining("spousalLoans[0].toAccountId")
                .hasMessageContaining("spousalLoans[0].interestFromAccountId")
                .hasMessageContaining("spousalLoans[0].lenderToAccountId")
                .hasMessageContaining("spousalLoans[0].missedInterestYears")
                .hasMessageContaining("spousalLoans[0].repayments");

        // Wrong owner / registered / same-account checks across principal and interest accounts (MUST #3):
        var wrongOwnersAndRegistered = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1986-01-01",
                     "retirementDate": "2026-01-01", "lifeExpectancy": 41},
                    {"_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1986-01-01",
                     "retirementDate": "2026-01-01", "lifeExpectancy": 41}
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 100000,
                     "annualReturnRate": 0, "cashFlowAccount": true},
                    {"id": "sam-chequing", "name": "Sam chequing", "_type": "CHEQUING", "ownerId": "p2",
                     "balance": 20000, "annualReturnRate": 0},
                    {"id": "sam-broker", "name": "Sam broker", "_type": "NON_REGISTERED", "ownerId": "p2",
                     "holdings": {"_type": "SUMMARY", "balance": 0, "adjustedCostBase": 0,
                      "annualReturnRate": 0.05, "yields": {"interestRate": 0.05}}},
                    {"id": "sam-tfsa", "name": "Sam TFSA", "_type": "TFSA", "ownerId": "p2",
                     "holdings": {"_type": "SUMMARY", "balance": 0, "adjustedCostBase": 0, "annualReturnRate": 0}},
                    {"id": "joint-cash", "name": "Joint cash", "_type": "CHEQUING", "ownerId": "p1",
                     "coOwnerId": "p2", "ownerShare": 0.5, "balance": 10000, "annualReturnRate": 0}
                  ],
                  "spousalLoans": [
                    {
                      "id": "wrong-owners",
                      "lenderId": "p1",
                      "borrowerId": "p2",
                      "date": "2026-01-01",
                      "amount": 100000,
                      "fromAccountId": "sam-chequing",
                      "toAccountId": "sam-broker",
                      "interestFromAccountId": "chequing",
                      "lenderToAccountId": "sam-chequing",
                      "interestRate": 0.03,
                      "repayments": [
                        {"date": "2026-06-01", "amount": 10000, "fromAccountId": "chequing"}
                      ]
                    },
                    {
                      "id": "registered-and-clash",
                      "lenderId": "p1",
                      "borrowerId": "p2",
                      "date": "2026-01-01",
                      "amount": 100000,
                      "fromAccountId": "chequing",
                      "toAccountId": "sam-broker",
                      "interestFromAccountId": "joint-cash",
                      "lenderToAccountId": "joint-cash",
                      "interestRate": 0.03,
                      "repayments": [
                        {"date": "2026-06-01", "amount": 10000, "fromAccountId": "sam-tfsa"}
                      ]
                    }
                  ],
                  "relationships": [{"_type": "UNION", "personIds": ["p1", "p2"]}],
                  "supporterIds": []
                }
                """, ProjectionRequest.class);

        assertThatThrownBy(() -> engine.project(wrongOwnersAndRegistered, false))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("spousalLoans[0].fromAccountId")
                .hasMessageContaining("spousalLoans[0].interestFromAccountId")
                .hasMessageContaining("spousalLoans[0].lenderToAccountId")
                .hasMessageContaining("spousalLoans[0].repayments[0].fromAccountId")
                .hasMessageContaining("spousalLoans[1].interestFromAccountId")
                .hasMessageContaining("spousalLoans[1].repayments[0].fromAccountId");
    }

    @Test
    void belowPrescribedRateWithoutArmsLengthAttributesIncomeAndDeductionToLender() {
        var request = basePlan("""
                "spousalLoans": [
                  {
                    "id": "loan-1",
                    "lenderId": "p1",
                    "borrowerId": "p2",
                    "date": "2026-01-01",
                    "amount": 100000,
                    "fromAccountId": "chequing",
                    "toAccountId": "sam-broker",
                    "interestFromAccountId": "sam-chequing",
                    "lenderToAccountId": "chequing",
                    "interestRate": 0.02
                  }
                ]
                """);

        var year2026 = engine.project(request, false).years().getFirst();
        var loanYear = getRequired(year2026.household().spousalLoans(), LOAN).nominal();
        var alexTax = getRequired(year2026.household().taxes(), ALEX).nominal();
        var samTax = getRequired(year2026.household().taxes(), SAM).nominal();

        assertThat(loanYear.qualifies()).isFalse();
        assertThat(loanYear.interestRate()).isEqualByComparingTo(Rate.of("0.02"));
        assertThat(loanYear.prescribedRate()).isEqualByComparingTo(Rate.of("0.03"));
        assertThat(loanYear.interestPaid()).isEqualTo(Money.of(2000));
        assertThat(loanYear.interestIncluded()).isEqualTo(Money.of(2000));
        assertThat(loanYear.interestDeductible()).isEqualTo(Money.ZERO);
        // 5% interest on $100,000 ($5,000) attributed to Alex, plus $2,000 loan interest, less $2,000 attributed
        // carrying charge deduction.
        assertThat(alexTax.income().interestAndInvestmentIncome()).isEqualTo(Money.of(7000));
        assertThat(alexTax.carryingCharges()).isEqualTo(Money.of(2000));
        assertThat(samTax.income().interestAndInvestmentIncome()).isEqualTo(Money.ZERO);
        assertThat(samTax.carryingCharges()).isEqualTo(Money.ZERO);
    }

    @Test
    void armsLengthRateBelowPrescribedQualifiesUnderSubsection74Point5_2_a_ii() {
        var request = basePlan("""
                "spousalLoans": [
                  {
                    "id": "loan-1",
                    "lenderId": "p1",
                    "borrowerId": "p2",
                    "date": "2026-01-01",
                    "amount": 100000,
                    "fromAccountId": "chequing",
                    "toAccountId": "sam-broker",
                    "interestFromAccountId": "sam-chequing",
                    "lenderToAccountId": "chequing",
                    "interestRate": 0.02,
                    "interestAtArmsLength": true
                  }
                ]
                """);

        var year2026 = engine.project(request, false).years().getFirst();
        var loanYear = getRequired(year2026.household().spousalLoans(), LOAN).nominal();
        var alexTax = getRequired(year2026.household().taxes(), ALEX).nominal();
        var samTax = getRequired(year2026.household().taxes(), SAM).nominal();

        assertThat(loanYear.qualifies()).isTrue();
        assertThat(loanYear.interestDeductible()).isEqualTo(Money.of(2000));
        assertThat(alexTax.income().interestAndInvestmentIncome()).isEqualTo(Money.of(2000));
        assertThat(alexTax.carryingCharges()).isEqualTo(Money.ZERO);
        assertThat(samTax.income().interestAndInvestmentIncome()).isEqualTo(Money.of(5000));
        assertThat(samTax.carryingCharges()).isEqualTo(Money.of(2000));
    }

    @Test
    void preStartLoanSeedsOpeningBalancesAndHonoursPreStartMissedInterestTaint() {
        var preStartPlanTemplate = """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1986-01-01",
                     "retirementDate": "2026-01-01", "lifeExpectancy": 40},
                    {"_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1986-01-01",
                     "retirementDate": "2026-01-01", "lifeExpectancy": 40}
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 10000,
                     "annualReturnRate": 0, "cashFlowAccount": true},
                    {"id": "sam-chequing", "name": "Sam chequing", "_type": "CHEQUING", "ownerId": "p2",
                     "balance": 20000, "annualReturnRate": 0},
                    {"id": "sam-broker", "name": "Sam broker", "_type": "NON_REGISTERED", "ownerId": "p2",
                     "holdings": {"_type": "SUMMARY", "balance": 100000, "adjustedCostBase": 100000,
                      "annualReturnRate": 0.05, "yields": {"interestRate": 0.05}}}
                  ],
                  "spousalLoans": [
                    {
                      "id": "loan-1",
                      "lenderId": "p1",
                      "borrowerId": "p2",
                      "date": "2024-01-01",
                      "amount": 100000,
                      "toAccountId": "sam-broker",
                      "interestFromAccountId": "sam-chequing",
                      "lenderToAccountId": "chequing",
                      "interestRate": 0.06%s
                    }
                  ],
                  "relationships": [{"_type": "UNION", "personIds": ["p1", "p2"]}],
                  "supporterIds": []
                }
                """;
        // 2024 Q1 prescribed rate was 6%.
        var clean = Json.mapper().readValue(preStartPlanTemplate.formatted(""), ProjectionRequest.class);
        var cleanYear = engine.project(clean, false).years().getFirst();
        var cleanLoan = getRequired(cleanYear.household().spousalLoans(), LOAN).nominal();
        assertThat(cleanLoan.openingBalance()).isEqualTo(Money.of(100000));
        assertThat(cleanLoan.principalAdvanced()).isEqualTo(Money.ZERO);
        assertThat(cleanLoan.prescribedRate()).isEqualByComparingTo(Rate.of("0.06"));
        assertThat(cleanLoan.qualifies()).isTrue();
        assertThat(getRequired(cleanYear.household().taxes(), SAM)
                        .nominal()
                        .income()
                        .interestAndInvestmentIncome())
                .isEqualTo(Money.of(5000));

        // Missed interest in 2025 permanently disqualifies 2026 under s. 74.5(2)(c) even though 2026 interest is paid.
        var tainted = Json.mapper()
                .readValue(
                        preStartPlanTemplate.formatted(", \"missedInterestYears\": [2025]"), ProjectionRequest.class);
        var taintedYear = engine.project(tainted, false).years().getFirst();
        var taintedLoan =
                getRequired(taintedYear.household().spousalLoans(), LOAN).nominal();
        assertThat(taintedLoan.qualifies()).isFalse();
        assertThat(taintedLoan.interestPaid()).isEqualTo(Money.of(6000));
        assertThat(taintedLoan.interestDeductible()).isEqualTo(Money.ZERO);
        assertThat(getRequired(taintedYear.household().taxes(), ALEX)
                        .nominal()
                        .income()
                        .interestAndInvestmentIncome())
                .isEqualTo(Money.of(11000));
        assertThat(getRequired(taintedYear.household().taxes(), ALEX).nominal().carryingCharges())
                .isEqualTo(Money.of(6000));
    }

    @Test
    void midYearRepaymentInLeapYearAccruesExactSimpleDailyInterest() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2028-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1986-01-01",
                     "retirementDate": "2028-12-31", "lifeExpectancy": 42},
                    {"_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1986-01-01",
                     "retirementDate": "2028-12-31", "lifeExpectancy": 42}
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 100000,
                     "annualReturnRate": 0, "cashFlowAccount": true},
                    {"id": "sam-chequing", "name": "Sam chequing", "_type": "CHEQUING", "ownerId": "p2",
                     "balance": 60000, "annualReturnRate": 0},
                    {"id": "sam-broker", "name": "Sam broker", "_type": "NON_REGISTERED", "ownerId": "p2",
                     "holdings": {"_type": "SUMMARY", "balance": 0, "adjustedCostBase": 0,
                      "annualReturnRate": 0.05, "yields": {"interestRate": 0.05}}}
                  ],
                  "spousalLoans": [
                    {
                      "id": "loan-1",
                      "lenderId": "p1",
                      "borrowerId": "p2",
                      "date": "2028-01-01",
                      "amount": 100000,
                      "fromAccountId": "chequing",
                      "toAccountId": "sam-broker",
                      "interestFromAccountId": "sam-chequing",
                      "lenderToAccountId": "chequing",
                      "interestRate": 0.03,
                      "repayments": [
                        {"date": "2028-07-02", "amount": 50000, "fromAccountId": "sam-chequing"}
                      ]
                    }
                  ],
                  "relationships": [{"_type": "UNION", "personIds": ["p1", "p2"]}],
                  "supporterIds": []
                }
                """, ProjectionRequest.class);

        var year2028 = engine.project(request, false).years().getFirst();
        var loanYear = getRequired(year2028.household().spousalLoans(), LOAN).nominal();
        // 2028 has 366 days: Jan 1..Jul 1 (183 days) @ $100,000 + Jul 2..Dec 31 (183 days) @ $50,000 = $2,250.00.
        assertThat(loanYear.principalAdvanced()).isEqualTo(Money.of(100000));
        assertThat(loanYear.principalRepaid()).isEqualTo(Money.of(50000));
        assertThat(loanYear.closingBalance()).isEqualTo(Money.of(50000));
        assertThat(loanYear.interestPaid()).isEqualTo(Money.of(2250));
        assertThat(loanYear.interestDeductible()).isEqualTo(Money.of(2250));
        assertThat(loanYear.qualifies()).isTrue();
    }

    @Test
    void unpaidInterestShortfallWarnsAndPermanentlyTaintsFutureYears() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1986-01-01",
                     "retirementDate": "2026-01-01", "lifeExpectancy": 41},
                    {"_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1986-01-01",
                     "retirementDate": "2026-01-01", "lifeExpectancy": 41}
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "transfers": [
                      {"id": "fund-2027", "amount": {"_type": "FIXED", "value": 5000}, "frequency": "SINGLE",
                       "starts": {"_type": "DATE", "date": "2027-01-01"},
                       "fromAccountId": "sam-reserve", "toAccountId": "sam-chequing"}
                    ]
                  },
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 100000,
                     "annualReturnRate": 0, "cashFlowAccount": true},
                    {"id": "sam-chequing", "name": "Sam chequing", "_type": "CHEQUING", "ownerId": "p2",
                     "balance": 1000, "annualReturnRate": 0},
                    {"id": "sam-reserve", "name": "Sam reserve", "_type": "CHEQUING", "ownerId": "p2",
                     "balance": 5000, "annualReturnRate": 0},
                    {"id": "sam-broker", "name": "Sam broker", "_type": "NON_REGISTERED", "ownerId": "p2",
                     "holdings": {"_type": "SUMMARY", "balance": 0, "adjustedCostBase": 0,
                      "annualReturnRate": 0.05, "yields": {"interestRate": 0.05}}}
                  ],
                  "drawdown": {"sources": [{"_type": "ACCOUNT", "accountId": "sam-chequing"}]},
                  "spousalLoans": [
                    {
                      "id": "loan-1",
                      "lenderId": "p1",
                      "borrowerId": "p2",
                      "date": "2026-01-01",
                      "amount": 100000,
                      "fromAccountId": "chequing",
                      "toAccountId": "sam-broker",
                      "interestFromAccountId": "sam-chequing",
                      "lenderToAccountId": "chequing",
                      "interestRate": 0.03
                    }
                  ],
                  "relationships": [{"_type": "UNION", "personIds": ["p1", "p2"]}],
                  "supporterIds": []
                }
                """, ProjectionRequest.class);

        var response = engine.project(request, false);
        var year2026 = response.years().get(0);
        var year2027 = response.years().get(1);
        var loan2026 = getRequired(year2026.household().spousalLoans(), LOAN).nominal();
        var loan2027 = getRequired(year2027.household().spousalLoans(), LOAN).nominal();

        assertThat(loan2026.qualifies()).isFalse();
        assertThat(loan2026.interestPaid()).isEqualTo(Money.of(1000));
        assertThat(loan2026.interestIncluded()).isEqualTo(Money.of(1000));
        assertThat(loan2026.interestDeductible()).isEqualTo(Money.ZERO);
        assertThat(response.warnings()).anySatisfy(w -> {
            assertThat(w.nominal().code()).isEqualTo("SPOUSAL_LOAN_INTEREST_UNPAID");
            assertThat(w.nominal().year()).isEqualTo(java.time.Year.of(2026));
            assertThat(w.nominal().amount()).isEqualTo(Money.of(2000));
            assertThat(w.nominal().message()).doesNotContain("$").doesNotContain("2,000");
        });
        // Even in 2027 when $3,000 interest IS paid in full, 2026's shortfall permanently taints s. 74.5(2)(c):
        assertThat(loan2027.interestPaid()).isEqualTo(Money.of(3000));
        assertThat(loan2027.qualifies()).isFalse();
        assertThat(loan2027.interestDeductible()).isEqualTo(Money.ZERO);
        assertThat(getRequired(year2026.household().taxes(), ALEX)
                        .nominal()
                        .income()
                        .interestAndInvestmentIncome())
                .isEqualTo(Money.of(6000));
    }

    @Test
    void mixedGiftAndQualifyingLoanAttributesOnlyGiftShareAndLowersHighEarnerTax() {
        // $100,000 qualifying loan + $50,000 gift + $50,000 Sam's own = $200,000 in sam-broker (50% loan, 25% gift,
        // 25% own). Compare qualifying loan against disqualified loan with Alex earning $150,000 salary.
        String template = """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1986-01-01",
                     "retirementDate": "2028-12-31", "lifeExpectancy": 42},
                    {"_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1986-01-01",
                     "retirementDate": "2028-12-31", "lifeExpectancy": 42}
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "incomes": [
                    {"_type": "SALARY", "id": "sal", "personId": "p1",
                     "amount": {"_type": "FIXED", "value": 150000}, "frequency": "YEARLY"}
                  ],
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "transfers": [
                      {"id": "gift", "amount": {"_type": "FIXED", "value": 50000}, "frequency": "SINGLE",
                       "starts": {"_type": "DATE", "date": "2026-01-01"},
                       "fromAccountId": "chequing", "toAccountId": "sam-broker"},
                      {"id": "sam-sells", "amount": {"_type": "FIXED", "value": 110000}, "frequency": "SINGLE",
                       "starts": {"_type": "DATE", "date": "2027-01-01"},
                       "fromAccountId": "sam-broker", "toAccountId": "sam-chequing"}
                    ]
                  },
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 200000,
                     "annualReturnRate": 0, "cashFlowAccount": true},
                    {"id": "sam-chequing", "name": "Sam chequing", "_type": "CHEQUING", "ownerId": "p2",
                     "balance": 50000, "annualReturnRate": 0},
                    {"id": "sam-broker", "name": "Sam broker", "_type": "NON_REGISTERED", "ownerId": "p2",
                     "holdings": {"_type": "LISTED", "investments": [
                       {"id": "sam-eq", "name": "ETF", "security": "XEQT", "balance": 50000, "adjustedCostBase": 50000,
                        "annualReturnRate": 0.10, "yields": {"interestRate": 0.05}}
                     ]}}
                  ],
                  "spousalLoans": [
                    {
                      "id": "loan-1",
                      "lenderId": "p1",
                      "borrowerId": "p2",
                      "date": "2026-01-01",
                      "amount": 100000,
                      "fromAccountId": "chequing",
                      "toAccountId": "sam-broker",
                      "interestFromAccountId": "sam-chequing",
                      "lenderToAccountId": "chequing",
                      "interestRate": 0.03,
                      "interestPaid": %s
                    }
                  ],
                  "relationships": [{"_type": "UNION", "personIds": ["p1", "p2"]}],
                  "supporterIds": []
                }
                """;

        var qualifying =
                engine.project(Json.mapper().readValue(template.formatted("true"), ProjectionRequest.class), false);
        var disqualified =
                engine.project(Json.mapper().readValue(template.formatted("false"), ProjectionRequest.class), false);

        var q2026 = qualifying.years().get(0).household().taxes();
        var q2027 = qualifying.years().get(1).household().taxes();
        var d2027 = disqualified.years().get(1).household().taxes();
        // 2026 total interest on $200,000 @ 5% = $10,000 -> 25% gift ($2,500) goes to Alex + $3,000 loan interest =
        // $5,500 on Alex; 75% ($7,500) stays on Sam with $3,000 carrying charge deduction. Reinvestment lifts Sam's own
        // share on 2027-01-01 to 25/88 ($62,500/$220,000), leaving gift at 21/88 ($52,500) and loan at 21/44
        // ($105,000).
        assertThat(getRequired(q2026, ALEX).nominal().income().interestAndInvestmentIncome())
                .isEqualTo(Money.of(5500));
        assertThat(getRequired(q2026, SAM).nominal().income().interestAndInvestmentIncome())
                .isEqualTo(Money.of(7500));
        assertThat(getRequired(q2026, SAM).nominal().carryingCharges()).isEqualTo(Money.of(3000));

        // 2027 Jan 1 sale of half ($110,000 for $105,000 cost -> $5,000 gain): 21/88 ($1,193.18) gift goes to Alex and
        // $3,806.82 stays on Sam when qualifying; vs gift + loan ($3,579.54) to Alex when disqualified.
        assertThat(getRequired(q2027, ALEX).nominal().income().sharesGainOrLoss())
                .isEqualTo(Money.of("1193.18"));
        assertThat(getRequired(q2027, SAM).nominal().income().sharesGainOrLoss())
                .isEqualTo(Money.of("3806.82"));
        assertThat(getRequired(d2027, ALEX).nominal().income().sharesGainOrLoss())
                .isEqualTo(Money.of("3579.54"));
        assertThat(getRequired(d2027, SAM).nominal().income().sharesGainOrLoss())
                .isEqualTo(Money.of("1420.46"));

        assertThat(qualifying.summary().totals().nominal().personalTax())
                .isLessThan(disqualified.summary().totals().nominal().personalTax());
    }

    @Test
    void indirectTransferThroughTrustHonoursSection74Point5_2_underSection74Point5_9() {
        // Sam invests $100,000 borrowed from Alex in sam-broker, then transfers sam-broker to a family trust on
        // 2026-01-01 where Sam is an income-only beneficiary (no s. 75(2) reversion) and a minor dependant is a
        // beneficiary. Under s. 74.5(9), s. 74.5(2) protects Alex from s. 74.3(1) only when the loan qualifies.
        String template = """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1986-01-01",
                     "retirementDate": "2026-01-01", "lifeExpectancy": 40},
                    {"_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1986-01-01",
                     "retirementDate": "2026-01-01", "lifeExpectancy": 40},
                    {"_type": "DEPENDANT", "id": "d1", "name": "Junior", "birthDate": "2018-01-01"}
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 100000,
                     "annualReturnRate": 0, "cashFlowAccount": true},
                    {"id": "sam-chequing", "name": "Sam chequing", "_type": "CHEQUING", "ownerId": "p2",
                     "balance": 10000, "annualReturnRate": 0},
                    {"id": "sam-broker", "name": "Sam broker", "_type": "NON_REGISTERED", "ownerId": "p2",
                     "holdings": {"_type": "LISTED", "investments": [
                       {"id": "sam-eq", "name": "ETF", "security": "XEQT", "balance": 0, "adjustedCostBase": 0,
                        "annualReturnRate": 0.10, "yields": {"interestRate": 0.05}}
                     ]}}
                  ],
                  "spousalLoans": [
                    {
                      "id": "loan-1",
                      "lenderId": "p1",
                      "borrowerId": "p2",
                      "date": "2026-01-01",
                      "amount": 100000,
                      "fromAccountId": "chequing",
                      "toAccountId": "sam-broker",
                      "interestFromAccountId": "sam-chequing",
                      "lenderToAccountId": "chequing",
                      "interestRate": 0.03,
                      "interestPaid": %s
                    }
                  ],
                  "trusts": [
                    {
                      "id": "family-trust",
                      "name": "Family Trust",
                      "created": "2026-01-01",
                      "allocation": {"_type": "EQUAL"},
                      "beneficiaries": [
                        {"beneficiaryId": "p2", "income": true, "capital": false},
                        {"beneficiaryId": "d1", "income": true, "capital": false}
                      ],
                      "transfers": [
                        {"fromAccountId": "sam-broker", "date": "2026-01-01"}
                      ]
                    }
                  ],
                  "relationships": [{"_type": "UNION", "personIds": ["p1", "p2"]}],
                  "supporterIds": []
                }
                """;

        var qualifying =
                engine.project(Json.mapper().readValue(template.formatted("true"), ProjectionRequest.class), false);
        var disqualified =
                engine.project(Json.mapper().readValue(template.formatted("false"), ProjectionRequest.class), false);

        var qTrust = getRequired(qualifying.years().getFirst().trusts(), TRUST).nominal();
        var dTrust =
                getRequired(disqualified.years().getFirst().trusts(), TRUST).nominal();

        // Qualifying loan: Sam's trust payout stays Sam's (not attributed to Alex); Disqualified: attributed to Alex!
        assertThat(qTrust.paidOut()).isNotEmpty();
        assertThat(qTrust.paidOut()).noneMatch(p -> p.taxpayerId().equals(ALEX));
        assertThat(dTrust.paidOut()).anyMatch(p -> p.taxpayerId().equals(ALEX));
        // Under s. 20(1)(c)(i), funds gifted into a discretionary family trust leave personal income-earning property,
        // so carrying charge deductions drop to $0 even while the s. 74.5(9) / s. 74.5(2) attribution shield holds.
        assertThat(getRequired(qualifying.years().getFirst().household().spousalLoans(), LOAN)
                        .nominal()
                        .interestDeductible())
                .isEqualTo(Money.ZERO);
        assertThat(getRequired(qualifying.years().getFirst().household().taxes(), SAM)
                        .nominal()
                        .carryingCharges())
                .isEqualTo(Money.ZERO);
        assertThat(getRequired(qualifying.years().getFirst().household().taxes(), ALEX)
                        .nominal()
                        .income()
                        .otherIncome())
                .isEqualTo(Money.ZERO);
        assertThat(getRequired(disqualified.years().getFirst().household().taxes(), ALEX)
                        .nominal()
                        .income()
                        .otherIncome())
                .isGreaterThan(Money.ZERO);
    }

    @Test
    void section20_1_c_capsInterestDeductibilityWhenBorrowedFundsLeaveIncomeEarningProperty() {
        // Year 2026: $100,000 in sam-broker -> 100% ($3,000) deductible.
        // Year 2027 Jan 1: $55,000 (half of $110,000) moves to 0%-yield sam-chequing -> 50% ($1,500) deductible.
        // Year 2028 Jan 1: all remaining $60,500 moves to TFSA (exempt) -> $0 deductible while Alex still includes
        // $3,000 (s. 12(1)(c)) and 2028-01-01 sale gain stays Sam's (s. 74.5(2)).
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1986-01-01",
                     "retirementDate": "2028-12-31", "lifeExpectancy": 42},
                    {"_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1986-01-01",
                     "retirementDate": "2028-12-31", "lifeExpectancy": 42,
                     "opening": {"tfsaRoom": 70000}}
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "transfers": [
                      {"id": "to-cash", "amount": {"_type": "FIXED", "value": 55000}, "frequency": "SINGLE",
                       "starts": {"_type": "DATE", "date": "2027-01-01"},
                       "fromAccountId": "sam-broker", "toAccountId": "sam-chequing"},
                      {"id": "to-tfsa", "amount": {"_type": "TFSA_ROOM"}, "frequency": "SINGLE",
                       "starts": {"_type": "DATE", "date": "2028-01-01"},
                       "fromAccountId": "sam-broker", "toAccountId": "sam-tfsa"}
                    ]
                  },
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 100000,
                     "annualReturnRate": 0, "cashFlowAccount": true},
                    {"id": "sam-chequing", "name": "Sam chequing", "_type": "CHEQUING", "ownerId": "p2",
                     "balance": 20000, "annualReturnRate": 0},
                    {"id": "sam-tfsa", "name": "Sam TFSA", "_type": "TFSA", "ownerId": "p2",
                     "holdings": {"_type": "SUMMARY", "balance": 0, "adjustedCostBase": 0, "annualReturnRate": 0.05}},
                    {"id": "sam-broker", "name": "Sam broker", "_type": "NON_REGISTERED", "ownerId": "p2",
                     "holdings": {"_type": "SUMMARY", "balance": 0, "adjustedCostBase": 0,
                      "annualReturnRate": 0.10, "yields": {"interestRate": 0.05}}}
                  ],
                  "spousalLoans": [
                    {
                      "id": "loan-1",
                      "lenderId": "p1",
                      "borrowerId": "p2",
                      "date": "2026-01-01",
                      "amount": 100000,
                      "fromAccountId": "chequing",
                      "toAccountId": "sam-broker",
                      "interestFromAccountId": "sam-chequing",
                      "lenderToAccountId": "chequing",
                      "interestRate": 0.03
                    }
                  ],
                  "relationships": [{"_type": "UNION", "personIds": ["p1", "p2"]}],
                  "supporterIds": []
                }
                """, ProjectionRequest.class);

        var years = engine.project(request, false).years();
        var loan2026 =
                getRequired(years.get(0).household().spousalLoans(), LOAN).nominal();
        var loan2027 =
                getRequired(years.get(1).household().spousalLoans(), LOAN).nominal();
        var loan2028 =
                getRequired(years.get(2).household().spousalLoans(), LOAN).nominal();

        assertThat(loan2026.interestDeductible()).isEqualTo(Money.of(3000));
        assertThat(loan2027.interestIncluded()).isEqualTo(Money.of(3000));
        assertThat(loan2027.interestDeductible()).isEqualTo(Money.of(1500));
        assertThat(getRequired(years.get(1).household().taxes(), SAM).nominal().carryingCharges())
                .isEqualTo(Money.of(1500));

        // 2028: remaining $60,500 moves into TFSA -> $0 remains in income-earning taxable property, so Sam's
        // s. 20(1)(c)(i) deduction drops to $0 while Alex still includes $3,000.00 (s. 12(1)(c)) and receives $0
        // attributed capital gain under s. 74.5(2).
        assertThat(loan2028.interestIncluded()).isEqualTo(Money.of(3000));
        assertThat(loan2028.interestDeductible()).isEqualTo(Money.ZERO);
        assertThat(getRequired(years.get(2).household().taxes(), SAM).nominal().carryingCharges())
                .isEqualTo(Money.ZERO);
        assertThat(getRequired(years.get(2).household().taxes(), ALEX)
                        .nominal()
                        .income()
                        .interestAndInvestmentIncome())
                .isEqualTo(Money.of(3000));
        assertThat(getRequired(years.get(2).household().taxes(), ALEX)
                        .nominal()
                        .income()
                        .sharesGainOrLoss())
                .isEqualTo(Money.ZERO);
    }

    @Test
    void transferringBorrowedFundsIntoIncomeEarningSavingsPreservesSection20_1_cDeduction() {
        var request = Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1986-01-01",
                     "retirementDate": "2027-12-31", "lifeExpectancy": 41},
                    {"_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1986-01-01",
                     "retirementDate": "2027-12-31", "lifeExpectancy": 41}
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "transfers": [
                      {"id": "to-hisa", "amount": {"_type": "FIXED", "value": 55000}, "frequency": "SINGLE",
                       "starts": {"_type": "DATE", "date": "2027-01-01"},
                       "fromAccountId": "sam-broker", "toAccountId": "sam-hisa"}
                    ]
                  },
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 100000,
                     "annualReturnRate": 0, "cashFlowAccount": true},
                    {"id": "sam-chequing", "name": "Sam chequing", "_type": "CHEQUING", "ownerId": "p2",
                     "balance": 20000, "annualReturnRate": 0},
                    {"id": "sam-hisa", "name": "Sam HISA", "_type": "SAVINGS", "ownerId": "p2",
                     "balance": 0, "annualReturnRate": 0.04},
                    {"id": "sam-broker", "name": "Sam broker", "_type": "NON_REGISTERED", "ownerId": "p2",
                     "holdings": {"_type": "SUMMARY", "balance": 0, "adjustedCostBase": 0,
                      "annualReturnRate": 0.10, "yields": {"interestRate": 0.05}}}
                  ],
                  "spousalLoans": [
                    {
                      "id": "loan-1",
                      "lenderId": "p1",
                      "borrowerId": "p2",
                      "date": "2026-01-01",
                      "amount": 100000,
                      "fromAccountId": "chequing",
                      "toAccountId": "sam-broker",
                      "interestFromAccountId": "sam-chequing",
                      "lenderToAccountId": "chequing",
                      "interestRate": 0.03
                    }
                  ],
                  "relationships": [{"_type": "UNION", "personIds": ["p1", "p2"]}],
                  "supporterIds": []
                }
                """, ProjectionRequest.class);

        var year2027 = engine.project(request, false).years().get(1);
        var loan2027 = getRequired(year2027.household().spousalLoans(), LOAN).nominal();
        assertThat(loan2027.interestDeductible()).isEqualTo(Money.of(3000));
        assertThat(getRequired(year2027.household().taxes(), SAM).nominal().carryingCharges())
                .isEqualTo(Money.of(3000));
    }

    private static ProjectionRequest basePlan(String spousalLoansJson) {
        return Json.mapper().readValue("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"_type": "TAXPAYER", "id": "p1", "name": "Alex", "birthDate": "1986-01-01",
                     "retirementDate": "2026-01-01", "lifeExpectancy": 40},
                    {"_type": "TAXPAYER", "id": "p2", "name": "Sam", "birthDate": "1986-01-01",
                     "retirementDate": "2026-01-01", "lifeExpectancy": 40}
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0, "annualReturnRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 100000,
                     "annualReturnRate": 0, "cashFlowAccount": true},
                    {"id": "sam-chequing", "name": "Sam chequing", "_type": "CHEQUING", "ownerId": "p2",
                     "balance": 20000, "annualReturnRate": 0},
                    {"id": "sam-broker", "name": "Sam broker", "_type": "NON_REGISTERED", "ownerId": "p2",
                     "holdings": {"_type": "SUMMARY", "balance": 0, "adjustedCostBase": 0,
                      "annualReturnRate": 0.05, "yields": {"interestRate": 0.05}}}
                  ],
                  %s,
                  "relationships": [{"_type": "UNION", "personIds": ["p1", "p2"]}],
                  "supporterIds": []
                }
                """.formatted(spousalLoansJson), ProjectionRequest.class);
    }
}
