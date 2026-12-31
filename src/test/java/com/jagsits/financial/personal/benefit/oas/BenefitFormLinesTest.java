package com.jagsits.financial.personal.benefit.oas;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormAmount;
import com.jagsits.financial.common.form.FormAmounts;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The T4A(OAS) slip's boxes the benefit calculators fill, for a calendar year: the GIS's net supplements (box 21, the
 * return's lines 14600 and 25000) are the response's annual total, and each OAS estimate's gross pension (box 18, line
 * 11300) its nominal annual pension, with its recovery tax (lines 23500 and 42200).
 */
class BenefitFormLinesTest implements WithAssertions {

    private static final Path SCENARIOS = Path.of("src/test/resources/scenarios");

    static Stream<String> gis() throws IOException {
        return scenarios("gis");
    }

    static Stream<String> oas() throws IOException {
        return scenarios("oas-estimate");
    }

    private static Stream<String> scenarios(String endpoint) throws IOException {
        try (var dirs = Files.list(SCENARIOS.resolve(endpoint))) {
            return dirs
                    .map(p -> p.getFileName().toString())
                    .filter(name -> !name.startsWith("invalid"))
                    .sorted()
                    .toList()
                    .stream();
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("gis")
    void gisNetSupplements(String scenario) {
        var request = Json.mapper()
                .readValue(
                        SCENARIOS
                                .resolve("gis")
                                .resolve(scenario)
                                .resolve("request.json")
                                .toFile(),
                        GisRequest.class);
        var gis = OasTestUtils.calculateGis(request);
        var amounts = FormAmounts.of(gis);
        // The applicant's GIS with their own Allowance or Allowance for the Survivor (a spouse's is on the spouse's
        // slip).
        Money annual = gis.annual()
                .total()
                .plus(gis.findAllowance().map(a -> a.annual().total()).orElse(Money.ZERO))
                .plus(gis.findSurvivorAllowance().map(a -> a.annual().total()).orElse(Money.ZERO));
        assertThat(line(amounts, Form.T4A_OAS, "21")).isEqualByComparingTo(annual);
        assertThat(line(amounts, Form.T1, "14600")).isEqualByComparingTo(annual);
        assertThat(line(amounts, Form.T1, "25000")).isEqualByComparingTo(annual);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("oas")
    void oasGrossPension(String scenario) {
        var request = Json.mapper()
                .readValue(
                        SCENARIOS
                                .resolve("oas-estimate")
                                .resolve(scenario)
                                .resolve("request.json")
                                .toFile(),
                        OasEstimateRequest.class);
        var estimates = switch (OasTestUtils.calculate(request)) {
            case OasCalculator.EachAgeResponse each ->
                each.estimates().stream()
                        .map(OasCalculator.AgeEstimate::estimate)
                        .toList();
            case OasOneStartResponse one -> List.of(one.pension());
        };
        estimates.forEach(estimate -> {
            var amounts = FormAmounts.of(estimate);
            Money annual = estimate.nominal().annual().gross();
            assertThat(line(amounts, Form.T4A_OAS, "18")).isEqualByComparingTo(annual);
            assertThat(line(amounts, Form.T1, "11300")).isEqualByComparingTo(annual);
            Money recovery = estimate.nominal().annual().recovery();
            assertThat(line(amounts, Form.T1, "23500")).isEqualByComparingTo(recovery);
            assertThat(line(amounts, Form.T1, "42200")).isEqualByComparingTo(recovery);
        });
    }

    private static Money line(List<FormAmount> amounts, Form form, String line) {
        return amounts.stream()
                .filter(a -> a.form() == form && a.line().equals(line))
                .map(FormAmount::amount)
                .collect(Money.summing());
    }
}
