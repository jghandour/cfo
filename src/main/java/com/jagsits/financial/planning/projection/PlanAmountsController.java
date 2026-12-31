package com.jagsits.financial.planning.projection;

import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class PlanAmountsController {

    private final PlanAmountCatalog catalog = PlanAmountCatalog.of();

    @Operation(
            summary = "Plan amounts",
            description = "The types of amount a plan holds (label, help) and each field's, for a page to"
                    + " label and explain a plan's inputs.")
    @GetMapping("/api/v1/plan-amounts")
    public PlanAmountCatalog planAmounts() {
        return catalog;
    }
}
