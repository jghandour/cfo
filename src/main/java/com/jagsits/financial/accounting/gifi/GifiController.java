package com.jagsits.financial.accounting.gifi;

import com.jagsits.financial.common.reference.CalculatorYears;
import com.jagsits.financial.common.reference.PublishedYears;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/accounting/gifi")
@RequiredArgsConstructor
class GifiController {

    private final GifiCalculator calculator;
    private final GifiNormalizer normalizer;
    private final PublishedYears publishedYears;

    @Operation(
            summary = "Generate GIFI Schedules 100 and 125",
            description = "Maps cent-exact corporate book balances by 4-digit GIFI code to whole-dollar T2 Schedules"
                    + " 100 (Balance Sheet) and 125 (Income Statement). Balances Schedule 100 so total assets (line"
                    + " 2599) equal total liabilities and equity (line 3640), absorbing rounding differences into"
                    + " roundingLine (defaults to 3600 Retained Earnings), and optionally reconciles net income (line"
                    + " 9999) against T2 Schedule 1 line A. Left out: liabilities, equity, revenue, expenses, and"
                    + " incomeTaxes default to empty lists; schedule1LineA is optional.")
    @PostMapping
    public GifiResponse generate(@RequestBody GifiRequest request) {
        return calculator.generate(normalizer.normalize(request));
    }

    @Operation(
            summary = "GIFI statements years",
            description = "Published tax years and provinces supported by the GIFI statements endpoint.")
    @GetMapping("/years")
    public CalculatorYears years() {
        return publishedYears.of(calculator);
    }
}
