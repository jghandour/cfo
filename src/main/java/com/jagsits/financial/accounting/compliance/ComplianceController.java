package com.jagsits.financial.accounting.compliance;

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
@RequestMapping("/api/v1/accounting/compliance")
@RequiredArgsConstructor
class ComplianceController {

    private final ComplianceCalculator calculator;
    private final ComplianceNormalizer normalizer;
    private final PublishedYears publishedYears;

    @Operation(
            summary = "Corporate filings and minute book compliance",
            description = "Determines statutory tax filings (T2, Schedules 50 and 9, T1135, T5 slips and summary,"
                    + " T2054, T2057) and corporate-law minute-book entries (including s. 89(14) eligible dividend"
                    + " notices) for a standalone corporation's taxation year and events, with holiday-adjusted due"
                    + " dates. Left out: province defaults to the default province, specifiedForeignPropertyCost to 0,"
                    + " hasShareholdersTenPercentOrMore to true, hasRelatedOrAssociatedCorporations to false, and"
                    + " windUp.type to VOLUNTARY_DISSOLUTION.")
    @PostMapping
    public ComplianceResponse evaluate(@RequestBody ComplianceRequest request) {
        return calculator.evaluate(normalizer.normalize(request));
    }

    @Operation(
            summary = "Corporate compliance years",
            description = "Published tax years and provinces supported by the corporate compliance endpoint.")
    @GetMapping("/years")
    public CalculatorYears years() {
        return publishedYears.of(calculator);
    }
}
