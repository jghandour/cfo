package com.jagsits.financial.personal.registered;

import static org.apache.commons.lang3.StringUtils.split;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.testing.PublishedExamples;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.personal.registered.TfsaCalculator.TfsaRequest;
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
 * The TFSA calculator against every example CRA publishes that its request can take
 * (src/test/resources/published/tfsa, {@link PublishedExamples}): each figure the source's words, a dollar amount at
 * the response's path; without Spring ({@link TfsaTestUtils}).
 */
class TfsaPublishedExamplesTest implements WithAssertions {

    private static final JsonMapper JSON = Json.mapper();
    private static final Path FOLDER = Path.of("src/test/resources/published/tfsa");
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
        if (example.has("otherYear")) {
            assertThat(example.get("otherYear").asString()).isNotBlank();
            return;
        }
        boolean pending = example.has("pending");
        if (pending) {
            assertThat(example.get("pending").asString()).isNotBlank();
        }
        if (pending) {
            try {
                TfsaRequest req = JSON.treeToValue(example.get("request"), TfsaRequest.class);
                JsonNode response = JSON.valueToTree(TfsaTestUtils.calculate(req));
                boolean allMatch = expected.stream().allMatch(figure -> {
                    String path = figure.get("path").asString();
                    if (figure.has("value")) {
                        JsonNode value = at(response, path);
                        return (value.isMissingNode() ? NullNode.getInstance() : value).equals(figure.get("value"));
                    }
                    return amount(response, path)
                                    .compareTo(published(figure.get("as").asString()))
                            == 0;
                });
                assertThat(allMatch)
                        .as("pending example %s now passes; remove 'pending'", name)
                        .isFalse();
            } catch (InvalidRequestException _) {
                // Pending example is still rejected as expected.
            }
            return;
        }
        TfsaRequest req = JSON.treeToValue(example.get("request"), TfsaRequest.class);
        JsonNode response = JSON.valueToTree(TfsaTestUtils.calculate(req));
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
