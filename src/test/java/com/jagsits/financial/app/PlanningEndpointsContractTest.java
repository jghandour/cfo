package com.jagsits.financial.app;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.personal.benefit.cpp.CppInputs;
import com.jagsits.financial.personal.benefit.cpp.CppInputs.CppStatement;
import com.jagsits.financial.personal.benefit.cpp.CppInputs.CppStatementRequest;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator.MarginalRates.FillTarget;
import com.jagsits.financial.planning.budget.BudgetSummarizer;
import com.jagsits.financial.planning.budget.BudgetSummarizer.BudgetSummary;
import com.jagsits.financial.planning.budget.BudgetSummarizer.BudgetSummaryRequest;
import com.jagsits.financial.planning.budget.GroupTotals;
import com.jagsits.financial.planning.investment.PortfolioSummarizer;
import com.jagsits.financial.planning.investment.PortfolioSummarizer.PortfolioSummaryRequest;
import com.jagsits.financial.planning.projection.FromPlan;
import com.jagsits.financial.planning.projection.ProjectionEngine.BandChoicesRequest;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import tools.jackson.databind.json.JsonMapper;

/**
 * Contract and invariant tests for the no-model planning and input endpoints: band-choices, budget-summary,
 * cpp-statement and investment-summary.
 */
@SpringBootTest(classes = CfoApplication.class)
@AutoConfigureMockMvc
@Tag("contract")
class PlanningEndpointsContractTest implements WithAssertions {

    @Autowired
    FromPlan fromPlan;

    @Autowired
    BudgetSummarizer budgetSummarizer;

    @Autowired
    PortfolioSummarizer portfolioSummarizer;

    @Autowired
    CppInputs cppInputs;

    @Autowired
    JsonMapper json;

    @Test
    void bandChoicesReflectPersonAgeStartDateAndHouseholdAgreement() {
        var request = json.readValue("""
                {
                  "plan": {
                    "startDate": "2026-01-01",
                    "people": [
                      {
                        "_type": "TAXPAYER",
                        "id": "alex",
                        "name": "Alex",
                        "birthDate": "1962-06-15",
                        "retirementDate": "2028-07-01",
                        "lifeExpectancy": 90
                      },
                      {
                        "_type": "TAXPAYER",
                        "id": "sam",
                        "name": "Sam",
                        "birthDate": "1964-02-01",
                        "retirementDate": "2029-01-01",
                        "lifeExpectancy": 90
                      }
                    ],
                    "supporterIds": ["alex", "sam"],
                    "assumptions": {"inflationRate": 0.02, "wageGrowthRate": 0.02, "shelterRate": 0.02},
                    "budget": {"ageBasisPersonId": "alex"}
                  },
                  "bands": [
                    {"personId": "alex"},
                    {"personId": "alex", "starts": {"_type": "AGE", "personId": "alex", "age": 65}},
                    {"personId": "alex", "starts": {"_type": "RETIREMENT", "personId": "alex"}},
                    {"personId": "alex", "starts": {"_type": "DATE", "date": "2020-01-01"}},
                    {},
                    {"starts": {"_type": "AGE", "personId": "alex", "age": 65}}
                  ]
                }
                """, BandChoicesRequest.class);

        var response = fromPlan.bandChoices(request);

        assertThat(response.bands()).hasSize(6);
        var atStart = response.bands().get(0).fillTargets();
        var at65 = response.bands().get(1).fillTargets();
        var atRetirement = response.bands().get(2).fillTargets();
        var beforeStart = response.bands().get(3).fillTargets();
        var householdAtStart = response.bands().get(4).fillTargets();
        var householdWhenAlex65 = response.bands().get(5).fillTargets();

        assertValidFillTargets(atStart);
        assertValidFillTargets(at65);
        // Age 65 (and retirement at 66) has the age amount credit, changing the lower brackets from age 63 at start.
        assertThat(at65).isEqualTo(atRetirement).isNotEqualTo(atStart);
        // A start date before the plan starts falls back to the plan's start date.
        assertThat(beforeStart).isEqualTo(atStart);
        // Both taxpayers are under 65 in 2026 in the same province, so a household band shares their targets.
        assertThat(householdAtStart).isEqualTo(atStart);
        // When Alex turns 65, Sam is still 63: their targets differ, so a household band has none.
        assertThat(householdWhenAlex65).isEmpty();
    }

