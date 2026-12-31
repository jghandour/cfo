package com.jagsits.financial.personal.benefit.oas;

import static org.apache.commons.lang3.StringUtils.split;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.reference.ByYear;
import com.jagsits.financial.common.reference.IndexedByQuarter;
import com.jagsits.financial.common.testing.PublishedExamples;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Year;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The OAS estimate against every example ESDC and CRA publish that its request can take
 * (src/test/resources/published/oas-estimate, {@link PublishedExamples}). Wired directly without Spring.
 */
class OasPublishedExamplesTest implements WithAssertions {

    private static final JsonMapper JSON = Json.mapper();
    private static final Path FOLDER = Path.of("src/test/resources/published/oas-estimate");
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
        OasEstimateRequest request = JSON.treeToValue(example.get("request"), OasEstimateRequest.class);
        JsonNode response =
                JSON.valueToTree(calculatorFor(example).calculate(OasTestUtils.NORMALIZER.normalize(request)));
        for (var figure : expected) {
            String path = figure.get("path").asString();
            JsonNode value = at(response, path);
            assertThat(value.isMissingNode()).as("%s in %s", path, response).isFalse();
            assertThat(value.decimalValue())
                    .as(path)
                    .isEqualByComparingTo(published(figure.get("as").asString()));
        }
    }

    private OasCalculator calculatorFor(JsonNode example) {
        if (!example.has("referenceYear")) {
            return OasTestUtils.CALCULATOR;
        }
        Year referenceYear = Year.of(example.get("referenceYear").asInt());
        var published = OasTestUtils.TABLES.published();
        assertThat(published.years()).as("stored OAS reference years").contains(referenceYear);
        var capped = new TreeMap<Year, OasTables>();
        for (Year year : published.years()) {
            if (!year.isAfter(referenceYear)) {
                capped.put(year, published.forYear(year));
            }
        }
        var tables = IndexedByQuarter.of(ByYear.of(capped), OasTables::getQuarter);
        var steps = new OasPensionSteps(
                tables, new QuarterlyPension(tables.published()), OasTestUtils.TAX_RULES, OasTestUtils.AGREEMENTS);
        return new DefaultOasCalculator(steps, OasTestUtils.TAX_RULES, "test");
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
