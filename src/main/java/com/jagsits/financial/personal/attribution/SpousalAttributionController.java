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
class SpousalAttributionController {

    private final SpousalAttributionCalculator calculator;
    private final SpousalAttributionNormalizer normalizer;
    private final PublishedYears publishedYears;

    @Operation(
            summary = "Spousal attribution",
            description = "A year of property an individual transferred or lent to their spouse or"
                    + " common-law partner: the periods the rules apply (the individual resident in"
                    + " Canada, the recipient their spouse), those they lived apart, the recipient's"
                    + " income from the property by T1 line with its date, and each disposition's gain"
                    + " or loss by Schedule 3 line with its date. Answers the income deemed the"
                    + " individual's (ITA s. 74.1(1)), the gains and losses deemed theirs (s. 74.2(1))"
                    + " and what is left the recipient's.")
    @PostMapping("/api/v1/personal/spousal-attribution")
    public SpousalAttributionResponse calculate(@RequestBody SpousalAttributionRequest request) {
        return calculator.calculate(normalizer.normalize(request));
    }

    @Operation(
            summary = "Spousal attribution years",
            description = "The years the spousal attribution calculator computes, each estimated when a"
                    + " table it reads isn't published for it (the latest earlier one stands in, grown"
                    + " with inflation where indexed), with the provinces whose rules it has; and the"
                    + " province a request that names none is taken to be in.")
    @GetMapping("/api/v1/personal/spousal-attribution/years")
    public CalculatorYears years() {
        return publishedYears.of(calculator);
    }
}
