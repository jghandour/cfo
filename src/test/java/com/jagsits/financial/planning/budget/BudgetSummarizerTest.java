package com.jagsits.financial.planning.budget;

import static com.jagsits.financial.common.testing.TestUtils.money;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.id.ExpenseId;
import com.jagsits.financial.planning.budget.BudgetSummarizer.BudgetSummaryRequest;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class BudgetSummarizerTest implements WithAssertions {

    private final BudgetSummarizer summarizer = new DefaultBudgetSummarizer();

    @Test
    void ignoresNullElementsAndItemsWithoutId() {
        var request = Json.mapper().readValue("""
                {
                  "expenses": [
                    null,
                    {
                      "name": "Missing id",
                      "amount": {"_type": "FIXED", "value": 250},
                      "frequency": "MONTHLY"
                    },
                    {
                      "id": "e1",
                      "name": "Rent",
                      "group": "Housing",
                      "amount": {"_type": "FIXED", "value": 2000},
                      "frequency": "MONTHLY"
                    }
                  ],
                  "transfers": [null]
                }
                """, BudgetSummaryRequest.class);

        var summary = summarizer.summarize(request);

        assertThat(summary.expenses().lines()).hasSize(1);
        assertThat(summary.expenses().lines().getFirst().id()).isEqualTo(ExpenseId.of("e1"));
        assertThat(summary.expenses().annualTotal()).isEqualTo(money("24000"));
        assertThat(summary.expenses().annualByGroup()).isNotNull();
        assertThat(summary.expenses().annualByGroup().groups()).containsEntry("Housing", money("24000"));
        assertThat(summary.transfers().lines()).isEmpty();
        assertThat(summary.transfers().annualTotal()).isEqualTo(money("0"));
    }
}
