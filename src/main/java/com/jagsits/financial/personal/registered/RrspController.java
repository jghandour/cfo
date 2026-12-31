package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.reference.CalculatorYears;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.personal.registered.RrspCalculator.RrspResponse;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class RrspController {

    private final RrspCalculator calculator;
    private final RrspNormalizer normalizer;
    private final PublishedYears publishedYears;

    @Operation(
            summary = "RRSP deduction, excess contributions and withdrawals",
            description = "One person's RRSP year: the deduction limit from last year's unused room, earned"
                    + " income and pension adjustment, the RRSP deduction and what carries forward, the"
                    + " 1% a month on excess contributions (T1-OVP), and each withdrawal's withholding"
                    + " and what of it is the contributing spouse's income.")
    @PostMapping("/api/v1/personal/registered/rrsp")
    public RrspResponse rrsp(@RequestBody RrspRequest request) {
        return calculator.calculate(normalizer.normalize(request));
    }

    @Operation(
            summary = "RRSP years",
            description = "The years the RRSP deduction, excess contributions and withdrawals calculator"
                    + " computes, each estimated when a table it reads isn't published for it (the"
                    + " latest earlier one stands in, grown with inflation where indexed), with the"
                    + " provinces whose rules it has; and the province a request that names none is"
                    + " taken to be in.")
    @GetMapping("/api/v1/personal/registered/rrsp/years")
    public CalculatorYears years() {
        return publishedYears.of(calculator);
    }
}
