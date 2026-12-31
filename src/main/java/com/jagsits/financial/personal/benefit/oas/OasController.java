package com.jagsits.financial.personal.benefit.oas;

import com.jagsits.financial.common.reference.CalculatorYears;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.personal.benefit.oas.OasCalculator.OasEstimateResponse;
import io.swagger.v3.oas.annotations.Operation;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class OasController {

    private final OasCalculator calculator;
    private final OasEstimateNormalizer normalizer;
    private final PublishedYears publishedYears;
    private final OasRules rules;

    @Operation(
            summary = "OAS estimate",
            description = "An Old Age Security pension estimate from a person's birth date, years lived in"
                    + " Canada after 18 and expected income: the pension for each age it could start,"
                    + " 65 to 70, and what the OAS recovery tax takes back. Amounts are in the"
                    + " reference year's dollars.")
    @PostMapping("/api/v1/personal/benefit/oas/estimate")
    public OasEstimateResponse estimate(@RequestBody OasEstimateRequest request) {
        return calculator.calculate(normalizer.normalize(request));
    }

    @Operation(
            summary = "OAS estimate years",
            description = "The years the OAS estimate calculator computes, each estimated when a table it"
                    + " reads isn't published for it (the latest earlier one stands in, grown with"
                    + " inflation where indexed), with the provinces whose rules it has; and the"
                    + " province a request that names none is taken to be in.")
    @GetMapping("/api/v1/personal/benefit/oas/estimate/years")
    public CalculatorYears estimateYears() {
        return publishedYears.of(calculator);
    }

    @Operation(
            summary = "Social security agreements",
            description = "The countries whose social security agreements the OAS pension reads (an"
                    + " agreement period's country).")
    @GetMapping("/api/v1/personal/benefit/oas/agreements")
    public List<OasRules.Agreement> agreements() {
        return rules.agreements();
    }
}
