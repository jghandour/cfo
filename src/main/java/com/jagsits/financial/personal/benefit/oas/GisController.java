package com.jagsits.financial.personal.benefit.oas;

import com.jagsits.financial.common.reference.CalculatorYears;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.personal.benefit.oas.GisCalculator.GisResponse;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class GisController {

    private final GisCalculator calculator;
    private final GisNormalizer normalizer;
    private final PublishedYears publishedYears;

    @Operation(
            summary = "Guaranteed Income Supplement",
            description = "The Guaranteed Income Supplement for a month and each month of its year, from"
                    + " the base year's income (the calendar year before the July-to-June benefit year)"
                    + " of the pensioner and any spouse, net of OAS and GIS, with a spouse's Allowance"
                    + " (60 to 64) and the provincial top-up where the province has one; or a"
                    + " survivor's Allowance for the Survivor.")
    @PostMapping("/api/v1/personal/benefit/oas/gis")
    public GisResponse gis(@RequestBody GisRequest request) {
        return calculator.calculate(normalizer.normalize(request));
    }

    @Operation(
            summary = "GIS years",
            description = "The years the Guaranteed Income Supplement calculator computes, each estimated"
                    + " when a table it reads isn't published for it (the latest earlier one stands in,"
                    + " grown with inflation where indexed), with the provinces whose rules it has; and"
                    + " the province a request that names none is taken to be in.")
    @GetMapping("/api/v1/personal/benefit/oas/gis/years")
    public CalculatorYears years() {
        return publishedYears.of(calculator);
    }
}
