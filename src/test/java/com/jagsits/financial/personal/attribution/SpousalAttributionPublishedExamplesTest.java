package com.jagsits.financial.personal.attribution;

import static org.apache.commons.lang3.StringUtils.split;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.testing.PublishedExamples;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The spousal attribution calculator against every example CRA publishes that its request can take
 * (src/test/resources/published/spousal-attribution, {@link PublishedExamples}): each figure the source's words, a dollar
 * amount at the response's path. A {@code pending} example runs and is skipped with its differences, failing once it
 * passes. Each source is stored as text ({@code source.stored}, under src/test/resources/forms), and the quote must be
 * in it.
 */
class SpousalAttributionPublishedExamplesTest implements WithAssertions {

    private static final JsonMapper JSON = Json.mapper();
    private static final Path FOLDER = Path.of("src/test/resources/published/spousal-attribution");
    private static final Path FORMS = Path.of("src/test/resources/forms");
    private static final Pattern SPACE = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern STEP = Pattern.compile("([^.\\[]+)(?:\\[(\\d+)])?");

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
        SpousalAttributionRequest request = JSON.treeToValue(example.get("request"), SpousalAttributionRequest.class);
        JsonNode response = JSON.valueToTree(SpousalAttributionTestUtils.CALCULATOR.calculate(
                SpousalAttributionTestUtils.NORMALIZER.normalize(request)));
        var differences = new ArrayList<String>();
        for (var figure : expected) {
            String path = figure.get("path").asString();
            BigDecimal got = amount(at(response, path));
            if (got.compareTo(published(figure.get("as").asString())) != 0) {
                differences.add(path + ": published " + figure.get("as").asString() + ", engine " + got);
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

    /** A figure as published: "$1,100" is 1100. */
    private static BigDecimal published(String figure) {
        return new BigDecimal(figure.replace("$", "").replace(",", "").strip());
    }
}
