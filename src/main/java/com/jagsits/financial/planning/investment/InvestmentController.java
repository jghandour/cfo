package com.jagsits.financial.planning.investment;

import com.jagsits.financial.planning.investment.PortfolioSummarizer.PortfolioSummary;
import com.jagsits.financial.planning.investment.PortfolioSummarizer.PortfolioSummaryRequest;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/investment")
@RequiredArgsConstructor
class InvestmentController {

    private final PortfolioSummarizer summarizer;

    @Operation(
            summary = "Portfolio summary",
            description = "A portfolio's holdings summarized: each account's total investment balance,"
                    + " in the dollars the amounts were entered in.")
    @PostMapping("/summary")
    public PortfolioSummary summary(@RequestBody PortfolioSummaryRequest request) {
        return summarizer.summarize(request);
    }
}
