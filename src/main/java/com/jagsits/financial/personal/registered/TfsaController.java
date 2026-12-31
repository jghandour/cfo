package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.reference.CalculatorYears;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.personal.registered.TfsaCalculator.TfsaRequest;
import com.jagsits.financial.personal.registered.TfsaCalculator.TfsaResponse;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class TfsaController {

    private final TfsaCalculator calculator;
    private final TfsaNormalizer normalizer;
    private final PublishedYears publishedYears;

    @Operation(
            summary = "TFSA room and excess contributions",
            description = "One person's TFSA year: the room it gives (last year's unused room, its"
                    + " withdrawals and the year's dollar limit), its excess month by month as RC243"
                    + " Schedule A works it out, the 1% a month on it, and the unused room at the"
                    + " year's end.")
    @PostMapping("/api/v1/personal/registered/tfsa")
    public TfsaResponse tfsa(@RequestBody TfsaRequest request) {
        return calculator.calculate(normalizer.normalize(request));
    }

    @Operation(
            summary = "TFSA years",
            description = "The years the TFSA room and excess contributions calculator computes, each"
                    + " estimated when a table it reads isn't published for it (the latest earlier one"
                    + " stands in, grown with inflation where indexed), with the provinces whose rules"
                    + " it has; and the province a request that names none is taken to be in.")
    @GetMapping("/api/v1/personal/registered/tfsa/years")
    public CalculatorYears years() {
        return publishedYears.of(calculator);
    }
}
