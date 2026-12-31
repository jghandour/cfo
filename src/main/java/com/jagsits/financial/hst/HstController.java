package com.jagsits.financial.hst;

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
class HstController {

    private final HstCalculator hstCalculator;
    private final HstNormalizer normalizer;
    private final PublishedYears publishedYears;

    @Operation(
            summary = "HST methods",
            description = "One fiscal year of a business's taxable sales and purchases in its province,"
                    + " compared under the regular, quick and simplified methods where each is"
                    + " available: the net tax each gives, the reporting period and what ends a"
                    + " method's use. Amounts exclude the tax.")
    @PostMapping("/api/v1/hst")
    public HstComparison hst(@RequestBody HstRequest request) {
        return hstCalculator.compare(normalizer.normalize(request));
    }

    @Operation(
            summary = "HST years",
            description = "The years the HST methods calculator computes, each estimated when a table it"
                    + " reads isn't published for it (the latest earlier one stands in, grown with"
                    + " inflation where indexed), with the provinces whose rules it has; and the"
                    + " province a request that names none is taken to be in.")
    @GetMapping("/api/v1/hst/years")
    public CalculatorYears years() {
        return publishedYears.of(hstCalculator);
    }
}
