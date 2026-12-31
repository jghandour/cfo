package com.jagsits.financial.personal.registered;

import static org.apache.commons.lang3.StringUtils.split;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.personal.registered.FhsaCalculator.FhsaRequest;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The FHSA calculator against every example CRA publishes that its request can take
 * (src/test/resources/published/fhsa), without Spring ({@link FhsaTestUtils}).
 */
class FhsaPublishedExamplesTest implements WithAssertions {

    private static final JsonMapper JSON = Json.mapper();
    private static final Path FOLDER = Path.of("src/test/resources/published/fhsa");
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
        List<JsonNode> cases =
                example.has("cases") ? example.get("cases").valueStream().toList() : List.of(example);
        for (JsonNode c : cases) {
            var expected = c.get("expected");
            assertThat(expected.size()).isPositive();
            FhsaRequest request = JSON.treeToValue(c.get("request"), FhsaRequest.class);
            JsonNode response = JSON.valueToTree(FhsaTestUtils.calculate(request));
            for (var entry : expected.properties()) {
                String path = entry.getKey();
                JsonNode figure = entry.getValue();
                assertThat(quote)
                        .as("the quote holds %s", figure.get("as").asString())
                        .contains(figure.get("as").asString());
                assertThat(amount(response, path))
                        .as("%s (%s)", path, c.path("name").asString(""))
                        .isEqualByComparingTo(figure.get("value").decimalValue());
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
}
