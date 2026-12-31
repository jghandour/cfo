package com.jagsits.financial.personal.attribution;

import com.jagsits.financial.common.reference.CalculatorYears;
import com.jagsits.financial.common.reference.PublishedYears;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class CorporateAttributionController {

    private final CorporateAttributionCalculator calculator;
    private final CorporateAttributionNormalizer normalizer;
    private final PublishedYears publishedYears;

    @Operation(
            summary = "Corporate attribution",
            description = "A year of a transfer or loan an individual made to a corporation that may"
                    + " benefit a designated person: the periods it may apply, each at its prescribed"
                    + " rate; the transfer (the property's value, the consideration that isn't"
                    + " excluded, what was received for the excluded consideration since) or the loan"
                    + " (its advances and repayments), from which it works the outstanding amount (s."
                    + " 74.4(3)); the persons it may benefit, with their spouse and living apart"
                    + " periods and birth dates, from which it works who is a designated person (s."
                    + " 74.5(5), (4)), and their shares; the interest received on it, the taxable"
                    + " dividends on the shares received for it and the designated persons' split"
                    + " income from it, each eligible or not (grossed up at the year's rate). Answers"
                    + " the interest deemed received (ITA s. 74.4(2), T1 line 12100) and each"
                    + " reduction.")
    @PostMapping("/api/v1/personal/corporate-attribution")
    public CorporateAttributionResponse calculate(@RequestBody CorporateAttributionRequest request) {
        return calculator.calculate(normalizer.normalize(request));
    }

    @Operation(
            summary = "Corporate attribution years",
            description = "The years the corporate attribution calculator computes, each estimated when a"
                    + " table it reads isn't published for it (the latest earlier one stands in, grown"
                    + " with inflation where indexed), with the provinces whose rules it has; and the"
                    + " province a request that names none is taken to be in.")
    @GetMapping("/api/v1/personal/corporate-attribution/years")
    public CalculatorYears years() {
        return publishedYears.of(calculator);
    }
}
