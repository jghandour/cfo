package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.reference.CalculatorYears;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest;
import com.jagsits.financial.personal.registered.RespCalculator.RespResponse;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class RespController {

    private final RespCalculator calculator;
    private final RespNormalizer normalizer;
    private final PublishedYears publishedYears;

    @Operation(
            summary = "RESP grants, EAP apportionment, excess contributions and AIP tax",
            description = "One RESP beneficiary's year: Basic and Additional Canada Education Savings Grant (CESG), "
                    + "Canada Learning Bond (CLB), provincial grants, EAP apportionment and grant repayments, "
                    + "Part X.4 1% monthly excess contribution tax (Form T1E-OVP), and Part X.5 20% additional tax "
                    + "on Accumulated Income Payments (Form T1172, T1 line 41800).")
    @PostMapping("/api/v1/personal/registered/resp")
    public RespResponse resp(@RequestBody RespRequest request) {
        return calculator.calculate(normalizer.normalize(request));
    }

    @Operation(
            summary = "RESP years",
            description = "The years the RESP calculator computes, with the provinces whose grant rules it has.")
    @GetMapping("/api/v1/personal/registered/resp/years")
    public CalculatorYears years() {
        return publishedYears.of(calculator);
    }
}
