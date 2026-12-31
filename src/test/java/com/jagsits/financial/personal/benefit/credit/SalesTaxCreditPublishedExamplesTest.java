package com.jagsits.financial.personal.benefit.credit;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.testing.PublishedExamples;
import java.io.File;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The sales tax credits against every published example (src/test/resources/published/sales-tax-credits,
 * {@link PublishedExamples}). CRA shows a month's benefit as the year's twelfth cut to the cent where the API writes it
 * to the nearest: a figure marked {@code cut} is the engine's or a cent less. A figure given as {@code equals} another
 * path is the same as the response's there (a lump sum the year's whole).
 */
class SalesTaxCreditPublishedExamplesTest implements WithAssertions {

    private static final JsonMapper JSON = Json.mapper();
    private static final File FOLDER = new File("src/test/resources/published/sales-tax-credits");
    private static final BigDecimal CENT = new BigDecimal("0.01");

    static Stream<Arguments> examples() {
        var files = Objects.requireNonNull(FOLDER.listFiles((_, name) -> name.endsWith(".json")));
        Arrays.sort(files);
        var examples = new ArrayList<Arguments>();
        for (var file : files) {
            JsonNode doc = JSON.readTree(file);
            assertSourced(file, doc.get("source"));
            if (doc.has("cases")) {
                var cases = doc.get("cases").valueStream().toList();
                for (int i = 0; i < cases.size(); i++) {
                    examples.add(Arguments.of(Named.of(file.getName() + " [" + i + "]", cases.get(i))));
                }
            } else {
                examples.add(Arguments.of(Named.of(file.getName(), doc)));
            }
        }
        return examples.stream();
    }

    private static void assertSourced(File file, JsonNode source) {
        for (var field : List.of("publisher", "document", "edition", "section", "url", "read")) {
            if (source == null || !source.hasNonNull(field)) {
                throw new IllegalStateException(file.getName() + ": its source has no " + field);
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("examples")
    void givesThePublishedFigures(JsonNode example) throws Exception {
        String quote = example.get("quote").asString();
        var expected = example.get("expected").valueStream().toList();
        assertThat(expected).as("expected figures").isNotEmpty();
        for (var figure : expected) {
            assertThat(quote)
                    .as("the source's words for %s", figure.get("path").asString())
                    .contains(figure.get("quoted").asString());
        }
        var request = JSON.treeToValue(example.get("request"), SalesTaxCreditCalculator.SalesTaxCreditsRequest.class);
        var body = JSON.writeValueAsString(SalesTaxCreditsTestUtils.calculate(request));
        JsonNode response = JSON.readTree(body);
        var differences = new ArrayList<String>();
        for (var figure : expected) {
            String path = figure.get("path").asString();
            BigDecimal got = amount(response.at(path));
            BigDecimal want = figure.has("equals")
                    ? amount(response.at(figure.get("equals").asString()))
                    : new BigDecimal(figure.get("value").asString());
            BigDecimal over = got.subtract(want);
            boolean same = figure.has("cut") ? over.signum() >= 0 && over.compareTo(CENT) <= 0 : over.signum() == 0;
            if (figure.has("sourceRounds")) {
                var rounds = figure.get("sourceRounds");
                for (var field : List.of("engine", "rounds", "provision")) {
                    assertThat(rounds.hasNonNull(field))
                            .as("%s's sourceRounds has its %s", path, field)
                            .isTrue();
                }
                assertThat(same)
                        .as("%s agrees with the source now: remove its sourceRounds", path)
                        .isFalse();
                assertThat(got)
                        .as("%s, the law's figure recorded beside the source's (%s)", path, rounds.get("rounds"))
                        .isEqualByComparingTo(
                                new BigDecimal(rounds.get("engine").asString()));
                assertThat(over.abs())
                        .as("%s: a difference of more than rounding is a disagreement, not the source's rounding", path)
                        .isLessThanOrEqualTo(PublishedExamples.roundingLimit(rounds));
            } else if (!same) {
                differences.add(path + ": published " + want + ", engine " + got);
            }
        }
        if (example.has("pending")) {
            assertThat(differences)
                    .as("a pending example that passes: remove its pending mark")
                    .isNotEmpty();
            Assumptions.abort(example.get("pending").asString() + " (" + differences + ")");
        }
        assertThat(differences).as(body).isEmpty();
    }

    private static BigDecimal amount(JsonNode node) {
        return node.isMissingNode() ? BigDecimal.ZERO : new BigDecimal(node.asString());
    }
}
