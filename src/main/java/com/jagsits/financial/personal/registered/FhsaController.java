package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.reference.CalculatorYears;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.personal.registered.FhsaCalculator.FhsaRequest;
import com.jagsits.financial.personal.registered.FhsaCalculator.FhsaResponse;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class FhsaController {

    private final FhsaCalculator calculator;
    private final FhsaNormalizer normalizer;
    private final PublishedYears publishedYears;

    @Operation(
            summary = "FHSA room, deduction and excess contributions",
            description = "One person's FHSA year: the annual FHSA limit, maximum deduction and unused"
                    + " contributions carried forward (T1 Schedule 15), T4FHSA slip totals and lump-sum"
                    + " withholding on taxable withdrawals, and the participation room, monthly excess"
                    + " FHSA amounts and 1% tax (RC728 and Schedule A).")
    @PostMapping("/api/v1/personal/registered/fhsa")
    public FhsaResponse fhsa(@RequestBody FhsaRequest request) {
        return calculator.calculate(normalizer.normalize(request));
    }

    @Operation(
            summary = "FHSA years",
            description = "The years the FHSA calculator computes, with the provinces whose withholding"
                    + " rules it has; and the province a request that names none is taken to be in.")
    @GetMapping("/api/v1/personal/registered/fhsa/years")
    public CalculatorYears years() {
        return publishedYears.of(calculator);
    }
}
