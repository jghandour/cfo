package com.jagsits.financial.realty;

import com.jagsits.financial.common.reference.CalculatorYears;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.realty.LandTransferTaxCalculator.LandTransferTax;
import com.jagsits.financial.realty.LandTransferTaxCalculator.LandTransferTaxRequest;
import com.jagsits.financial.realty.RealPropertyCalculator.RealProperty;
import com.jagsits.financial.realty.RealPropertyCalculator.RealPropertyRequest;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class RealtyController {

    private final RealPropertyCalculator realPropertyCalculator;
    private final RealPropertyNormalizer realPropertyNormalizer;
    private final LandTransferTaxCalculator landTransferTaxCalculator;
    private final LandTransferTaxNormalizer landTransferTaxNormalizer;
    private final PublishedYears publishedYears;

    @Operation(
            summary = "Real property dispositions",
            description = "One owner's real property dispositions for a taxation year: capital gains, the principal"
                    + " residence exemption with family-unit designation choice, and the flipped property rules.")
    @PostMapping("/api/v1/real-property")
    public RealProperty realProperty(@RequestBody RealPropertyRequest request) {
        return realPropertyCalculator.calculate(realPropertyNormalizer.normalize(request));
    }

    @Operation(
            summary = "Real property years",
            description = "The years the real property calculator computes, with the provinces whose rules it has.")
    @GetMapping("/api/v1/real-property/years")
    public CalculatorYears realPropertyYears() {
        return publishedYears.of(realPropertyCalculator);
    }

    @Operation(
            summary = "Land transfer tax",
            description = "Provincial land transfer tax and first-time homebuyer refund on a conveyance of land.")
    @PostMapping("/api/v1/real-property/land-transfer-tax")
    public LandTransferTax landTransferTax(@RequestBody LandTransferTaxRequest request) {
        return landTransferTaxCalculator.calculate(landTransferTaxNormalizer.normalize(request));
    }

    @Operation(
            summary = "Land transfer tax years",
            description = "The years the land transfer tax calculator computes, with the provinces whose rules it has;"
                    + " and the province a request that names none is taken to be in.")
    @GetMapping("/api/v1/real-property/land-transfer-tax/years")
    public CalculatorYears landTransferTaxYears() {
        return publishedYears.of(landTransferTaxCalculator);
    }
}
