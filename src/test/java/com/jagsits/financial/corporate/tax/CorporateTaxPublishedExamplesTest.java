package com.jagsits.financial.corporate.tax;

import static org.apache.commons.lang3.StringUtils.split;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.testing.PublishedExamples;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.NullNode;

/**
 * The corporate tax calculator against every example CRA publishes that its request can take
 * (src/test/resources/published/corporate-tax, {@link PublishedExamples}): each figure a T2 line at its path. A figure
 * the source writes as a sum ("($75,000+$55,000)") is {@code as} its words with the {@code value} they make, and a
 * date or word likewise. A {@code pending} example runs and is skipped with its differences, failing once it passes;
 * an {@code otherYear} one is skipped with its reason; {@code sourceRounds}, {@code sourceMethod} and
 * {@code sourceDeparts} hold the law's figure beside the source's. Each source is stored as text
 * ({@code source.stored}, under src/test/resources/forms), and the quote must be in it.
 */
class CorporateTaxPublishedExamplesTest implements WithAssertions {

    private static final JsonMapper JSON = Json.mapper();
    private static final Path FOLDER = Path.of("src/test/resources/published/corporate-tax");
    private static final Path FORMS = Path.of("src/test/resources/forms");
    private static final Pattern SPACE = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);
    private static final String SOURCE_ROUNDS = "sourceRounds";
    private static final Pattern STEP = Pattern.compile("([^.\\[]+)(?:\\[(\\d+)])?");

    private final CorporateTaxCalculator calculator = CorporateTaxTestUtils.calculator();
    private final CorporateTaxNormalizer normalizer = CorporateTaxTestUtils.normalizer();

    static Stream<String> examples() throws IOException {
        try (var files = Files.list(FOLDER)) {
            return files
                    .map(f -> f.getFileName().toString())
                    .filter(n -> n.endsWith(".json"))
                    .sorted()
                    .toList()
                    .stream();
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("examples")
    void agreesWithTheSource(String name) throws Exception {
        JsonNode example = JSON.readTree(new File(FOLDER.toFile(), name));
        String quote = example.get("quote").asString();
        for (String field : new String[] {"publisher", "document", "edition", "section", "url", "read"}) {
            assertThat(example.get("source").path(field).asString())
                    .as("source.%s", field)
                    .isNotBlank();
        }
        String stored = example.get("source").path("stored").asString();
        assertThat(stored).as("source.stored").isNotBlank();
        assertThat(normalized(Files.readString(FORMS.resolve(stored))).contains(normalized(quote)))
                .as("the quote is in %s", stored)
                .isTrue();
        var expected = example.get("expected").valueStream().toList();
        assertThat(expected).isNotEmpty();
        for (var figure : expected) {
            assertThat(quote)
                    .as("the quote holds %s", figure.get("as").asString())
                    .contains(figure.get("as").asString());
        }
        if (example.has("otherYear")) {
            Assumptions.abort(example.get("otherYear").asString());
        }
        var request = JSON.treeToValue(example.get("request"), CorporateTaxRequest.class);
        JsonNode response = JSON.valueToTree(calculator.calculate(normalizer.normalize(request)));
        var differences = new ArrayList<String>();
        for (var figure : expected) {
            String path = figure.get("path").asString();
            JsonNode got = at(response, path);
            if (figure.has(PublishedExamples.SOURCE_DEPARTS)) {
                var departs = figure.get(PublishedExamples.SOURCE_DEPARTS);
                for (var field : List.of("engine", "departs", "provision")) {
                    assertThat(departs.hasNonNull(field))
                            .as("%s's sourceDeparts has its %s", path, field)
                            .isTrue();
                }
                assertThat(same(got, figure))
                        .as("%s agrees with the source now: remove its sourceDeparts", path)
                        .isFalse();
                assertThat(same(got, departs.get("engine")))
                        .as("%s, the law's figure recorded beside the source's (%s)", path, departs.get("departs"))
                        .isTrue();
            } else if (figure.has(PublishedExamples.SOURCE_METHOD)) {
                var method = figure.get(PublishedExamples.SOURCE_METHOD);
                for (var field : List.of("engine", "method", "provision")) {
                    assertThat(method.hasNonNull(field))
                            .as("%s's sourceMethod has its %s", path, field)
                            .isTrue();
                }
                assertThat(same(got, figure))
                        .as("%s agrees with the source now: remove its sourceMethod", path)
                        .isFalse();
                assertThat(same(got, method.get("engine")))
                        .as("%s, the law's figure recorded beside the source's (%s)", path, method.get("method"))
                        .isTrue();
            } else if (figure.has(SOURCE_ROUNDS)) {
                var rounds = figure.get(SOURCE_ROUNDS);
                for (var field : List.of("engine", "rounds", "provision")) {
                    assertThat(rounds.hasNonNull(field))
                            .as("%s's sourceRounds has its %s", path, field)
                            .isTrue();
                }
                assertThat(same(got, figure))
                        .as("%s agrees with the source now: remove its sourceRounds", path)
                        .isFalse();
                assertThat(amount(got))
                        .as("%s, the law's figure recorded beside the source's (%s)", path, rounds.get("rounds"))
                        .isEqualByComparingTo(rounds.get("engine").decimalValue());
                assertThat(amount(got).subtract(expectedAmount(figure)).abs())
                        .as("%s: a difference of more than rounding is a disagreement, not the source's rounding", path)
                        .isLessThanOrEqualTo(PublishedExamples.roundingLimit(rounds));
            } else if (!same(got, figure)) {
                differences.add(path + ": published " + figure.path("value") + " "
                        + figure.get("as").asString() + ", engine " + got);
            }
        }
        if (example.has("pending")) {
            assertThat(differences)
                    .as("a pending example that passes: remove its pending mark")
                    .isNotEmpty();
            Assumptions.abort(example.get("pending").asString() + " (" + differences + ")");
        }
        assertThat(differences).as(response.toString()).isEmpty();
    }

    /** The engine's figure is the expected one: its {@code value} (a date, a word, a sum), else its words' amount. */
    private static boolean same(JsonNode got, JsonNode figure) {
        if (figure.isNumber()) {
            return amount(got).compareTo(figure.decimalValue()) == 0;
        }
        if (figure.isString()) {
            return got.equals(figure);
        }
        if (figure.has("value")) {
            JsonNode value = figure.get("value");
            return value.isNumber()
                    ? amount(got).compareTo(value.decimalValue()) == 0
                    : (got.isMissingNode() ? NullNode.getInstance() : got).equals(value);
        }
        return amount(got).compareTo(published(figure.get("as").asString())) == 0;
    }

    private static BigDecimal expectedAmount(JsonNode figure) {
        return figure.has("value")
                ? figure.get("value").decimalValue()
                : published(figure.get("as").asString());
    }

    private static BigDecimal amount(JsonNode value) {
        return value.isMissingNode() || value.isNull() ? BigDecimal.ZERO : value.decimalValue();
    }

    private static JsonNode at(JsonNode node, String path) {
        JsonNode current = node;
        for (String step : split(path, '.')) {
            var m = STEP.matcher(step);
            if (!m.matches()) {
                throw new IllegalArgumentException("Not a path: " + path);
            }
            current = current.path(m.group(1));
            if (m.group(2) != null) {
                current = current.path(Integer.parseInt(m.group(2)));
            }
        }
        return current;
    }

    /** Text with its runs of white space as one space, as a quote may join a source's lines. */
    private static String normalized(String text) {
        return SPACE.matcher(text).replaceAll(" ").strip();
    }

    /** A figure as published: "$ 1,037.00" is 1037.00, "8.4%" is 0.084. */
    private static BigDecimal published(String figure) {
        String digits =
                figure.replace("$", "").replace(",", "").replace("%", "").strip();
        BigDecimal value = new BigDecimal(digits);
        return figure.endsWith("%") ? value.movePointLeft(2) : value;
    }
}
