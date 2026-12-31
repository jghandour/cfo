package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.testing.PublishedExamples;
import java.io.File;
import java.math.BigDecimal;
import java.math.RoundingMode;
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
 * The withdrawal limits against every published example (src/test/resources/published/withdrawal-limits,
 * {@link PublishedExamples}). {@code decimals} is the places a figure is published to: the engine's is rounded half up
 * to them before it's compared (a table's percentages). Each request is read and each response written as the endpoint
 * does, by the application's JSON mapper, without Spring.
 */
class WithdrawalLimitsPublishedExamplesTest implements WithAssertions {

    private static final JsonMapper JSON = Json.mapper();
    private static final File FOLDER = new File("src/test/resources/published/withdrawal-limits");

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
        boolean pending = example.has("pending");
        JsonNode request = example.get("request");
        if (request == null || request.isNull()) {
            assertThat(pending).as("an example without a request is pending").isTrue();
            Assumptions.abort(example.get("pending").asString());
            return;
        }
        JsonNode response = JSON.valueToTree(
                WithdrawalLimitsTestUtils.calculate(JSON.treeToValue(request, WithdrawalLimitsRequest.class)));
        String body = response.toString();
        var differences = new ArrayList<String>();
        for (var figure : expected) {
            String path = figure.get("path").asString();
            JsonNode got = response.at(path);
            JsonNode want = figure.get("value");
            boolean same = want.isNumber()
                    ? got.isNumber() && published(got, figure).compareTo(new BigDecimal(want.asString())) == 0
                    : want.asString().equals(got.asString());
            if (!same) {
                differences.add(path + ": published " + want + ", engine " + (got.isMissingNode() ? "none" : got));
            }
        }
        if (pending) {
            assertThat(differences)
                    .as("a pending example that passes: remove its pending mark")
                    .isNotEmpty();
            Assumptions.abort(example.get("pending").asString() + " (" + differences + ")");
        }
        assertThat(differences).as(body).isEmpty();
    }

    private static BigDecimal published(JsonNode got, JsonNode figure) {
        var value = new BigDecimal(got.asString());
        return figure.has("decimals") ? value.setScale(figure.get("decimals").asInt(), RoundingMode.HALF_UP) : value;
    }
}
