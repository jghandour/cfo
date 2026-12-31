package com.jagsits.financial.estate;

import com.jagsits.financial.common.reference.CalculatorYears;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.estate.EstateIncomeTaxCalculator.EstateIncomeTax;
import com.jagsits.financial.estate.ProbateCalculator.Probate;
import com.jagsits.financial.estate.ProbateCalculator.ProbateRequest;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.PropertyAtDeathRequest;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class EstateController {

    private final ProbateCalculator probateCalculator;
    private final ProbateNormalizer probateNormalizer;
    private final EstateIncomeTaxCalculator estateIncomeTaxCalculator;
    private final EstateIncomeTaxNormalizer estateIncomeTaxNormalizer;
    private final SharesAtDeathCalculator sharesAtDeathCalculator;
    private final SharesAtDeathNormalizer sharesAtDeathNormalizer;
    private final PropertyAtDeathCalculator propertyAtDeathCalculator;
    private final PropertyAtDeathNormalizer propertyAtDeathNormalizer;
    private final PublishedYears publishedYears;

    @Operation(
            summary = "Probate",
            description = "What a person owned at death, each asset at its value then and how it passes (by"
                    + " will, to a named beneficiary, jointly): the estate's value for probate and the"
                    + " probate fees or tax in their province.")
    @PostMapping("/api/v1/estate/probate")
    public Probate probate(@RequestBody ProbateRequest request) {
        return probateCalculator.calculate(probateNormalizer.normalize(request));
    }

    @Operation(
            summary = "Probate years",
            description = "The years the probate calculator computes, each estimated when a table it reads"
                    + " isn't published for it (the latest earlier one stands in, grown with inflation"
                    + " where indexed), with the provinces whose rules it has; and the province a"
                    + " request that names none is taken to be in.")
    @GetMapping("/api/v1/estate/probate/years")
    public CalculatorYears probateYears() {
        return publishedYears.of(probateCalculator);
    }

    @Operation(
            summary = "The estate's income tax",
            description = "A graduated rate estate's income for a tax year and what of it the estate paid"
                    + " or made payable to beneficiaries: the estate's own tax on what it keeps, as its"
                    + " T3 return would have it, and the year's instalments by each option: on the"
                    + " year's own tax (the current-year option) and on its last two T3s (the"
                    + " prior-year and no-calculation options, CRA's reminders).")
    @PostMapping("/api/v1/estate/income-tax")
    public EstateIncomeTax incomeTax(@RequestBody EstateIncomeTaxRequest request) {
        return estateIncomeTaxCalculator.calculate(estateIncomeTaxNormalizer.normalize(request));
    }

    @Operation(
            summary = "Estate income tax years",
            description = "The years the estate income tax calculator computes, each estimated when a table"
                    + " it reads isn't published for it (the latest earlier one stands in, grown with"
                    + " inflation where indexed), with the provinces whose rules it has; and the"
                    + " province a request that names none is taken to be in.")
    @GetMapping("/api/v1/estate/income-tax/years")
    public CalculatorYears incomeTaxYears() {
        return publishedYears.of(estateIncomeTaxCalculator);
    }

    @Operation(
            summary = "Private shares at death",
            description = "Shareholders' deaths with their shares of private corporations: the household's"
                    + " final returns without the shares, each corporation's year ending with its"
                    + " wind-up, and each holding's cost base and value, to compare the ways of taxing"
                    + " them once rather than twice.")
    @PostMapping("/api/v1/estate/shares-at-death")
    public SharesAtDeath sharesAtDeath(@RequestBody SharesAtDeathRequest request) {
        return sharesAtDeathCalculator.calculate(sharesAtDeathNormalizer.normalize(request));
    }

    @Operation(
            summary = "Shares at death years",
            description = "The years the private shares at death calculator computes, each estimated when a"
                    + " table it reads isn't published for it (the latest earlier one stands in, grown"
                    + " with inflation where indexed), with the provinces whose rules it has; and the"
                    + " province a request that names none is taken to be in.")
    @GetMapping("/api/v1/estate/shares-at-death/years")
    public CalculatorYears sharesAtDeathYears() {
        return publishedYears.of(sharesAtDeathCalculator);
    }

    @Operation(
            summary = "Property at death",
            description = "What a person held at death, each property's kind, value, cost and who it passes"
                    + " to: capital property deemed sold or rolled over to a spouse, a principal"
                    + " residence's exemption, an RRSP's or RRIF's value as the deceased's or the"
                    + " spouse's income, a TFSA to its successor holder, and the final return's and the"
                    + " spouse's lines and slip boxes.")
    @PostMapping("/api/v1/estate/property-at-death")
    public PropertyAtDeath propertyAtDeath(@RequestBody PropertyAtDeathRequest request) {
        return propertyAtDeathCalculator.calculate(propertyAtDeathNormalizer.normalize(request));
    }

    @Operation(
            summary = "Property at death years",
            description = "The years the property at death calculator computes, each estimated when a table"
                    + " it reads isn't published for it (the latest earlier one stands in, grown with"
                    + " inflation where indexed), with the provinces whose rules it has; and the"
                    + " province a request that names none is taken to be in.")
    @GetMapping("/api/v1/estate/property-at-death/years")
    public CalculatorYears propertyAtDeathYears() {
        return publishedYears.of(propertyAtDeathCalculator);
    }
}
