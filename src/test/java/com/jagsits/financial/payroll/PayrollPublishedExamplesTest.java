package com.jagsits.financial.payroll;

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
 * The payroll calculator against every published example (src/test/resources/published/payroll,
 * {@link PublishedExamples}).
 */
class PayrollPublishedExamplesTest implements WithAssertions {

    private static final JsonMapper JSON = Json.mapper();
    private static final File FOLDER = new File("src/test/resources/published/payroll");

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
        if (example.has("otherYear")) {
            Assumptions.abort(example.get("otherYear").asString());
        }
        JsonNode response = answer(JSON.treeToValue(example.get("request"), PayrollRequest.class));
        var differences = new ArrayList<String>();
        for (var figure : expected) {
            String path = figure.get("path").asString();
            BigDecimal got = amount(response.at(path));
            BigDecimal want = new BigDecimal(figure.get("value").asString());
            BigDecimal over = got.subtract(want);
            if (figure.has(PublishedExamples.SOURCE_DEPARTS)) {
                var departs = figure.get(PublishedExamples.SOURCE_DEPARTS);
                for (var field : List.of("engine", "departs", "provision")) {
                    assertThat(departs.hasNonNull(field))
                            .as("%s's sourceDeparts has its %s", path, field)
                            .isTrue();
                }
                assertThat(over.signum())
                        .as("%s agrees with the source now: remove its sourceDeparts", path)
                        .isNotZero();
                assertThat(got)
                        .as("%s, the law's figure recorded beside the source's (%s)", path, departs.get("departs"))
                        .isEqualByComparingTo(
                                new BigDecimal(departs.get("engine").asString()));
            } else if (figure.has(PublishedExamples.SOURCE_METHOD)) {
                var method = figure.get(PublishedExamples.SOURCE_METHOD);
                for (var field : List.of("engine", "method", "provision")) {
                    assertThat(method.hasNonNull(field))
                            .as("%s's sourceMethod has its %s", path, field)
                            .isTrue();
                }
                assertThat(over.signum())
                        .as("%s agrees with the source now: remove its sourceMethod", path)
                        .isNotZero();
                assertThat(got)
                        .as("%s, the law's figure recorded beside the source's (%s)", path, method.get("method"))
                        .isEqualByComparingTo(
                                new BigDecimal(method.get("engine").asString()));
            } else if (figure.has("sourceRounds")) {
                var rounds = figure.get("sourceRounds");
                for (var field : List.of("engine", "rounds", "provision")) {
                    assertThat(rounds.hasNonNull(field))
                            .as("%s's sourceRounds has its %s", path, field)
                            .isTrue();
                }
                assertThat(over.signum())
                        .as("%s agrees with the source now: remove its sourceRounds", path)
                        .isNotZero();
                assertThat(got)
                        .as("%s, the law's figure recorded beside the source's (%s)", path, rounds.get("rounds"))
                        .isEqualByComparingTo(
                                new BigDecimal(rounds.get("engine").asString()));
                assertThat(over.abs())
                        .as("%s: a difference of more than rounding is a disagreement, not the source's rounding", path)
                        .isLessThanOrEqualTo(PublishedExamples.roundingLimit(rounds));
            } else if (over.signum() != 0) {
                differences.add(path + ": published " + want + ", engine " + got);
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

    /** The calculator's answer as the endpoint writes it; a request it refuses answers with its errors alone. */
    private static JsonNode answer(PayrollRequest request) {
        try {
            return JSON.valueToTree(PayrollTestUtils.calculate(request));
        } catch (InvalidRequestException refused) {
            return JSON.createObjectNode().set("errors", JSON.valueToTree(refused.getErrors()));
        }
    }

    private static BigDecimal amount(JsonNode node) {
        return node.isMissingNode() ? BigDecimal.ZERO : new BigDecimal(node.asString());
    }
}
