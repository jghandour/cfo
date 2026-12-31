package com.jagsits.financial.payroll;

import com.jagsits.financial.common.reference.CalculatorYears;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.payroll.PayrollCalculator.PayrollResponse;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class PayrollController {

    private final PayrollCalculator calculator;
    private final PayrollNormalizer normalizer;
    private final PublishedYears publishedYears;

    @Operation(
            summary = "Payroll",
            description = "An employer's year of payroll, its employees and each one's pays: each pay's"
                    + " income tax, CPP and EI as a pay stub, each employee's T4 boxes and their return"
                    + " on it, the employer's remittances as Form PD7A's vouchers, dated, and the"
                    + " province's payroll tax on its return's lines.")
    @PostMapping("/api/v1/payroll")
    public PayrollResponse calculate(@RequestBody PayrollRequest request) {
        return calculator.calculate(normalizer.normalize(request));
    }

    @Operation(
            summary = "Payroll years",
            description = "The years the payroll calculator computes, each estimated when a table it reads"
                    + " isn't published for it (the latest earlier one stands in, grown with inflation"
                    + " where indexed), with the provinces whose rules it has; and the province a"
                    + " request that names none is taken to be in.")
    @GetMapping("/api/v1/payroll/years")
    public CalculatorYears years() {
        return publishedYears.of(calculator);
    }
}
