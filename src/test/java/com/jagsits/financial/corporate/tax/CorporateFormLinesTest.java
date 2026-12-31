package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Form;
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
 * The T2 lines a corporation's tax puts on the return add up as the return adds them (Part I: line 700 = 550 - 608 -
 * 430 - 638 + 604 - 632; total tax payable: 770 = 700 + 710 + 712 + 760), for each corporate tax scenario that
 * computes. Most of them aren't in the response.
 */
class CorporateFormLinesTest implements WithAssertions {

    private static final Path SCENARIOS = Path.of("src/test/resources/scenarios/corporate-tax");

    private final CorporateTaxCalculator calculator = CorporateTaxTestUtils.calculator();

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
    void partIAddsUp(String scenario) {
        var request = Json.mapper()
                .readValue(SCENARIOS.resolve(scenario).resolve("request.json").toFile(), CorporateTaxRequest.class);
        calculator.calculate(request).corporations().values().forEach(tax -> {
            var amounts = FormAmounts.of(tax).stream()
                    .filter(a -> a.form() == Form.T2)
                    .toList();
            Function<String, Money> line = number -> amounts.stream()
                    .filter(a -> a.line().equals(number))
                    .map(FormAmount::amount)
                    .collect(Money.summing());
            // T2 page 8's N, amount K (550, 560 and 604 here) less amount M: none of M's deductions is refunded, so nil
            // at least.
            assertThat(line.apply("700"))
                    .as("700")
                    .isEqualByComparingTo(line.apply("550")
                            .plus(line.apply("560"))
                            .minus(line.apply("608"))
                            .minus(line.apply("430"))
                            .minus(line.apply("638"))
                            .plus(line.apply("604"))
                            .minus(line.apply("632"))
                            .atLeastZero());
            assertThat(line.apply("770"))
                    .as("770")
                    .isEqualByComparingTo(line.apply("700")
                            .plus(line.apply("710"))
                            .plus(line.apply("712"))
                            .plus(line.apply("760")));
            assertThat(line.apply("360")).isEqualTo(tax.taxableIncome());
        });
    }
}
