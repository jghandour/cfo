package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.testing.TestUtils.money;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.projection.PlanInputSummarizer.PlanInputSummaryRequest;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class PlanInputSummarizerTest implements WithAssertions {

    private final PlanInputSummarizer summarizer = new DefaultPlanInputSummarizer();

    @Test
    void summarizesIncomesAccountsDebtsPropertiesAndInsurance() {
        var request = Json.mapper().readValue("""
                {
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "inc-1",
                      "personId": "p1",
                      "amount": {"_type": "FIXED", "value": 5000},
                      "frequency": "MONTHLY"
                    },
                    {
                      "_type": "SALARY",
                      "id": "inc-2",
                      "personId": "p2",
                      "amount": {"_type": "FIXED", "value": 10000},
                      "frequency": "SINGLE"
                    }
                  ],
                  "accounts": [
                    {"_type": "CHEQUING", "id": "cheq", "ownerId": "p1", "balance": 25000},
                    {"_type": "TFSA", "id": "tfsa", "ownerId": "p1", "holdings": {"_type": "SUMMARY", "balance": 90000}},
                    {"_type": "NON_REGISTERED", "id": "nonreg", "ownerId": "p1", "holdings": {"_type": "SUMMARY", "balance": 150000}}
                  ],
                  "debts": [
                    {"id": "mort", "ownerId": "p1", "balance": 300000, "interestDeductible": true},
                    {"id": "heloc", "ownerId": "p1", "balance": 50000, "interestDeductible": false}
                  ],
                  "spousalLoans": [
                    {
                      "id": "sl1",
                      "lenderId": "p1",
                      "borrowerId": "p2",
                      "date": "2026-01-01",
                      "amount": 100000,
                      "interestRate": 0.03,
                      "toAccountId": "nonreg"
                    }
                  ],
                  "properties": [
                    {"id": "home", "value": 950000}
                  ],
                  "lifeInsurance": [
                    {
                      "_type": "TERM",
                      "id": "term1",
                      "insuredId": "p1",
                      "ownerId": "p1",
                      "deathBenefit": 1500000,
                      "startDate": "2026-01-01",
                      "termYears": 20
                    }
                  ]
                }
                """, PlanInputSummaryRequest.class);

        var summary = summarizer.summarize(request);

        assertThat(summary.incomes().annualTotal()).isEqualTo(money("60000"));
        assertThat(summary.incomes().oneTimeTotal()).isEqualTo(money("10000"));
        assertThat(summary.incomes().annualByPerson()).containsEntry(PersonId.of("p1"), money("60000"));

        assertThat(summary.accounts().cash()).isEqualTo(money("25000"));
        assertThat(summary.accounts().registered()).isEqualTo(money("90000"));
        assertThat(summary.accounts().nonRegistered()).isEqualTo(money("150000"));
        assertThat(summary.accounts().total()).isEqualTo(money("265000"));

        assertThat(summary.debts().deductible()).isEqualTo(money("300000"));
        assertThat(summary.debts().nonDeductible()).isEqualTo(money("50000"));
        assertThat(summary.debts().total()).isEqualTo(money("350000"));
        assertThat(summary.debts().spousalLoans()).isEqualTo(money("100000"));

        assertThat(summary.properties().total()).isEqualTo(money("950000"));
        assertThat(summary.insurance().deathBenefitTotal()).isEqualTo(money("1500000"));
    }

    @Test
    void ignoresNullElementsInPartialUiLists() {
        var request = Json.mapper().readValue("""
                {
                  "incomes": [
                    null,
                    {
                      "_type": "SALARY",
                      "id": "inc-1",
                      "personId": "p1",
                      "amount": {"_type": "FIXED", "value": 1000},
                      "frequency": "MONTHLY"
                    }
                  ],
                  "accounts": [
                    null,
                    {"_type": "CHEQUING", "id": "cheq", "ownerId": "p1", "balance": 5000}
                  ],
                  "debts": [null, {"id": "mort", "ownerId": "p1", "balance": 10000, "interestDeductible": false}],
                  "spousalLoans": [null],
                  "properties": [null, {"id": "home", "value": 200000}],
                  "lifeInsurance": [null]
                }
                """, PlanInputSummaryRequest.class);

        var summary = summarizer.summarize(request);

        assertThat(summary.incomes().annualTotal()).isEqualTo(money("12000"));
        assertThat(summary.accounts().total()).isEqualTo(money("5000"));
        assertThat(summary.debts().total()).isEqualTo(money("10000"));
        assertThat(summary.debts().spousalLoans()).isEqualTo(money("0"));
        assertThat(summary.properties().total()).isEqualTo(money("200000"));
        assertThat(summary.insurance().deathBenefitTotal()).isEqualTo(money("0"));
    }

    @Test
    void computesPerAccountAndCorporateBreakdownsIncludingSummaryCashBalance() {
        var request = Json.mapper().readValue("""
                {
                  "accounts": [
                    {
                      "_type": "NON_REGISTERED",
                      "id": "sum-acc",
                      "ownerId": "p1",
                      "holdings": { "_type": "SUMMARY", "balance": 75000, "cashBalance": 25000 }
                    },
                    {
                      "_type": "NON_REGISTERED",
                      "id": "list-acc",
                      "ownerId": "p1",
                      "holdings": {
                        "_type": "LISTED",
                        "investments": [
                          { "id": "cash-1", "type": "CASH", "balance": 20000 },
                          { "id": "eq-1", "balance": 80000 }
                        ]
                      }
                    }
                  ],
                  "corporateAccounts": [
                    {
                      "_type": "NON_REGISTERED",
                      "id": "corp-inv",
                      "holdings": { "_type": "SUMMARY", "balance": 40000, "cashBalance": 10000 }
                    }
                  ]
                }
                """, PlanInputSummaryRequest.class);

        var summary = summarizer.summarize(request);

        assertThat(summary.accounts().nonRegistered()).isEqualTo(money("200000"));
        assertThat(summary.accounts().total()).isEqualTo(money("200000"));

        var sumBreakdown = summary.accounts().byAccount().get(AccountId.of("sum-acc"));
        assertThat(sumBreakdown).isNotNull();
        assertThat(sumBreakdown.total()).isEqualTo(money("100000"));
        assertThat(sumBreakdown.cash()).isEqualTo(money("25000"));
        assertThat(sumBreakdown.invested()).isEqualTo(money("75000"));
        assertThat(sumBreakdown.cashShare()).isEqualTo(Rate.of("0.25"));
        assertThat(sumBreakdown.hasCash()).isTrue();

        var listBreakdown = summary.accounts().byAccount().get(AccountId.of("list-acc"));
        assertThat(listBreakdown).isNotNull();
        assertThat(listBreakdown.total()).isEqualTo(money("100000"));
        assertThat(listBreakdown.cash()).isEqualTo(money("20000"));
        assertThat(listBreakdown.invested()).isEqualTo(money("80000"));
        assertThat(listBreakdown.cashShare()).isEqualTo(Rate.of("0.2"));
        assertThat(listBreakdown.hasCash()).isTrue();

        var corpBreakdown = summary.accounts().corporateByAccount().get(AccountId.of("corp-inv"));
        assertThat(corpBreakdown).isNotNull();
        assertThat(corpBreakdown.total()).isEqualTo(money("50000"));
        assertThat(corpBreakdown.cash()).isEqualTo(money("10000"));
        assertThat(corpBreakdown.invested()).isEqualTo(money("40000"));
        assertThat(corpBreakdown.cashShare()).isEqualTo(Rate.of("0.2"));
        assertThat(corpBreakdown.hasCash()).isTrue();
    }

    @Test
    void handlesPartialDueFromShareholderAdvancesWithoutNullPointerException() {
        var request = Json.mapper().readValue("""
                {
                  "corporateAccounts": [
                    {
                      "_type": "DUE_FROM_SHAREHOLDER",
                      "id": "dfs-empty"
                    },
                    {
                      "_type": "DUE_FROM_SHAREHOLDER",
                      "id": "dfs-partial",
                      "advances": [
                        null,
                        { "amount": null },
                        { "amount": 15000 },
                        { "date": "2027-06-01", "amount": 5000 }
                      ]
                    }
                  ]
                }
                """, PlanInputSummaryRequest.class);

        var summary = summarizer.summarize(request);

        assertThat(summary.accounts()
                        .corporateByAccount()
                        .get(AccountId.of("dfs-empty"))
                        .total())
                .isEqualTo(money("0"));
        assertThat(summary.accounts()
                        .corporateByAccount()
                        .get(AccountId.of("dfs-partial"))
                        .total())
                .isEqualTo(money("15000"));
    }
}