    @Test
    void budgetSummaryByGroupTotalsMatchLinesAndGroups() {
        var request = json.readValue("""
                {
                  "expenses": [
                    {"id": "rent", "name": "Rent", "group": "Home",
                      "amount": {"_type": "FIXED", "value": 1000}, "frequency": "MONTHLY"},
                    {"id": "groceries", "name": "Groceries", "group": "Food",
                      "amount": {"_type": "FIXED", "value": 100}, "frequency": "WEEKLY"},
                    {"id": "insurance", "name": "Home insurance", "group": "Home",
                      "amount": {"_type": "FIXED", "value": 200}, "frequency": "YEARLY"},
                    {"id": "phone", "name": "Phone",
                      "amount": {"_type": "FIXED", "value": 50}, "frequency": "MONTHLY"},
                    {"id": "roof", "name": "New roof", "group": "Home",
                      "amount": {"_type": "FIXED", "value": 5000}, "frequency": "SINGLE",
                      "starts": {"_type": "DATE", "date": "2028-06-01"}}
                  ]
                }
                """, BudgetSummaryRequest.class);

        var summary = budgetSummarizer.summarize(request);

        assertBudgetInvariants(summary);
        var expenses = summary.expenses();
        assertThat(expenses.annualTotal()).isEqualTo(Money.of("18000"));
        assertThat(expenses.oneTimeTotal()).isEqualTo(Money.of("5000"));
        assertThat(requireNonNull(expenses.annualByGroup()).groups())
                .containsExactlyInAnyOrderEntriesOf(Map.of("Home", Money.of("12200"), "Food", Money.of("5200")));
        assertThat(requireNonNull(expenses.annualByGroup()).ungrouped()).isEqualTo(Money.of("600"));
        assertThat(requireNonNull(expenses.oneTimeByGroup()).groups())
                .containsExactlyInAnyOrderEntriesOf(Map.of("Home", Money.of("5000")));
        assertThat(summary.transfers().annualTotal()).isEqualTo(Money.ZERO);
        assertThat(summary.transfers().oneTimeTotal()).isEqualTo(Money.ZERO);
    }

    @Test
    void budgetSummaryMixedFrequenciesAndTransfers() {
        var request = json.readValue("""
                {
                  "expenses": [
                    {"id": "living", "amount": {"_type": "FIXED", "value": 4500}, "frequency": "MONTHLY"},
                    {"id": "groceries", "amount": {"_type": "FIXED", "value": 200}, "frequency": "WEEKLY"},
                    {"id": "property-tax", "amount": {"_type": "FIXED", "value": 7000}},
                    {"id": "insurance", "amount": {"_type": "FIXED", "value": 600}, "frequency": "QUARTERLY"},
                    {"id": "car", "amount": {"_type": "FIXED", "value": 50000}, "frequency": "SINGLE",
                      "starts": {"_type": "DATE", "date": "2038-05-01"}}
                  ],
                  "transfers": [
                    {"id": "tfsa", "amount": {"_type": "FIXED", "value": 288.46}, "frequency": "BIWEEKLY",
                      "starts": {"_type": "DATE", "date": "2027-01-01"}, "toAccountId": "tfsa"},
                    {"id": "rrsp", "amount": {"_type": "FIXED", "value": 3000}, "frequency": "SEMI_ANNUALLY",
                      "toAccountId": "rrsp"},
                    {"id": "lump", "amount": {"_type": "FIXED", "value": 10000}, "frequency": "SINGLE",
                      "starts": {"_type": "DATE", "date": "2027-01-01"}, "toAccountId": "tfsa"}
                  ]
                }
                """, BudgetSummaryRequest.class);

        var summary = budgetSummarizer.summarize(request);

        assertBudgetInvariants(summary);
        assertThat(summary.expenses().annualTotal()).isEqualTo(Money.of("73800"));
        assertThat(summary.expenses().oneTimeTotal()).isEqualTo(Money.of("50000"));
        assertThat(summary.expenses().lines())
                .extracting(line -> line.id().value(), BudgetSummary.Line::paymentsPerYear)
                .containsExactly(
                        tuple("living", 12),
                        tuple("groceries", 52),
                        tuple("property-tax", 1),
                        tuple("insurance", 4),
                        tuple("car", 1));
        assertThat(summary.transfers().annualTotal()).isEqualTo(Money.of("13499.96"));
        assertThat(summary.transfers().oneTimeTotal()).isEqualTo(Money.of("10000"));
        assertThat(summary.transfers().lines())
                .extracting(line -> line.id().value(), BudgetSummary.Line::paymentsPerYear)
                .containsExactly(tuple("tfsa", 26), tuple("rrsp", 2), tuple("lump", 1));
    }

    @Test
    void budgetSummarySkipsIncompleteRowsInTotals() {
        var request = json.readValue("""
                {
                  "expenses": [
                    {"id": "new-row", "frequency": "MONTHLY"},
                    {"id": "rent", "amount": {"_type": "FIXED", "value": 2000}, "frequency": "MONTHLY"}
                  ]
                }
                """, BudgetSummaryRequest.class);

        var summary = budgetSummarizer.summarize(request);

        assertBudgetInvariants(summary);
        assertThat(summary.expenses().annualTotal()).isEqualTo(Money.of("24000"));
        assertThat(summary.expenses().lines().getFirst().annualAmount()).isNull();
        assertThat(summary.expenses().lines().getFirst().paymentsPerYear()).isEqualTo(12);
    }

