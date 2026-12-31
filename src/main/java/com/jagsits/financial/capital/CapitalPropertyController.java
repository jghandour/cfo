package com.jagsits.financial.capital;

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
class CapitalPropertyController {

    private final CapitalPropertyCalculator capitalPropertyCalculator;
    private final CapitalPropertyNormalizer normalizer;
    private final PublishedYears publishedYears;

    @Operation(
            summary = "Capital property losses",
            description = "People's, corporations' and trusts' trades of the same securities, in their own"
                    + " and their registered plans' accounts, with who is married to and controls whom"
                    + " each year: each loss a person can't claim because they or an affiliated person"
                    + " bought the property back within 30 days (a superficial loss) and the cost it"
                    + " adds to what replaced it, each loss a corporation or a trust must suspend for"
                    + " the same reason and when it's realized, and each owner's year on Schedule 3,"
                    + " Schedule 6 or the T3's Schedule 1.")
    @PostMapping("/api/v1/capital-property")
    public CapitalPropertyResponse capitalProperty(@RequestBody CapitalPropertyRequest request) {
        return capitalPropertyCalculator.calculate(normalizer.normalize(request));
    }

    @Operation(
            summary = "Capital property years",
            description = "The years the capital property losses calculator computes, each estimated when a"
                    + " table it reads isn't published for it (the latest earlier one stands in, grown"
                    + " with inflation where indexed), with the provinces whose rules it has; and the"
                    + " province a request that names none is taken to be in.")
    @GetMapping("/api/v1/capital-property/years")
    public CalculatorYears years() {
        return publishedYears.of(capitalPropertyCalculator);
    }
}
