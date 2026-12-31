package com.jagsits.financial.estate;

import static org.apache.commons.lang3.StringUtils.split;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.testing.PublishedExamples;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.PropertyAtDeathRequest;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.NullNode;

/**
 * The property at death calculator itself, without the endpoint, against every example CRA publishes that its request
 * can take (src/test/resources/published/property-at-death, {@link PublishedExamples}): each figure the source's words,
 * a dollar amount at the response's path.
 */
class PropertyAtDeathPublishedExamplesTest implements WithAssertions {

    private static final JsonMapper JSON = Json.mapper();
    private static final Path FOLDER = Path.of("src/test/resources/published/property-at-death");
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
        var expected = example.get("expected").valueStream().toList();
        assertThat(expected).isNotEmpty();
        for (var figure : expected) {
            assertThat(quote)
                    .as("the quote holds %s", figure.get("as").asString())
                    .contains(figure.get("as").asString());
        }
        if (example.has("pending")) {
            assertThat(example.get("pending").asString()).isNotBlank();
            return;
        }
        JsonNode response = JSON.valueToTree(PropertyAtDeathTestUtils.calculate(
                JSON.treeToValue(example.get("request"), PropertyAtDeathRequest.class)));
        for (var figure : expected) {
            String path = figure.get("path").asString();
            if (figure.has("value")) {
                JsonNode value = at(response, path);
                assertThat(value.isMissingNode() ? NullNode.getInstance() : value)
                        .as(path)
                        .isEqualTo(figure.get("value"));
            } else {
                assertThat(amount(response, path))
                        .as(path)
                        .isEqualByComparingTo(published(figure.get("as").asString()));
            }
        }
    }

    private static BigDecimal amount(JsonNode response, String path) {
        JsonNode value = at(response, path);
        return value.isMissingNode() ? BigDecimal.ZERO : value.decimalValue();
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

    /** A figure as published: "$ 1,037.00" is 1037.00, "8.4%" is 0.084. */
    private static BigDecimal published(String figure) {
        String digits =
                figure.replace("$", "").replace(",", "").replace("%", "").strip();
        BigDecimal value = new BigDecimal(digits);
        return figure.endsWith("%") ? value.movePointLeft(2) : value;
    }
}
