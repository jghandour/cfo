package com.jagsits.financial.planning.budget;

import com.jagsits.financial.planning.budget.BudgetSummarizer.BudgetSummary;
import com.jagsits.financial.planning.budget.BudgetSummarizer.BudgetSummaryRequest;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/budget")
@RequiredArgsConstructor
class BudgetController {

    private final BudgetSummarizer summarizer;

    @Operation(
            summary = "Budget summary",
            description = "A household's budget summarized: its expenses and its transfers by group, each"
                    + " item's amount per year, in the dollars the amounts were entered in (no"
                    + " inflation applied).")
    @PostMapping("/summary")
    public BudgetSummary summary(@RequestBody BudgetSummaryRequest request) {
        return summarizer.summarize(request);
    }
}
