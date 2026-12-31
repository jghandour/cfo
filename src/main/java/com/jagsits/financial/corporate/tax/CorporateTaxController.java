package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.reference.CalculatorYears;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.corporate.tax.PassiveIncomePlanner.PassiveIncomePlan;
import com.jagsits.financial.corporate.tax.PassiveIncomePlanner.PassiveIncomeRequest;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class CorporateTaxController {

    private final CorporateTaxCalculator calculator;
    private final CorporateTaxNormalizer normalizer;
    private final PassiveIncomePlanner passiveIncomePlanner;
    private final PassiveIncomeNormalizer passiveIncomeNormalizer;
    private final PublishedYears publishedYears;

    @Operation(
            summary = "Corporate tax",
            description = "One tax year of one or more Canadian-controlled private corporations, each in"
                    + " its province, possibly associated or connected: active business and investment"
                    + " income taxed, the small business deduction shared and ground down by passive"
                    + " income, refundable tax and dividend refunds, the notional accounts (GRIP,"
                    + " RDTOH, CDA) and the dividends paid, as their T2 returns would have it.")
    @PostMapping("/api/v1/corporate/tax")
    public CorporateTaxResponse calculate(@RequestBody CorporateTaxRequest request) {
        return calculator.calculate(normalizer.normalize(request));
    }

    @Operation(
            summary = "Corporate tax years",
            description = "The years the corporate tax calculator computes, each estimated when a table it"
                    + " reads isn't published for it (the latest earlier one stands in, grown with"
                    + " inflation where indexed), with the provinces whose rules it has; and the"
                    + " province a request that names none is taken to be in.")
    @GetMapping("/api/v1/corporate/tax/years")
    public CalculatorYears taxYears() {
        return publishedYears.of(calculator);
    }

    @Operation(
            summary = "Passive income and the small business limit",
            description = "An associated group's passive income this year and its active business income"
                    + " next year: how much passive income it can earn before next year's small"
                    + " business limit shrinks, and what more costs.")
    @PostMapping("/api/v1/corporate/tax/passive-income")
    public PassiveIncomePlan passiveIncome(@RequestBody PassiveIncomeRequest request) {
        return passiveIncomePlanner.plan(passiveIncomeNormalizer.normalize(request));
    }

    @Operation(
            summary = "Passive income years",
            description = "The years the passive income and the small business limit calculator computes,"
                    + " each estimated when a table it reads isn't published for it (the latest earlier"
                    + " one stands in, grown with inflation where indexed), with the provinces whose"
                    + " rules it has; and the province a request that names none is taken to be in.")
    @GetMapping("/api/v1/corporate/tax/passive-income/years")
    public CalculatorYears passiveIncomeYears() {
        return publishedYears.of(passiveIncomePlanner);
    }
}
