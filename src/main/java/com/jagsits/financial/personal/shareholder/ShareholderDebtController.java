package com.jagsits.financial.personal.shareholder;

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
class ShareholderDebtController {

    private final ShareholderDebtCalculator calculator;
    private final ShareholderDebtNormalizer normalizer;
    private final PublishedYears publishedYears;

    @Operation(
            summary = "Shareholder debts",
            description = "What a shareholder or a person connected with one (ITA s. 15(2)(b), (2.1), s. 80.4(2)(b),"
                    + " (8)) owes a corporation, by the year each advance was lent, and its dated repayments, each"
                    + " to the advance it names (advanceId) or else the oldest first: each advance's repayment"
                    + " window (s. 15(2.6)) and what of it is included in income (s. 15(2)), each repayment's"
                    + " deductible part (s. 20(1)(j)), and each year's interest benefit at the prescribed rate"
                    + " (s. 80.4(2), 15(9)). Left out, the debtor defaults to an individual who is a shareholder.")
    @PostMapping("/api/v1/personal/shareholder-debts")
    public ShareholderDebtResponse calculate(@RequestBody ShareholderDebtRequest request) {
        return calculator.calculate(normalizer.normalize(request));
    }

    @Operation(
            summary = "Shareholder debts years",
            description = "The years the shareholder debts calculator computes, each estimated when a table"
                    + " it reads isn't published for it (the latest earlier one stands in, grown with"
                    + " inflation where indexed), with the provinces whose rules it has; and the"
                    + " province a request that names none is taken to be in.")
    @GetMapping("/api/v1/personal/shareholder-debts/years")
    public CalculatorYears years() {
        return publishedYears.of(calculator);
    }
}
