package com.jagsits.financial.personal.benefit.child;

import com.jagsits.financial.common.reference.CalculatorYears;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitRequest;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitResponse;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class ChildBenefitController {

    private final ChildBenefitCalculator calculator;
    private final ChildBenefitNormalizer normalizer;
    private final PublishedYears publishedYears;

    @Operation(
            summary = "Child benefits",
            description = "A benefit year's child benefits (July to June) from the adjusted family net"
                    + " income of the calendar year before it and the children's ages: the Canada Child"
                    + " Benefit and the province's own child benefit, by month.")
    @PostMapping("/api/v1/personal/benefit/child")
    public ChildBenefitResponse childBenefits(@RequestBody ChildBenefitRequest request) {
        return calculator.calculate(normalizer.normalize(request));
    }

    @Operation(
            summary = "Child benefits years",
            description = "The years the child benefits calculator computes, each estimated when a table it"
                    + " reads isn't published for it (the latest earlier one stands in, grown with"
                    + " inflation where indexed), with the provinces whose rules it has; and the"
                    + " province a request that names none is taken to be in.")
    @GetMapping("/api/v1/personal/benefit/child/years")
    public CalculatorYears years() {
        return publishedYears.of(calculator);
    }
}
