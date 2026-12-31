package com.jagsits.financial.personal.benefit.oas;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.LawText;
import com.jagsits.financial.common.testing.PublishedExamples;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The GIS, the Allowances and the province's top-up against every published example (src/test/resources/published/gis,
 * {@link PublishedExamples}). Where the source's figure departs from the statute, the case keeps it and gives the law's
 * beside it ({@code law}: the value, the provision and its words, which must be in the stored law), and the engine is
 * held to the law's.
 */
class GisPublishedExamplesTest implements WithAssertions {

    private static final JsonMapper JSON = Json.mapper();
    private static final File FOLDER = new File("src/test/resources/published/gis");
    private static final Path LAW = Path.of("src/test/resources/law");

    static Stream<Arguments> examples() {
        var files = Objects.requireNonNull(FOLDER.listFiles((_, name) -> name.endsWith(".json")));
        Arrays.sort(files);
        var examples = new ArrayList<Arguments>();
        for (var file : files) {
            JsonNode doc = JSON.readTree(file);
            assertSourced(file, doc.get("source"));
            var cases = doc.get("cases").valueStream().toList();
            for (int i = 0; i < cases.size(); i++) {
                examples.add(Arguments.of(Named.of(file.getName() + " [" + i + "]", cases.get(i))));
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
            if (figure.has("law")) {
                JsonNode law = figure.get("law");
                assertThat(law.get("provision").asString())
                        .as("the law's provision")
                        .isNotBlank();
                String words = law.get("words").asString();
                assertThat(storedLaw().contains(LawText.normalized(words)))
                        .as("the law's words: %s", words)
                        .isTrue();
            }
        }
        boolean pending = example.has("pending");
        var request = JSON.treeToValue(example.get("request"), GisRequest.class);
        var calculated = OasTestUtils.calculateGis(request);
        String body = JSON.writeValueAsString(calculated);
        JsonNode response = JSON.readTree(body);
        var differences = new ArrayList<String>();
        for (var figure : expected) {
            String path = figure.get("path").asString();
            JsonNode got = response.at(path);
            BigDecimal want = figure.has("law")
                    ? figure.get("law").get("value").decimalValue()
                    : figure.get("value").decimalValue();
            boolean same = got.isMissingNode()
                    ? want.signum() == 0 && response.has("engine")
                    : got.isNumber() && got.decimalValue().compareTo(want) == 0;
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

    private static @Nullable String cachedLaw;

    @AfterAll
    static void clearLaw() {
        cachedLaw = null;
    }

    private static String storedLaw() throws IOException {
        if (cachedLaw != null) {
            return cachedLaw;
        }
        try (var files = Files.list(LAW)) {
            cachedLaw = files.filter(
                            f -> f.toString().endsWith(".txt") || f.toString().endsWith(".xml"))
                    .map(f -> {
                        try {
                            return LawText.normalized(LawText.read(f));
                        } catch (IOException e) {
                            throw new IllegalStateException(e);
                        }
                    })
                    .collect(Collectors.joining("\n"));
            return cachedLaw;
        }
    }
}
