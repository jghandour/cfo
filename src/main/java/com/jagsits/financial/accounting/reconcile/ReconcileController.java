package com.jagsits.financial.accounting.reconcile;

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
@RequestMapping("/api/v1/accounting/reconcile")
@RequiredArgsConstructor
class ReconcileController {

    private final ReconcileCalculator calculator;
    private final ReconcileNormalizer normalizer;
    private final PublishedYears publishedYears;

    @Operation(
            summary = "Reconcile corporate tax return",
            description = "Runs the corporate tax calculator on a standalone corporate return and compares any"
                    + " entered filed T2 lines (tax, RDTOH, GRIP, CDA, losses, instalments) against the calculated"
                    + " figures, returning line-by-line differences (filed minus calculated) and next year's opening"
                    + " balances.")
    @PostMapping
    public ReconcileResponse reconcile(@RequestBody ReconcileRequest request) {
        return calculator.reconcile(normalizer.normalize(request));
    }

    @Operation(
            summary = "Corporate tax reconciliation years",
            description = "Published tax years and provinces supported by the corporate tax reconciliation endpoint.")
    @GetMapping("/years")
    public CalculatorYears years() {
        return publishedYears.of(calculator);
    }
}
