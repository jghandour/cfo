package com.jagsits.financial.personal.tax;

import static org.apache.commons.lang3.StringUtils.split;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.FormAmounts;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.testing.PublishedExamples;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.NullNode;

/**
 * The personal tax calculator itself, without the endpoint, against every example CRA publishes that its request can
 * take (src/test/resources/published/personal-tax, {@link PublishedExamples}). A figure is a form line of a person's
 * return ({@code line}, "T1 30500", read from the return's form lines, most of which the response doesn't write;
 * {@code person} one id, or a list whose lines are summed where the source says either may claim it), or a path of the
 * response ({@code path}). An example in words gives each figure {@code as} its words, the amount they stand for in
 * {@code value} and how in {@code reads}. A {@code pending} example runs and is skipped with its differences, failing
 * once it passes; an {@code otherYear} one is skipped with its reason; {@code sourceRounds} holds the law's figure
 * beside the source's. Each source is stored as text ({@code source.stored}, under src/test/resources/forms), and the
 * quote must be in it.
 */
class PersonalTaxPublishedExamplesTest implements WithAssertions {

    private static final JsonMapper JSON = Json.mapper();
    private static final Path FOLDER = Path.of("src/test/resources/published/personal-tax");
    private static final Path FORMS = Path.of("src/test/resources/forms");
    private static final Pattern SPACE = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);
    private static final String SOURCE_ROUNDS = "sourceRounds";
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
            assertThat(normalized(quote))
                    .as("the quote holds %s", figure.get("as").asString())
                    .contains(normalized(figure.get("as").asString()));
            assertThat(figure.has("line") != figure.has("path"))
                    .as("a figure is a line or a path")
                    .isTrue();
            if (figure.has("value")
                    && !figure.get("as").asString().contains(figure.get("value").asString())) {
                assertThat(figure.path("reads").asString())
                        .as("how %s reads as %s", figure.get("as"), figure.get("value"))
                        .isNotBlank();
            }
        }
        if (example.has("otherYear")) {
            Assumptions.abort(example.get("otherYear").asString());
        }
        var calculated = PersonalTaxEngineTestUtils.calculate(
                JSON.treeToValue(example.get("request"), PersonalTaxRequest.class));
        JsonNode response = JSON.valueToTree(calculated);
        var lines = lines(calculated);
        var differences = new ArrayList<String>();
        for (var figure : expected) {
            String where = figure.has("line")
                    ? figure.get("person") + " " + figure.get("line").asString()
                    : figure.get("path").asString();
            JsonNode got = figure.has("line")
                    ? line(lines, figure)
                    : at(response, figure.get("path").asString());
            if (figure.has(SOURCE_ROUNDS)) {
                var rounds = figure.get(SOURCE_ROUNDS);
                for (var field : List.of("engine", "rounds", "provision")) {
                    assertThat(rounds.hasNonNull(field))
                            .as("%s's sourceRounds has its %s", where, field)
                            .isTrue();
                }
                assertThat(same(got, figure))
                        .as("%s agrees with the source now: remove its sourceRounds", where)
                        .isFalse();
                assertThat(amount(got))
                        .as("%s, the law's figure recorded beside the source's (%s)", where, rounds.get("rounds"))
                        .isEqualByComparingTo(rounds.get("engine").decimalValue());
                assertThat(amount(got).subtract(expectedAmount(figure)).abs())
                        .as(
                                "%s: a difference of more than rounding is a disagreement, not the source's rounding",
                                where)
                        .isLessThanOrEqualTo(PublishedExamples.roundingLimit(rounds));
            } else if (!same(got, figure)) {
                differences.add(where + ": published " + figure.path("value") + " "
                        + figure.get("as").asString() + ", engine " + got);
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

    /** Each person's return's form lines ("T1 30500"), as the calculator works them. */
    private static Map<PersonId, Map<String, Money>> lines(PersonalTaxResponse calculated) {
        var lines = new HashMap<PersonId, Map<String, Money>>();
        calculated.people().forEach((id, person) -> {
            var own = new HashMap<String, Money>();
            FormAmounts.of(person.tax()).forEach(a -> own.merge(a.form() + " " + a.line(), a.amount(), Money::plus));
            lines.put(id, own);
        });
        return lines;
    }

    /** A line of one person's return, or the sum of several people's where the source says either may claim it. */
    private JsonNode line(Map<PersonId, Map<String, Money>> lines, JsonNode figure) {
        var people = figure.get("person").isArray()
                ? figure.get("person").valueStream().map(JsonNode::asString).toList()
                : List.of(figure.get("person").asString());
        Money sum = Money.ZERO;
        for (var person : people) {
            var own = lines.get(PersonId.of(person));
            assertThat(own).as("the return of %s", person).isNotNull();
            sum = sum.plus(own.getOrDefault(figure.get("line").asString(), Money.ZERO));
        }
        return JSON.valueToTree(sum);
    }

    /** The engine's figure is the expected one: its {@code value} (a date, a word, a sum), else its words' amount. */
    private static boolean same(JsonNode got, JsonNode figure) {
        if (figure.has("value")) {
            JsonNode value = figure.get("value");
            return value.isNumber()
                    ? amount(got).compareTo(value.decimalValue()) == 0
                    : (got.isMissingNode() ? NullNode.getInstance() : got).equals(value);
        }
        return amount(got).compareTo(published(figure.get("as").asString())) == 0;
    }

    private static BigDecimal expectedAmount(JsonNode figure) {
        return figure.has("value")
                ? figure.get("value").decimalValue()
                : published(figure.get("as").asString());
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

    /** A figure as published: "$ 1,037.00" is 1037.00, "8.4%" is 0.084. */
    private static BigDecimal published(String figure) {
        String digits =
                figure.replace("$", "").replace(",", "").replace("%", "").strip();
        BigDecimal value = new BigDecimal(digits);
        return figure.endsWith("%") ? value.movePointLeft(2) : value;
    }
}
