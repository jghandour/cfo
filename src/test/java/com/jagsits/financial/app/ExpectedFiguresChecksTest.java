package com.jagsits.financial.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jagsits.financial.common.Json;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

@Tag("rules")
class ExpectedFiguresChecksTest {

    private static final JsonMapper JSON = Json.mapper();

    @Test
    void resolvesNestedPropertiesKeyedArraysAndIndicesStrictly() {
        var tree = JSON.readTree("""
                {
                  "summary": {
                    "milestones": [
                      {"type": "TODAY", "date": "2026-02-28", "ages": {"p1": 66}},
                      {"type": "END_OF_PLAN", "date": "2026-12-31"}
                    ],
                    "estates": [
                      {"nominal": {"personId": "p1", "probate": {"tax": 450}}},
                      {"nominal": {"personId": "p2", "probate": {"tax": 0}}}
                    ]
                  },
                  "years": [
                    {"year": 2026, "nominal": {"personalTax": 29832.77}}
                  ],
                  "warnings": [{"code": "W1"}]
                }
                """);

        assertThat(ExpectedPath.resolve(tree, "summary.milestones[type=TODAY].ages.p1")
                        .intValue())
                .isEqualTo(66);
        assertThat(ExpectedPath.resolve(tree, "summary.estates[nominal.personId=p1].nominal.probate.tax")
                        .intValue())
                .isEqualTo(450);
        assertThat(ExpectedPath.resolve(tree, "years[year=2026].nominal.personalTax")
                        .decimalValue())
                .isEqualByComparingTo("29832.77");
        assertThat(ExpectedPath.resolve(tree, "warnings[0].code").stringValue()).isEqualTo("W1");
    }

    @Test
    void missingPropertyOrUnmatchedKeyFailsStrictly() {
        var tree = JSON.readTree("""
                {"years": [{"year": 2026, "nominal": {"personalTax": 100}}]}
                """);

        assertThatThrownBy(() -> ExpectedPath.resolve(tree, "years[year=2026].nominal.missing"))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("Missing property 'missing'");
        assertThatThrownBy(() -> ExpectedPath.resolve(tree, "years[year=2027].nominal.personalTax"))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("No element matched [year=2027]");
    }

    @Test
    void matchesFormattedNumbersAndDatesInCheckedMdAndRejectsUndocumentedFigures() {
        var tree = JSON.readTree("""
                {
                  "years": [{"year": 2026, "nominal": {"personalTax": 29832.77, "probate": 0}}],
                  "date": "2028-04-20"
                }
                """);
        var expected = JSON.readTree("""
                {
                  "years[year=2026].nominal.personalTax": 29832.77,
                  "years[year=2026].nominal.probate": 0,
                  "date": "2028-04-20"
                }
                """);
        var checked = "Combined tax is $29,832.77; probate is nil. Event falls on April 20, 2028.";
        ExpectedFiguresChecks.verifyAll(
                tree, expected, checked, ExpectedFiguresChecks.extractNumbers(checked), true, Path.of("test"));

        var undocumented = JSON.readTree("""
                {"years[year=2026].nominal.personalTax": 29832.77}
                """);
        assertThatThrownBy(() -> ExpectedFiguresChecks.verifyAll(
                        tree,
                        undocumented,
                        "No numbers here.",
                        ExpectedFiguresChecks.extractNumbers("No numbers here."),
                        false,
                        Path.of("test")))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("does not appear in checked.md");
    }
}
