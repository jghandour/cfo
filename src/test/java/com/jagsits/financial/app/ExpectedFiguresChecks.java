package com.jagsits.financial.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Checks a projection scenario's sparse {@code expected.json} against the shared run of {@link PlanCase} and holds
 * every figure in {@code expected.json} to appear in its sibling {@code checked.md} (docs/testing.md, Scenarios).
 */
final class ExpectedFiguresChecks {

    private static final BigDecimal TOLERANCE = new BigDecimal("0.00005");
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final Pattern NUMBER = Pattern.compile("(?<![A-Za-z0-9_])[-\u2212]?\\$?\\d[\\d,]*(?:\\.\\d+)?%?");
    private static final Pattern ZERO_WORDS = Pattern.compile("\\b(?:nil|none|zero)\\b", Pattern.CASE_INSENSITIVE);
    private static final DateTimeFormatter MONTH_DAY_YEAR = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.CANADA);
    private static final DateTimeFormatter DAY_MONTH_YEAR = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.CANADA);

    private final JsonMapper json;

    ExpectedFiguresChecks(JsonMapper json) {
        this.json = json;
    }

    static boolean hasExpected(PlanCase plan) {
        return plan.isValidScenario() && Files.exists(plan.file().getParent().resolve("expected.json"));
    }

    void matchTheWorkedFigures(PlanCase plan) throws IOException {
        var dir = plan.file().getParent();
        var expectedFile = dir.resolve("expected.json");
        var checkedFile = dir.resolve("checked.md");
        assertThat(checkedFile)
                .as("%s: expected.json requires a sibling checked.md with the derivation", dir)
                .exists();

        var expected = json.readTree(Files.readString(expectedFile));
        assertThat(expected.isObject() && !expected.isEmpty())
                .as("%s: expected.json must be a non-empty JSON object of path -> figure", expectedFile)
                .isTrue();

        var checked = Files.readString(checkedFile);
        var checkedNumbers = extractNumbers(checked);
        var hasZeroWord = ZERO_WORDS.matcher(checked).find();

        var tree = dir.getFileName().toString().startsWith("explained")
                ? plan.projectionWithExplanationTree()
                : plan.projectionTree();

        verifyAll(tree, expected, checked, checkedNumbers, hasZeroWord, dir);
    }

    static void verifyAll(
            JsonNode tree,
            JsonNode expected,
            String checked,
            List<BigDecimal> checkedNumbers,
            boolean hasZeroWord,
            Path dir) {
        for (var entry : expected.properties()) {
            var path = entry.getKey();
            var want = entry.getValue();
            assertThat(want.isValueNode())
                    .as(
                            "%s: expected.json value at '%s' must be a scalar (number, string, boolean, or null)",
                            dir, path)
                    .isTrue();

            assertDocumentedInChecked(want, checked, checkedNumbers, hasZeroWord, dir, path);

            var actual = ExpectedPath.resolve(tree, path);
            assertMatches(actual, want, dir, path);
        }
    }

    static List<BigDecimal> extractNumbers(String text) {
        var result = new ArrayList<BigDecimal>();
        var matcher = NUMBER.matcher(text);
        while (matcher.find()) {
            var token = matcher.group();
            boolean percent = token.endsWith("%");
            if (percent) {
                token = token.substring(0, token.length() - 1);
            }
            var normalized = token.replace('\u2212', '-').replace("$", "").replace(",", "");
            try {
                var value = new BigDecimal(normalized);
                result.add(value);
                if (percent) {
                    result.add(value.divide(HUNDRED));
                }
            } catch (NumberFormatException ignored) {
                // Skip tokens that aren't plain decimal numbers.
            }
        }
        return result;
    }

    static void assertDocumentedInChecked(
            JsonNode want,
            String checked,
            List<BigDecimal> checkedNumbers,
            boolean hasZeroWord,
            Path dir,
            String path) {
        if (want.isNumber()) {
            var n = want.decimalValue();
            boolean found = checkedNumbers.stream().anyMatch(c -> c.compareTo(n) == 0);
            if (!found && n.signum() == 0 && hasZeroWord) {
                found = true;
            }
            if (!found && n.signum() < 0) {
                var abs = n.abs();
                found = checkedNumbers.stream().anyMatch(c -> c.compareTo(abs) == 0);
            }
            assertThat(found)
                    .as("%s: expected figure %s at '%s' does not appear in checked.md", dir, n.toPlainString(), path)
                    .isTrue();
        } else if (want.isString()) {
            var s = want.stringValue();
            boolean found =
                    checked.contains(s) || checked.toLowerCase(Locale.ROOT).contains(s.toLowerCase(Locale.ROOT));
            if (!found) {
                found = dateInChecked(s, checked);
            }
            assertThat(found)
                    .as("%s: expected value '%s' at '%s' does not appear in checked.md", dir, s, path)
                    .isTrue();
        }
    }

    private static boolean dateInChecked(String value, String checked) {
        try {
            var date = LocalDate.parse(value);
            return checked.contains(MONTH_DAY_YEAR.format(date)) || checked.contains(DAY_MONTH_YEAR.format(date));
        } catch (DateTimeParseException e) {
            return false;
        }
    }

    private static void assertMatches(JsonNode actual, JsonNode want, Path dir, String path) {
        if (want.isNumber()) {
            assertThat(actual.isNumber())
                    .as("%s: at '%s' expected number %s but found %s", dir, path, want, actual)
                    .isTrue();
            var diff = actual.decimalValue().subtract(want.decimalValue()).abs();
            assertThat(diff)
                    .as(
                            "%s: at '%s' expected %s (within %s) but was %s",
                            dir,
                            path,
                            want.decimalValue().toPlainString(),
                            TOLERANCE,
                            actual.decimalValue().toPlainString())
                    .isLessThanOrEqualTo(TOLERANCE);
        } else {
            assertThat(actual).as("%s: at '%s'", dir, path).isEqualTo(want);
        }
    }
}
