package com.jagsits.financial.personal.registered;

import static org.apache.commons.lang3.StringUtils.split;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.testing.PublishedExamples;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.MathContext;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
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
 * The RESP calculator against every example ESDC publishes that its request can take (src/test/resources/published/resp,
 * {@link PublishedExamples}); with {@code per}, a figure is the ratio of the response's figure there, and one the source
 * gives in words is {@code as} its words with the {@code value} they make. A file of multiple scenarios or steps is one
 * case each ({@code cases}, each with its own {@code quote} or the file's). Where the source is stored as text
 * ({@code source.stored}, under src/test/resources/forms), the file's quote and each case's must be in it. Every
 * expected figure must be at its path: the response writes nil figures too. A {@code pending} case runs and is skipped
 * with its differences, failing once it passes; {@code sourceDeparts} holds the law's figure beside the source's. Wired
 * without Spring ({@link RespTestUtils}).
 */
class RespPublishedExamplesTest implements WithAssertions {

    private static final JsonMapper JSON = Json.mapper();
    private static final Path FOLDER = Path.of("src/test/resources/published/resp");
    private static final Path FORMS = Path.of("src/test/resources/forms");
    private static final Pattern SPACE = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern STEP = Pattern.compile("([^.\\[]+)(?:\\[(\\d+)])?");

    static Stream<Arguments> examples() throws IOException {
        List<String> names;
        try (var files = Files.list(FOLDER)) {
            names = files.map(f -> f.getFileName().toString())
                    .filter(n -> n.endsWith(".json"))
                    .sorted()
                    .toList();
        }
        var examples = new ArrayList<Arguments>();
        for (String name : names) {
            JsonNode file = JSON.readTree(new File(FOLDER.toFile(), name));
            if (file.has("cases")) {
                for (var example : file.get("cases")) {
                    examples.add(Arguments.of(
                            Named.of(name + " [" + example.get("name").asString() + "]", file), example));
                }
            } else {
                examples.add(Arguments.of(Named.of(name, file), file));
            }
        }
        return examples.stream();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("examples")
    void agreesWithTheSource(JsonNode file, JsonNode example) throws Exception {
        String quote = (example.has("quote") ? example : file).get("quote").asString();
        JsonNode source = file.get("source");
        for (String field : new String[] {"publisher", "document", "edition", "section", "url", "read"}) {
            assertThat(source.path(field).asString()).as("source.%s", field).isNotBlank();
        }
        if (source.has("stored")) {
            String stored = source.get("stored").asString();
            String text = normalized(Files.readString(FORMS.resolve(stored)));
            for (JsonNode quoted : List.of(file, example)) {
                if (quoted.has("quote")) {
                    assertThat(text.contains(normalized(quoted.get("quote").asString())))
                            .as("the quote is in %s", stored)
                            .isTrue();
                }
            }
        }
        var expected = example.get("expected").valueStream().toList();
        assertThat(expected).isNotEmpty();
        for (var figure : expected) {
            assertThat(quote)
                    .as("the quote holds %s", figure.get("as").asString())
                    .contains(figure.get("as").asString());
        }
        JsonNode response =
                JSON.valueToTree(RespTestUtils.calculate(JSON.treeToValue(example.get("request"), RespRequest.class)));
        var differences = new ArrayList<String>();
        for (var figure : expected) {
            String path = figure.get("path").asString();
            BigDecimal value = amount(response, path);
            if (figure.has("per")) {
                value = value.divide(amount(response, figure.get("per").asString()), MathContext.DECIMAL64);
            }
            BigDecimal published = figure.has("value")
                    ? figure.get("value").decimalValue()
                    : published(figure.get("as").asString());
            if (figure.has(PublishedExamples.SOURCE_DEPARTS)) {
                var departs = figure.get(PublishedExamples.SOURCE_DEPARTS);
                for (var field : List.of("engine", "departs", "provision")) {
                    assertThat(departs.hasNonNull(field))
                            .as("%s's sourceDeparts has its %s", path, field)
                            .isTrue();
                }
                assertThat(value)
                        .as("%s agrees with the source now: remove its sourceDeparts", path)
                        .isNotEqualByComparingTo(published);
                assertThat(value)
                        .as("%s, the law's figure recorded beside the source's (%s)", path, departs.get("departs"))
                        .isEqualByComparingTo(departs.get("engine").decimalValue());
            } else if (value.compareTo(published) != 0) {
                differences.add(path + ": published " + figure.get("as").asString() + ", engine " + value);
            }
        }
        if (example.has("pending")) {
            assertThat(differences)
                    .as("a pending example that passes: remove its pending mark")
                    .isNotEmpty();
            Assumptions.abort(example.get("pending").asString() + " (" + differences + ")");
        }
        assertThat(differences).as("%s", response).isEmpty();
    }

    /** The figure at the path: the RESP response writes nil figures too, so a path with none there is mistyped. */
    private static BigDecimal amount(JsonNode response, String path) {
        JsonNode value = at(response, path);
        if (!value.isNumber()) {
            throw new AssertionError("No figure at " + path);
        }
        return value.decimalValue();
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

    /** A figure as published: "$ 1,037.00" is 1037.00, "8.4%" is 0.084, a year "2027" is 2027. */
    private static BigDecimal published(String figure) {
        String digits =
                figure.replace("$", "").replace(",", "").replace("%", "").strip();
        BigDecimal value = new BigDecimal(digits);
        return figure.endsWith("%") ? value.movePointLeft(2) : value;
    }
}
