package com.jagsits.financial.corporate.association;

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
class AssociationController {

    private final AssociationCalculator calculator;
    private final AssociationNormalizer normalizer;
    private final PublishedYears publishedYears;

    @Operation(
            summary = "Related and associated corporations",
            description = "A tax year of corporations and who holds their shares, by class, votes and"
                    + " value, with the individuals related to each other: which corporations are"
                    + " associated (sharing the small business limit) and related, each one's T2"
                    + " Schedule 9, and the associated groups.")
    @PostMapping("/api/v1/corporate/association")
    public AssociationResponse calculate(@RequestBody AssociationRequest request) {
        return calculator.calculate(normalizer.normalize(request));
    }

    @Operation(
            summary = "Corporate association years",
            description = "The years the related and associated corporations calculator computes, each"
                    + " estimated when a table it reads isn't published for it (the latest earlier one"
                    + " stands in, grown with inflation where indexed), with the provinces whose rules"
                    + " it has; and the province a request that names none is taken to be in.")
    @GetMapping("/api/v1/corporate/association/years")
    public CalculatorYears years() {
        return publishedYears.of(calculator);
    }
}
