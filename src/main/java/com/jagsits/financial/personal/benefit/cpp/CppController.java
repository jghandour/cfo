package com.jagsits.financial.personal.benefit.cpp;

import com.jagsits.financial.common.reference.CalculatorYears;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.CppEstimateResponse;
import com.jagsits.financial.personal.benefit.cpp.CppInputs.CppStatement;
import com.jagsits.financial.personal.benefit.cpp.CppInputs.CppStatementRequest;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/personal/benefit/cpp")
@RequiredArgsConstructor
class CppController {

    private final CppCalculator calculator;
    private final CppEstimateNormalizer normalizer;
    private final CppInputs inputs;
    private final PublishedYears publishedYears;

    @Operation(
            summary = "CPP estimate",
            description = "A CPP retirement pension estimate from a person's Statement of Contributions"
                    + " (their pensionable earnings by year) and the earnings they expect until they"
                    + " stop working: the pension for each age it could start, 60 to 70.")
    @PostMapping("/estimate")
    public CppEstimateResponse estimate(@RequestBody CppEstimateRequest request) {
        return calculator.calculate(normalizer.normalize(request));
    }

    @Operation(
            summary = "CPP estimate years",
            description = "The years the CPP estimate calculator computes, each estimated when a table it"
                    + " reads isn't published for it (the latest earlier one stands in, grown with"
                    + " inflation where indexed), with the provinces whose rules it has; and the"
                    + " province a request that names none is taken to be in.")
    @GetMapping("/estimate/years")
    public CalculatorYears estimateYears() {
        return publishedYears.of(calculator);
    }

    @Operation(
            summary = "CPP statement",
            description = "A CPP Statement of Contributions read from its text, as copied from My Service"
                    + " Canada Account (a line a year, a range of years on one line): the pensionable"
                    + " earnings by year, for personal-benefit-cpp-estimate's earnings.")
    @PostMapping("/statement")
    public CppStatement statement(@RequestBody CppStatementRequest request) {
        return inputs.statement(request);
    }
}