    @Test
    void cppStatementParsesMyServiceCanadaAndThreePortionsFormats() {
        var classic =
                cppInputs.statement(CppStatementRequest.builder().text("""
                        Year  Base contributions  First additional  Total  Pensionable earnings
                        2019  2,000.00  500.00  2,500.00  48,000.00
                        1998  12,345
                        2001 to 2003  30,000
                        2021  $1,000  $3,000
                        Total  999
                        2020
                        """).build());

        assertCppStatementInvariants(classic);
        assertThat(classic.earnings())
                .containsExactly(
                        entry(Year.of(1998), Money.of("12345")),
                        entry(Year.of(2001), Money.of("30000")),
                        entry(Year.of(2002), Money.of("30000")),
                        entry(Year.of(2003), Money.of("30000")),
                        entry(Year.of(2019), Money.of("48000")),
                        entry(Year.of(2021), Money.of("1000")));

        var threePortions =
                cppInputs.statement(CppStatementRequest.builder().text("""
                        Year    Your contributions    Your pensionable earnings
                        Base portion    First additional portion    Second additional portion    Total    Base portion    First additional portion    Second additional portion
                        2018  2,500.00  2,500.00  50,000.00
                        2022  B  0.00  0.00  0.00  3,000.00  3,000.00
                        2023  3,000.00  600.00  3,600.00  60,000.00  60,000.00
                        2025 M  3,500.00  700.00  400.00  4,600.00  71,300.00  71,300.00  10,000.00
                        """).build());

        assertCppStatementInvariants(threePortions);
        // 2025 combines base portion ($71,300) and second additional portion ($10,000) into $81,300.
        assertThat(threePortions.earnings())
                .containsExactly(
                        entry(Year.of(2018), Money.of("50000")),
                        entry(Year.of(2022), Money.of("3000")),
                        entry(Year.of(2023), Money.of("60000")),
                        entry(Year.of(2025), Money.of("81300")));
    }

    @Test
    void investmentSummaryTotalsHoldingsPerAccount() {
        var request = json.readValue("""
                {
                  "portfolios": [
                    {
                      "accountId": "invest",
                      "investments": [
                        {"name": "Index fund", "balance": 1000},
                        {"name": "Bonds", "balance": 2500.5, "yields": {"interestRate": 0.03}}
                      ]
                    },
                    {"accountId": "empty", "investments": []},
                    {"accountId": "new", "investments": [{"name": "Not entered yet"}]}
                  ]
                }
                """, PortfolioSummaryRequest.class);

        var summary = portfolioSummarizer.summarize(request);

        assertThat(summary.balances())
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                        AccountId.of("invest"), Money.of("3500.50"),
                        AccountId.of("empty"), Money.ZERO,
                        AccountId.of("new"), Money.ZERO));
    }

    private void assertValidFillTargets(List<FillTarget> targets) {
        assertThat(targets).isNotEmpty();
        assertThat(targets)
                .extracting(FillTarget::type)
                .contains(FillTarget.Type.BAND_TOP, FillTarget.Type.OAS_RECOVERY_THRESHOLD);
        for (int i = 1; i < targets.size(); i++) {
            assertThat(targets.get(i).income()).isGreaterThan(targets.get(i - 1).income());
        }
        for (var target : targets) {
            if (target.type() == FillTarget.Type.BAND_TOP) {
                assertThat(target.rate()).isNotNull();
                assertThat(target.aboveRate()).isNotNull();
            }
        }
    }

    private void assertBudgetInvariants(BudgetSummary summary) {
        assertSectionInvariants(summary.expenses());
        assertSectionInvariants(summary.transfers());
    }

    private void assertSectionInvariants(BudgetSummary.Section section) {
        Money recurringSum = section.lines().stream()
                .filter(l -> !l.oneTime() && l.annualAmount() != null)
                .map(l -> requireNonNull(l.annualAmount()))
                .collect(Money.summing());
        Money oneTimeSum = section.lines().stream()
                .filter(l -> l.oneTime() && l.annualAmount() != null)
                .map(l -> requireNonNull(l.annualAmount()))
                .collect(Money.summing());
        assertThat(section.annualTotal()).isEqualTo(recurringSum);
        assertThat(section.oneTimeTotal()).isEqualTo(oneTimeSum);
        var annualByGroup = section.annualByGroup();
        if (annualByGroup != null) {
            assertThat(groupSum(annualByGroup)).isEqualTo(section.annualTotal());
        }
        var oneTimeByGroup = section.oneTimeByGroup();
        if (oneTimeByGroup != null) {
            assertThat(groupSum(oneTimeByGroup)).isEqualTo(section.oneTimeTotal());
        }
    }

    private static Money groupSum(GroupTotals totals) {
        return totals.groups().values().stream().collect(Money.summing()).plus(totals.ungrouped());
    }

    private void assertCppStatementInvariants(CppStatement statement) {
        assertThat(statement.yearsRead()).isEqualTo(statement.earnings().size());
        if (!statement.earnings().isEmpty()) {
            assertThat(statement.firstYear()).isEqualTo(statement.earnings().firstKey());
            assertThat(statement.lastYear()).isEqualTo(statement.earnings().lastKey());
        }
    }
}
