package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.reference.CalculatorYears;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator.MarginalRates;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator.MarginalRatesRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Year;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
class PersonalTaxController {

    private final PersonalTaxCalculator calculator;
    private final PersonalTaxNormalizer normalizer;
    private final PublishedYears publishedYears;

    @Operation(
            summary = "Personal tax",
            description = "A person's or a couple's income tax for one year, from their income by type, as"
                    + " their returns would have it: each person's return by its lines (total, net and"
                    + " taxable income, federal and provincial tax and credits, the OAS recovery tax,"
                    + " minimum tax), their CPP and EI contributions and what's left after tax. For a"
                    + " couple, it picks the pension split and who claims the shared credits for the"
                    + " lowest household tax, and gives each person's instalments for the year and next"
                    + " year's instalment reminder. Amounts are the year's, nominal.")
    @PostMapping("/api/v1/personal/tax")
    public PersonalTaxResponse calculate(@RequestBody PersonalTaxRequest request) {
        return calculator.calculate(normalizer.normalize(request));
    }

    @Operation(
            summary = "Personal tax years",
            description = "The years the personal tax calculator computes, each estimated when a table it"
                    + " reads isn't published for it (the latest earlier one stands in, grown with"
                    + " inflation where indexed), with the provinces whose rules it has; and the"
                    + " province a request that names none is taken to be in.")
    @GetMapping("/api/v1/personal/tax/years")
    public CalculatorYears years() {
        return publishedYears.of(calculator);
    }

    @Operation(
            summary = "Marginal tax rates",
            description = "A person's combined federal and provincial marginal tax rates for a year, as"
                    + " bands of their other income: on ordinary income (each band's top a natural"
                    + " target for filling a bracket) and on a dividend of each type, with the OAS"
                    + " recovery threshold. The province left out is the default; the age left out, 60.")
    @GetMapping("/api/v1/personal/tax/marginal-rates")
    public MarginalRates marginalRates(
            @RequestParam Year year,
            @RequestParam(required = false) Province province,
            // The spec's word for MarginalRatesRequest's @Min(0), which the calculator's validation enforces: a
            // constraint here would turn on Spring's method validation, whose 400 isn't the API's.
            @RequestParam(required = false)
                    @Parameter(schema = @Schema(type = "integer", format = "int32", minimum = "0"))
                    Integer age) {
        var normalized = normalizer.normalize(MarginalRatesRequest.builder()
                .year(year)
                .province(province)
                .age(age)
                .build());
        return calculator.marginalRates(
                normalized.year(), requireNonNull(normalized.province()), requireNonNull(normalized.age()));
    }
}
