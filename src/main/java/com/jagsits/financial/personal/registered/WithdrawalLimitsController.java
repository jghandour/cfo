package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.reference.CalculatorYears;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.personal.registered.WithdrawalLimitsCalculator.WithdrawalLimits;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class WithdrawalLimitsController {

    private final WithdrawalLimitsCalculator calculator;
    private final WithdrawalLimitsNormalizer normalizer;
    private final PublishedYears publishedYears;
    private final LockedInRules rules;

    @Operation(
            summary = "RRIF and LIF withdrawal limits",
            description = "One RRIF's or LIF's year: the minimum that must be withdrawn and, for a LIF, the"
                    + " maximum its pension legislation allows, from the January 1 balance and age (or"
                    + " a younger spouse's).")
    @PostMapping("/api/v1/personal/registered/withdrawal-limits")
    public WithdrawalLimits withdrawalLimits(@RequestBody WithdrawalLimitsRequest request) {
        return calculator.calculate(normalizer.normalize(request));
    }

    @Operation(
            summary = "RRIF and LIF limits years",
            description = "The years the RRIF and LIF withdrawal limits calculator computes, each estimated"
                    + " when a table it reads isn't published for it (the latest earlier one stands in,"
                    + " grown with inflation where indexed), with the provinces whose rules it has; and"
                    + " the province a request that names none is taken to be in.")
    @GetMapping("/api/v1/personal/registered/withdrawal-limits/years")
    public CalculatorYears years() {
        return publishedYears.of(calculator);
    }

    @Operation(
            summary = "Locked-in jurisdictions",
            description = "The pension legislations the engine has a locked-in account's rules for, and the"
                    + " default for a request that names none.")
    @GetMapping("/api/v1/personal/registered/withdrawal-limits/jurisdictions")
    public LockedInRules.Offered jurisdictions() {
        return rules.offered();
    }
}
