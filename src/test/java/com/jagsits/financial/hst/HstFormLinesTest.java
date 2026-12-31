package com.jagsits.financial.hst;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.FormAmount;
import com.jagsits.financial.common.form.FormAmounts;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Function;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Each HST method's GST34 lines add up as the return adds them: net tax (line 109) is the tax collected (103) and the
 * adjustments added (104) less the input tax credits (106) and the deductions (107), for each HST wire-contract
 * scenario.
 */
class HstFormLinesTest implements WithAssertions {

    private static final Path SCENARIOS = Path.of("src/test/resources/scenarios/hst");

    static Stream<String> scenarios() throws IOException {
        try (var dirs = Files.list(SCENARIOS)) {
            return dirs
                    .map(p -> p.getFileName().toString())
                    .filter(name -> !name.startsWith("invalid"))
                    .sorted()
                    .toList()
                    .stream();
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("scenarios")
    void netTaxAddsUp(String scenario) {
        var request = Json.mapper()
                .readValue(SCENARIOS.resolve(scenario).resolve("request.json").toFile(), HstRequest.class);
        var comparison = HstTestUtils.compare(request);
        var quick = comparison.quick();
        // The quick block's regularPeriodsNetTax is the other returns' own line 109 (the regular method's, after the
        // election ends), in its netTax: the quick returns' 109 is netTax less it.
        Money quickReturns = quick.regularPeriodsNetTax() == null
                ? quick.netTax()
                : quick.netTax().minus(quick.regularPeriodsNetTax());
        assertAddsUp(comparison.regular(), comparison.regular().netTax());
        assertAddsUp(quick, quickReturns);
    }

    private void assertAddsUp(Record method, Money netTax) {
        var amounts = FormAmounts.of(method);
        Function<String, Money> line = number -> amounts.stream()
                .filter(a -> a.line().equals(number))
                .map(FormAmount::amount)
                .collect(Money.summing());
        assertThat(netTax)
                .as("109")
                .isEqualByComparingTo(line.apply("103")
                        .plus(line.apply("104"))
                        .minus(line.apply("106"))
                        .minus(line.apply("107")));
    }
}
