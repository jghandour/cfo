package com.jagsits.financial.personal.tosi;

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
class TosiController {

    private final TosiCalculator calculator;
    private final TosiNormalizer normalizer;
    private final PublishedYears publishedYears;

    @Operation(
            summary = "Tax on split income: exclusions",
            description = "A specified individual's year of taxable dividends from private corporations,"
                    + " with their age, their related persons, the hours they work in each business and"
                    + " the shares they hold, and their spouse's and a deceased spouse's facts: whether"
                    + " each dividend is an excluded amount and by which exclusion (ITA s. 120.4(1),"
                    + " (1.1)), and the split income taxed on T1206.")
    @PostMapping("/api/v1/personal/tosi")
    public TosiResponse calculate(@RequestBody TosiRequest request) {
        return calculator.calculate(normalizer.normalize(request));
    }

    @Operation(
            summary = "TOSI years",
            description = "The years the tax on split income calculator computes, each estimated when a"
                    + " table it reads isn't published for it (the latest earlier one stands in, grown"
                    + " with inflation where indexed), with the provinces whose rules it has; and the"
                    + " province a request that names none is taken to be in.")
    @GetMapping("/api/v1/personal/tosi/years")
    public CalculatorYears years() {
        return publishedYears.of(calculator);
    }
}
