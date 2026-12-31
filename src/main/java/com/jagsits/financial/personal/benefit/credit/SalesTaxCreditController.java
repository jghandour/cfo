package com.jagsits.financial.personal.benefit.credit;

import com.jagsits.financial.common.reference.CalculatorYears;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsResponse;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class SalesTaxCreditController {

    private final SalesTaxCreditCalculator calculator;
    private final SalesTaxCreditNormalizer normalizer;
    private final PublishedYears publishedYears;

    @Operation(
            summary = "Sales tax credits",
            description = "A benefit year's sales tax credits (July to June) from the household's incomes"
                    + " of the calendar year before it: the Canada Groceries and Essentials Benefit"
                    + " (the GST/HST credit) and the province's sales tax credit, month by month with"
                    + " what is paid and when.")
    @PostMapping("/api/v1/personal/benefit/sales-tax-credits")
    public SalesTaxCreditsResponse salesTaxCredits(@RequestBody SalesTaxCreditsRequest request) {
        return calculator.calculate(normalizer.normalize(request));
    }

    @Operation(
            summary = "Sales tax credits years",
            description = "The years the sales tax credits calculator computes, each estimated when a table"
                    + " it reads isn't published for it (the latest earlier one stands in, grown with"
                    + " inflation where indexed), with the provinces whose rules it has; and the"
                    + " province a request that names none is taken to be in.")
    @GetMapping("/api/v1/personal/benefit/sales-tax-credits/years")
    public CalculatorYears years() {
        return publishedYears.of(calculator);
    }
}
