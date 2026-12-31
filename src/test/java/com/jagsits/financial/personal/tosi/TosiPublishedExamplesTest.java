package com.jagsits.financial.personal.tosi;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.testing.PublishedExamples;
import com.jagsits.financial.common.validation.InvalidRequestException;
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
 * The TOSI exclusions against every example CRA and Finance publish that the request can take
 * (src/test/resources/published/tosi, {@link PublishedExamples}). The examples are mostly in words: each expected
 * {@code value} (an exclusion, whether a dividend is excluded, the split income) at its JSON pointer is what the
 * {@code quoted} words say; a file of several people is one case each ({@code cases}).
 */
class TosiPublishedExamplesTest implements WithAssertions {

    private static final JsonMapper JSON = Json.mapper();
    private static final File FOLDER = new File("src/test/resources/published/tosi");

    static Stream<Arguments> examples() {
        var files = Objects.requireNonNull(FOLDER.listFiles((_, name) -> name.endsWith(".json")));
        Arrays.sort(files);
        var examples = new ArrayList<Arguments>();
        for (var file : files) {
            JsonNode doc = JSON.readTree(file);
            assertSourced(file, doc.get("source"));
            if (doc.has("cases")) {
                for (var example : doc.get("cases")) {
                    examples.add(Arguments.of(
                            Named.of(file.getName() + " [" + example.get("name").asString() + "]", example)));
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
    void agreesWithTheSource(JsonNode example) throws Exception {
        String quote = example.get("quote").asString();
        var expected = example.get("expected").valueStream().toList();
        assertThat(expected).as("expected figures").isNotEmpty();
        for (var figure : expected) {
            assertThat(quote)
                    .as("the source's words for %s", figure.get("path").asString())
                    .contains(figure.get("quoted").asString());
        }
        var differences = new ArrayList<String>();
        JsonNode response;
        String body;
        try {
            TosiRequest request = JSON.treeToValue(example.get("request"), TosiRequest.class);
            response = JSON.valueToTree(TosiTestUtils.calculate(request));
            body = response.toString();
        } catch (InvalidRequestException e) {
            response = JSON.readTree("{}");
            body = e.getMessage();
            differences.add("validation failed: " + e.getMessage());
        }
        for (var figure : expected) {
            String path = figure.get("path").asString();
            JsonNode got = response.at(path);
            JsonNode want = figure.get("value");
            if (!same(want, got)) {
                differences.add(path + ": published " + want + ", engine " + (got.isMissingNode() ? "none" : got));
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

    /** A number by its value, null as the response leaving the field out or null, else as written. */
    private static boolean same(JsonNode want, JsonNode got) {
        if (want.isNull()) {
            return got.isMissingNode() || got.isNull();
        }
        if (want.isNumber()) {
            return got.isNumber() && new BigDecimal(got.asString()).compareTo(new BigDecimal(want.asString())) == 0;
        }
        return want.equals(got);
    }
}
